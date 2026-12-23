package io.github.yanney.photostudio;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.model.Crowd;
import io.github.yanney.photostudio.model.Chain;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.History;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Shoot;
import io.github.yanney.photostudio.model.WorldRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** L'état du studio : la scène montée, ce qui est choisi, et les fichiers. Sans Minecraft. */
public final class Studio {
    /** La dernière scène, gardée quand on ferme le studio. */
    private static final String LAST = "dernier";

    public final Game game;
    public final Path folder;
    public final PhotoSettings settings;
    public final History history = new History();
    public PhotoScene scene = new PhotoScene();
    /** Le personnage dont on voit les réglages. */
    public int selected;
    /** Les autres personnages choisis : ils suivent ses changements. */
    public final Set<Integer> also = new LinkedHashSet<>();
    public String part = "";
    /** La dernière foule : ses modèles, ses copies et ses réglages. */
    private List<Integer> crowdFrom = List.of(), crowdMade = List.of();
    private String crowdKey = "";
    /** Ceux qui n'ont pas trouvé de place dans la dernière foule. */
    private int crowdMissing;
    private final Map<String, List<String>> faces = new java.util.HashMap<>();
    /** La vue d'avant le cadrage automatique, et celle qu'il a trouvée. */
    private PhotoScene.Shot before, framed;
    /** L'angle de vue choisi par le joueur : un mur a pu obliger le cadrage à l'ouvrir. */
    private float lens;
    /** Le nombre de membres choisi pour une chaîne, et le membre pour lequel il l'a été. */
    private int links;
    private String linked = "";
    /** Message en bas de l'écran. */
    public String notice = "";

    public Studio(Game game, Path folder) {
        this.game = game;
        this.folder = folder;
        this.settings = PhotoSettings.load(folder.resolve("reglages.json"));
        history.reset(state());
    }

    public Figure figure() {
        return scene.find(selected);
    }

    public void select(int id) {
        if (id != selected) part = "";
        selected = id;
        also.clear();
    }

    /** Ajoute à la sélection, ou en retire. */
    public void toggle(int id) {
        if (selected == 0) {
            select(id);
        } else if (id == selected) {
            int next = also.isEmpty() ? 0 : also.iterator().next();
            List<Integer> rest = List.copyOf(also);
            select(next);
            also.addAll(rest);
            also.remove(next);
        } else if (!also.remove(id)) {
            also.add(id);
        }
    }

    public void selectAll() {
        if (figure() == null && !scene.figures.isEmpty()) selected = scene.figures.getFirst().id;
        for (Figure f : scene.figures) if (f.id != selected) also.add(f.id);
    }

    public boolean chosen(int id) {
        return id == selected || also.contains(id);
    }

    /** Tous les personnages choisis, le principal en premier. */
    public List<Figure> chosen() {
        List<Figure> all = new ArrayList<>();
        if (figure() != null) all.add(figure());
        for (int id : also) if (scene.find(id) != null) all.add(scene.find(id));
        return all;
    }

    /** Refait sur les autres personnages choisis ce qui vient de changer sur le principal. */
    public void follow(Figure before) {
        Figure after = figure();
        if (after == null || also.isEmpty() || before.id != after.id) return;
        for (int id : also) {
            Figure f = scene.find(id);
            if (f != null) f.follow(before, after);
        }
    }

    /** Fait tourner les autres personnages choisis autour du principal : un groupe garde sa forme. */
    public void orbit(float degrees) {
        Figure main = figure();
        if (main == null) return;
        double r = Math.toRadians(degrees), cos = Math.cos(r), sin = Math.sin(r);
        for (int id : also) {
            Figure f = scene.find(id);
            if (f == null) continue;
            double dx = f.x - main.x, dz = f.z - main.z;
            f.x = main.x + dx * cos - dz * sin;
            f.z = main.z + dx * sin + dz * cos;
        }
    }

    /** La scène sans sa caméra : annuler ne doit pas déplacer la vue. */
    private String state() {
        PhotoScene.Shot camera = scene.camera;
        scene.camera = null;
        String json = scene.toJson();
        scene.camera = camera;
        return json;
    }

    public void commit() {
        history.commit(state());
    }

    public void undo(boolean back) {
        commit();
        String json = back ? history.undo() : history.redo();
        if (json == null) return;
        PhotoScene old = scene;
        scene = PhotoScene.fromJson(json);
        // Annuler un changement de version rend aussi à l'autre version son propre cadrage.
        PhotoScene other = scene.sameCamera || scene.variant == old.variant || scene.variant >= old.variants.size() ? null : old.variants.get(scene.variant).scene;
        scene.camera = other == null ? old.camera : other.camera;
        if (figure() == null) select(0);
        also.removeIf(id -> scene.find(id) == null);
        if (crowdMade.isEmpty()) crowdMissing = 0;
    }

    /** Passe à une autre version de la scène. */
    public void version(int i) {
        if (i == scene.variant || i < 0 || i >= scene.versions()) return;
        commit();
        scene.toVariant(i);
        settled();
    }

    /** Une nouvelle version part de celle qu'on voit. */
    public void addVersion() {
        commit();
        scene.addVariant();
        settled();
    }

    public void dropVersion(int i) {
        commit();
        scene.dropVariant(i);
        settled();
    }

    /** Un personnage choisi peut ne pas exister dans l'autre version, et « revenir à la vue d'avant » parlait de la première. */
    private void settled() {
        if (!scene.sameCamera) before = framed = null;
        also.removeIf(id -> scene.find(id) == null);
        if (figure() == null) select(also.isEmpty() ? 0 : also.iterator().next());
        commit();
    }

    public Figure add(String role) {
        Figure f = new Figure();
        f.role = role;
        game.bringInFront(f);
        scene.add(f);
        select(f.id);
        return f;
    }

    /** Remplace la scène par ce qui se passe autour de la caméra : le moment d'une partie ou d'un replay. */
    public void capture() {
        List<Figure> found = game.around();
        if (found.isEmpty()) {
            notice = game.text("photostudio.capture.none");
            return;
        }
        commit();
        scene.figures.clear();
        for (Figure f : found) scene.add(f);
        select(0);
        notice = game.text("photostudio.capture.done", found.size());
        commit();
    }

    /** Pose dans le monde un écran qui montre une vue gardée. */
    public void addScreen(int shot) {
        Figure f = add(Figure.SCREEN + shot);
        f.bright = true;
        f.scale = 1.5f;
    }

    /** Enlève une vue gardée. Les écrans qui montraient les suivantes les montrent toujours. */
    public void dropShot(int i) {
        scene.shots.remove(i);
        for (Figure f : scene.figures) {
            if (f.watches() > i + 1) f.role = Figure.SCREEN + (f.watches() - 1);
            // Celui de la vue enlevée ne montre plus rien, plutôt que la suivante.
            else if (f.watches() == i + 1) f.role = Figure.SCREEN + 9999;
        }
        if (settings.monitor > i + 1) settings.monitor--;
        else if (settings.monitor == i + 1) settings.monitor = 0;
    }

    // Règles du jeu

    /** Vrai la première fois qu'on ouvre le studio dans un de ses mondes. */
    public boolean asking() {
        String world = game.world();
        return !world.isEmpty() && !settings.asked.contains(world);
    }

    public void answered() {
        settings.asked.add(game.world());
        settings.save(folder.resolve("reglages.json"));
    }

    /** Met les règles conseillées pour les photos, et retient celles d'avant. */
    public void prepareRules() {
        Map<String, Boolean> before = settings.rulesBefore.computeIfAbsent(game.world(), k -> new TreeMap<>());
        for (Game.Rule r : game.rules()) {
            Boolean best = WorldRules.best().get(r.id());
            if (best == null) continue;
            // Préparer deux fois de suite ne doit pas faire oublier les vraies règles du monde.
            before.putIfAbsent(r.id(), r.on());
            if (best != r.on()) game.rule(r.id(), best);
        }
        settings.save(folder.resolve("reglages.json"));
    }

    public boolean prepared() {
        return settings.rulesBefore.containsKey(game.world());
    }

    public void restoreRules() {
        Map<String, Boolean> before = settings.rulesBefore.remove(game.world());
        if (before == null) return;
        before.forEach((id, on) -> {
            if (on != null) game.rule(id, on);
        });
        settings.save(folder.resolve("reglages.json"));
    }

    public void duplicate() {
        List<Integer> copies = chosen().stream().map(f -> scene.copy(f).id).toList();
        if (copies.isEmpty()) return;
        select(copies.getFirst());
        also.addAll(copies.subList(1, copies.size()));
    }

    public void delete() {
        scene.figures.removeAll(chosen());
        select(0);
    }

    /** Mélange en foule les personnages choisis. */
    public void crowd(Crowd crowd) {
        if (figure() == null) return;
        commit();
        crowdFrom = List.copyOf(chosen().stream().map(f -> f.id).toList());
        crowdMade = List.of();
        spread(crowd);
    }

    /** Vrai tant que les réglages peuvent encore changer la dernière foule. */
    public boolean crowding() {
        if (!crowdFrom.contains(selected) && !crowdMade.contains(selected)) return false;
        for (int id : crowdFrom) if (scene.find(id) == null) return false;
        // Une foule sans aucune place reste réglable : c'est le moment de changer d'avis.
        return crowdMade.isEmpty() ? crowdMissing > 0 : crowdMade.stream().anyMatch(id -> scene.find(id) != null);
    }

    /** Ce que la foule mélange, ou mélangera. */
    public List<Figure> crowdModels() {
        return crowding() ? crowdFrom.stream().map(scene::find).toList() : chosen();
    }

    /** Refait la foule si un réglage a changé. */
    public void adjust(Crowd crowd) {
        if (crowd.key().equals(crowdKey)) return;
        clearCrowd();
        spread(crowd);
    }

    /** Enlève la foule et garde les modèles. */
    public void clearCrowd() {
        scene.figures.removeIf(f -> crowdMade.contains(f.id));
        crowdMade = List.of();
        select(crowdFrom.getFirst());
        also.addAll(crowdFrom.subList(1, crowdFrom.size()));
    }

    private void spread(Crowd crowd) {
        List<Figure> from = crowdFrom.stream().map(scene::find).toList();
        List<Integer> made = new ArrayList<>();
        crowdMissing = 0;
        Random random = new Random(crowd.seed);
        for (Figure f : crowd.make(from, Costume.available(folder), like -> game.parts(like).stream().anyMatch(p -> p.key().equals(Poses.UPPER)))) {
            if (scene.figures.size() >= Figure.MOST) {
                notice = game.text("photostudio.crowd.full", Figure.MOST);
                break;
            }
            if (!settle(f, crowd, from.getFirst(), random)) {
                crowdMissing++;
                continue;
            }
            if (crowd.camera) game.lookAtCamera(f, false);
            made.add(scene.add(f).id);
        }
        if (crowdMissing > 0) notice = game.text("photostudio.crowd.missing", crowdMissing);
        crowdMade = List.copyOf(made);
        crowdKey = crowd.key();
        select(crowdFrom.getFirst());
        also.addAll(crowdFrom.subList(1, crowdFrom.size()));
        also.addAll(made);
    }

    /** Pose quelqu'un à sa place, ou tout près s'il n'y a pas la place. @return faux s'il n'y a rien autour */
    private boolean settle(Figure f, Crowd crowd, Figure like, Random random) {
        double x = f.x, y = f.y, z = f.z;
        for (int i = 0; i < 10; i++) {
            double away = crowd.gap * i / 8;
            f.x = x + (random.nextDouble() - .5) * away;
            f.y = y;
            f.z = z + (random.nextDouble() - .5) * away;
            if (crowd.ground) game.toGround(f);
            if ((!crowd.walls || game.fits(f, like) && !taken(f, crowd.gap / 2)) && crowd.allows(game.below(f))) return true;
        }
        return false;
    }

    /** Un modèle garde sa place : une copie ne se met pas dedans. */
    private boolean taken(Figure f, float near) {
        for (int id : crowdFrom) {
            Figure o = scene.find(id);
            if (Math.hypot(o.x - f.x, o.z - f.z) < near) return true;
        }
        return false;
    }

    // Fichiers

    private Path file(String kind, String name) {
        return folder.resolve(kind).resolve(path(name) + ".json");
    }

    /** « combat/épée » range « épée » dans un dossier « combat ». Un seul étage suffit. */
    public static String path(String name) {
        String[] parts = name.split("[/\\\\]", 2);
        String first = clean(parts[0]), then = parts.length < 2 ? "" : clean(parts[1]);
        return first.isEmpty() ? then : then.isEmpty() ? parts.length < 2 ? first : "" : first + "/" + then;
    }

    /** Les dossiers faits par le joueur dans ses poses ou ses scènes. */
    public List<String> folders(String kind) {
        try (Stream<Path> files = Files.list(folder.resolve(kind))) {
            return files.filter(Files::isDirectory).map(f -> f.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Le nom donné par le joueur à une vue gardée, ou son numéro. */
    public String shotName(int i) {
        String name = scene.shots.get(i).name;
        return name.isBlank() ? game.text("photostudio.shot", i + 1) : name;
    }

    public void keepView() {
        PhotoScene.Shot kept = scene.camera.copy();
        kept.name = "";
        scene.shots.add(kept);
        notice = game.text("photostudio.shot.kept", scene.shots.size());
    }

    /** Le nom vient d'un champ libre : il ne doit pas pouvoir sortir du dossier. */
    public static String clean(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|.\\p{Cntrl}]", "").trim();
    }

    public List<String> list(String kind) {
        try (Stream<Path> files = Files.list(folder.resolve(kind))) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json")).map(f -> f.substring(0, f.length() - 5))
                    .filter(f -> !f.equals(LAST)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** @param sort 0 par nom, 1 le plus récent d'abord, 2 le plus ancien d'abord */
    public List<String> list(String kind, int sort) {
        List<String> all = new ArrayList<>(list(kind));
        if (sort == 0) return all;
        Map<String, Long> made = new java.util.HashMap<>();
        for (String name : all) made.put(name, folder.resolve(kind).resolve(name + ".json").toFile().lastModified());
        all.sort(java.util.Comparator.comparing(made::get));
        return sort == 1 ? all.reversed() : all;
    }

    /** Les premiers personnages d'une scène ou d'une troupe gardée, pour la reconnaître. */
    public List<String> faces(String kind, String name) {
        return faces.computeIfAbsent(kind + "/" + name, k -> {
            PhotoScene kept = read(file(kind, name));
            return kept == null ? List.of() : kept.figures.stream().map(f -> f.role).limit(3).toList();
        });
    }

    private boolean write(Path file, String json) {
        faces.clear();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, json);
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + file, e);
            return false;
        }
    }

    public void saveScene(String name) {
        if (path(name).isEmpty()) return;
        notice = game.text(write(file("scenes", name), scene.toJson()) ? "photostudio.saved" : "photostudio.error.write", path(name));
    }

    /** @param here monter la scène devant la caméra actuelle, au lieu de l'endroit où elle a été faite */
    public void loadScene(String name, boolean here) {
        PhotoScene loaded = read(file("scenes", name));
        if (loaded == null) {
            notice = game.text("photostudio.error.read", name);
            return;
        }
        commit();
        PhotoScene.Shot at = scene.camera;
        if (here) {
            loaded.moveTo(at);
            at.pitch = loaded.camera.pitch;
            at.roll = loaded.camera.roll;
            at.fov = loaded.camera.fov;
            loaded.camera = at;
        }
        scene = loaded;
        select(0);
        commit();
    }

    private static PhotoScene read(Path file) {
        try {
            return PhotoScene.fromJson(Files.readString(file));
        } catch (IOException e) {
            return null;
        }
    }

    public void saveLast() {
        write(file("scenes", LAST), scene.toJson());
        settings.save(folder.resolve("reglages.json"));
    }

    public PhotoScene last() {
        return read(file("scenes", LAST));
    }

    public void savePose(String name) {
        Figure f = figure();
        if (f != null && !path(name).isEmpty()) notice = game.text(write(file("poses", name), new Gson().toJson(f.limbs)) ? "photostudio.saved" : "photostudio.error.write", path(name));
    }

    public void loadPose(String name) {
        Figure f = figure();
        if (f == null) return;
        try {
            Map<String, Limb> limbs = new Gson().fromJson(Files.readString(file("poses", name)), new TypeToken<TreeMap<String, Limb>>() {}.getType());
            if (limbs == null) return;
            limbs.values().removeIf(java.util.Objects::isNull);
            f.limbs = limbs;
        } catch (IOException | JsonSyntaxException e) {
            notice = game.text("photostudio.error.read", name);
        }
    }

    /** Garde les personnages choisis, avec leur pose et leur tenue, pour les remettre dans une autre scène. */
    public void saveCast(String name) {
        if (clean(name).isEmpty() || figure() == null) return;
        PhotoScene kept = new PhotoScene();
        for (Figure f : chosen()) kept.figures.add(f.snapshot());
        notice = game.text(write(file("personnages", name), kept.toJson()) ? "photostudio.saved" : "photostudio.error.write", clean(name));
    }

    /** Remet devant la caméra des personnages gardés, avec leurs écarts. */
    public void addCast(String name) {
        PhotoScene kept = read(file("personnages", name));
        if (kept == null || kept.figures.isEmpty()) {
            notice = game.text("photostudio.error.read", name);
            return;
        }
        Figure first = kept.figures.getFirst(), at = first.snapshot();
        double x = first.x, y = first.y, z = first.z;
        game.bringInFront(at);
        double turn = Math.toRadians(at.yaw - first.yaw), cos = Math.cos(turn), sin = Math.sin(turn);
        List<Integer> made = new ArrayList<>();
        for (Figure f : kept.figures) {
            double dx = f.x - x, dz = f.z - z;
            f.x = at.x + dx * cos - dz * sin;
            f.y = at.y + f.y - y;
            f.z = at.z + dx * sin + dz * cos;
            f.yaw += (float) Math.toDegrees(turn);
            made.add(scene.add(f).id);
        }
        select(made.getFirst());
        also.addAll(made.subList(1, made.size()));
    }

    /** Les personnages choisis se tournent vers le principal, et lui vers eux. */
    public void face(boolean headOnly) {
        // Entre deux images : pendant le dessin du menu, le groupe referait en plus le tour du principal.
        game.between(() -> {
            List<Figure> all = chosen();
            if (all.size() < 2) return;
            for (Figure f : all.subList(1, all.size())) game.lookAt(f, all.subList(0, 1), headOnly);
            game.lookAt(all.getFirst(), all.subList(1, all.size()), headOnly);
            commit();
        });
    }

    // Queues, cous et serpents

    /** Le membre choisi, puis tous ceux qui le portent. */
    public List<String> line() {
        return line(part);
    }

    private List<String> line(String part) {
        Figure f = figure();
        return f == null || part.isEmpty() ? List.of() : Chain.line(game.parts(f).stream().map(Game.Part::key).collect(java.util.stream.Collectors.toSet()), part);
    }

    /** Ceux qui plient ensemble quand on tire le membre choisi, de lui vers le corps. */
    public List<String> chain() {
        return chain(part);
    }

    /** La même chose pour un autre membre, avant de le choisir. */
    public List<String> chain(String part) {
        List<String> line = line(part);
        if (line.isEmpty()) return line;
        return line.subList(0, part.equals(linked) ? Math.clamp(links, 1, line.size()) : Chain.usual(line));
    }

    /** @param count combien de membres plient, en comptant celui qui est choisi */
    public void chain(int count) {
        links = count;
        linked = part;
    }

    /** Ce qu'on vient de tourner sur le membre choisi, les autres membres de la chaîne le tournent aussi : elle se courbe. */
    public void curl(Limb before) {
        Figure f = figure();
        if (f == null || !settings.chain) return;
        Limb after = f.limb(part);
        float x = after.rx - before.rx, y = after.ry - before.ry, z = after.rz - before.rz;
        if (x == 0 && y == 0 && z == 0) return;
        for (String key : chain()) {
            if (key.equals(part)) continue;
            Limb l = f.limb(key).copy();
            l.rx += x;
            l.ry += y;
            l.rz += z;
            f.limb(key, l);
        }
    }

    // Cadrage automatique

    /** Ceux qu'on cadre : les personnages choisis, ou toute la scène. */
    public List<Figure> subject() {
        List<Figure> seen = chosen().stream().filter(f -> !f.hidden).toList();
        return !seen.isEmpty() ? seen : scene.figures.stream().filter(f -> !f.hidden).toList();
    }

    /** Vrai tant que la caméra n'a pas bougé depuis le dernier cadrage. */
    public boolean framed() {
        return framed != null && framed.same(scene.camera);
    }

    /**
     * Met la caméra là où le sujet remplit la photo.
     * @param side  le côté qu'on veut voir, ou {@code null} pour garder le sens de la caméra
     * @param pitch son inclinaison, ou {@code null} pour la garder
     */
    public void frame(Fit.Side side, Float pitch) {
        if (subject().isEmpty() || game.shooting() != null) return;
        game.between(() -> {
            List<Figure> who = subject();
            if (who.isEmpty()) return;
            boolean again = framed();
            PhotoScene.Shot old = scene.camera, to = old.copy();
            if (!again) lens = old.fov;
            to.fov = lens;
            if (side != null) to.yaw = side.yaw(Fit.facing(who));
            if (pitch != null) to.pitch = pitch;
            // Depuis une vue libre, « de face » veut dire à sa hauteur.
            else if (side != null && !again) to.pitch = 0;
            if (!Fit.settle(to, settings.aspect(), Fit.PLACE[settings.fitPlace], settings.fitMargin, game.sight(who))) {
                notice = game.text("photostudio.frame.none");
                return;
            }
            if (!again) before = old.copy();
            scene.camera = to;
            framed = to.copy();
            if (to.fov > lens + 1) notice = game.text("photostudio.frame.near", Math.round(to.fov));
        });
    }

    /** Vrai s'il y a une vue d'avant le cadrage où revenir. */
    public boolean canUnframe() {
        return before != null && !before.same(scene.camera);
    }

    public void unframe() {
        if (before != null) scene.camera = before;
        before = framed = null;
    }

    /** Se place sur une vue gardée. */
    public void view(int n) {
        if (n >= 0 && n < scene.shots.size()) scene.camera = scene.shots.get(n).copy();
    }

    public void trash(String kind, String name) {
        Path file = file(kind, name);
        faces.clear();
        try {
            // Dans une corbeille : un clic de travers ne doit pas perdre une scène.
            Path bin = folder.resolve("corbeille").resolve(kind + "-" + path(name).replace('/', '-') + ".json");
            Files.createDirectories(bin.getParent());
            Files.move(file, bin, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            notice = game.text("photostudio.error.write", name);
        }
    }

    /** Le nom dans la langue du jeu ; un pseudo ou un fichier reste tel quel. */
    public String name(Figure f) {
        if (f.kind().equals(Figure.SCREEN)) return game.text("photostudio.screen.of", f.watches() > 0 && f.watches() <= scene.shots.size() ? shotName(f.watches() - 1) : "?");
        if (f.title().isEmpty()) return f.isPlayer() ? game.text("photostudio.me") : "?";
        if (f.isPlayer() || f.isModel() || f.kind().equals(Figure.STRUCTURE) || f.kind().equals(Figure.IMAGE) || f.subject().startsWith(Figure.TRINKETS)) return f.title();
        return game.roleName(f.kind() + f.subject().trim().replaceFirst("[ \\[{].*", ""));
    }

    // Photo

    /** Les rendus cochés qui existent encore : un shader peut avoir été supprimé. */
    public List<String> looks() {
        List<String> packs = game.shaders();
        List<String> kept = settings.looks.stream().filter(l -> l.equals(PhotoSettings.PLAIN) || packs.contains(l)).toList();
        return kept.isEmpty() ? List.of(PhotoSettings.PLAIN) : kept;
    }

    public List<Shoot> plan() {
        return Shoot.plan(settings, scene, looks(), this::name);
    }

    public Path clips() {
        return folder.resolve("clips");
    }

    /** Filme les personnages en mouvement sur fond transparent, un fichier par rendu coché. */
    public void film() {
        if (game.shooting() != null) return;
        Figure f = figure() != null ? figure() : scene.figures.stream().filter(o -> !o.hidden).findFirst().orElse(null);
        if (f == null) return;
        settings.save(folder.resolve("reglages.json"));
        String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + "_" + Shoot.slug(name(f));
        List<Shoot> plan = Shoot.clip(settings, scene, looks(), name);
        if (!plan.isEmpty()) game.shoot(plan, clips());
    }

    public Path benches() {
        return folder.resolve("blockbench");
    }

    /** Envoie la scène dans Blockbench, pour l'éclairer avec Lightflow. */
    public void bench() {
        if (game.shooting() != null || game.benching() || scene.figures.isEmpty()) return;
        settings.save(folder.resolve("reglages.json"));
        String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        game.bench(benches().resolve(name + ".bbmodel"), name);
    }

    public Path photos() {
        return folder.resolve("photos");
    }

    public void shoot() {
        List<Shoot> plan = plan();
        if (plan.isEmpty() || game.shooting() != null) return;
        Path to = photos().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")));
        settings.save(folder.resolve("reglages.json"));
        // La scène à côté des images : on peut refaire la photo plus tard, au pixel près.
        write(to.resolve("scene.json"), scene.toJson());
        game.shoot(plan, to);
    }
}
