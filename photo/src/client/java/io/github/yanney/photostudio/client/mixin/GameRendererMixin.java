package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void photostudio$frame(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        Hooks.frame();
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void photostudio$before(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        Hooks.before(delta);
    }

    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void photostudio$fov(Camera camera, float partial, boolean useSetting, CallbackInfoReturnable<Double> cir) {
        double fov = Hooks.fov();
        if (fov > 0 && useSetting) cir.setReturnValue(fov);
    }

    /** Le monde est dessiné (shaders compris), l'interface pas encore. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", ordinal = 0, remap = false))
    private void photostudio$capture(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        if (renderLevel) Hooks.worldDrawn();
    }
}
