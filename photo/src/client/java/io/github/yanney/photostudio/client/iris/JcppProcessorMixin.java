package io.github.yanney.photostudio.client.iris;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.yanney.photostudio.model.SunCode;
import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = JcppProcessor.class, remap = false)
abstract class JcppProcessorMixin {
    @ModifyReturnValue(method = "glslPreprocessSource", at = @At("RETURN"))
    private static String photostudio$sun(String source) {
        return SunCode.turn(source);
    }
}
