package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.BrollStudioClient;
import io.github.yanney.brollstudio.moment.Kind;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La notification d'un succès n'est créée qu'au moment où il est obtenu, jamais en rejoignant la partie. */
@Mixin(AdvancementToast.class)
abstract class AdvancementToastMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void brollstudio$mark(AdvancementHolder advancement, CallbackInfo ci) {
        advancement.value().display().ifPresent(d -> BrollStudioClient.studio.moments.happened(Kind.ADVANCEMENT, d.getTitle().getString()));
    }
}
