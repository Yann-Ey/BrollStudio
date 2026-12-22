package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.film.Shaders;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.ui.Canvas;
import io.github.yanney.photostudio.ui.Fair;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Montre une vue gardée dans un coin pendant qu'on travaille depuis une autre. Le monde est alors dessiné deux fois : on ne
 * le refait donc qu'après un changement.
 */
final class Monitor {
    /** Un shader lisse son image sur plusieurs passages, et le décor arrive morceau par morceau. */
    private static final int AGAIN = 3, PATIENCE = 20;
    private static final long GAP = 500, ALIVE = 1000;
    private static final int WIDE = 132;

    private final Minecraft mc = Minecraft.getInstance();
    private final Studio studio;
    private final Snap snap = new Snap();
    private String seen = "";
    private int left, tries;
    private long last;
    /** La place à l'écran, pour cliquer dessus. */
    private int x, y, w, h;

    Monitor(Studio studio) {
        this.studio = studio;
    }

    /** @return la vue montrée, ou {@code null} */
    PhotoScene.Shot shot() {
        int n = studio.settings.monitor;
        return n < 1 || n > studio.scene.shots.size() ? null : studio.scene.shots.get(n - 1);
    }

    /** @return vrai s'il faut redessiner cette vue maintenant */
    boolean due() {
        PhotoScene.Shot s = shot();
        if (s == null) return false;
        String now = studio.settings.monitor + " " + studio.history.version() + " " + studio.settings.size + " " + Shaders.current() + " " + mc.getWindow().getWidth() + " " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " " + s.pitch + " " + s.roll + " " + s.fov;
        long waited = System.currentTimeMillis() - last;
        if (!now.equals(seen)) {
            // Pendant un geste, la vue change à chaque image : on ne la suit que de loin.
            if (snap.taken() && waited < GAP) return false;
            seen = now;
            left = AGAIN;
            tries = 0;
        }
        if (left > 0) return waited >= GAP || left == AGAIN;
        return waited >= ALIVE && studio.scene.figures.stream().anyMatch(f -> f.alive && !f.hidden);
    }

    void draw(DeltaTracker delta) {
        mc.gameRenderer.renderLevel(delta);
        mc.levelRenderer.doEntityOutline();
        snap.take(studio.settings.aspect());
        mc.getMainRenderTarget().bindWrite(true);
        last = System.currentTimeMillis();
        if (mc.levelRenderer.hasRenderedAllSections() || ++tries > PATIENCE) left = Math.max(0, left - 1);
        else left = AGAIN - 1;
    }

    void show(Canvas c, GuiGraphics g, int from, int to, int bottom, boolean hover) {
        PhotoScene.Shot s = shot();
        w = h = 0;
        if (s == null || !snap.taken()) return;
        w = Math.min(WIDE, (to - from) / 3);
        h = (int) Math.round(w / studio.settings.aspect());
        x = from + 4;
        y = bottom - h - 4;
        c.fill(x - 2, y - 13, x + w + 2, y + h + 2, Fair.INK);
        c.fill(x - 1, y - 12, x + w + 1, y + h + 1, hover ? Fair.YELLOW : Fair.CREAM);
        c.text(Fair.fit(c, studio.shotName(studio.settings.monitor - 1), w - 4), x + 2, y - 10, Fair.INK);
        g.flush();
        snap.image(g, x, y, w, h);
    }

    boolean over(double mx, double my) {
        return w > 0 && mx >= x - 2 && mx < x + w + 2 && my >= y - 13 && my < y + h + 2;
    }

    void close() {
        snap.close();
        seen = "";
        w = h = 0;
    }
}
