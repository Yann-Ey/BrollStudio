package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ElytraModel.class)
abstract class ElytraModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void photostudio$wings(LivingEntity entity, float f, float g, float h, float i, float j, CallbackInfo ci) {
        Hooks.wings(entity, (ElytraModel<?>) (Object) this);
    }
}
