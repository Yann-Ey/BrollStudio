package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.film.Shaders;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.ui.Canvas;
import io.github.yanney.photostudio.ui.Fair;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Montre des vues gardées pendant qu'on travaille depuis une autre : une dans un coin, et une sur chaque écran posé dans
 * le monde. Le monde est alors dessiné une fois de plus : on ne refait donc une vue qu'après un changement, et jamais
 * deux dans la même image.
 */
final class Monitor {
    /** Un shader lisse son image sur plusieurs passages, et le décor arrive morceau par morceau. */
    private static final int AGAIN = 3, PATIENCE = 20;
    private static final long GAP = 500, ALIVE = 1000;
    private static final int WIDE = 132, ARROW = 14;
    /** Le tour de l'écran et sa demi-épaisseur, en blocs. */
    private static final float EDGE = .04f, DEEP = .03f;
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /** Une vue suivie. */
    private static final class Feed {
        final Snap snap = new Snap();
        final ResourceLocation id;
        String seen = "";
        int left, tries;
        long last;

        Feed(int n) {
            id = ResourceLocation.fromNamespaceAndPath("photostudio", "screen/" + n);
        }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final Studio studio;
    /** Par numéro de vue, à partir de 1. */
    private final Map<Integer, Feed> feeds = new TreeMap<>();
    /** La vue à refaire maintenant. */
    private int next;
    /** La place à l'écran, pour cliquer dessus. */
    private int x, y, w, h;

    Monitor(Studio studio) {
        this.studio = studio;
    }

    private PhotoScene.Shot shot(int n) {
        return n < 1 || n > studio.scene.shots.size() ? null : studio.scene.shots.get(n - 1);
    }

    /** @return la vue à refaire maintenant */
    PhotoScene.Shot shot() {
        return shot(next);
    }

    /** @return vrai s'il faut redessiner une vue maintenant */
    boolean due() {
        Set<Integer> wanted = new TreeSet<>();
        wanted.add(studio.settings.monitor);
        for (Figure f : studio.scene.figures) if (!f.hidden) wanted.add(f.watches());
        wanted.removeIf(n -> shot(n) == null);
        feeds.entrySet().removeIf(e -> {
            if (wanted.contains(e.getKey())) return false;
            forget(e.getValue());
            return true;
        });
        next = 0;
        for (int n : wanted) {
            Feed f = feeds.computeIfAbsent(n, Feed::new);
            // Celle qui attend depuis le plus longtemps passe d'abord.
            if (due(f, n) && (next == 0 || f.last < feeds.get(next).last)) next = n;
        }
        return next > 0;
    }

    private boolean due(Feed f, int n) {
        PhotoScene.Shot s = shot(n);
        String now = studio.history.version() + " " + studio.settings.size + " " + Shaders.current() + " " + mc.getWindow().getWidth() + " " + s.x + " " + s.y + " " + s.z + " " + s.yaw + " " + s.pitch + " " + s.roll + " " + s.fov;
        long waited = System.currentTimeMillis() - f.last;
        if (!now.equals(f.seen)) {
            // Pendant un geste, la vue change à chaque image : on ne la suit que de loin.
            if (f.snap.taken() && waited < GAP) return false;
            f.seen = now;
            f.left = AGAIN;
            f.tries = 0;
        }
        if (f.left > 0) return waited >= GAP || f.left == AGAIN;
        return waited >= ALIVE && studio.scene.figures.stream().anyMatch(o -> o.alive && !o.hidden);
    }

    void draw(DeltaTracker delta) {
        Feed f = feeds.get(next);
        mc.gameRenderer.renderLevel(delta);
        mc.levelRenderer.doEntityOutline();
        f.snap.take(studio.settings.aspect());
        mc.getTextureManager().register(f.id, f.snap);
        mc.getMainRenderTarget().bindWrite(true);
        f.last = System.currentTimeMillis();
        if (mc.levelRenderer.hasRenderedAllSections() || ++f.tries > PATIENCE) f.left = Math.max(0, f.left - 1);
        else f.left = AGAIN - 1;
    }

    private static int size(int[] free) {
        return Math.min(WIDE, (free[1] - free[0]) / 3);
    }

    /** La place que prend la vue du coin, 0 s'il n'y en a pas. @param free les bords de la vue */
    int wide(int[] free) {
        return shot(studio.settings.monitor) == null ? 0 : size(free) + 8;
    }

    int tall(int[] free) {
        return shot(studio.settings.monitor) == null ? 0 : (int) Math.round(size(free) / studio.settings.aspect()) + 22;
    }

    /** La vue du coin, avec de quoi passer à la précédente et à la suivante. */
    void show(Canvas c, GuiGraphics g, int[] free, int bottom, int mx, int my) {
        int n = studio.settings.monitor;
        Feed f = shot(n) == null ? null : feeds.get(n);
        w = h = 0;
        if (f == null || !f.snap.taken()) return;
        w = size(free);
        h = (int) Math.round(w / studio.settings.aspect());
        x = free[1] - w - 4;
        y = bottom - h - 4;
        boolean hover = over(mx, my), arrows = studio.scene.shots.size() > 1;
        int accent = 0xFF000000 | studio.settings.accent;
        c.fill(x - 1, y - 14, x + w + 1, y + h + 1, hover ? accent : 0xFF4A4256);
        c.fill(x, y - 13, x + w, y, 0xFF1B1722);
        Fair.centered(c, Fair.fit(c, studio.shotName(n - 1), w - 2 * ARROW - 4), x + w / 2, y - 10, 0xFFE9E4F0);
        if (arrows) {
            Fair.centered(c, "<", x + ARROW / 2, y - 10, hover && mx < x + ARROW && my < y ? accent : 0xFFE9E4F0);
            Fair.centered(c, ">", x + w - ARROW / 2, y - 10, hover && mx >= x + w - ARROW && my < y ? accent : 0xFFE9E4F0);
        }
        g.flush();
        f.snap.image(g, x, y, w, h, false);
    }

    /** Un écran posé dans le monde : un bloc de haut, à la forme de la photo. */
    void screen(Figure figure, PoseStack pose, MultiBufferSource buffers, int light) {
        float half = (float) studio.settings.aspect() / 2;
        VertexConsumer dark = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        PoseStack.Pose p = pose.last();
        float l = -half - EDGE, r = half + EDGE, b = 0, t = 1 + 2 * EDGE;
        int color = 0xFF17171B;
        face(dark, p, light, color, new float[] {l, b, DEEP, r, b, DEEP, r, t, DEEP, l, t, DEEP});
        face(dark, p, light, color, new float[] {r, b, -DEEP, l, b, -DEEP, l, t, -DEEP, r, t, -DEEP});
        face(dark, p, light, color, new float[] {l, b, -DEEP, l, b, DEEP, l, t, DEEP, l, t, -DEEP});
        face(dark, p, light, color, new float[] {r, b, DEEP, r, b, -DEEP, r, t, -DEEP, r, t, DEEP});
        face(dark, p, light, color, new float[] {l, t, DEEP, r, t, DEEP, r, t, -DEEP, l, t, -DEEP});
        face(dark, p, light, color, new float[] {l, b, -DEEP, r, b, -DEEP, r, b, DEEP, l, b, DEEP});
        Feed f = feeds.get(figure.watches());
        if (f == null || !f.snap.taken()) return;
        float[] uv = f.snap.crop();
        VertexConsumer to = buffers.getBuffer(RenderType.entityCutoutNoCull(f.id));
        float z = DEEP + .003f;
        corner(to, p, -half, EDGE, z, uv[0], uv[3], -1, light);
        corner(to, p, half, EDGE, z, uv[2], uv[3], -1, light);
        corner(to, p, half, 1 + EDGE, z, uv[2], uv[1], -1, light);
        corner(to, p, -half, 1 + EDGE, z, uv[0], uv[1], -1, light);
    }

    private static void face(VertexConsumer to, PoseStack.Pose p, int light, int color, float[] at) {
        for (int i = 0; i < 4; i++) corner(to, p, at[i * 3], at[i * 3 + 1], at[i * 3 + 2], .5f, .5f, color, light);
    }

    private static void corner(VertexConsumer to, PoseStack.Pose p, float x, float y, float z, float u, float v, int color, int light) {
        // La normale vers le haut : l'image garde la même lumière quel que soit le sens de l'écran.
        to.addVertex(p, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
    }

    boolean over(double mx, double my) {
        return w > 0 && mx >= x - 2 && mx < x + w + 2 && my >= y - 13 && my < y + h + 2;
    }

    /** Un clic sur la vue du coin : ses flèches en changent, le reste s'y place. */
    void press(double mx, double my) {
        int count = studio.scene.shots.size(), step = my >= y || count < 2 ? 0 : mx < x + ARROW ? -1 : mx >= x + w - ARROW ? 1 : 0;
        if (step == 0) studio.view(studio.settings.monitor - 1);
        else studio.settings.monitor = Math.floorMod(studio.settings.monitor - 1 + step, count) + 1;
    }

    private void forget(Feed f) {
        mc.getTextureManager().release(f.id);
        f.snap.close();
    }

    void close() {
        feeds.values().forEach(this::forget);
        feeds.clear();
        next = w = h = 0;
    }
}
