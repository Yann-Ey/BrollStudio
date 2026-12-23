package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.RenderStateShard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Arrête les reflets des objets enchantés à l'instant choisi. */
@Mixin(RenderStateShard.class)
abstract class GlintMixin {
    @ModifyExpressionValue(method = "setupGlintTexturing", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;getMillis()J"))
    private static long photostudio$still(long now) {
        return Hooks.shineTime(now);
    }
}
