package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/** Un personnage en feu dont les flammes sont arrêtées sur une image. */
public final class Flames {
    private static final ResourceLocation[] FILES = {ResourceLocation.withDefaultNamespace("textures/block/fire_0.png"), ResourceLocation.withDefaultNamespace("textures/block/fire_1.png")};
    private static final int LIGHT = 240;
    /** Chaque rangée de flammes est un peu plus haute, plus proche et plus étroite que celle d'en dessous. */
    private static final float ROW = .45f, NEARER = .03f, NARROWER = .9f;

    private Flames() {}

    public static void draw(PoseStack pose, MultiBufferSource buffers, Entity e, Quaternionf turn, int step) {
        float size = e.getBbWidth() * 1.4f;
        if (size <= 0) return;
        pose.pushPose();
        pose.scale(size, size, size);
        pose.mulPose(turn);
        float left = e.getBbHeight() / size, half = .5f, up = 0, near = 0;
        pose.translate(0, 0, .3f - (int) left * .02f);
        for (int row = 0; left > 0; row++) {
            // L'image du jeu est une bande : toutes les étapes l'une sous l'autre.
            var sprite = (row % 2 == 0 ? ModelBakery.FIRE_0 : ModelBakery.FIRE_1).sprite();
            int steps = Math.max(1, (int) sprite.contents().getUniqueFrames().count());
            float v0 = (float) (step % steps) / steps, v1 = v0 + 1f / steps, u0 = row / 2 % 2 == 0 ? 1 : 0, u1 = 1 - u0;
            VertexConsumer to = buffers.getBuffer(RenderType.entityCutoutNoCull(FILES[row % 2]));
            corner(pose, to, -half, -up, near, u1, v1);
            corner(pose, to, half, -up, near, u0, v1);
            corner(pose, to, half, 1.4f - up, near, u0, v0);
            corner(pose, to, -half, 1.4f - up, near, u1, v0);
            left -= ROW;
            up -= ROW;
            half *= NARROWER;
            near -= NEARER;
        }
        pose.popPose();
    }

    private static void corner(PoseStack pose, VertexConsumer to, float x, float y, float z, float u, float v) {
        to.addVertex(pose.last(), x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT).setNormal(pose.last(), 0, 1, 0);
    }
}
