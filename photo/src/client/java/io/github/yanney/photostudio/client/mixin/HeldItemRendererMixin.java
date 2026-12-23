package io.github.yanney.photostudio.client.mixin;

import com.cobblemon.mod.common.client.render.item.HeldItemRenderer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** L'objet tenu par un Pokémon se déplace et se tourne comme celui d'un joueur. */
@Mixin(HeldItemRenderer.class)
abstract class HeldItemRendererMixin {
    @Inject(method = "renderAtLocator", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V"))
    private void photostudio$hold(ItemStack stack, PosableState state, LivingEntity entity, PoseStack pose, MultiBufferSource buffers, int light, int seed, boolean left, String place, CallbackInfo ci) {
        if (entity != null) Hooks.item(entity, false, pose);
    }
}
