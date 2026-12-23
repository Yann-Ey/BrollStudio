package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;

/** Même un replay ouvert depuis le menu de Flashback retrouve les numéros du tournage. Une autre version de Flashback garde les siens. */
@Pseudo
@Mixin(targets = "com.moulberry.flashback.Flashback")
abstract class FlashbackMixin {
    @Inject(method = "openReplayWorld", at = @At("HEAD"), remap = false, require = 0)
    private static void photostudio$opening(Path replay, CallbackInfo ci) {
        Hooks.replayOpening(replay);
    }

    @Inject(method = "openReplayWorld", at = @At("RETURN"), remap = false, require = 0)
    private static void photostudio$opened(Path replay, CallbackInfo ci) {
        Hooks.replayOpening(null);
    }
}
