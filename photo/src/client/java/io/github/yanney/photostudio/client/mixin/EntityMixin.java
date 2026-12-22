package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class EntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void photostudio$glow(CallbackInfoReturnable<Integer> cir) {
        Integer color = Hooks.glow((Entity) (Object) this);
        if (color != null) cir.setReturnValue(color);
    }

    @Inject(method = "displayFireAnimation", at = @At("HEAD"), cancellable = true)
    private void photostudio$fire(CallbackInfoReturnable<Boolean> cir) {
        Boolean burning = Hooks.burning((Entity) (Object) this);
        if (burning != null) cir.setReturnValue(burning);
    }
}
