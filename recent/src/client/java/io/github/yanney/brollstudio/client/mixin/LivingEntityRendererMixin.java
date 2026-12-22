package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.CameraHooks;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    /** L'interface est cachée pendant un tournage, et les pseudos avec elle : on les rend aux acteurs si c'est demandé. */
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true)
    private void brollstudio$names(LivingEntity entity, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (CameraHooks.named(entity)) cir.setReturnValue(true);
    }
}
