package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.client.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** La force des reflets des objets enchantés. */
@Mixin(value = RenderSystem.class, remap = false)
abstract class RenderSystemMixin {
    @ModifyReturnValue(method = "getShaderGlintAlpha", at = @At("RETURN"))
    private static float photostudio$shine(float usual) {
        return Hooks.shine(usual);
    }
}
