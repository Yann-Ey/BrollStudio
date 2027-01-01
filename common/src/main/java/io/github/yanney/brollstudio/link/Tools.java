package io.github.yanney.brollstudio.link;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Json;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shaders;
import io.github.yanney.brollstudio.link.Rpc.Refused;
import io.github.yanney.brollstudio.link.Rpc.Tool;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.montage.Premiere;
import io.github.yanney.brollstudio.moment.Journal;
import io.github.yanney.brollstudio.moment.Moments;
import io.github.yanney.brollstudio.moment.OutsideShot;
import io.github.yanney.brollstudio.moment.Plan;
import io.github.yanney.brollstudio.sort.Card;
import io.github.yanney.brollstudio.sort.Pile;
import io.github.yanney.brollstudio.sort.Quality;
import io.github.yanney.brollstudio.sort.Reel;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/** Ce que Claude peut demander. Rien d'autre que les replays, leurs plans et le dossier des vidéos. */
final class Tools {
    static final String GUIDE = """
            Pilote le mod Flashback dans le jeu Minecraft ouvert sur cet ordinateur, pour faire des plans extérieurs (B-roll).
            Commence par « etat ». Ouvre un replay, crée des plans autour des moments marqués, regarde-les avec « regarder », corrige en \
            effaçant et recréant, puis exporte : d'abord « apercu », et « finale » (4K, long) seulement pour les plans validés.
            20 ticks = 1 seconde. Un plan est une scène Flashback, que le joueur peut aussi retoucher à la main.""";
    private static final int WIDTH = 640, SECOND = 20;
    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss"), HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Ce que donne un export : une vidéo à montrer à Claude, les images du tri, ou une vidéo finie. */
    private enum Shape { DRAFT, REEL, WIDE, TALL }

    /** Le plan à trier d'où vient un export. @param last le dernier fichier demandé pour lui */
    private record Source(Pile pile, Card card, boolean last) {}

    /**
     * @param all demandé avec d'autres depuis le menu : un échec arrête les suivants
     * @param spans l'heure réelle de chaque passage du plan, vide si la partie a été enregistrée sans
     * @param from {@code null} hors du tri
     */
    private record Export(int scene, String name, Path file, Shape shape, boolean all, List<Journal.Span> spans, Source from) {}

    /** Une scène de Flashback cadrée pour un téléphone tenu debout. */
    private static final String UPRIGHT = " · Vertical";

    private final Studio studio;
    private final Premiere premiere;
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final Deque<Export> waiting = new ArrayDeque<>();
    private final List<Export> done = new ArrayList<>();
    private volatile Export current;
    /** L'export de Flashback qui fait {@code current}, ou {@code null} s'il n'a pas pu partir. */
    private Object job;
    /** Depuis combien de ticks on attend le décor du prochain export, ou 0. */
    private int arriving;
    private int settled;
    private static final int ARRIVAL = 20;
    private final Dress dress;
    /** Le dernier export de tous les plans a été annulé. */
    private boolean stopped;
    /** Quand l'export en cours a commencé, en millisecondes. */
    private long since;
    /** Le sujet mesuré à chaque image du plan en cours, par instant : Flashback dessine parfois deux fois la même. */
    private final TreeMap<Double, Optional<Quality.Look>> looks = new TreeMap<>();
    private UUID subject;
    private final ExecutorService packer = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("brollstudio-tri").factory());
    private final AtomicInteger packing = new AtomicInteger();

    Tools(Studio studio, Premiere premiere) {
        this.studio = studio;
        this.premiere = premiere;
        dress = new Dress(studio);
        add("etat", "Où en est le jeu : replays disponibles, replay ouvert, moments marqués, plans, préréglages, shaders, exports.", "{}", true, a -> List.of(state()));
        add("ouvrir_replay", "Ouvre un replay. Impossible pendant une partie normale. Rappeler « etat » pour savoir quand il est prêt.", """
                {"nom": {"type": "string", "description": "Nom du fichier donné par « etat »"}}""", false, this::open, "nom");
        add("creer_plan", """
                Ajoute un plan au replay ouvert. Soit autour d'un moment, soit entre deux ticks, avec un préréglage dont chaque valeur peut être \
                changée. Soit avec ses propres points de caméra. Renvoie le numéro du plan et ses points de caméra.""", """
                {"moment": {"type": "integer", "description": "Numéro du moment dans « etat »"},
                 "debut": {"type": "integer", "description": "Premier tick, à la place d'un moment"},
                 "fin": {"type": "integer", "description": "Dernier tick"},
                 "prereglage": {"type": "string", "description": "Identifiant d'un préréglage, follow si absent"},
                 "nom": {"type": "string"},
                 "mouvement": {"type": "string", "enum": ["FREE", "BEHIND", "FRONT", "SIDE", "ORBIT", "FIXED", "BATTLE", "FALL"], "description": "FALL : tombe avec le joueur, pour un moment de type fall ou death. BATTLE : change de place selon le combat, pour un moment de type battle"},
                 "distance": {"type": "number", "description": "1 = cadrage normal, 0.7 = serré, 2 = large"},
                 "distance_fin": {"type": "number"},
                 "hauteur": {"type": "integer", "description": "Degrés au-dessus du joueur, -1 pour laisser choisir"},
                 "fov": {"type": "integer"}, "fov_fin": {"type": "integer"},
                 "avant": {"type": "integer", "description": "Secondes avant le moment"},
                 "apres": {"type": "integer", "description": "Secondes après le moment"},
                 "vitesse": {"type": "number", "description": "1 = temps réel, 10 = timelapse, 0.5 = ralenti"},
                 "heure": {"type": "integer", "description": "Heure du jour pendant ce plan, en ticks : 1000 matin, 6000 midi, 12200 coucher du soleil, 18000 nuit, -1 celle du replay"},
                 "vertical": {"type": "boolean", "description": "Cadré pour un téléphone tenu debout. « exporter » en finale le sort en 2160x3840"},
                 "calme": {"type": "integer", "description": "0 suit chaque pas, 1 normal, 2 calme"},
                 "camera": {"type": "array", "description": "Ses propres points : position des yeux de la caméra, angles de Minecraft", "items": {"type": "object",
                   "properties": {"tick": {"type": "integer"}, "x": {"type": "number"}, "y": {"type": "number"}, "z": {"type": "number"},
                     "yaw": {"type": "number"}, "pitch": {"type": "number"}, "coupe": {"type": "boolean", "description": "Saute au point suivant au lieu d'y glisser"}},
                   "required": ["tick", "x", "y", "z", "yaw", "pitch"]}}}""", false, this::create);
        add("effacer_plan", "Efface un plan du replay ouvert. Le nom doit être celui de ce numéro, car les numéros changent après chaque effacement.", """
                {"plan": {"type": "integer"}, "nom": {"type": "string"}}""", false, this::delete, "plan", "nom");
        add("regarder", "Montre des images d'un plan, prises dans le jeu. Sans ticks, quatre images réparties du début à la fin.", """
                {"plan": {"type": "integer"}, "ticks": {"type": "array", "items": {"type": "integer"}, "maxItems": 8}}""", true, this::look, "plan");
        add("exporter", "Met des plans en file d'export vers le dossier brollstudio/videos. Le jeu est occupé pendant ce temps : suivre avec « etat ».", """
                {"plans": {"type": "array", "items": {"type": "integer"}, "minItems": 1},
                 "qualite": {"type": "string", "enum": ["apercu", "finale"], "description": "apercu : 960x540 à 30 images par seconde. finale : 3840x2160 à 60 (2160x3840 pour un plan vertical), avec le shader d'export réglé dans le menu, sauf si « choisir_shader » a servi."}}""", false, this::export, "plans", "qualite");
        add("choisir_shader", "Change le shader d'Iris, pour l'image et les exports. Vide : aucun shader.", """
                {"nom": {"type": "string"}}""", false, this::shader, "nom");
    }

    private void add(String name, String description, String properties, boolean readOnly, Rpc.Action action, String... required) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", JsonParser.parseString(properties));
        if (required.length > 0) schema.add("required", Json.COMPACT.toJsonTree(required));
        tools.put(name, new Tool(name, description, schema, readOnly, action));
    }

    Map<String, Tool> all() {
        return tools;
    }

    /** Le fil du jeu est le seul à pouvoir toucher au jeu. */
    private <T> T inGame(Callable<T> work) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        studio.game.onGameThread(() -> {
            // Claude n'attend plus : il redemandera, et le plan serait créé deux fois.
            if (result.isCancelled()) return;
            try {
                result.complete(work.call());
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        try {
            return result.get(20, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            if (!result.cancel(false)) return result.get();
            throw new Refused("Le jeu ne répond pas : il charge ou exporte. Réessayer dans un moment.");
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception x ? x : e;
        }
    }

    private static void free() throws Exception {
        if (!Replays.installed()) throw new Refused("Le mod Flashback n'est pas installé.");
        if (Replays.exporting()) throw new Refused("Un export est en cours. Suivre avec « etat ».");
    }

    private void inReplay() throws Exception {
        if (!studio.moments.replaying()) throw new Refused("Aucun replay ouvert. Utiliser « ouvrir_replay ».");
    }

    // ---------------------------------------------------------------- état

    private String state() throws Exception {
        if (!Replays.installed()) return "Le mod Flashback n'est pas installé.";
        JsonObject o = new JsonObject();
        Export now = current;
        if (now != null) o.addProperty("export_en_cours", now.name);
        synchronized (waiting) {
            if (!waiting.isEmpty()) o.add("exports_en_attente", Json.COMPACT.toJsonTree(waiting.stream().map(Export::name).toList()));
        }
        JsonArray files = new JsonArray();
        synchronized (done) {
            for (Export e : done) {
                JsonObject f = new JsonObject();
                f.addProperty("plan", e.name);
                f.addProperty("fichier", e.file.toString());
                f.addProperty("reussi", Files.exists(e.file) && Files.size(e.file) > 0);
                files.add(f);
            }
        }
        if (!files.isEmpty()) o.add("exports_finis", files);
        List<Path> montages = premiere.made();
        if (!montages.isEmpty()) o.add("fichiers_premiere", Json.COMPACT.toJsonTree(montages.stream().map(Path::toString).toList()));
        // Pendant un export, le fil du jeu est occupé : on répond avec ce qu'on sait déjà.
        if (now != null || Replays.exporting()) return Json.GSON.toJson(o);
        return inGame(() -> {
            if (!studio.moments.replaying()) {
                o.addProperty("ou", studio.game.playing() ? "dans une partie normale" : studio.game.loading() ? "le jeu démarre" : "écran titre");
                JsonArray all = new JsonArray();
                for (Path p : Replays.all()) all.add(p.getFileName().toString());
                o.add("replays", all);
            } else {
                o.addProperty("ou", "dans un replay");
                o.addProperty("tick", Replays.tick());
                o.addProperty("dernier_tick", Replays.length());
                Journal j = studio.moments.journal();
                JsonArray moments = new JsonArray();
                if (j != null) for (int i = 0; i < j.moments.size(); i++) {
                    Journal.Moment m = j.moments.get(i);
                    JsonObject x = new JsonObject();
                    x.addProperty("moment", i);
                    x.addProperty("type", m.kind().id());
                    x.addProperty("nom", m.name());
                    x.addProperty("tick", m.tick());
                    x.addProperty("temps", time(m.tick()));
                    if (j.time(m.tick()) >= 0) x.addProperty("heure_reelle", hour(j, m.tick()));
                    if (m.from() >= 0) {
                        x.addProperty("debut", m.from());
                        x.addProperty("fin", m.to());
                    }
                    moments.add(x);
                }
                o.add("moments", moments);
                if (j == null) throw new Refused("Le replay finit de s'ouvrir. Réessayer dans quelques secondes.");
                if (j.samples.isEmpty()) o.addProperty("note", "Partie enregistrée sans ce mod : pas de préréglage possible, seulement ses propres points de caméra.");
                o.add("plans", plans());
                o.add("prereglages", Json.COMPACT.toJsonTree(studio.settings.plans));
            }
            o.addProperty("shader", Shaders.current());
            o.add("shaders", Json.COMPACT.toJsonTree(Shaders.list()));
            return Json.GSON.toJson(o);
        });
    }

    private static JsonArray plans() throws Exception {
        JsonArray all = new JsonArray();
        List<Replays.Scene> scenes = Replays.scenes();
        for (int i = 0; i < scenes.size(); i++) {
            JsonObject x = new JsonObject();
            x.addProperty("plan", i);
            x.addProperty("nom", scenes.get(i).name());
            x.addProperty("debut", scenes.get(i).start());
            x.addProperty("fin", scenes.get(i).end());
            all.add(x);
        }
        return all;
    }

    private static String time(int tick) {
        return tick / SECOND / 60 + " min " + tick / SECOND % 60 + " s";
    }

    // ---------------------------------------------------------------- replays et plans

    private List<Object> open(JsonObject a) throws Exception {
        free();
        String name = text(a, "nom", "");
        inGame(() -> {
            // Seulement un fichier de la liste : jamais un chemin venu d'ailleurs.
            Path file = Replays.all().stream().filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow(() -> new Refused("Replay inconnu : " + name));
            if (studio.game.loading()) throw new Refused("Le jeu démarre encore. Réessayer dans quelques secondes.");
            if (studio.moments.replaying()) studio.game.leave();
            else if (studio.game.playing()) throw new Refused("Une partie est en cours. Le joueur doit d'abord la quitter.");
            studio.moments.closed();
            Replays.open(file);
            return null;
        });
        // Les moments et les plans n'arrivent qu'une fois le monde affiché.
        for (int i = 0; i < 60; i++) {
            if (inGame(() -> studio.moments.replaying() && studio.moments.journal() != null)) return List.of("Le replay " + name + " est ouvert.");
            Thread.sleep(250);
        }
        return List.of("Le replay " + name + " s'ouvre encore. Vérifier avec « etat » avant de continuer.");
    }

    private List<Object> create(JsonObject a) throws Exception {
        free();
        return inGame(() -> {
            inReplay();
            Journal.Shot shot = a.has("camera") ? own(a) : computed(a);
            if (!studio.moments.add(shot)) throw new Refused("Flashback a refusé le plan.");
            JsonObject o = new JsonObject();
            o.addProperty("plan", Replays.scenes().size() - 1);
            o.addProperty("nom", shot.name());
            o.addProperty("debut", shot.start());
            o.addProperty("fin", shot.end());
            o.addProperty("duree_video_s", (shot.end() - shot.start()) / (double) SECOND / shot.speed());
            // Un long suivi a un point par seconde : une douzaine suffit pour se repérer.
            List<OutsideShot.Key> keys = shot.keys();
            int every = Math.max(1, (keys.size() + 11) / 12);
            JsonArray points = new JsonArray();
            for (int i = 0; i < keys.size(); i += every) points.add(Json.COMPACT.toJsonTree(keys.get(i)));
            o.add("camera", points);
            return List.of(Json.COMPACT.toJson(o));
        });
    }

    private Journal.Shot computed(JsonObject a) throws Exception {
        Journal j = studio.moments.journal();
        if (j == null) throw new Refused("Le replay finit de s'ouvrir. Réessayer dans quelques secondes.");
        if (j.samples.isEmpty()) throw new Refused("Cette partie a été enregistrée sans le mod : donner ses propres points avec « camera ».");
        String id = text(a, "prereglage", "follow");
        Plan base = studio.settings.plan(id);
        if (base == null) throw new Refused("Préréglage inconnu : " + id + ". Les connus : " + studio.settings.plans.stream().map(p -> p.id).collect(java.util.stream.Collectors.joining(", ")));
        boolean tall = a.has("vertical") && a.get("vertical").getAsBoolean();
        Plan p = tall ? adjust(base, a).upright() : adjust(base, a);
        int from, to;
        String name;
        Journal.Moment moment = null;
        if (a.has("moment")) {
            int n = a.get("moment").getAsInt();
            if (n < 0 || n >= j.moments.size()) throw new Refused("Pas de moment " + n);
            Journal.Moment m = j.moments.get(n);
            from = m.from() >= 0 ? m.from() : m.tick() - p.before * SECOND;
            to = m.from() >= 0 ? m.to() : m.tick() + p.after * SECOND;
            if (m.from() < 0 && !p.joins()) moment = m;
            name = m.name() + Moments.OF + studio.moments.title(base);
        } else if (a.has("debut") && a.has("fin")) {
            from = a.get("debut").getAsInt();
            to = a.get("fin").getAsInt();
            name = studio.moments.title(base) + " " + time(from);
        } else {
            throw new Refused("Donner un moment, ou debut et fin, ou camera.");
        }
        name = text(a, "nom", name) + (tall ? UPRIGHT : "");
        Journal.Shot shot = moment == null ? j.shot(name, from, to, p) : j.shot(name, moment, from, to, p);
        if (shot == null) throw new Refused("Rien n'a été enregistré entre les ticks " + from + " et " + to + ".");
        return shot;
    }

    static Plan adjust(Plan base, JsonObject a) throws Refused {
        Plan p = base.copy(base.id);
        try {
            if (a.has("mouvement")) p.move = Plan.Move.valueOf(a.get("mouvement").getAsString());
            if (a.has("distance")) p.distance = p.distanceEnd = a.get("distance").getAsDouble();
            if (a.has("distance_fin")) p.distanceEnd = a.get("distance_fin").getAsDouble();
            if (a.has("hauteur")) p.height = a.get("hauteur").getAsInt();
            if (a.has("fov")) p.fov = p.fovEnd = a.get("fov").getAsInt();
            if (a.has("fov_fin")) p.fovEnd = a.get("fov_fin").getAsInt();
            if (a.has("avant")) p.before = a.get("avant").getAsInt();
            if (a.has("apres")) p.after = a.get("apres").getAsInt();
            if (a.has("calme")) p.calm = a.get("calme").getAsInt();
            if (a.has("heure")) p.hour = a.get("heure").getAsInt();
            if (a.has("vitesse")) p.speed = a.get("vitesse").getAsDouble();
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            throw new Refused("Valeur illisible : " + e.getMessage());
        }
        return p.clean();
    }

    private Journal.Shot own(JsonObject a) throws Exception {
        // Rangés par tick, un seul point par tick.
        TreeMap<Integer, OutsideShot.Key> keys = new TreeMap<>();
        int last = Replays.length();
        for (JsonElement e : a.getAsJsonArray("camera")) {
            JsonObject k = e.getAsJsonObject();
            int tick = Math.clamp(k.get("tick").getAsInt(), 0, last);
            keys.put(tick, new OutsideShot.Key(tick, k.get("x").getAsDouble(), k.get("y").getAsDouble(), k.get("z").getAsDouble(),
                    k.get("yaw").getAsFloat(), k.get("pitch").getAsFloat(), k.has("coupe") && k.get("coupe").getAsBoolean()));
        }
        if (keys.size() < 2) throw new Refused("Il faut au moins deux points de caméra à des ticks différents.");
        Plan p = adjust(Plan.original("follow"), a);
        return new Journal.Shot(text(a, "nom", "Plan " + time(keys.firstKey())), keys.firstKey(), keys.lastKey(), p.fov, p.fovEnd, p.speed, p.hour, List.copyOf(keys.values()), null, null);
    }

    private Replays.Scene scene(int n) throws Exception {
        List<Replays.Scene> all = Replays.scenes();
        if (n < 0 || n >= all.size()) throw new Refused("Pas de plan " + n + ", il y en a " + all.size() + ".");
        return all.get(n);
    }

    private List<Object> delete(JsonObject a) throws Exception {
        free();
        int n = a.get("plan").getAsInt();
        String name = text(a, "nom", "");
        return inGame(() -> {
            inReplay();
            if (!scene(n).name().equals(name)) throw new Refused("Le plan " + n + " s'appelle « " + scene(n).name() + " », pas « " + name + " ».");
            if (Replays.scenes().size() == 1) throw new Refused("Flashback garde toujours au moins une scène.");
            Replays.delete(n);
            return List.of(Json.COMPACT.toJson(plans()));
        });
    }

    // ---------------------------------------------------------------- images

    private List<Object> look(JsonObject a) throws Exception {
        free();
        int n = a.get("plan").getAsInt();
        Replays.Scene s = inGame(() -> {
            inReplay();
            return scene(n);
        });
        List<Integer> ticks = new ArrayList<>();
        if (a.has("ticks")) for (JsonElement t : a.getAsJsonArray("ticks")) ticks.add(t.getAsInt());
        int start = Math.max(0, s.start()), end = s.end() > start ? s.end() : inGame(Replays::length);
        if (ticks.isEmpty()) for (int i = 0; i < 4; i++) ticks.add(start + (end - start) * i / 3);
        List<Object> out = new ArrayList<>();
        boolean path = inGame(() -> Replays.cameraPath(false));
        try {
            for (int t : ticks.subList(0, Math.min(8, ticks.size()))) {
                out.add("Tick " + t);
                out.add(picture(n, t));
            }
        } finally {
            inGame(() -> Replays.cameraPath(path));
        }
        return out;
    }

    private byte[] picture(int scene, int tick) throws Exception {
        inGame(() -> {
            Replays.show(scene, tick);
            return null;
        });
        // Le replay rejoue jusque-là, puis le décor se dessine autour de la caméra.
        int calm = 0;
        for (int i = 0; i < 200 && calm < 8; i++) {
            Thread.sleep(100);
            boolean there = inGame(() -> {
                inReplay();
                Replays.frame();
                return Math.abs(Replays.tick() - tick) <= 1 && studio.game.ready();
            });
            calm = there ? calm + 1 : 0;
        }
        CompletableFuture<BufferedImage> image = new CompletableFuture<>();
        inGame(() -> {
            studio.game.picture(image::complete);
            return null;
        });
        return jpeg(image.get(10, TimeUnit.SECONDS));
    }

    static byte[] jpeg(BufferedImage full) throws IOException {
        int w = Math.min(WIDTH, full.getWidth()), h = Math.max(1, full.getHeight() * w / full.getWidth());
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(full, 0, 0, w, h, null);
        g.dispose();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam quality = writer.getDefaultWriteParam();
            quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            quality.setCompressionQuality(.8f);
            writer.setOutput(stream);
            writer.write(null, new IIOImage(small, null, null), quality);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- exports

    private List<Object> export(JsonObject a) throws Exception {
        if (!Replays.installed()) throw new Refused("Le mod Flashback n'est pas installé.");
        boolean full = text(a, "qualite", "apercu").equals("finale");
        List<Integer> numbers = new ArrayList<>();
        for (JsonElement e : a.getAsJsonArray("plans")) numbers.add(e.getAsInt());
        free();
        return inGame(() -> {
            inReplay();
            Path folder = Files.createDirectories(studio.game.folder().resolve("videos").toAbsolutePath());
            List<Export> asked = new ArrayList<>();
            for (int n : numbers) {
                Replays.Scene s = scene(n);
                if (!s.ready()) throw new Refused("Le plan « " + s.name() + " » est vide.");
                Path file = file(folder, s.name() + (full ? "" : " (aperçu)"), asked.stream().map(Export::file).toList());
                asked.add(export(n, s, file, !full ? Shape.DRAFT : s.name().endsWith(UPRIGHT) ? Shape.TALL : Shape.WIDE, false, null));
            }
            synchronized (waiting) {
                waiting.addAll(asked);
            }
            return List.of(asked.size() + " export(s) en file :\n" + String.join("\n", asked.stream().map(e -> e.file.toString()).toList()));
        });
    }

    /** Durée de tous les plans du replay ouvert, en secondes de replay. Sans plan, 0. */
    int[] everything() {
        try {
            int count = 0, ticks = 0;
            for (Replays.Scene s : Replays.scenes()) {
    if (!s.ready()) continue;
                count++;
                ticks += s.end() - s.start();
            }
            return new int[] {count, ticks / SECOND};
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Plans illisibles", e);
            return new int[] {0, 0};
        }
    }

    /** Met tous les plans du replay ouvert en file, en 4K, dans un dossier à part. */
    void exportAll() {
        ask(scenes -> {
            Path folder = Files.createDirectories(studio.game.folder().resolve("videos").resolve(LocalDateTime.now().format(FOLDER)).toAbsolutePath());
            List<Export> asked = new ArrayList<>();
            for (int i = 0; i < scenes.size(); i++) {
                Replays.Scene s = scenes.get(i);
                if (!s.ready()) continue;
                // Le numéro garde l'ordre du replay dans le dossier.
                asked.add(export(i, s, file(folder, "%02d ".formatted(asked.size() + 1) + s.name(), List.of()), s.name().endsWith(UPRIGHT) ? Shape.TALL : Shape.WIDE, true, null));
            }
            write(folder, asked, scenes);
            return asked;
        });
    }

    /** Prépare la petite vidéo de chaque plan du replay ouvert qui n'en a pas encore. @return leur nombre */
    int reels(Pile pile) {
        grant(pile);
        return ask(scenes -> {
            // Un plan refait ou effacé dans Flashback n'est plus à trier.
            pile.cards.removeIf(c -> !c.done && scenes.stream().noneMatch(s -> c.is(s.name(), s.start(), s.end())));
            List<Export> asked = new ArrayList<>();
            Set<Card> met = new HashSet<>();
            for (int i = 0; i < scenes.size(); i++) {
                Replays.Scene s = scenes.get(i);
                if (!s.ready() || s.name().endsWith(UPRIGHT)) continue;
                Card c = pile.add(s.name(), s.start(), s.end());
                // Le même plan est parfois deux fois dans le replay.
                if (!met.add(c) || c.frames > 0 || c.done) continue;
                Path pictures = pile.folder().resolve("images-" + c.number).toAbsolutePath();
                // Ce qu'un export arrêté y avait laissé.
                Reel.clear(pictures);
                asked.add(export(i, s, Files.createDirectories(pictures), Shape.REEL, true, new Source(pile, c, true)));
            }
            pile.save();
            return asked;
        });
    }

    /** Ajoute au replay les autres angles que le joueur a demandés pendant le tri. */
    private void grant(Pile pile) {
        for (Card c : List.copyOf(pile.cards)) {
            Card.Wish w = c.wish;
            if (w == null) continue;
            c.wish = null;
            Journal.Shot s = studio.moments.angle(c.moment(), c.start, c.end, w.plan(), w.hour());
            // Rien à cet endroit ne permet ce plan : le premier revient au tri, et le prochain essai en prendra un autre.
            if (s != null) pile.add(s.name(), s.start(), s.end()).instead = c.instead != 0 ? c.instead : c.number;
        }
    }

    /** Met en file, en 4K, les « oui » de cette partie. @return leur nombre */
    int finals(Pile pile) {
        Settings.Format format = studio.settings.format;
        return ask(scenes -> {
            Path folder = Files.createDirectories(studio.game.folder().resolve("videos").resolve(pile.replay.replaceFirst("\\.zip$", "")).toAbsolutePath());
            List<Export> asked = new ArrayList<>();
            List<Replays.Scene> all = new ArrayList<>(scenes);
            for (Card c : pile.cards) {
                if (!c.wanted()) continue;
                int at = -1;
                for (int i = 0; i < scenes.size(); i++) if (scenes.get(i).ready() && c.is(scenes.get(i).name(), scenes.get(i).start(), scenes.get(i).end())) at = i;
                // Raccourci à la main dans Flashback depuis le tri : c'est toujours le même plan.
                if (at < 0) for (int i = 0; i < scenes.size(); i++) if (scenes.get(i).ready() && scenes.get(i).name().equals(c.name)) at = i;
                if (at < 0) {
                    System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Plan effacé dans Flashback depuis le tri : " + c.name);
                    c.choice = Card.Choice.NO;
                    continue;
                }
                String name = "%02d ".formatted(c.number) + c.name;
                if (format.wide()) asked.add(export(at, scenes.get(at), file(folder, name, List.of()), Shape.WIDE, true, new Source(pile, c, !format.tall())));
                if (!format.tall()) continue;
                int tall = upright(all, at);
                Path upright = Files.createDirectories(folder.resolve("Vertical"));
                asked.add(export(tall, all.get(tall), file(upright, name, List.of()), Shape.TALL, true, new Source(pile, c, true)));
            }
            pile.save();
            write(folder, asked, all);
            return asked;
        });
    }

    /** La scène verticale de ce plan, ajoutée au replay si elle n'y est pas. Un plan fait à la main garde sa caméra. */
    private int upright(List<Replays.Scene> all, int wide) {
        Replays.Scene s = all.get(wide);
        for (int i = 0; i < all.size(); i++) if (all.get(i).name().equals(s.name() + UPRIGHT) && Math.abs(all.get(i).start() - s.start()) <= 5 * SECOND) return i;
        Journal.Shot shot = studio.moments.upright(s.name(), s.start());
        if (shot == null || !studio.moments.add(shot.named(s.name() + UPRIGHT))) return wide;
        all.add(new Replays.Scene(s.name() + UPRIGHT, shot.start(), shot.end()));
        return all.size() - 1;
    }

    private interface Asked {
        List<Export> of(List<Replays.Scene> scenes) throws IOException;
    }

    private int ask(Asked what) {
        stopped = false;
        try {
            List<Export> asked = what.of(Replays.scenes());
            synchronized (waiting) {
                waiting.addAll(asked);
            }
            return asked.size();
        } catch (ReflectiveOperationException | IOException | RuntimeException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export impossible", e);
            // Sans cela, on croirait cette partie terminée.
            stopped = true;
            return 0;
        }
    }

    private void write(Path folder, List<Export> asked, List<Replays.Scene> scenes) throws IOException {
        Journal j = studio.moments.journal();
        if (j == null || asked.isEmpty()) return;
        Path file = folder.resolve("plans.txt");
        // Un deuxième tri de la même partie complète la liste.
        Files.writeString(file, (Files.exists(file) ? Files.readString(file) : TITLE) + list(j, folder, asked, scenes));
    }

    private Export export(int scene, Replays.Scene s, Path file, Shape shape, boolean all, Source from) {
        Journal j = studio.moments.journal();
        return new Export(scene, s.name(), file, shape, all, j == null ? List.of() : j.spans(s.start(), s.end()), from);
    }

    /** De quoi retrouver chaque plan dans le rush sans Premiere : la vidéo d'OBS a son heure de début dans son propre fichier de repères. */
    private static final String TITLE = "PLANS EXTÉRIEURS DE CETTE PARTIE\n\nDans Premiere, importez « ... - montage.xml », à côté de la vidéo d'OBS : le rush, les repères et ces plans y sont déjà posés.\n\nHeure réelle du début et de la fin de l'action filmée | fichier\n\n";

    private static String list(Journal j, Path folder, List<Export> asked, List<Replays.Scene> scenes) {
        StringBuilder out = new StringBuilder();
        for (Export e : asked) {
            Replays.Scene s = scenes.get(e.scene);
            out.append(hour(j, s.start())).append(" à ").append(hour(j, s.end())).append(" | ").append(folder.relativize(e.file).toString().replace('\\', '/')).append('\n');
        }
        return out.toString();
    }

    private static String hour(Journal j, int tick) {
        long time = j.time(tick);
        return time < 0 ? "heure inconnue" : HOUR.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
    }

    boolean busy() {
        synchronized (waiting) {
            return current != null || !waiting.isEmpty() || packing.get() > 0;
        }
    }

    boolean stopped() {
        return stopped;
    }

    /** Un nom que tous les systèmes et logiciels acceptent, jamais celui d'une vidéo qui existe. */
    static Path file(Path folder, String name, List<Path> taken) {
        String clean = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("[^A-Za-z0-9 ()+-]", "").replaceAll("\\s+", " ").strip();
        if (clean.isEmpty()) clean = "Plan";
        if (clean.length() > 80) clean = clean.substring(0, 80).strip();
        Path file = folder.resolve(clean + ".mp4");
        for (int i = 2; Files.exists(file) || taken.contains(file); i++) file = folder.resolve(clean + " " + i + ".mp4");
        return file;
    }

    /** À chaque tick, même au menu : un export coupé par la fermeture du jeu laisse le shader à remettre au lancement suivant. */
    void rest() {
        if (studio.game.loading()) return;
        if (!studio.game.playing()) synchronized (waiting) {
            // Le replay a été fermé pendant un export.
            waiting.clear();
            current = null;
            arriving = 0;
        }
        if (busy()) return;
        dress.off();
        if (!studio.moments.replaying()) dress.closed();
    }

    /** Un export à la fois, lancé entre deux images. */
    void tick() {
        Export next = current;
        synchronized (waiting) {
            if (next == null && waiting.isEmpty()) return;
        }
        try {
            if (Replays.exporting()) return;
            if (next != null && arriving > 0) {
                arrive(next);
                return;
            }
            if (next != null) {
                current = null;
                boolean whole = Files.exists(next.file) && job != null && Replays.whole(job), cut = Files.exists(next.file) && !whole;
                int written = whole ? Replays.written(job) : 0;
                job = null;
                if (next.shape == Shape.REEL) {
                    if (whole) pack(next, written);
                    else Reel.clear(next.file);
                } else synchronized (done) {
                    done.add(next);
                }
                // Le fichier de Premiere est en 16:9.
                if (whole && next.shape == Shape.WIDE) premiere.add(next.file, next.name, next.spans);
                if (whole && next.from != null && next.shape != Shape.REEL) count(next.from, written);
                if (cut) drop();
                if (next.all) follow(whole, next.shape);
                // Plus courte que demandé : on la prendrait pour la bonne.
                if (cut && next.shape != Shape.REEL) Files.move(next.file, file(next.file.getParent(), next.file.getFileName().toString().replace(".mp4", " (coupé)"), List.of()));
                return;
            }
            synchronized (waiting) {
                if (!studio.moments.replaying()) {
                    waiting.clear();
                    return;
                }
                if (waiting.isEmpty() || waiting.peek().shape != Shape.DRAFT && !dress.on(System.currentTimeMillis())) return;
                current = next = waiting.poll();
            }
            since = System.currentTimeMillis();
            looks.clear();
            Replays.Scene first = Replays.scenes().get(next.scene);
            Replays.show(next.scene, first.start());
            arriving = 1;
            settled = 0;
        } catch (ReflectiveOperationException | IOException | RuntimeException e) {
            arriving = 0;
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export impossible", e);
        }
    }

    /** Un plan filmé loin du précédent commençait par des images noires : on y va d'abord, le temps que le décor se dessine. */
    private void arrive(Export next) {
        try {
            Replays.Scene s = Replays.scenes().get(next.scene);
            if (arriving++ < 30 * ARRIVAL) {
                // On ne compte qu'une fois arrivé, la caméra posée.
                if (studio.moments.replayTick() != s.start()) settled = 0;
                else if (settled == 0) {
                    Replays.frame();
                    settled = 1;
                } else if (settled > 1 || Replays.framed()) settled++;
                if (settled < ARRIVAL || !studio.game.ready()) return;
            }
            arriving = 0;
            Journal j = studio.moments.journal();
            subject = next.shape == Shape.REEL && j != null ? j.subject(s.name(), s.start()) : null;
            Replays.Frame frame = switch (next.shape) {
                case DRAFT -> new Replays.Frame(960, 540, 30, 4_000_000);
                case REEL -> new Replays.Frame(Reel.WIDTH, Reel.HEIGHT, Reel.fps((s.end() - s.start()) / (double) SECOND), 0);
                case WIDE -> new Replays.Frame(3840, 2160, 60, 80_000_000);
                case TALL -> new Replays.Frame(2160, 3840, 60, 80_000_000);
            };
            boolean sound = studio.settings.replaySound && (next.shape == Shape.WIDE || next.shape == Shape.TALL);
            job = Replays.export(next.scene, next.file, frame, sound, studio.game.self(1).feet());
        } catch (ReflectiveOperationException | RuntimeException e) {
            arriving = 0;
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export impossible", e);
        }
    }

    /** À chaque image dessinée : pendant la préparation du tri, où est le sujet dans l'image ? */
    void frame() {
        Export now = current;
        Object running = job;
        if (now == null || now.shape != Shape.REEL || subject == null || running == null) return;
        try {
            Subject s = studio.game.entity(subject);
            looks.put(Replays.moment(running), s == null ? Optional.empty()
                    : Optional.of(Quality.look(studio.game.view(), Reel.WIDTH / (double) Reel.HEIGHT, s, studio.game::clear)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Le tri marche sans cette mesure : seuls les plans noirs seront reconnus.
            subject = null;
            looks.clear();
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Plans ratés impossibles à reconnaître", e);
        }
    }

    /** Range les images d'un plan sur leurs planches, hors du fil du jeu. */
    private void pack(Export e, int written) {
        Pile pile = e.from.pile;
        Card card = e.from.card;
        Journal j = studio.moments.journal();
        // Changer l'heure n'éclaire ni une grotte du Nether ni l'espace.
        boolean sky = j != null && "minecraft:overworld".equals(j.dimension(card.start));
        long spent = System.currentTimeMillis() - since;
        List<Quality.Look> seen = new ArrayList<>();
        looks.values().forEach(l -> seen.add(l.orElse(null)));
        packing.incrementAndGet();
        packer.execute(() -> {
            Reel.Packed packed = null;
            try {
                packed = Reel.pack(e.file, pile.folder(), card.number);
            } catch (IOException | RuntimeException x) {
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Aperçu impossible : " + e.name, x);
            }
            Reel.Packed result = packed;
            studio.game.onGameThread(() -> {
                if (result != null) {
                    card.frames = result.frames();
                    card.sheets = result.sheets();
                    card.seconds = written / fps(card);
                    card.faults = Quality.judge(seen, result.light());
                    card.dark = sky && card.faults.isEmpty() && Quality.dim(result.light());
                    pile.preparing += spent;
                    pile.save();
                }
                packing.decrementAndGet();
            });
        });
    }

    private static double fps(Card c) {
        return Reel.fps((c.end - c.start) / (double) SECOND);
    }

    /** Un « oui » est sorti en 4K. */
    private void count(Source from, int written) {
        from.pile.exporting += System.currentTimeMillis() - since;
        from.pile.exported += written / 60.0;
        from.card.done |= from.last;
        from.pile.save();
    }

    /** Arrêter un export dans Flashback arrête aussi ceux qui le suivent : le joueur veut reprendre son jeu. */
    private void drop() {
        List<Export> left;
        synchronized (waiting) {
            left = List.copyOf(waiting);
            waiting.clear();
        }
        synchronized (done) {
            done.addAll(left);
        }
    }

    /** Un plan de « Tout exporter » qui échoue arrête les suivants, et le dernier prévient le joueur. */
    private void follow(boolean made, Shape shape) {
        boolean over;
        synchronized (waiting) {
            if (!made) waiting.removeIf(Export::all);
            stopped |= !made;
            over = waiting.stream().noneMatch(Export::all);
        }
        if (over && shape != Shape.REEL) studio.game.toast(made ? "brollstudio.export.done" : "brollstudio.export.stopped");
    }

    private List<Object> shader(JsonObject a) throws Exception {
        free();
        String name = text(a, "nom", "");
        return inGame(() -> {
            if (!name.isEmpty() && !Shaders.list().contains(name)) throw new Refused("Shader inconnu. Disponibles : " + Shaders.list());
            if (!Shaders.use(name)) throw new Refused("Iris n'est pas installé ou a refusé ce shader.");
            dress.chosen();
            return List.of(name.isEmpty() ? "Sans shader." : "Shader : " + name);
        });
    }

    private static String text(JsonObject a, String key, String otherwise) {
        return a.has(key) && a.get(key).isJsonPrimitive() ? a.get(key).getAsString() : otherwise;
    }
}
