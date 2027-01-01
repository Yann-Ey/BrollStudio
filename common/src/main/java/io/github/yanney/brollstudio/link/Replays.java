package io.github.yanney.brollstudio.link;

import com.google.gson.JsonParser;
import io.github.yanney.brollstudio.math.Vec;

import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Conduit Flashback : ouvrir un replay, s'y déplacer, exporter. Par la réflexion, comme les repères, et jamais sans qu'on le demande. */
final class Replays {
    private static final String ROOT = "com.moulberry.flashback.";

    /** {@code start} et {@code end} : -1 pour une scène vide. */
    record Scene(String name, int start, int end) {
        boolean ready() {
            return start >= 0 && end > start;
        }
    }

    /** Appel d'une fonction, ou {@code null} si personne n'est là. */
    private static Object call(Object on, String method, Object... args) throws ReflectiveOperationException {
        for (var m : on.getClass().getMethods()) {
            if (!m.getName().equals(method) || m.getParameterCount() != args.length) continue;
            try {
                return m.invoke(on, args);
            } catch (InvocationTargetException e) {
                throw new ReflectiveOperationException(method, e.getCause());
            }
        }
        throw new NoSuchMethodException(on.getClass().getName() + "." + method);
    }

    private static Class<?> main() throws ReflectiveOperationException {
        return Class.forName(ROOT + "Flashback");
    }

    static boolean installed() {
        try {
            main();
            return true;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Le replay ouvert, ou {@code null}. */
    private static Object server() throws ReflectiveOperationException {
        return main().getMethod("getReplayServer").invoke(null);
    }

    static boolean exporting() throws ReflectiveOperationException {
        return main().getField("EXPORT_JOB").get(null) != null || (boolean) main().getMethod("isExporting").invoke(null);
    }

    /** Les replays enregistrés, du plus récent au plus ancien. */
    static List<Path> all() throws ReflectiveOperationException, IOException {
        Path folder = (Path) main().getMethod("getReplayFolder").invoke(null);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(".zip")).sorted(Comparator.comparingLong((Path f) -> f.toFile().lastModified()).reversed()).toList();
        }
    }

    /** L'identifiant écrit dans le replay, ou {@code null} s'il est illisible. */
    static UUID id(Path replay) {
        try (ZipFile zip = new ZipFile(replay.toFile())) {
            var meta = zip.getEntry("metadata.json");
            if (meta == null) return null;
            try (var in = new InputStreamReader(zip.getInputStream(meta), StandardCharsets.UTF_8)) {
                return UUID.fromString(JsonParser.parseReader(in).getAsJsonObject().get("uuid").getAsString());
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static void open(Path replay) throws ReflectiveOperationException {
        try {
            main().getMethod("openReplayWorld", Path.class).invoke(null, replay);
        } catch (InvocationTargetException e) {
            throw new ReflectiveOperationException("Flashback n'a pas pu ouvrir ce replay : " + e.getCause(), e.getCause());
        }
    }

    static int tick() throws ReflectiveOperationException {
        return (int) call(server(), "getReplayTick");
    }

    static int length() throws ReflectiveOperationException {
        return (int) call(server(), "getTotalReplayTicks");
    }

    private interface Edit<T> {
        T apply(Object state, List<Object> scenes, long stamp) throws ReflectiveOperationException;
    }

    @SuppressWarnings("unchecked")
    private static <T> T edit(Edit<T> edit) throws ReflectiveOperationException {
        Object state = call(server(), "getEditorState");
        long stamp = (long) call(state, "acquireWrite");
        try {
            return edit.apply(state, (List<Object>) call(state, "getScenes", stamp), stamp);
        } finally {
            call(state, "release", stamp);
        }
    }

    @SuppressWarnings("unchecked")
    static List<Scene> scenes() throws ReflectiveOperationException {
        return edit((state, scenes, stamp) -> {
            List<Scene> all = new ArrayList<>();
            for (Object s : scenes) {
                int start = s.getClass().getField("exportStartTicks").getInt(s), end = s.getClass().getField("exportEndTicks").getInt(s);
                if (start < 0 || end <= start) {
                    // Une scène faite à la main, sans début ni fin d'export : elle va du premier point au dernier.
                    TreeSet<Integer> ticks = new TreeSet<>();
                    for (Object track : (Iterable<?>) s.getClass().getField("keyframeTracks").get(s)) {
                        ticks.addAll(((Map<Integer, ?>) track.getClass().getField("keyframesByTick").get(track)).keySet());
                    }
                    start = ticks.isEmpty() ? -1 : ticks.first();
                    end = ticks.isEmpty() ? -1 : ticks.last();
                }
                all.add(new Scene((String) s.getClass().getField("name").get(s), start, end));
            }
            return all;
        });
    }

    static void delete(int scene) throws ReflectiveOperationException {
        edit((state, scenes, stamp) -> {
            // Flashback garde le numéro de la scène affichée : on revient à la première avant d'en enlever une.
            call(state, "setSceneIndex", 0, stamp);
            return scenes.remove(scene);
        });
        call(call(server(), "getEditorState"), "markDirty");
    }

    /** Affiche cette scène à cet instant, en pause. */
    static void show(int scene, int tick) throws ReflectiveOperationException {
        edit((state, scenes, stamp) -> call(state, "setSceneIndex", scene, stamp));
        Object server = server();
        server.getClass().getField("replayPaused").setBoolean(server, true);
        call(server, "goToReplayTick", tick);
    }

    /** En pause, Flashback laisse la caméra où elle est : on lui demande de la replacer sur la scène. */
    static void frame() throws ReflectiveOperationException {
        Object server = server();
        ((AtomicBoolean) server.getClass().getField("forceApplyKeyframes").get(server)).set(true);
    }

    /** Flashback a-t-il répondu à {@link #frame} ? Tant qu'il rejoue la partie jusqu'au début de la scène, il annonce déjà le bon tick mais ne fait rien d'autre. */
    static boolean framed() throws ReflectiveOperationException {
        Object server = server();
        return !((AtomicBoolean) server.getClass().getField("forceApplyKeyframes").get(server)).get();
    }

    /** Montre ou cache le tracé jaune de la caméra. @return ce qu'il en était avant */
    static boolean cameraPath(boolean shown) throws ReflectiveOperationException {
        Object state = call(server(), "getEditorState"), visuals = state.getClass().getField("replayVisuals").get(state);
        var field = visuals.getClass().getField("cameraPath");
        boolean before = field.getBoolean(visuals);
        field.setBoolean(visuals, shown);
        return before;
    }

    /** @param bitrate 0 pour une image PNG par image de la vidéo, dans un dossier qui existe déjà */
    record Frame(int width, int height, double fps, int bitrate) {}

    /** Lance l'export d'une scène. Les réglages sont remplis par leur nom : leur liste change d'une version de Flashback à l'autre. @return l'export, pour {@link #whole} */
    static Object export(int scene, Path file, Frame frame, boolean sound, Vec from) throws ReflectiveOperationException {
        Scene s = scenes().get(scene);
        edit((state, scenes, stamp) -> call(state, "setSceneIndex", scene, stamp));
        Object codec = constant("combo_options.VideoCodec", "H264");
        String[] encoders = (String[]) call(codec, "getEncoders");
        if (encoders.length == 0) throw new ReflectiveOperationException("Aucun encodeur H.264 sur cet ordinateur");
        Map<String, Object> wanted = Map.ofEntries(Map.entry("name", s.name), Map.entry("editorState", call(call(server(), "getEditorState"), "copy")),
                Map.entry("resolutionX", frame.width), Map.entry("resolutionY", frame.height), Map.entry("startTick", s.start), Map.entry("endTick", s.end),
                Map.entry("framerate", frame.fps), Map.entry("container", constant("combo_options.VideoContainer", frame.bitrate == 0 ? "PNG_SEQUENCE" : "MP4")), Map.entry("codec", codec),
                Map.entry("encoder", encoders[0]), Map.entry("bitrate", frame.bitrate), Map.entry("noGui", true), Map.entry("recordAudio", sound), Map.entry("stereoAudio", sound), Map.entry("output", file));
        Class<?> type = Class.forName(ROOT + "exporting.ExportSettings"), job = Class.forName(ROOT + "exporting.ExportJob");
        RecordComponent[] parts = type.getRecordComponents();
        Class<?>[] types = new Class<?>[parts.length];
        Object[] values = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            types[i] = parts[i].getType();
            String name = parts[i].getName();
            // Un vecteur du jeu, dont le nom de classe change avec la version.
            if (name.equals("initialCameraPosition")) values[i] = types[i].getConstructor(double.class, double.class, double.class).newInstance(from.x(), from.y(), from.z());
            // La version 0.50 n'a plus de case pour le son : c'est l'absence de codec qui le coupe.
            else if (name.equals("audioCodec")) values[i] = sound ? constant("combo_options.AudioCodec", "AAC") : null;
            else values[i] = wanted.containsKey(name) ? wanted.get(name) : neutral(types[i]);
        }
        Constructor<?> settings = type.getDeclaredConstructor(types);
        Object running = job.getConstructor(type).newInstance(settings.newInstance(values));
        main().getField("EXPORT_JOB").set(null, running);
        return running;
    }

    /** Toutes les images demandées sont-elles dans la vidéo ? Un export annulé en laisse une plus courte. */
    static boolean whole(Object job) {
        try {
            var written = job.getClass().getDeclaredField("writtenFrames");
            written.setAccessible(true);
            return written.getInt(job) >= job.getClass().getField("progressOutOf").getInt(job);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true; // une version de Flashback qui compte autrement
        }
    }

    /** Où en est l'export dans la scène, en ticks depuis son début. */
    static double moment(Object job) throws ReflectiveOperationException {
        return (double) call(job, "getCurrentTickDouble");
    }

    /** Le nombre d'images écrites, 0 si cette version de Flashback compte autrement. */
    static int written(Object job) {
        try {
            var written = job.getClass().getDeclaredField("writtenFrames");
            written.setAccessible(true);
            return written.getInt(job);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    private static Object constant(String type, String name) throws ReflectiveOperationException {
        return Class.forName(ROOT + type).getField(name).get(null);
    }

    private static Object neutral(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == float.class) return 1f;
        if (type == double.class) return 1.0;
        if (type == int.class) return 0;
        return type.isEnum() ? type.getEnumConstants()[0] : null;
    }
}
