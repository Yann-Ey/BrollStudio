package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.yanney.photostudio.model.Figure;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;

/** Dessine des personnages seuls, sur du vide, puis lit l'image sur la carte graphique. */
final class Apart {
    private Apart() {}

    /**
     * Les personnages vus de {@link Stage#view}, au même endroit que dans le monde.
     * @param behind ce qui peut les cacher, ou {@code null}
     * @return l'image, à libérer avec {@link MemoryUtil#memFree}
     */
    static ByteBuffer draw(Stage stage, List<Figure> who, int width, int height, RenderTarget behind) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        var dispatcher = mc.getEntityRenderDispatcher();
        var modelView = RenderSystem.getModelViewStack();
        var buffers = mc.renderBuffers().bufferSource();
        RenderSystem.backupProjectionMatrix();
        modelView.pushMatrix();
        stage.aside = true;
        try {
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            if (behind != null) target.copyDepthFrom(behind);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f(stage.view.projection), VertexSorting.DISTANCE_TO_ORIGIN);
            modelView.identity().mul(stage.view.view);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            if (mc.level.effects().constantAmbientLight()) {
                Lighting.setupNetherLevel();
            } else {
                Lighting.setupLevel();
                Hooks.lamps();
            }
            dispatcher.setRenderShadow(false);
            for (Figure f : who) {
                Entity e = stage.cast.entity(f);
                if (e == null) continue;
                dispatcher.render(e, f.x - stage.view.eye.x, f.y - stage.view.eye.y, f.z - stage.view.eye.z, f.yaw, 1, new PoseStack(), buffers, dispatcher.getPackedLightCoords(e, 1));
            }
            buffers.endBatch();
            return read(target);
        } finally {
            stage.aside = false;
            dispatcher.setRenderShadow(true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    static ByteBuffer read(RenderTarget from) {
        return read(from, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE);
    }

    static ByteBuffer read(RenderTarget from, int format, int type) {
        ByteBuffer buffer = MemoryUtil.memAlloc(from.width * from.height * 4);
        int old = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glPixelStorei(GL12C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glReadPixels(0, 0, from.width, from.height, format, type, buffer);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, old);
        return buffer;
    }
}
