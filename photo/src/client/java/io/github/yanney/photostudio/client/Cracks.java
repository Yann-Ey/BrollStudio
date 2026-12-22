package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.IntFunction;

/** Les fissures d'un bloc qu'on casse. Celles du jeu effacent la transparence, et feraient des trous dans un détourage. */
final class Cracks extends RenderStateShard {
    private static final TransparencyStateShard DARKEN = new TransparencyStateShard("photostudio_cracks", () -> {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.SRC_COLOR, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });
    private static final IntFunction<RenderType> TYPES = Util.memoize((Integer level) -> (RenderType) RenderType.create("photostudio_cracks", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder().setShaderState(RENDERTYPE_CRUMBLING_SHADER).setTextureState(new TextureStateShard(ResourceLocation.withDefaultNamespace("textures/block/destroy_stage_" + level + ".png"), false, false))
                    .setTransparencyState(DARKEN).setWriteMaskState(COLOR_WRITE).setLayeringState(POLYGON_OFFSET_LAYERING).createCompositeState(false)))::apply;

    private Cracks() {
        super("", () -> {}, () -> {});
    }

    /** @param level de 1 à 10 @param pose le coin du bloc */
    static VertexConsumer on(MultiBufferSource buffers, int level, PoseStack pose) {
        return new SheetedDecalTextureGenerator(buffers.getBuffer(TYPES.apply(Math.clamp(level - 1, 0, 9))), pose.last(), 1);
    }
}
