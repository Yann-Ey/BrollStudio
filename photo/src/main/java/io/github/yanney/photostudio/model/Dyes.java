package io.github.yanney.photostudio.model;

import java.util.Locale;

/** Les seize teintures du jeu, pour les contours, les images et les particules. */
public final class Dyes {
    private static final String[] NAMES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
    private static final int[] COLORS = {0xFFFFFF, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D, 0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};
    public static final int COUNT = COLORS.length;

    private Dyes() {}

    public static int color(int i) {
        return COLORS[Math.floorMod(i, COUNT)];
    }

    /** Clé de traduction du jeu. */
    public static String key(int i) {
        return "color.minecraft." + NAMES[Math.floorMod(i, COUNT)];
    }

    /** @return -1 pour une couleur qui n'est pas une teinture */
    public static int index(int rgb) {
        for (int i = 0; i < COUNT; i++) if (COLORS[i] == rgb) return i;
        return -1;
    }

    public static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb & 0xFFFFFF);
    }

    /** @return l'ancienne couleur tant que le texte n'est pas complet */
    public static int parse(String hex, int old) {
        String s = hex.trim().replace("#", "");
        return s.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(s, 16) : old;
    }
}
