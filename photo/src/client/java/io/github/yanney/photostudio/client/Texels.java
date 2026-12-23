package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Ce que contient une image de la carte graphique. */
record Texels(int width, int height, ByteBuffer pixels) implements AutoCloseable {
    /** Relit une image déjà donnée au jeu. @return {@code null} si elle est vide */
    static Texels read(ResourceLocation id) {
        RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(id).getId());
        int w = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_WIDTH), h = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_HEIGHT);
        if (w <= 0 || h <= 0) return null;
        ByteBuffer to = MemoryUtil.memAlloc(w * h * 4);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glPixelStorei(GL12C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glGetTexImage(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, to);
        return new Texels(w, h, to);
    }

    /** La couleur d'un point, transparence comprise. */
    int at(int x, int y) {
        int c = pixels.getInt((y * width + x) * 4);
        // Lu dans l'ordre rouge, vert, bleu, transparence.
        return c & 0xFF00FF00 | c >> 16 & 255 | (c & 255) << 16;
    }

    @Override
    public void close() {
        MemoryUtil.memFree(pixels);
    }
}
