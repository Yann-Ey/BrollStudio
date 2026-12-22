package io.github.yanney.brollstudio.ui;

/** La direction artistique « fête foraine » commune à tous les mods : bois, store rayé, papier punaisé. Même planche d'images. */
public final class Fair {
    public static final int INK = 0xFF180F0A, CREAM = 0xFFFFF6E0, YELLOW = 0xFFFFE27A, RED = 0xFFFF6A5A;
    public static final int PAPER = 0xFFEFE0BB, PAPER_DARK = 0xFFE6D3A6, PAPER_OFF = 0xFFBFAA82, PAPER_INK = 0xFF5B3A22, PAPER_VALUE = 0xFFA83226, PAPER_DONE = 0xFF3C7A34;
    /** La couleur du mod, la même que CLOTH dans tools/art/fairground.py. */
    public static final int CLOTH = 0xFFB8452F;
    private static final int SHADOW = 0x5A000000;

    private Fair() {}

    static int shade(int color, float f) {
        int r = Math.min(255, (int) ((color >> 16 & 0xFF) * f)), g = Math.min(255, (int) ((color >> 8 & 0xFF) * f)), b = Math.min(255, (int) ((color & 0xFF) * f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static void board(Canvas c, int x, int y, int w, int h, boolean dark) {
        for (int dy = 0; dy < h; dy += 64) for (int dx = 0; dx < w; dx += 64) {
            int ox = dx == 0 ? 1 : 0, oy = dy == 0 ? 1 : 0;
            c.sheet(x + dx + ox, y + dy + oy, (dark ? 64 : 0) + ox, oy, Math.min(64, w - dx) - ox, Math.min(64, h - dy) - oy);
        }
        c.fill(x + 1, y, x + w - 1, y + 1, INK);
        c.fill(x + 1, y + h - 1, x + w - 1, y + h, INK);
        c.fill(x, y + 1, x + 1, y + h - 1, INK);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, INK);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, dark ? 0xFF7A5534 : 0xFF9A6C42);
        c.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xFF3A2516);
    }

    public static void shadow(Canvas c, int x, int y, int w, int h) {
        c.fill(x + 2, y + 3, x + w + 2, y + h + 3, SHADOW);
    }

    static void awning(Canvas c, int x, int y, int stripes) {
        for (int i = 0; i < stripes; i++) c.sheet(x + i * 18, y, i % 2 == 0 ? 128 : 148, 0, 18, 26);
        c.fill(x - 1, y, x, y + 20, INK);
        c.fill(x + stripes * 18, y, x + stripes * 18 + 1, y + 20, INK);
    }

    public static void paper(Canvas c, int x, int y, int w, int h, int color) {
        c.fill(x + 1, y + 2, x + w + 1, y + h + 2, SHADOW);
        c.fill(x, y, x + w, y + h, INK);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        c.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, shade(color, .84f));
    }

    static void pin(Canvas c, int x, int y, int color) {
        c.fill(x, y, x + 4, y + 4, INK);
        c.fill(x, y, x + 3, y + 3, color);
        c.fill(x, y, x + 1, y + 1, CREAM);
    }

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
