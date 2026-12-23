package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
abstract class SoundManagerMixin {
    /** Une attaque rejouée d'un coup ferait tous ses bruits en même temps. */
    @Inject(method = {"play", "playDelayed"}, at = @At("HEAD"), cancellable = true)
    private void photostudio$hush(CallbackInfo ci) {
        if (Hooks.replaying()) ci.cancel();
    }
}
