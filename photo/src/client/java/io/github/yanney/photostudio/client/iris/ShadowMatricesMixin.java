package io.github.yanney.photostudio.client.iris;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.client.Hooks;
import net.irisshaders.iris.shadows.ShadowMatrices;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShadowMatrices.class, remap = false)
abstract class ShadowMatricesMixin {
    /** Les ombres sont vues depuis le soleil : le monde tourne devant lui dans l'autre sens. */
    @Inject(method = "createBaselineModelViewMatrix", at = @At("TAIL"))
    private static void photostudio$turn(PoseStack target, float angle, float path, float near, float far, CallbackInfo ci) {
        float turn = Hooks.sunTurn();
        if (turn != 0) target.mulPose(Axis.YP.rotationDegrees(-turn));
    }
}
