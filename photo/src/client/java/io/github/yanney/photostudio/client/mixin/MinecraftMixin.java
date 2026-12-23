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

    /** Ici, le monde d'avant est fermé pour de bon, et le suivant n'existe pas encore. */
    @Inject(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnect()V", shift = At.Shift.AFTER))
    private void photostudio$between(CallbackInfo ci) {
        Hooks.worldOpening();
    }

    /** Dans un replay, les messages des mods rouvrent leurs menus, et Flashback remet après chacun l'écran d'avant : pour le studio, ce serait se fermer. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void photostudio$stays(Screen next, CallbackInfo ci) {
        if (Hooks.stays(next)) ci.cancel();
    }
}
