package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

/** Même un replay ouvert depuis le menu de Flashback retrouve les numéros du tournage. Une autre version de Flashback garde les siens. */
@Pseudo
@Mixin(targets = "com.moulberry.flashback.Flashback")
abstract class FlashbackMixin {
    private static Path photostudio$replay;

    @Inject(method = "openReplayWorld", at = @At("HEAD"), remap = false, require = 0)
    private static void photostudio$opening(Path replay, CallbackInfo ci) {
        photostudio$replay = replay;
    }

    /** Ici, le monde d'avant est fermé et celui du replay n'existe pas encore. */
    @Inject(method = "createReplayGameRules", at = @At("HEAD"), remap = false, require = 0)
    private static void photostudio$order(CallbackInfoReturnable<GameRules> cir) {
        if (photostudio$replay != null) Hooks.replayOpening(photostudio$replay);
        photostudio$replay = null;
    }
}
