package io.github.yanney.photostudio.client.iris;

import io.github.yanney.photostudio.client.Hooks;
import io.github.yanney.photostudio.model.SunCode;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.uniforms.CommonUniforms;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CommonUniforms.class, remap = false)
abstract class CommonUniformsMixin {
    @Inject(method = "addNonDynamicUniforms", at = @At("TAIL"))
    private static void photostudio$sun(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) UniformHolder uniforms) {
        uniforms.uniform2f(UniformUpdateFrequency.PER_FRAME, SunCode.TURN, () -> {
            double turn = Math.toRadians(Hooks.sunTurn());
            return new Vector2f((float) Math.cos(turn), (float) Math.sin(turn));
        });
    }
}
