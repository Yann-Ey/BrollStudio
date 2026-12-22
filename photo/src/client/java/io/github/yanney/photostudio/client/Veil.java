package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/** Change la couleur et la transparence de tout ce qu'un personnage dessine : corps, armure, objets et cape. */
record Veil(MultiBufferSource buffers, int tint, float opacity) implements MultiBufferSource {
    /** La transparence du jeu, mais sans l'intérieur du corps, qui se verrait à travers la peau. */
    private static final class Types extends RenderStateShard {
        static final Function<ResourceLocation, RenderType> CLEAR = Util.memoize(id -> RenderType.create("photostudio_veil", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true,
                RenderType.CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER).setTextureState(new TextureStateShard(id, false, false)).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true)));

        private Types() {
            super("", () -> {}, () -> {});
        }
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        // Les reflets d'enchantement et le pseudo gardent leur propre dessin.
        if (type.format() != DefaultVertexFormat.NEW_ENTITY) return buffers.getBuffer(type);
        return new Dyed(buffers.getBuffer(opacity < 1 ? clear(type) : type), tint, opacity);
    }

    private static RenderType clear(RenderType type) {
        if (!(type instanceof RenderType.CompositeRenderType made)) return type;
        ResourceLocation texture = made.state.textureState.cutoutTexture().orElse(null);
        String name = type.toString();
        if (texture == null || name.contains("eyes") || name.contains("swirl")) return type;
        return name.contains("emissive") ? RenderType.entityTranslucentEmissive(texture) : Types.CLEAR.apply(texture);
    }

    private record Dyed(VertexConsumer to, int tint, float opacity) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            to.setColor(r * (tint >> 16 & 255) / 255, g * (tint >> 8 & 255) / 255, b * (tint & 255) / 255, (int) (a * opacity));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}
