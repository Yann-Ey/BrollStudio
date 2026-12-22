package io.github.yanney.photostudio.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dessine les objets apportés par le joueur, partout où le jeu dessine un objet. */
@Mixin(ItemRenderer.class)
abstract class ItemRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void photostudio$trinket(ItemStack stack, ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (Hooks.trinket(stack, how, left, pose, buffers, light, overlay, model)) ci.cancel();
    }
}
