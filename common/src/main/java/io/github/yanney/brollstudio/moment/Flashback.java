package io.github.yanney.brollstudio.moment;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Parle au mod Flashback s'il est là, sans jamais en dépendre : tout passe par la réflexion et une version trop différente
 * coupe seulement cette partie. Vérifié avec les versions 0.39.5, 0.39.10 (Minecraft 1.21.1) et 0.50.0 (26.3).
 */
final class Flashback {
    private static final String ROOT = "com.moulberry.flashback.";
    /** Flashback place les pieds de la caméra, l'image est prise à hauteur des yeux. */
    private static final double EYES = 1.62;
    /** Au bout de tant d'erreurs, elles ne sont plus passagères. */
    private static final int PATIENCE = 10;

    record Recording(UUID id, int tick) {}

    private static final class Marker {
        final int color;
        final String name;
        final UUID recording;
        int age;

        Marker(int color, String name, UUID recording) {
            this.recording = recording;
            this.color = color;
            this.name = name;
        }
    }

    private final Deque<Marker> waiting = new ArrayDeque<>();
    private Class<?> main;
    private Field recorder, ticks, metadata;
    /** Le replay ouvert dont les plans sont déjà ajoutés. */
    private Object prepared;
    private int slips;

    Flashback() {
        try {
            main = Class.forName(ROOT + "Flashback");
            recorder = main.getField("RECORDER");
            ticks = recorder.getType().getDeclaredField("writtenTicks");
            ticks.setAccessible(true);
            metadata = recorder.getType().getDeclaredField("metadata");
            metadata.setAccessible(true);
        } catch (ClassNotFoundException e) {
            main = null;
        } catch (ReflectiveOperationException | LinkageError e) {
            off(e);
        }
    }

    /**
     * Une fonction absente ne reviendra pas. Une erreur dans Flashback lui-même, à la fermeture d'un enregistrement par exemple,
     * est souvent passagère : elle ne doit pas couper les repères de toute la soirée.
     */
    private void off(Throwable e) {
        if ((e instanceof InvocationTargetException || e instanceof RuntimeException) && ++slips < PATIENCE) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Flashback n'a pas répondu, on continue", e);
            return;
        }
        main = null;
        System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Cette version de Flashback n'est pas reconnue : ni repères ni plans extérieurs", e);
    }

    /** Règle Flashback pour qu'il enregistre de l'entrée dans un monde jusqu'à la sortie, sans rien demander ni afficher. */
    void automatic(boolean on) {
        if (main == null) return;
        try {
            Object config = main.getMethod("getConfig").invoke(null), controls = config.getClass().getField("recordingControls").get(config);
            for (String field : new String[] {"automaticallyStart", "automaticallyFinish", "quicksave"}) controls.getClass().getField(field).setBoolean(controls, on);
            // Ce message serait dans la vidéo d'OBS.
            controls.getClass().getField("showRecordingToasts").setBoolean(controls, !on);
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Enregistrement automatique impossible à régler dans Flashback", e);
        }
    }

    /** Un replay est ouvert à l'écran. */
    boolean inReplay() {
        return is("isInReplay");
    }

    /** Où en est le replay ouvert, ou -1 s'il n'y en a pas. */
    int replayTick() {
        if (main == null) return -1;
        try {
            Object server = main.getMethod("getReplayServer").invoke(null);
            return server == null ? -1 : (int) server.getClass().getMethod("getReplayTick").invoke(server);
        } catch (ReflectiveOperationException e) {
            off(e);
            return -1;
        }
    }

    /** Un export vidéo est en train de dessiner ses images. */
    boolean exporting() {
        return is("isExporting");
    }

    private boolean is(String state) {
        if (main == null) return false;
        try {
            return (boolean) main.getMethod(state).invoke(null);
        } catch (ReflectiveOperationException e) {
            off(e);
            return false;
        }
    }

    /** L'enregistrement en cours, ou {@code null}. */
    Recording recording() {
        if (main == null) return null;
        try {
            Object r = recorder.get(null);
            if (r == null) return null;
            Object meta = metadata.get(r);
            return new Recording((UUID) meta.getClass().getField("replayIdentifier").get(meta), ticks.getInt(r));
        } catch (ReflectiveOperationException | RuntimeException e) {
            off(e);
            return null;
        }
    }

    void mark(Kind kind, String name) {
        Recording now = recording();
        if (now != null) waiting.add(new Marker(kind.color, name, now.id()));
    }

    /** À chaque tick. Flashback ne garde qu'un repère par tick et pose aussi les siens : on attend une place libre. */
    void tick() {
        Recording now = recording();
        // Marqué juste avant de quitter une partie : il n'a rien à faire dans la suivante.
        waiting.removeIf(m -> now == null || !m.recording.equals(now.id()));
        Marker m = waiting.peek();
        if (m == null || m.age++ < 2) return;
        try {
            Object r = recorder.get(null), meta = metadata.get(r);
            if (((Map<?, ?>) meta.getClass().getField("replayMarkers").get(meta)).containsKey(ticks.getInt(r))) return;
            Class<?> type = Class.forName(ROOT + "record.ReplayMarker"), position = Class.forName(ROOT + "record.ReplayMarker$MarkerPosition");
            r.getClass().getMethod("addMarker", type).invoke(r, type.getConstructor(int.class, position, String.class).newInstance(m.color, null, m.name));
            waiting.poll();
        } catch (ReflectiveOperationException | RuntimeException e) {
            waiting.poll();
            off(e);
        }
    }

    /** Le replay qui vient de s'ouvrir, une seule fois, ou {@code null}. */
    UUID opened() {
        if (main == null) return null;
        try {
            Object server = main.getMethod("getReplayServer").invoke(null);
            if (server == null || server == prepared || server.getClass().getMethod("getEditorState").invoke(server) == null) return null;
            Object meta = server.getClass().getMethod("getMetadata").invoke(server);
            UUID id = (UUID) meta.getClass().getField("replayIdentifier").get(meta);
            prepared = server;
            return id;
        } catch (ReflectiveOperationException | RuntimeException e) {
            off(e);
            return null;
        }
    }

    /** Le replay est fermé : sans cela tout son monde resterait en mémoire. */
    void closed() {
        prepared = null;
    }

    /** Les noms des scènes du replay ouvert. */
    Set<String> names() {
        Set<String> names = new HashSet<>();
        try {
            Object state = prepared.getClass().getMethod("getEditorState").invoke(prepared);
            long stamp = (long) state.getClass().getMethod("acquireRead").invoke(state);
            try {
                for (Object scene : (Collection<?>) state.getClass().getMethod("getScenes", long.class).invoke(state, stamp)) names.add((String) scene.getClass().getField("name").get(scene));
            } finally {
                state.getClass().getMethod("release", long.class).invoke(state, stamp);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            off(e);
        }
        return names;
    }

    /**
     * Ajoute une scène par plan : des pistes de caméra et d'angle de vue ordinaires, que l'on retouche et exporte dans Flashback.
     *
     * @param unnamed joueur dont le pseudo est caché, comme tous les autres noms, ou {@code null} pour les garder
     */
    @SuppressWarnings("unchecked")
    boolean add(List<Journal.Shot> shots, UUID unnamed) {
        if (main == null) return false;
        try {
            Object state = prepared.getClass().getMethod("getEditorState").invoke(prepared);
            Class<?> sceneType = Class.forName(ROOT + "state.EditorScene"), trackType = Class.forName(ROOT + "state.KeyframeTrack");
            Class<?> keyType = Class.forName(ROOT + "keyframe.impl.CameraKeyframe"), cameraType = Class.forName(ROOT + "keyframe.types.CameraKeyframeType");
            Class<? extends Enum<?>> blend = (Class<? extends Enum<?>>) Class.forName(ROOT + "keyframe.interpolation.InterpolationType");
            Class<?> vector = Class.forName("org.joml.Vector3d");
            var newVector = vector.getConstructor(double.class, double.class, double.class);
            var newKey = keyType.getConstructor(vector, float.class, float.class, float.class, blend);
            var newTrack = trackType.getConstructor(Class.forName(ROOT + "keyframe.KeyframeType"));
            var newFov = Class.forName(ROOT + "keyframe.impl.FOVKeyframe").getConstructor(float.class, blend);
            Object angle = Class.forName(ROOT + "keyframe.types.FOVKeyframeType").getField("INSTANCE").get(null);
            Object camera = cameraType.getField("INSTANCE").get(null), smooth = blend.getField("SMOOTH").get(null), hold = blend.getField("HOLD").get(null);

            // Une caméra accrochée à un personnage : Flashback part de ses pieds, là où il les affiche.
            Class<?> body = Class.forName(ROOT + "combo_options.TrackingBodyPart");
            var newRide = Class.forName(ROOT + "keyframe.impl.TrackEntityKeyframe").getConstructor(UUID.class, body, float.class, float.class, vector, vector, float.class, blend);
            Object ride = Class.forName(ROOT + "keyframe.types.TrackEntityKeyframeType").getField("INSTANCE").get(null), feet = body.getField("ROOT").get(null);

            long stamp = (long) state.getClass().getMethod("acquireWrite").invoke(state);
            try {
                var scenes = (Collection<Object>) state.getClass().getMethod("getScenes", long.class).invoke(state, stamp);
                for (Journal.Shot shot : shots) {
                    Object scene = sceneType.getConstructor(String.class).newInstance(shot.name());
                    Object track = newTrack.newInstance(shot.rides() == null ? camera : ride);
                    var keys = (Map<Integer, Object>) trackType.getField("keyframesByTick").get(track);
                    for (OutsideShot.Key k : shot.keys()) {
                        Object blended = k.cut() ? hold : smooth;
                        keys.put(k.tick(), shot.rides() == null ? newKey.newInstance(newVector.newInstance(k.x(), k.y() - EYES, k.z()), k.yaw(), k.pitch(), 0f, blended)
                                : newRide.newInstance(shot.rides(), feet, k.yaw(), k.pitch(), newVector.newInstance(k.x(), k.y(), k.z()), newVector.newInstance(0, 0, 0), 0f, blended));
                    }
                    Object zoom = newTrack.newInstance(angle);
                    var angles = (Map<Integer, Object>) trackType.getField("keyframesByTick").get(zoom);
                    angles.put(shot.start(), newFov.newInstance((float) shot.fov(), smooth));
                    if (shot.fovEnd() != shot.fov()) angles.put(shot.end(), newFov.newInstance((float) shot.fovEnd(), smooth));
                    if (shot.speed() != 1) {
                        Object pace = newTrack.newInstance(Class.forName(ROOT + "keyframe.types.SpeedKeyframeType").getField("INSTANCE").get(null));
                        ((Map<Integer, Object>) trackType.getField("keyframesByTick").get(pace)).put(shot.start(),
                                Class.forName(ROOT + "keyframe.impl.TickrateKeyframe").getConstructor(float.class).newInstance((float) (20 * shot.speed())));
                        ((Collection<Object>) sceneType.getField("keyframeTracks").get(scene)).add(pace);
                    }
                    if (shot.hour() >= 0) {
                        // Une piste de cette scène seulement : les autres gardent l'heure du replay.
                        Object sky = newTrack.newInstance(Class.forName(ROOT + "keyframe.types.TimeOfDayKeyframeType").getField("INSTANCE").get(null));
                        ((Map<Integer, Object>) trackType.getField("keyframesByTick").get(sky)).put(shot.start(),
                                Class.forName(ROOT + "keyframe.impl.TimeOfDayKeyframe").getConstructor(int.class).newInstance(shot.hour()));
                        ((Collection<Object>) sceneType.getField("keyframeTracks").get(scene)).add(sky);
                    }
                    var tracks = (Collection<Object>) sceneType.getField("keyframeTracks").get(scene);
                    tracks.add(track);
                    tracks.add(zoom);
                    sceneType.getField("exportStartTicks").setInt(scene, shot.start());
                    sceneType.getField("exportEndTicks").setInt(scene, shot.end());
                    scenes.add(scene);
                }
            } finally {
                state.getClass().getMethod("release", long.class).invoke(state, stamp);
            }
            if (unnamed != null) {
                ((Collection<Object>) state.getClass().getField("hideNametags").get(state)).add(unnamed);
                // Les dresseurs et les Pokémon ont aussi leur nom au-dessus de la tête.
                Object visuals = state.getClass().getField("replayVisuals").get(state);
                visuals.getClass().getField("renderNametags").setBoolean(visuals, false);
            }
            state.getClass().getMethod("markDirty").invoke(state);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            off(e);
            return false;
        }
    }
}
