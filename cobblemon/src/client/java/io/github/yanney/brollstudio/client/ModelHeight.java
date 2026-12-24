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

    /** Une demi-seconde. */
    private static final int PLAYING = 10;

    private float top;
    private int measuredAt = -1;

    static double of(Entity e, float partial) {
        // Un monde qui vient de s'ouvrir fait ses premiers ticks avant sa première image : sans caméra, le jeu ne peut rien dessiner.
        if (Minecraft.getInstance().getEntityRenderDispatcher().camera == null) return e.getBbHeight();
        ModelHeight known = KNOWN.computeIfAbsent(e, k -> new ModelHeight());
        // Pendant la partie, redessiner chaque Pokémon à chaque tick se payait en images par seconde. Un acteur, lui, est filmé.
        int age = e.tickCount - known.measuredAt;
        if (known.measuredAt < 0 || age < 0 || age >= (e.getId() < 0 ? 1 : PLAYING)) {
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
