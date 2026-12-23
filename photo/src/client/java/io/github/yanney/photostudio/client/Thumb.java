package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.model.Compare;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;

import java.nio.file.Path;

/**
 * Une image à la taille où les gens la verront sur YouTube, au pixel près : en grand sur l'accueil, en petit dans les
 * suggestions, avec la durée qui cache le coin en bas à droite.
 */
final class Thumb {
    private static final int GAP = 12, UNDER = 30, DARK = 0xFF0F0F0F, LINE = 0xFF3A3A3A, LIGHT_LINE = 0xFFD5D5D5;

    private final Minecraft mc = Minecraft.getInstance();
    private final Snap snap;

    Thumb(Snap snap) {
        this.snap = snap;
    }

    /** La place prise en bas de la vue, en pixels de l'interface. */
    int tall(double aspect) {
        return (int) Math.ceil((Compare.size(aspect, Compare.LARGE, Compare.LARGE[0])[1] + 2 * GAP + UNDER) / mc.getWindow().getGuiScale()) + 4;
    }

    int wide(double aspect) {
        return (int) Math.ceil((Compare.size(aspect, Compare.LARGE, Compare.LARGE[0])[0] + Compare.size(aspect, Compare.SMALL, Compare.SMALL[0])[0] + 3 * GAP) / mc.getWindow().getGuiScale()) + 4;
    }

    /** À partir d'ici, une unité est un pixel de l'écran. */
    private static void real(GuiGraphics g, float scale) {
        g.flush();
        g.pose().pushPose();
        g.pose().scale(1 / scale, 1 / scale, 1);
    }

    private static void usual(GuiGraphics g) {
        g.flush();
        g.pose().popPose();
    }

    /** Ce que voit la caméra. @param bottom le bas du cadre, comme les bords, en pixels de l'interface */
    void draw(GuiGraphics g, Font font, double aspect, int left, int right, int bottom) {
        float scale = (float) mc.getWindow().getGuiScale();
        int[] large = Compare.size(aspect, Compare.LARGE, Compare.LARGE[0]), small = Compare.size(aspect, Compare.SMALL, Compare.SMALL[0]);
        int total = large[0] + small[0] + 3 * GAP, x = (int) ((left + right) * scale / 2) - total / 2, y = (int) (bottom * scale) - large[1] - 2 * GAP - UNDER;
        real(g, scale);
        g.fill(x, y, x + total, y + large[1] + 2 * GAP + UNDER, DARK);
        x += GAP;
        for (int[] s : new int[][] {large, small}) {
            g.flush();
            snap.image(g, x, y + GAP, s[0], s[1], false);
            badge(g, font, x + s[0], y + GAP + s[1]);
            title(g, font, "", false, x, y + GAP + s[1] + 8, s[0]);
            x += s[0] + GAP;
        }
        usual(g);
    }

    /** Une image de l'album, sur la page de YouTube. Son cadre est en pixels de l'interface. */
    static Game.Shown card(GuiGraphics g, Font font, Gallery gallery, Path image, String title, boolean light, int x, int y, int w, int h) {
        float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
        int room = (int) (w * scale), px = (int) (x * scale), py = (int) (y * scale), bottom = (int) ((y + h) * scale);
        Gallery.Seen large = gallery.get(null, image, Math.min(room, Compare.LARGE[0]), Compare.LARGE[1]);
        if (large == null) return Game.Shown.SOON;
        if (large.id() == null) return Game.Shown.NEVER;
        Gallery.Seen small = gallery.get(null, image, Math.min(room, Compare.SMALL[0]), Compare.SMALL[1]);
        real(g, scale);
        // Les deux commencent au même bord, comme dans une colonne du site.
        int left = px + (room - large.width()) / 2;
        int under = one(g, font, large, title, light, left, py) + 2 * GAP;
        if (small != null && small.id() != null && under + small.height() + UNDER <= bottom) one(g, font, small, "", light, left, under);
        usual(g);
        return Game.Shown.YES;
    }

    /** @return le bas de ce qui est dessiné */
    private static int one(GuiGraphics g, Font font, Gallery.Seen s, String title, boolean light, int x, int y) {
        g.blit(s.id(), x, y, 0, 0, s.width(), s.height(), s.width(), s.height());
        badge(g, font, x + s.width(), y + s.height());
        return title(g, font, title, light, x, y + s.height() + 8, s.width());
    }

    /** Le titre sur deux lignes au plus, puis la ligne de la chaîne. Sans titre, sa place. */
    private static int title(GuiGraphics g, Font font, String title, boolean light, int x, int y, int w) {
        int line = light ? LIGHT_LINE : LINE;
        if (title.isBlank()) {
            g.fill(x, y, x + w * 9 / 10, y + 8, line);
            y += 14;
        } else {
            var lines = font.split(FormattedText.of(title), w / 2);
            y += 2;
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                g.pose().scale(2, 2, 1);
                g.drawString(font, lines.get(i), 0, 0, light ? DARK : 0xFFF1F1F1, false);
                g.pose().popPose();
                y += 21;
            }
            y += 2;
        }
        g.fill(x, y, x + w * 6 / 10, y + 6, line);
        return y + 6;
    }

    /** @param right le coin de l'image, avec {@code bottom} */
    private static void badge(GuiGraphics g, Font font, int right, int bottom) {
        String time = "24:35";
        int w = font.width(time) + 8;
        right -= 6;
        bottom -= 6;
        g.fill(right - w, bottom - 16, right, bottom, 0xCC000000);
        g.drawString(font, time, right - w + 4, bottom - 12, 0xFFFFFFFF, false);
    }
}
