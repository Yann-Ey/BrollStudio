package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.math.Vec;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Pixels;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;

/** Ce qu'on verrait de quelques personnages depuis une autre caméra. À n'utiliser qu'entre deux images du jeu. */
final class Sight implements Fit.Eye {
    /** Assez fin pour cadrer à quelques pixels près en 4K. */
    private static final int WIDTH = 960;
    private static final float NEAR = .05f, FAR = 1024;
    /** La caméra n'est pas un point : elle verrait à travers le mur qu'elle touche. Plus petit pour un petit sujet, filmé au ras du sol. */
    private static final double THICK = .1, THIN = .04;

    private final Minecraft mc = Minecraft.getInstance();
    private final Stage stage;
    private final List<Figure> who;
    private final double aspect;
    private final AABB around;

    Sight(Stage stage, List<Figure> who) {
        this.stage = stage;
        this.who = who;
        aspect = stage.studio.settings.aspect();
        AABB all = null;
        for (Figure f : who) {
            Entity e = stage.cast.entity(f);
            AABB box = e == null ? new AABB(f.x, f.y, f.z, f.x, f.y + f.scale, f.z) : e.getBoundingBox();
            all = all == null ? box : all.minmax(box);
        }
        around = all;
    }

    @Override
    public float[] see(PhotoScene.Shot from) {
        View view = stage.view;
        Matrix4f oldView = new Matrix4f(view.view), oldProjection = new Matrix4f(view.projection);
        Vec3 oldEye = view.eye;
        int w = aspect >= 1 ? WIDTH : (int) Math.round(WIDTH * aspect), h = (int) Math.round(w / aspect);
        ByteBuffer image = null;
        try {
            view.eye = new Vec3(from.x, from.y, from.z);
            double half = Math.tan(Math.toRadians(from.fov) / 2) * Fit.WIDE;
            view.set(new Matrix4f().rotation(from.turn().conjugate()), new Matrix4f().perspective((float) (2 * Math.atan(half)), (float) aspect, NEAR, FAR));
            image = Apart.draw(stage, who, List.of(), w, h, null);
            float[] box = Pixels.bounds(image, w, h);
            if (box == null) return null;
            // L'image est plus large que la photo, pour voir aussi ce qui en dépasse.
            for (int i = 0; i < 4; i++) box[i] = (float) ((box[i] - .5) * Fit.WIDE + .5);
            return box;
        } catch (RuntimeException e) {
            // Un autre mod peut refuser de dessiner l'un d'eux hors du monde : la photo se cadre alors d'après leur taille.
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Cadrage impossible à mesurer", e);
            return null;
        } finally {
            if (image != null) MemoryUtil.memFree(image);
            view.eye = oldEye;
            view.set(oldView, oldProjection);
        }
    }

    @Override
    public double free(Vec from, Vec to) {
        double free = 1, thick = Math.clamp(size() * .15, THIN, THICK);
        for (int i = 0; i < 8; i++) {
            Vec3 off = new Vec3((i & 1) * 2 - 1, (i >> 1 & 1) * 2 - 1, (i >> 2 & 1) * 2 - 1).scale(thick);
            Vec3 a = new Vec3(from.x(), from.y(), from.z()).add(off), b = new Vec3(to.x(), to.y(), to.z()).add(off);
            BlockHitResult hit = mc.level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            // Un personnage à moitié dans un bloc : ce rayon-là ne dit rien.
            if (hit.getType() != HitResult.Type.MISS && !hit.isInside()) free = Math.min(free, hit.getLocation().distanceTo(a) / b.distanceTo(a));
        }
        return free;
    }

    @Override
    public Vec middle() {
        Vec3 c = around.getCenter();
        return new Vec(c.x, c.y, c.z);
    }

    @Override
    public double size() {
        return Math.max(.3, new Vec(around.getXsize(), around.getYsize(), around.getZsize()).length() / 2);
    }
}
