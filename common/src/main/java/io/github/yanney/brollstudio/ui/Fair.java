package io.github.yanney.brollstudio.ui;

/** Du texte lisible sur n'importe quel décor, partagé par les mods. */
public final class Fair {
    public static final int INK = 0xFF180F0A, CREAM = 0xFFFFF6E0, YELLOW = 0xFFFFE27A;

    private Fair() {}

    public static void outlined(Canvas c, String s, int x, int y, int color) {
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) c.text(s, x + dx, y + dy, INK);
        c.text(s, x, y, color);
    }

    public static void centered(Canvas c, String s, int cx, int y, int color) {
        outlined(c, s, cx - c.textWidth(s) / 2, y, color);
    }

    public static String fit(Canvas c, String s, int w) {
        if (c.textWidth(s) <= w) return s;
        while (!s.isEmpty() && c.textWidth(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
}
