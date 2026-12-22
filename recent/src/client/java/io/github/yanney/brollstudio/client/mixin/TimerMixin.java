package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.BrollStudioClient;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pendant un plan, c'est le film qui décide du temps qui passe, pas l'horloge. */
@Mixin(DeltaTracker.Timer.class)
abstract class TimerMixin {
    @Shadow private float deltaTicks;
    @Shadow private float deltaTickResidual;
    @Shadow private long lastMs;

    @Inject(method = "advanceGameTime", at = @At("HEAD"), cancellable = true)
    private void brollstudio$filmTime(long now, CallbackInfoReturnable<Integer> cir) {
        var studio = BrollStudioClient.studio;
        if (studio == null || !studio.director.ownsTime()) return;
        int ticks = studio.director.advance();
        lastMs = now;
        deltaTicks = studio.director.delta();
        deltaTickResidual = studio.director.partial();
        cir.setReturnValue(ticks);
    }
}
