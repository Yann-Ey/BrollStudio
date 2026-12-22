package io.github.yanney.photostudio.client.iris;

import io.github.yanney.photostudio.client.Hooks;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Pour les shaders qui demandent la place du soleil à Iris. */
@Mixin(value = CelestialUniforms.class, remap = false)
abstract class CelestialUniformsMixin {
    @ModifyConstant(method = {"getCelestialPosition", "getCelestialPositionInWorldSpace"}, constant = @Constant(floatValue = -90))
    private float photostudio$turn(float quarter) {
        return quarter + Hooks.sunTurn();
    }
}
