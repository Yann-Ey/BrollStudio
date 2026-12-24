package io.github.yanney.photostudio;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.film.Inside;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.BallState;
import io.github.yanney.photostudio.model.Chain;
import io.github.yanney.photostudio.model.Compare;
import io.github.yanney.photostudio.model.Crowd;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.History;
import io.github.yanney.photostudio.model.ItemText;
import io.github.yanney.photostudio.model.Layouts;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Mood;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Shoot;
import io.github.yanney.photostudio.model.WorldRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** L'état du studio : la scène montée, ce qui est choisi, et les fichiers. Sans Minecraft. */
public final class Studio {
    /** La dernière scène, gardée quand on ferme le studio. */
    private static final String LAST = "dernier";
    /** La scène qu'on est en train de monter, mise à l'abri de temps en temps et effacée quand on ferme le studio. Encore là ? Le jeu s'est arrêté d'un coup. */
    private static final String SPARE = "secours";
    /** Entre deux mises à l'abri, et entre deux regards sur le dossier des photos, en millisecondes. */
    private static final long SPARING = 10_000, LOOKING = 2000;
    private static final int MOST_BROUGHT = 200;

    public final Game game;
    public final Path folder;
    public final PhotoSettings settings;
    public final History history = new History();
    /** Les parties filmées et leurs temps forts. */
    public final Reels reels;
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
    /** Ceux que des compositions ont apportés, tels quels : personne n'a touché à celui qui est encore pareil dans la scène. */
    private final List<Figure> brought = new ArrayList<>();
    /** Vrai tant que le personnage choisi l'a été par une composition, et pas par le joueur. */
    private boolean handed;

    /** Où la dernière composition s'est montée, la vue d'avant elle, et la sienne. */
    private record Staged(Figure spot, PhotoScene.Shot old, PhotoScene.Shot view) {}

    private Staged staged;
    /** L'angle de vue choisi par le joueur : un mur a pu obliger le cadrage à l'ouvrir. */
    private float lens;
    /** Le nombre de membres choisi pour une chaîne, et le membre pour lequel il l'a été. */
    private int links;
    private String linked = "";
    /** Message en bas de l'écran. */
    public String notice = "";
    /** Les images mises côte à côte pour choisir, et vrai quand elles viennent d'être prises et attendent d'être montrées. */
    public final Compare compare = new Compare();
    public boolean compared;
    /** La scène retrouvée après un arrêt du jeu, tant que le joueur n'a pas dit quoi en faire. Vide : aucune. */
    public String found = "";
    /** Ce qui est déjà à l'abri, et depuis quand. */
    private String spared = "";
    private long sparedAt;
    private CompletableFuture<?> sparing = CompletableFuture.completedFuture(null);
    /** Les photos prises, {@code null} tant qu'on n'a pas regardé. */
    private volatile List<Album.Photo> album;
    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);
    private long lookedAt, albumChanged = -1;

    public Studio(Game game, Path folder) {
        this.game = game;
        this.folder = folder;
        this.settings = PhotoSettings.load(folder.resolve("reglages.json"));
        this.reels = new Reels(this);
        history.reset(state());
    }

    public Figure figure() {
        return scene.find(selected);
    }

    public void select(int id) {
        if (id != selected) part = "";
        selected = id;
        also.clear();
        handed = false;
    }

    /** Ajoute à la sélection, ou en retire. */
    public void toggle(int id) {
        handed = false;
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
        handed = false;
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

    /** La scène sans sa caméra ni son nom : annuler ne doit pas déplacer la vue, et enregistrer n'est pas un changement. */
    private String state() {
        PhotoScene.Shot camera = scene.camera;
        String name = scene.name;
        int angle = scene.take == null ? 0 : scene.take.angle;
        scene.camera = null;
        scene.name = "";
        if (scene.take != null) scene.take.angle = 0;
        String json = scene.toJson();
        scene.camera = camera;
        scene.name = name;
        if (scene.take != null) scene.take.angle = angle;
        return json;
    }

    public void commit() {
        // Une attaque suit son lanceur dans le même geste : l'annuler doit les ramener tous les deux.
        scene.tether();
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
        scene.name = old.name;
        if (scene.take != null && old.take != null) scene.take.angle = old.take.angle;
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
        if (f.isAttack()) aim(f);
        if (scene.anchor(f) == null) game.bringInFront(f);
        scene.add(f);
        select(f.id);
        if (f.isAttack()) strongest(f);
        return f;
    }

    // Attaques

    /** Vrai pour ce qui reste autour de quelqu'un, sans viser personne. */
    private boolean effect(Figure attack) {
        Game.Attack what = game.attack(attack);
        return what != null && what.effect();
    }

    /** Le premier personnage choisi lance la nouvelle attaque, le second la reçoit. */
    private void aim(Figure attack) {
        Figure now = figure();
        List<Figure> who = chosen().stream().filter(f -> !f.isAttack()).toList();
        if (effect(attack)) {
            Figure on = !who.isEmpty() ? who.getFirst() : now == null ? null : scene.anchor(now);
            // Une sortie de Ball prend les couleurs de la Ball qu'elle entoure.
            if (on != null && on.isBall() && Effects.balls(attack.subject())) attack.role = Figure.ATTACK + new ItemText(attack.subject()).with(Effects.BALL, on.subject());
            link(attack, on == null ? 0 : on.id, 0);
            return;
        }
        int first = 0, second = 0;
        if (!who.isEmpty()) {
            first = who.getFirst().id;
            second = who.size() > 1 ? who.get(1).id : attack.isImpact() ? 0 : facing(who.getFirst());
        } else if (now != null) {
            // Une attaque de plus pour les mêmes.
            first = attack.isImpact() ? now.to : now.from;
            second = attack.isImpact() ? now.from : now.to;
            attack.aimX = now.aimX;
            attack.aimY = now.aimY;
            attack.aimZ = now.aimZ;
        }
        if (attack.isImpact()) link(attack, second, Math.max(0, first));
        else link(attack, first, second);
    }

    /** Le personnage le plus proche que celui-ci a devant lui, ou 0. */
    private int facing(Figure who) {
        Vec look = Vec.heading(who.yaw);
        Figure best = null;
        double near = 24;
        for (Figure f : scene.figures) {
            if (f == who || f.hidden || !f.isBody()) continue;
            double dx = f.x - who.x, dz = f.z - who.z, far = Math.hypot(dx, dz);
            if (far < .5 || far >= near || (dx * look.x() + dz * look.z()) / far < .6) continue;
            best = f;
            near = far;
        }
        return best == null ? 0 : best.id;
    }

    /** Une attaque en devient une autre, pour les mêmes. Un effet n'a personne en face : il reste sur celui qu'elle suivait. */
    public void become(Figure attack, String role) {
        Figure on = scene.anchor(attack);
        boolean alone = effect(attack);
        attack.role = role;
        if (effect(attack)) {
            attack.from = on == null ? 0 : on.id;
            attack.to = 0;
        } else if (alone && on != null) {
            attack.from = attack.isImpact() ? 0 : on.id;
            attack.to = attack.isImpact() ? on.id : facing(on);
        }
        if (scene.anchor(attack) != on) home(attack);
        strongest(attack);
    }

    /** Change celui qui lance une attaque et celui qui la reçoit. Elle rejoint celui qu'elle suit. */
    public void link(Figure attack, int from, int to) {
        Figure before = scene.anchor(attack);
        attack.from = from;
        attack.to = to;
        Figure after = scene.anchor(attack);
        if (after != null && after != before) home(attack);
    }

    /** Remet une attaque là où elle naît : sur celui qu'elle suit. */
    public void home(Figure attack) {
        Figure who = scene.anchor(attack);
        if (who == null) return;
        attack.x = who.x;
        attack.y = who.y;
        attack.z = who.z;
        attack.yaw = who.yaw;
        attack.leanForward = 0;
    }

    /** Vrai si on a déplacé ou tourné cette attaque par rapport à celui qu'elle suit. */
    public boolean away(Figure attack) {
        Figure who = scene.anchor(attack);
        return who != null && (Math.abs(attack.x - who.x) + Math.abs(attack.y - who.y) + Math.abs(attack.z - who.z) > 1e-4
                || Math.abs(Ease.wrap(attack.yaw - who.yaw)) > .01 || attack.leanForward != 0);
    }

    /** Vise la caméra : l'attaque arrive droit sur celui qui regarde la photo. */
    public void aimAtCamera(Figure attack) {
        attack.to = Figure.SPOT;
        attack.aimX = scene.camera.x;
        attack.aimY = scene.camera.y;
        attack.aimZ = scene.camera.z;
        attack.impact = false;
    }

    /** Arrête une attaque au moment où il y a le plus à voir. */
    public void strongest(Figure attack) {
        game.between(() -> {
            if (scene.find(attack.id) != attack) return;
            attack.moment = game.strongest(attack);
            commit();
        });
    }

    /** Enlève tous les personnages. Le ciel et les vues restent : une nouvelle scène commence souvent au même endroit. */
    public void empty() {
        scene.figures.clear();
        scene.name = "";
        scene.take = null;
        select(0);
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
        scene.take = null;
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
        saveSettings();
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
        saveSettings();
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
        saveSettings();
    }

    public void duplicate() {
        List<Integer> copies = scene.copy(chosen()).stream().map(f -> f.id).toList();
        if (copies.isEmpty()) return;
        select(copies.getFirst());
        also.addAll(copies.subList(1, copies.size()));
    }

    public void delete() {
        scene.figures.removeAll(chosen());
        scene.unlink();
        select(0);
    }

    /** Enlève un seul élément de la scène, choisi ou non. */
    public void remove(Figure f) {
        scene.figures.remove(f);
        scene.unlink();
        also.remove(f.id);
        if (selected == f.id) select(0);
    }

    /** Mélange en foule les personnages choisis. */
    public void crowd(Crowd crowd) {
        List<Figure> models = chosen().stream().filter(f -> !f.isAttack()).toList();
        if (models.isEmpty()) return;
        commit();
        crowdFrom = List.copyOf(models.stream().map(f -> f.id).toList());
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
        return crowding() ? crowdFrom.stream().map(scene::find).toList() : chosen().stream().filter(f -> !f.isAttack()).toList();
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
        scene.unlink();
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

    Path file(String kind, String name) {
        return in(folder.resolve(kind), path(name), ".json");
    }

    /** Un disque qui refuse les accents garde au moins le nom sans eux. */
    private static Path in(Path folder, String name, String end) {
        Path file = Inside.of(folder, name + end);
        return file != null ? file : folder.resolve(Shoot.slug(name) + end);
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
                    .filter(f -> !f.equals(LAST) && !f.equals(SPARE)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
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

    boolean write(Path file, String json) {
        faces.clear();
        return PhotoSettings.write(file, json);
    }

    public void saveScene(String name) {
        String to = path(name);
        if (to.isEmpty()) return;
        scene.name = leaf(to);
        if (!write(file("scenes", name), alone())) {
            notice = game.text("photostudio.error.write", to);
            return;
        }
        notice = game.text("photostudio.saved", to);
        game.snapshot(small("scenes", to));
    }

    /** La scène à garder sous un nom : elle ne suit plus le temps fort d'où elle vient. */
    private String alone() {
        PhotoScene.Take take = scene.take;
        scene.take = null;
        String json = scene.toJson();
        scene.take = take;
        return json;
    }

    /** Garde sous un nom daté une scène que le joueur n'a pas encore enregistrée. @return ce nom, vide s'il n'y avait rien à garder */
    String putAside() {
        if (scene.take != null || scene.figures.isEmpty()) return "";
        PhotoScene kept = scene.name.isEmpty() ? null : read(file("scenes", scene.name));
        if (kept != null) {
            kept.camera = scene.camera;
            if (kept.toJson().equals(scene.toJson())) return "";
        }
        String name = clean(game.text("photostudio.aside.name", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm"))));
        return write(file("scenes", name), scene.toJson()) ? name : "";
    }

    /** Le nom sans son dossier. */
    private static String leaf(String path) {
        return path.substring(path.indexOf('/') + 1);
    }

    /** Où est la petite image d'une photo ou d'une scène gardée. */
    public Path small(String kind, String name) {
        return in(folder.resolve("apercus").resolve(kind), name, ".jpg");
    }

    /** @param here monter la scène devant la caméra actuelle, au lieu de l'endroit où elle a été faite */
    public void loadScene(String name, boolean here) {
        PhotoScene loaded = read(file("scenes", name));
        if (loaded == null) {
            notice = game.text("photostudio.error.read", name);
            return;
        }
        // Le fichier a pu être renommé depuis.
        loaded.name = leaf(path(name));
        loaded.take = null;
        mount(loaded, here);
    }

    /** Remonte la scène d'une photo, telle qu'elle était au moment de la prendre. */
    public void loadPhoto(Album.Photo photo, boolean here) {
        PhotoScene loaded = read(photo.folder().resolve(Album.SCENE));
        if (loaded == null) {
            notice = game.text("photostudio.error.read", Album.SCENE);
            return;
        }
        // Refaire une photo ne doit pas remplacer la scène de son temps fort.
        loaded.take = null;
        mount(loaded, here);
    }

    void mount(PhotoScene loaded, boolean here) {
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

    /** Reprend la scène de la dernière fois, si celle-ci est encore vide. */
    public void wake() {
        if (!scene.blank()) return;
        recover();
        PhotoScene last = last();
        if (last != null) scene = last;
    }

    static PhotoScene read(Path file) {
        try {
            return PhotoScene.fromJson(Files.readString(file));
        } catch (IOException e) {
            return null;
        }
    }

    public void saveLast() {
        sparing.join();
        reels.keep();
        if (write(file("scenes", LAST), scene.toJson())) forgetSpare();
        saveSettings();
    }

    private void saveSettings() {
        settings.save(folder.resolve("reglages.json"));
    }

    public PhotoScene last() {
        return read(file("scenes", LAST));
    }

    // Un arrêt du jeu ne doit pas coûter la scène

    /** À l'ouverture, une fois la scène remontée : tant qu'elle ne change pas, il n'y a rien à mettre à l'abri. */
    public void opened() {
        spared = scene.toJson();
        sparedAt = System.currentTimeMillis();
    }

    /** Met la scène à l'abri si elle a changé. À appeler souvent : l'écriture se fait à côté, pour que rien ne saccade. */
    public void spare() {
        long now = System.currentTimeMillis();
        if (now - sparedAt < SPARING || !sparing.isDone() || game.shooting() != null) return;
        sparedAt = now;
        String json = changed();
        if (json == null) return;
        reels.keep();
        sparing = CompletableFuture.runAsync(() -> PhotoSettings.write(file("scenes", SPARE), json));
    }

    /** Tout de suite : une photo en 4K avec un shader est ce qu'il y a de plus dur pour le jeu. */
    private void spareNow() {
        sparing.join();
        String json = changed();
        if (json != null) PhotoSettings.write(file("scenes", SPARE), json);
        saveSettings();
    }

    private String changed() {
        String json = scene.toJson();
        if (json.equals(spared) || scene.blank()) return null;
        return spared = json;
    }

    private void forgetSpare() {
        try {
            Files.deleteIfExists(file("scenes", SPARE));
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Copie de secours non effacée", e);
        }
    }

    /**
     * À la première ouverture. Une scène restée à l'abri rejoint les scènes gardées, sans être remontée d'elle-même : si
     * c'est elle qui a arrêté le jeu, elle recommencerait à chaque fois.
     */
    public void recover() {
        Path spare = file("scenes", SPARE);
        PhotoScene lost = read(spare), last = last();
        if (lost == null) return;
        if (lost.blank() || last != null && last.toJson().equals(lost.toJson())) {
            forgetSpare();
            return;
        }
        if (lost.take != null) {
            // Celle d'un temps fort attend avec lui : remontée ailleurs, elle n'aurait plus son décor.
            if (write(file(Reels.KIND, lost.take.key()), lost.toJson())) forgetSpare();
            return;
        }
        try {
            LocalDateTime when = LocalDateTime.ofInstant(Files.getLastModifiedTime(spare).toInstant(), ZoneId.systemDefault());
            String name = clean(game.text("photostudio.found.name", when.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm"))));
            Files.move(spare, file("scenes", name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            found = name;
        } catch (IOException | RuntimeException e) {
            // Un nom que le disque refuse, par exemple : le studio s'ouvre quand même, et la copie de secours reste là.
            notice = game.text("photostudio.error.write", SPARE);
        }
    }

    /** Vrai s'il y a une scène retrouvée à proposer. On ne la propose pas à qui vient d'ouvrir un temps fort : elle attendra. */
    public boolean lost() {
        return !found.isEmpty() && scene.take == null;
    }

    /** @param take remonter la scène retrouvée ; sinon elle attend dans les scènes gardées */
    public void answerFound(boolean take) {
        String name = found;
        found = "";
        PhotoScene lost = take ? read(file("scenes", name)) : null;
        if (lost != null) mount(lost, scene.camera.position().sub(lost.camera.position()).length() > FAR);
        else notice = game.text(take ? "photostudio.error.read" : "photostudio.found.kept", name);
    }

    /** Au-delà de cette distance, en blocs, on a changé d'endroit : une scène se remonte devant la caméra. */
    public static final double FAR = 96;

    // Album

    /** Les photos déjà prises, la plus récente d'abord ; {@code null} tant qu'on ne les a pas lues. Le dossier est relu à côté quand il change. */
    public List<Album.Photo> album() {
        long now = System.currentTimeMillis();
        if (now - lookedAt > LOOKING && looking.isDone()) {
            lookedAt = now;
            looking = CompletableFuture.runAsync(() -> {
                long changed = photos().toFile().lastModified();
                if (album != null && changed == albumChanged) return;
                albumChanged = changed;
                album = Album.read(photos());
            });
        }
        return album;
    }

    /** Une photo vient de se terminer : ses fichiers sont là, même si le dossier n'a pas changé. */
    public void freshAlbum() {
        looking.join();
        album = null;
        lookedAt = 0;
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
        Figure first = kept.figures.stream().filter(f -> !f.isAttack()).findFirst().orElse(kept.figures.getFirst()), at = first.snapshot();
        double x = first.x, y = first.y, z = first.z;
        game.bringInFront(at);
        double turn = Math.toRadians(at.yaw - first.yaw), cos = Math.cos(turn), sin = Math.sin(turn);
        for (Figure f : kept.figures) {
            double dx = f.x - x, dz = f.z - z, ax = f.aimX - x, az = f.aimZ - z;
            f.x = at.x + dx * cos - dz * sin;
            f.y = at.y + f.y - y;
            f.z = at.z + dx * sin + dz * cos;
            f.yaw += (float) Math.toDegrees(turn);
            if (f.to != Figure.SPOT) continue;
            f.aimX = at.x + ax * cos - az * sin;
            f.aimY = at.y + f.aimY - y;
            f.aimZ = at.z + ax * sin + az * cos;
        }
        List<Integer> made = scene.join(kept.figures).stream().map(f -> f.id).toList();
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

    // Compositions

    /** Ceux que le joueur a choisis pour jouer dans une composition. Celui que la précédente a choisi elle-même ne compte que s'il y a touché. */
    public List<Figure> picked() {
        return chosen().stream().filter(f -> !f.isAttack() && !(handed && untouched(f))).toList();
    }

    /** Vrai pour un personnage apporté par une composition et laissé tel quel, sans attaque ni effet posé sur lui. */
    private boolean untouched(Figure f) {
        return brought.stream().anyMatch(b -> b.id == f.id && PhotoScene.same(b, f)) && scene.figures.stream().noneMatch(a -> a.isAttack() && (a.from == f.id || a.to == f.id));
    }

    /**
     * Monte une composition devant la caméra. Ceux qui sont choisis y entrent d'abord ; le studio ajoute ceux qui manquent. Les
     * autres laissent la place, voir {@link PhotoSettings#layoutAlone}.
     */
    public void arrange(String name) {
        Layouts.Layout l = Layouts.of(name);
        if (l == null || game.shooting() != null) return;
        game.between(() -> {
            commit();
            List<Figure> chosen = settings.layoutChosen ? picked() : List.of();
            // En essayer une autre sans avoir bougé : elle se monte au même endroit, et pas un peu plus loin à chaque fois.
            boolean again = settings.layoutAlone && staged != null && staged.view.same(scene.camera);
            Figure spot = again ? staged.spot : front(chosen);
            PhotoScene.Shot old = again ? staged.old : scene.camera.copy();
            Figure[] who = l.cast(chosen);
            List<Figure> made = new ArrayList<>();
            for (int i = 0; i < who.length; i++) {
                Layouts.Place p = l.places().get(i);
                if (who[i] == null) {
                    who[i] = new Figure();
                    who[i].role = p.role();
                    made.add(scene.add(who[i]));
                }
                show(who[i]);
                put(who[i], p, l, spot, 1);
                dress(who[i], p);
                who[i].room = new float[] {(float) p.tall(), (float) p.wide(), who[i].scale};
                fill(who[i], old.yaw);
            }
            double size = settings.layoutCamera ? room(l, spot, who) : 1;
            for (int i = 0; i < who.length; i++) {
                Figure f = who[i];
                put(f, l.places().get(i), l, spot, size);
                f.scale *= (float) size;
                for (int k = 0; k < 3; k++) f.room[k] *= (float) size;
            }
            List<Figure> all = List.of(who);
            Fit.Eye eye = game.sight(all);
            for (int i = 0; i < who.length; i++) if (l.places().get(i).looks() >= 0) game.lookAt(who[i], List.of(who[l.places().get(i).looks()]), true);
            if (settings.layoutCamera) {
                PhotoScene.Shot to = old.copy();
                Vec at = foot(l, spot, size);
                to.x = at.x();
                to.y = at.y() + l.high() * size;
                to.z = at.z();
                to.pitch = l.pitch();
                to.roll = 0;
                to.fov = lens = l.fov();
                // Une photo haute ou carrée est trop étroite pour ces places : on recule jusqu'à voir tout le monde.
                if (settings.aspect() < 1.6) Fit.settle(to, settings.aspect(), .5, settings.fitMargin, eye);
                before = old.copy();
                scene.camera = to;
                framed = to.copy();
            }
            boolean hid = settings.layoutAlone && makeWay(all);
            staged = new Staged(spot, old, scene.camera.copy());
            for (Figure f : made) brought.add(f.snapshot());
            if (brought.size() > MOST_BROUGHT) brought.subList(0, brought.size() - MOST_BROUGHT).clear();
            // Ceux que le joueur avait choisis le restent : il peut essayer une autre composition avec eux.
            if (chosen.isEmpty()) {
                select(who[0].id);
                handed = true;
            }
            notice = game.text(hid ? "photostudio.layout.hid" : "photostudio.layout.done");
            commit();
        });
    }

    /** Là où se monte une composition : au milieu de ceux qui y entrent, sinon devant la caméra. */
    private Figure front(List<Figure> chosen) {
        Figure spot = new Figure();
        game.bringInFront(spot);
        if (chosen.isEmpty()) return spot;
        spot.x = chosen.stream().mapToDouble(f -> f.x).average().orElseThrow();
        spot.y = chosen.stream().mapToDouble(f -> f.y).min().orElseThrow();
        spot.z = chosen.stream().mapToDouble(f -> f.z).average().orElseThrow();
        return spot;
    }

    /** Un personnage caché revient avec ses attaques et ses effets. */
    private void show(Figure f) {
        if (!f.hidden) return;
        f.hidden = false;
        for (Figure a : scene.figures) if (a.isAttack() && scene.anchor(a) == f) a.hidden = false;
    }

    /**
     * Laisse la place à une composition. Ceux d'une composition d'avant s'en vont si personne n'y a touché ; les autres
     * personnages sont cachés, avec leurs attaques. Le décor reste.
     * @return vrai si quelqu'un vient d'être caché
     */
    private boolean makeWay(List<Figure> who) {
        scene.figures.removeAll(scene.figures.stream().filter(f -> !who.contains(f) && untouched(f)).toList());
        scene.unlink();
        also.removeIf(id -> scene.find(id) == null);
        boolean any = false;
        for (Figure f : scene.figures) {
            Figure owner = f.isAttack() ? scene.anchor(f) : f;
            if (f.hidden || f.isProp() && !f.isAttack() || owner != null && who.contains(owner)) continue;
            f.hidden = any = true;
        }
        return any;
    }

    /** Le sol sous la caméra d'une composition. @param spot là où se tient le premier */
    private Vec foot(Layouts.Layout l, Figure spot, double size) {
        return new Vec(spot.x, spot.y, spot.z).add(Vec.heading(scene.camera.yaw).scale(-l.focus() * size));
    }

    private void put(Figure f, Layouts.Place p, Layouts.Layout l, Figure spot, double size) {
        Vec at = l.at(p, foot(l, spot, size), scene.camera.yaw, size);
        f.x = at.x();
        f.y = at.y();
        f.z = at.z();
        f.yaw = (float) Ease.wrap(scene.camera.yaw + 180 - p.turn());
        f.headYaw = f.headPitch = 0;
        if (p.up() > 0) return;
        game.toGround(f);
        // Au bord d'un trou ou au pied d'un mur, il reste avec les autres.
        if (Math.abs(f.y - at.y()) > 2 * size) f.y = at.y();
    }

    /** La pose du rôle, et son expression si on l'a demandée, sauf pour qui a déjà les siennes. */
    private void dress(Figure f, Layouts.Place p) {
        if (f.isBall() && f.stance.isEmpty()) {
            f.stance = p.pose();
            f.moment = BallState.of(p.pose()).best;
        }
        if (settings.layoutFaces && f.isPlayer() && f.face == null && p.mood() != Mood.OWN) f.face = p.mood().face(null);
        if (!f.limbs.isEmpty() || !f.stance.isEmpty() || !f.action.isEmpty()) return;
        if (f.isPlayer() && Poses.ids().contains(p.pose())) Poses.apply(f, p.pose());
        if (!f.isPokemon()) return;
        // Les poses d'un modèle ne sont connues qu'après sa première image.
        Fit.span(game.sight(List.of(f)), settings.aspect(), scene.camera.yaw);
        f.stance = p.act().stance(game.stances(f));
    }

    /** Donne à ce personnage la taille qui remplit sa place, voir {@link Figure#room}. À n'utiliser qu'entre deux images. */
    private void fill(Figure f, float yaw) {
        if (f.room == null) return;
        // Il a pu être agrandi depuis : sa place a grandi avec lui.
        float grown = f.scale / f.room[2], tall = f.room[0] * grown, wide = f.room[1] * grown;
        if (f.isPlayer()) {
            // Des bras levés ne le font pas rapetisser.
            f.scale = (float) (tall / Layouts.MAN);
        } else {
            float[] now = Fit.span(game.sight(List.of(f)), settings.aspect(), yaw);
            if (now != null && now[0] > 0 && now[1] > 0) f.scale = Math.clamp(f.scale * Math.min(tall / now[0], wide / now[1]), .02f, 60);
        }
        f.room = new float[] {tall, wide, f.scale};
    }

    /** Celui qui vient de prendre un rôle prend aussi sa taille. */
    public void refill(Figure f) {
        if (f.room == null) return;
        game.between(() -> {
            fill(f, scene.camera.yaw);
            commit();
        });
    }

    /** Garde, ou non, la place d'un personnage pour celui qui le remplacera. */
    public void keepRoom(Figure f, boolean keep) {
        f.room = null;
        if (!keep) return;
        game.between(() -> {
            float[] now = f.isPlayer() ? new float[] {(float) Layouts.MAN * f.scale, 2.2f * f.scale} : Fit.span(game.sight(List.of(f)), settings.aspect(), scene.camera.yaw);
            // Un personnage mince peut laisser sa place à un plus large, sans que celui-ci devienne minuscule.
            if (now != null) f.room = new float[] {now[0], Math.max(now[1] * 1.3f, now[0] * 1.6f), f.scale};
            commit();
        });
    }

    /** Dans une grotte ou une maison, tout rapetisse, jusqu'à ce qu'aucun bloc ne cache personne. @return 1 en plein air */
    private double room(Layouts.Layout l, Figure spot, Figure[] who) {
        Fit.Eye eye = game.sight(List.of(who));
        for (double size = 1; size > .2; size *= .85) {
            Vec foot = foot(l, spot, size), from = foot.add(0, l.high() * size, 0);
            double free = 1;
            for (Layouts.Place p : l.places()) for (double up : new double[] {.4, .9}) {
                Vec to = l.at(p, foot, scene.camera.yaw, size).add(0, p.tall() * up * size, 0);
                free = Math.min(free, Math.min(eye.free(from, to), eye.free(to, from)));
            }
            if (free >= 1) return size;
        }
        return 1;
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

    /** Les rendus cochés qui existent encore : un shader peut avoir été supprimé. Sans rien de coché, celui de l'écran. */
    public List<String> looks() {
        List<String> packs = game.shaders(), kept = new ArrayList<>();
        String screen = screen();
        for (String look : settings.looks) {
            String pack = look.equals(PhotoSettings.SCREEN) ? screen : look;
            if (!kept.contains(pack) && (pack.equals(PhotoSettings.PLAIN) || packs.contains(pack))) kept.add(pack);
        }
        // Un shader met une demi-minute à démarrer : celui de l'écran passe en dernier, il n'est pas relancé après.
        if (kept.remove(screen) || kept.isEmpty()) kept.add(screen);
        return kept;
    }

    /** Le rendu qu'on voit en montant la scène. */
    private String screen() {
        return game.shaders().contains(game.shader()) ? game.shader() : PhotoSettings.PLAIN;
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
        spareNow();
        String name = Album.folder(LocalDateTime.now(), name(f));
        List<Shoot> plan = Shoot.clip(settings, scene, looks(), name);
        if (!plan.isEmpty()) game.shoot(plan, clips(), settings);
    }

    public Path benches() {
        return folder.resolve("blockbench");
    }

    /** Envoie la scène dans Blockbench, pour l'éclairer avec Lightflow. */
    public void bench() {
        if (game.shooting() != null || game.benching() || scene.figures.isEmpty()) return;
        spareNow();
        String name = Album.folder(LocalDateTime.now(), "");
        game.bench(benches().resolve(name + ".bbmodel"), name);
    }

    public Path photos() {
        return folder.resolve("photos");
    }

    public void shoot() {
        List<Shoot> plan = plan();
        if (plan.isEmpty() || game.shooting() != null) return;
        Path to = photos().resolve(Album.folder(LocalDateTime.now(), scene.name));
        spareNow();
        // La scène à côté des images : on peut refaire la photo plus tard, au pixel près.
        write(to.resolve(Album.SCENE), scene.toJson());
        game.shoot(plan, to, settings);
    }

    /** Prend une petite image de chaque version de la scène, pour les montrer côte à côte. */
    public void compareVersions() {
        if (scene.versions() < 2 || game.shooting() != null) return;
        spareNow();
        PhotoSettings draft = settings.draft();
        List<Shoot> plan = Shoot.plan(draft, scene, List.of(screen()), this::name);
        if (plan.size() > Compare.MOST) plan = plan.subList(0, Compare.MOST);
        Path to = folder.resolve("apercus").resolve("versions");
        try (Stream<Path> old = Files.exists(to) ? Files.list(to) : Stream.empty()) {
            for (Path file : old.filter(f -> f.toString().endsWith(".png")).toList()) Files.delete(file);
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Anciennes images non effacées", e);
        }
        compare.cards.clear();
        for (Shoot s : plan) compare.cards.add(new Compare.Card(to.resolve(s.file() + ".png"), s.batch().version(), null));
        game.shoot(plan, to, draft);
    }

    /** Les petites images des versions sont prises, ou n'ont pas pu l'être. */
    public void compared(boolean done) {
        if (done) compared = true;
        else compare.forgetVersions();
    }
}
