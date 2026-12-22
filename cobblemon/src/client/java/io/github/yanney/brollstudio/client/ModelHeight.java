package io.github.yanney.brollstudio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * La hauteur visible d'un Pokémon. Sa boîte de collision ne suffit pas : la tête de Rayquaza dépasse largement la sienne.
 * On dessine le modèle sans l'afficher, et on garde le point le plus haut.
 */
final class ModelHeight implements VertexConsumer {
    private static final Map<Entity, ModelHeight> KNOWN = new WeakHashMap<>();

    private float top;
    private int measuredAt = Integer.MIN_VALUE;

    static double of(Entity e, float partial) {
        ModelHeight known = KNOWN.computeIfAbsent(e, k -> new ModelHeight());
        if (known.measuredAt != e.tickCount) {
            known.measuredAt = e.tickCount;
            known.measure(e, partial);
        }
        // Le plafond écarte un effet ou une aile qui monterait très haut le temps d'une image.
        return Math.clamp(known.top, e.getBbHeight(), e.getBbHeight() * 3);
    }

    private <T extends Entity> void measure(T e, float partial) {
        EntityRenderer<? super T> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e);
        renderer.render(e, e.getViewYRot(partial), partial, new PoseStack(), type -> this, LightTexture.FULL_BRIGHT);
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        top = Math.max(top, y);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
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
