package io.github.yanney.photostudio.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * La vue à la taille où les gens la verront sur YouTube, au pixel près : en grand sur l'accueil, en petit dans les
 * suggestions, avec la durée qui cache le coin en bas à droite.
 */
final class Thumb {
    /** Largeurs sur YouTube, en pixels de l'écran. */
    private static final int[] SIZES = {360, 168};
    private static final int GAP = 12, BACK = 0xFF0F0F0F, LINE = 0xFF3A3A3A;

    private final Minecraft mc = Minecraft.getInstance();
    private final Snap snap = new Snap();
    private double aspect;

    void take(double aspect) {
        this.aspect = aspect;
        snap.take(aspect);
    }

    /** @param bottom le bas du cadre, comme les bords, en pixels de l'interface */
    void draw(GuiGraphics g, Font font, int left, int right, int bottom) {
        float scale = (float) mc.getWindow().getGuiScale();
        g.flush();
        g.pose().pushPose();
        // À partir d'ici, une unité est un pixel de l'écran.
        g.pose().scale(1 / scale, 1 / scale, 1);
        int total = GAP;
        for (int w : SIZES) total += w + GAP;
        int tall = (int) Math.round(SIZES[0] / aspect), x = (int) ((left + right) * scale / 2) - total / 2, y = (int) (bottom * scale) - tall - 2 * GAP - 30;
        g.fill(x, y, x + total, y + tall + 2 * GAP + 30, BACK);
        x += GAP;
        for (int w : SIZES) {
            int h = (int) Math.round(w / aspect);
            g.flush();
            snap.image(g, x, y + GAP, w, h);
            badge(g, font, x + w - 6, y + GAP + h - 6);
            // La place du titre.
            g.fill(x, y + GAP + h + 8, x + w * 9 / 10, y + GAP + h + 16, LINE);
            g.fill(x, y + GAP + h + 22, x + w * 6 / 10, y + GAP + h + 28, LINE);
            x += w + GAP;
        }
        g.flush();
        g.pose().popPose();
    }

    private static void badge(GuiGraphics g, Font font, int right, int bottom) {
        String time = "24:35";
        int w = font.width(time) + 8;
        g.fill(right - w, bottom - 16, right, bottom, 0xCC000000);
        g.drawString(font, time, right - w + 4, bottom - 12, 0xFFFFFFFF, false);
    }

    void close() {
        snap.close();
    }
}
