package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.yanney.photostudio.model.Framing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;

/** Une copie de ce que le jeu vient de dessiner, à remontrer en petit ou sur un écran du monde. */
final class Snap extends AbstractTexture {
    private final Minecraft mc = Minecraft.getInstance();
    private int texture = -1, width, height;
    private float u0, v0, u1, v1;

    boolean taken() {
        return texture >= 0;
    }

    void take(double aspect) {
        RenderTarget main = mc.getMainRenderTarget();
        if (texture < 0) texture = GlStateManager._genTexture();
        RenderSystem.bindTexture(texture);
        if (width != main.width || height != main.height) {
            // Sans transparence : le jeu en laisse dans le ciel, qui serait troué sur un écran du monde.
            width = main.width;
            height = main.height;
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGB8, width, height, 0, GL11C.GL_RGB, GL11C.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
            // Sans images intermédiaires, une réduction aussi forte scintillerait : YouTube, lui, réduit proprement.
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
        }
        int old = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GL11C.glCopyTexSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, old);
        GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
        int[] f = Framing.frame(width, height, aspect);
        u0 = (float) f[0] / width;
        u1 = (float) (f[0] + f[2]) / width;
        // La carte graphique range la ligne du bas en premier.
        v1 = 1 - (float) (f[1] + f[3]) / height;
        v0 = 1 - (float) f[1] / height;
    }

    /** @param sharp pour une image à peine réduite, que les images intermédiaires rendraient floue */
    void image(GuiGraphics g, int x, int y, int w, int h, boolean sharp) {
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.bindTexture(texture);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, sharp ? GL11C.GL_LINEAR : GL11C.GL_LINEAR_MIPMAP_LINEAR);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        Matrix4f m = g.pose().last().pose();
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, x, y, 0).setUv(u0, v0);
        b.addVertex(m, x, y + h, 0).setUv(u0, v1);
        b.addVertex(m, x + w, y + h, 0).setUv(u1, v1);
        b.addVertex(m, x + w, y, 0).setUv(u1, v0);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.enableBlend();
    }

    /** @return gauche, haut, droite et bas de la photo dans l'image */
    float[] crop() {
        return new float[] {u0, v0, u1, v1};
    }

    // Pour le jeu, c'est une image comme une autre. Sa taille et ses filtres sont déjà réglés.

    @Override
    public int getId() {
        return texture;
    }

    @Override
    public void load(ResourceManager manager) {}

    @Override
    public void setFilter(boolean blur, boolean mipmap) {}

    @Override
    public void releaseId() {}

    @Override
    public void close() {
        if (texture >= 0) GlStateManager._deleteTexture(texture);
        texture = -1;
        width = height = 0;
    }
}
