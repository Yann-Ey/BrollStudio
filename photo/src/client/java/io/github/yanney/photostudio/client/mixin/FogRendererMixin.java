package io.github.yanney.photostudio.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    /** Sans le ciel, le brouillard laisserait sur les montagnes une couleur de ciel impossible à retirer. */
    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void photostudio$clear(CallbackInfo ci) {
        if (!Hooks.fogless()) return;
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
    }
}
