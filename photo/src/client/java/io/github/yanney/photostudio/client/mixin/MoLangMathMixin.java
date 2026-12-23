package io.github.yanney.photostudio.client.mixin;

import com.bedrockk.molang.runtime.MoLangMath;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yanney.photostudio.client.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MoLangMath.class, remap = false)
abstract class MoLangMathMixin {
    /** Les formules des particules tirent aussi au hasard. */
    @WrapOperation(method = {"random", "randomInt"}, at = @At(value = "INVOKE", target = "Ljava/lang/Math;random()D"))
    private static double photostudio$chance(Operation<Double> usual) {
        var dice = Hooks.dice();
        return dice == null ? usual.call() : dice.nextDouble();
    }
}
