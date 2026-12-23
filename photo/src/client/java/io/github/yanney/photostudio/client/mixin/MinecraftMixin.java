package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void photostudio$glowing(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Hooks.glowing(entity)) cir.setReturnValue(true);
    }

    /** Dans un replay, Flashback remet l'écran ouvert à chaque message d'un mod : pour le studio, ce serait se fermer. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void photostudio$stays(Screen next, CallbackInfo ci) {
        if (Hooks.stays(next)) ci.cancel();
    }
}
