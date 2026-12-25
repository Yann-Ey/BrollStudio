package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.BrollStudioClient;
import io.github.yanney.brollstudio.client.CameraHooks;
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
    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void brollstudio$fov(Camera camera, float partial, boolean useSetting, CallbackInfoReturnable<Double> cir) {
        var pose = CameraHooks.current();
        if (pose != null && useSetting) cir.setReturnValue(pose.fov());
    }

    /** Le monde est dessiné (shaders compris), l'interface pas encore. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", ordinal = 0, remap = false))
    private void brollstudio$capture(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        if (!renderLevel || BrollStudioClient.studio == null) return;
        BrollStudioClient.studio.director.capture();
        BrollStudioClient.studio.link.frame();
    }
}
