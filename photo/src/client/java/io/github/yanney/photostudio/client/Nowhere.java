package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;

/** Un pinceau sans peinture : ce qui dessine avec fait tout son travail, mais rien n'arrive dans l'image. */
final class Nowhere implements VertexConsumer {
    /** Un pinceau neuf à chaque fois : le jeu refuse d'en mélanger deux qui sont le même. */
    static final MultiBufferSource BRUSHES = type -> new Nowhere();

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
