package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.BrollStudioClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /** Le monde est dessiné, l'interface pas encore. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
    private void brollstudio$capture(CallbackInfo ci) {
        if (BrollStudioClient.studio == null) return;
        BrollStudioClient.studio.director.capture();
        BrollStudioClient.studio.link.frame();
    }
}
