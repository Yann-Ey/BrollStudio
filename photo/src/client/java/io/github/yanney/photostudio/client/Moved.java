package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** L'eau et la lave s'écrivent comme dans un morceau de monde : ici, chaque point suit en plus la place de l'accessoire. */
record Moved(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z) implements VertexConsumer {
    @Override
    public VertexConsumer addVertex(float vx, float vy, float vz) {
        to.addVertex(pose, vx + x, vy + y, vz + z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        to.setColor(r, g, b, a);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        to.setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        to.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float nx, float ny, float nz) {
        to.setNormal(pose, nx, ny, nz);
        return this;
    }
}
