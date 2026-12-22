package io.github.yanney.photostudio.client.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import io.github.yanney.photostudio.client.Hooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Pose.class, remap = false)
abstract class PosableModelPoseMixin {
    @Shadow
    @Final
    private String poseName;

    @Inject(method = "isSuitable", at = @At("HEAD"), cancellable = true)
    private void photostudio$chosen(PosableState state, CallbackInfoReturnable<Boolean> cir) {
        Boolean fits = state.getEntity() == null ? null : Hooks.poseFits(state.getEntity(), poseName);
        if (fits != null) cir.setReturnValue(fits);
    }
}
