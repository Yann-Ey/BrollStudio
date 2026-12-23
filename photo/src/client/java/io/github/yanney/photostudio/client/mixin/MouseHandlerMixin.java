package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    /** Le jeu ferme l'écran ouvert quand il reprend la souris, et Flashback la lui rend dès que son montage se cache. */
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void photostudio$free(CallbackInfo ci) {
        if (Hooks.pointing()) ci.cancel();
    }
}
