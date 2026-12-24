package io.github.yanney.brollstudio.film;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Parle à Iris sans en dépendre : le mod marche aussi quand il n'est pas installé. */
public final class Shaders {
    private static final boolean PRESENT = present();
    private static List<String> packs = List.of();
    private static long read;

    private Shaders() {}

    private static boolean present() {
        try {
            Class.forName("net.irisshaders.iris.Iris", false, Shaders.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static Object iris(String method) throws ReflectiveOperationException {
        return Class.forName("net.irisshaders.iris.Iris").getMethod(method).invoke(null);
    }

    private static Object config(String method, Class<?> type, Object value) throws ReflectiveOperationException {
        Object config = iris("getIrisConfig");
        Method m = type == null ? config.getClass().getMethod(method) : config.getClass().getMethod(method, type);
        return type == null ? m.invoke(config) : m.invoke(config, value);
    }

    /** Les shaders du dossier shaderpacks, relus toutes les deux secondes. */
    public static List<String> list() {
        if (!PRESENT) return List.of();
        if (System.currentTimeMillis() - read < 2000) return packs;
        read = System.currentTimeMillis();
        try (Stream<Path> files = Files.list((Path) iris("getShaderpacksDirectory"))) {
            packs = files.filter(f -> f.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip") || Files.isDirectory(f.resolve("shaders")))
                    .map(f -> f.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException | ReflectiveOperationException e) {
            packs = List.of();
        }
        return packs;
    }

    /** Le shader en cours, vide s'il n'y en a pas. */
    public static String current() {
        if (!PRESENT) return "";
        try {
            return (boolean) config("areShadersEnabled", null, null) ? ((java.util.Optional<?>) config("getShaderPackName", null, null)).map(Object::toString).orElse("") : "";
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    private static final String ON = "+", OFF = "-";

    /** De quoi tout remettre avec {@link #restore} : aussi le shader choisi mais éteint. */
    public static String state() {
        if (!PRESENT) return "";
        try {
            return ((boolean) config("areShadersEnabled", null, null) ? ON : OFF) + ((java.util.Optional<?>) config("getShaderPackName", null, null)).map(Object::toString).orElse("");
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    public static void restore(String state) {
        if (PRESENT && !state.isEmpty()) set(state.substring(1), state.startsWith(ON));
    }

    public static boolean use(String pack) {
        if (!PRESENT) return pack.isEmpty();
        return pack.equals(current()) || set(pack, !pack.isEmpty());
    }

    private static boolean set(String pack, boolean on) {
        try {
            if (!pack.isEmpty()) config("setShaderPackName", String.class, pack);
            config("setShadersEnabled", boolean.class, on);
            config("save", null, null);
            iris("reload");
            return true;
        } catch (ReflectiveOperationException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Changement de shader impossible : " + pack, e);
            return false;
        }
    }

    private static Object ask(String method, Object otherwise) {
        if (!PRESENT) return otherwise;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return api.getMethod(method).invoke(api.getMethod("getInstance").invoke(null));
        } catch (ReflectiveOperationException e) {
            return otherwise;
        }
    }

    /** De combien le shader en cours penche la course du soleil, en degrés. 0 sans shader. */
    public static float sunTilt() {
        return (float) ask("getSunPathRotation", 0f);
    }

    /** Vrai pendant que le shader regarde le monde depuis le soleil, pour savoir où tombent les ombres. */
    public static boolean castingShadows() {
        return (boolean) ask("isRenderingShadowPass", false);
    }

    /** Arrête le temps du shader : l'herbe et l'eau ne bougent plus entre deux images d'une même photo. */
    public static void freeze() {
        if (!PRESENT) return;
        try {
            Object timer = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms").getField("TIMER").get(null);
            timer.getClass().getMethod("reset").invoke(timer);
        } catch (ReflectiveOperationException e) {
            // Une autre version d'Iris : la photo reste bonne, l'herbe peut bouger un peu.
        }
    }
}
