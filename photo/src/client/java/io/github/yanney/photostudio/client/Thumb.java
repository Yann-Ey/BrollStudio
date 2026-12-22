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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;

/**
 * La vue à la taille où les gens la verront sur YouTube, au pixel près : en grand sur l'accueil, en petit dans les
 * suggestions, avec la durée qui cache le coin en bas à droite.
 */
final class Thumb {
    /** Largeurs sur YouTube, en pixels de l'écran. */
    private static final int[] SIZES = {360, 168};
    private static final int GAP = 12, BACK = 0xFF0F0F0F, LINE = 0xFF3A3A3A;

    private final Minecraft mc = Minecraft.getInstance();
    private int texture = -1, width, height;
    private float u0, v0, u1, v1;
    private double aspect;

    void take(double aspect) {
        this.aspect = aspect;
        RenderTarget main = mc.getMainRenderTarget();
        if (texture < 0) texture = GlStateManager._genTexture();
        RenderSystem.bindTexture(texture);
        if (width != main.width || height != main.height) {
            width = main.width;
            height = main.height;
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, width, height, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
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
            image(g, x, y + GAP, w, h);
            badge(g, font, x + w - 6, y + GAP + h - 6);
            // La place du titre.
            g.fill(x, y + GAP + h + 8, x + w * 9 / 10, y + GAP + h + 16, LINE);
            g.fill(x, y + GAP + h + 22, x + w * 6 / 10, y + GAP + h + 28, LINE);
            x += w + GAP;
        }
        g.flush();
        g.pose().popPose();
    }

    private void image(GuiGraphics g, int x, int y, int w, int h) {
        RenderSystem.setShaderTexture(0, texture);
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

    private static void badge(GuiGraphics g, Font font, int right, int bottom) {
        String time = "24:35";
        int w = font.width(time) + 8;
        g.fill(right - w, bottom - 16, right, bottom, 0xCC000000);
        g.drawString(font, time, right - w + 4, bottom - 12, 0xFFFFFFFF, false);
    }

    void close() {
        if (texture >= 0) GlStateManager._deleteTexture(texture);
        texture = -1;
        width = height = 0;
    }
}
