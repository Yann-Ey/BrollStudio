package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.model.Dyes;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Poses;
import net.minecraft.client.Camera;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

/** Ce que les mixins ont le droit de demander au studio. */
public final class Hooks {
    private static Limbs posed;

    private Hooks() {}

    private static Stage stage() {
        return PhotoStudioClient.stage;
    }

    private static Figure figure(Entity e) {
        // Les personnages du studio ont tous un numéro négatif : le test ne coûte rien aux autres.
        return e.getId() < 0 && stage() != null ? stage().cast.figure(e) : null;
    }

    /** Au tout début de chaque image. */
    public static void frame() {
        if (stage() != null && stage().open()) stage().frame();
    }

    public static PhotoScene.Shot camera() {
        return stage() != null && stage().open() ? stage().studio.scene.camera : null;
    }

    public static double fov() {
        return stage() != null && stage().open() ? stage().fov() : 0;
    }

    public static void view(Camera camera, Matrix4f view, Matrix4f projection) {
        if (stage() != null && stage().open()) stage().view.set(camera, view, projection);
    }

    public static void worldDrawn() {
        if (stage() != null && stage().open()) stage().worldDrawn();
    }

    public static boolean fogless() {
        return stage() != null && stage().fogless();
    }

    public static boolean frozen(Entity e) {
        Figure f = figure(e);
        return f != null && !f.alive;
    }

    /** @return {@code null} pour laisser le jeu décider */
    public static Boolean shown(Entity e) {
        return stage() == null || !stage().open() ? null : stage().shown(e, figure(e));
    }

    public static float partial(Entity e, float partial) {
        Figure f = figure(e);
        if (f == null || f.alive) return partial;
        float ticks = f.moment * 20;
        return ticks - (int) ticks;
    }

    public static boolean bright(Entity e) {
        Figure f = figure(e);
        return f != null && f.bright;
    }

    public static Boolean named(Entity e) {
        Figure f = figure(e);
        return f == null ? null : f.named;
    }

    /** Penche tout le personnage autour de ses pieds, dans son propre sens, et dessine les accessoires. */
    public static void draw(Entity e, PoseStack pose, MultiBufferSource buffers, int light) {
        Figure f = figure(e);
        if (f == null) return;
        boolean prop = f.isProp(), still = !(e instanceof LivingEntity);
        if (f.leanForward == 0 && f.leanSide == 0 && !still) return;
        float yaw = prop && f.facing ? Props.toward(f, stage().view.eye) : f.yaw;
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.ZP.rotationDegrees(f.leanSide));
        pose.mulPose(Axis.XP.rotationDegrees(f.leanForward));
        // La taille d'une créature passe par le jeu ; un bateau ou un bloc n'a pas ce réglage.
        if (still) pose.scale(f.scale, f.scale, f.scale);
        if (prop) stage().props.draw(f, pose, buffers, light);
        else pose.mulPose(Axis.YP.rotationDegrees(yaw));
    }

    public static boolean glowing(Entity e) {
        Figure f = figure(e);
        return f != null && f.glow > 0;
    }

    /** @return {@code null} pour laisser le jeu décider */
    public static Integer glow(Entity e) {
        Figure f = figure(e);
        return f == null || f.glow == 0 ? null : Dyes.color(f.glow - 1);
    }

    public static Boolean burning(Entity e) {
        Figure f = figure(e);
        return f == null ? null : f.burning;
    }

    public static boolean shadeless(Entity e) {
        Figure f = figure(e);
        return f != null && f.shadeless;
    }

    public static void pose(LivingEntity e, EntityModel<?> model, PoseStack pose) {
        posed = null;
        Figure f = figure(e);
        if (f == null) return;
        posed = new Limbs(model);
        posed.apply(f);
        if (stage().open()) stage().remember(f, posed, pose);
    }

    public static void restore() {
        if (posed != null) posed.restore();
        posed = null;
    }

    public static void elbow(LivingEntity e, boolean left, PoseStack pose) {
        if (posed != null && figure(e) != null) posed.elbow(left ? Poses.LEFT_ARM : Poses.RIGHT_ARM, pose);
    }

    public static void item(LivingEntity e, boolean left, PoseStack pose) {
        Figure f = figure(e);
        if (f == null) return;
        Limb l = f.limb(left ? Poses.LEFT_ITEM : Poses.RIGHT_ITEM);
        if (l.neutral()) return;
        if (l.hidden) {
            pose.scale(0, 0, 0);
            return;
        }
        pose.translate(l.px / 16, l.py / 16, l.pz / 16);
        pose.mulPose(new org.joml.Quaternionf().rotationZYX((float) Math.toRadians(l.rz), (float) Math.toRadians(l.ry), (float) Math.toRadians(l.rx)));
        pose.scale(l.scale, l.scale, l.scale);
    }
}
