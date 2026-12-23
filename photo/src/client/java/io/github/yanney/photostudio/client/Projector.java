package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Tape;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Conduit Flashback, par la réflexion : le studio marche aussi sans lui. */
final class Projector {
    private static final String MAIN = "com.moulberry.flashback.Flashback";

    private Projector() {}

    static boolean installed() {
        return FabricLoader.getInstance().isModLoaded("flashback");
    }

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

    /** Le replay ouvert, ou {@code null}. */
    private static Object server() throws ReflectiveOperationException {
        return installed() ? Class.forName(MAIN).getMethod("getReplayServer").invoke(null) : null;
    }

    /** Ferme ce qui est ouvert, monde ou replay, et ouvre celui-ci. Le jeu est figé pendant ce temps. */
    static void open(Path replay) throws ReflectiveOperationException {
        Class<?> main = Class.forName(MAIN);
        try {
            // Une partie en train d'être filmée se termine ici, comme quand on quitte le monde.
            if (main.getField("RECORDER").get(null) != null) main.getMethod("finishRecordingReplay").invoke(null);
            main.getMethod("openReplayWorld", Path.class).invoke(null, replay);
        } catch (InvocationTargetException e) {
            throw new ReflectiveOperationException("openReplayWorld", e.getCause());
        }
    }

    /** Le numéro du replay ouvert, vide hors d'un replay. */
    static String id() {
        try {
            Object server = server(), meta = server == null ? null : call(server, "getMetadata");
            return meta == null ? "" : String.valueOf(meta.getClass().getField("replayIdentifier").get(meta));
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    /** L'instant où en est le replay. */
    static int at() throws ReflectiveOperationException {
        return (int) call(server(), "getReplayTick");
    }

    /** Va à cet instant et s'y arrête, dans les yeux de celui qui filmait. */
    static void seek(int tick) throws ReflectiveOperationException {
        Object server = server();
        server.getClass().getField("replayPaused").setBoolean(server, true);
        for (Object viewer : (Iterable<?>) call(server, "getReplayViewers")) viewer.getClass().getField("followLocalPlayerNextTick").setBoolean(viewer, true);
        call(server, "goToReplayTick", tick);
    }

    static boolean there(int tick) throws ReflectiveOperationException {
        return (int) call(server(), "jumpToTick") == -1 && at() == tick;
    }

    /** Le numéro, dans le monde, de celui qui filmait, ou -1. */
    static int recorder() {
        try {
            Object server = server();
            return server == null ? -1 : (int) call(server, "getLocalPlayerId");
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    /** Se termine quand le replay a fini le travail en cours : tout ce qu'il en a tiré est alors en route vers l'écran. */
    static CompletableFuture<?> done() throws ReflectiveOperationException {
        return server() instanceof MinecraftServer replay ? replay.submit(() -> {}) : CompletableFuture.completedFuture(null);
    }

    /** La place de chacun à cet instant, telle que Flashback l'a notée en filmant. Vide hors d'un replay. */
    static Map<Integer, Tape.Place> places() {
        Path film = id().isEmpty() ? null : Hooks.film();
        try {
            return film == null ? Map.of() : Tape.places(film, at());
        } catch (ReflectiveOperationException e) {
            return Map.of();
        }
    }
}
