package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dans son propre monde : des objets lâchés qui restent là où on les a mis. */
@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void photostudio$kept(Player player, CallbackInfo ci) {
        if (Hooks.itemsKept()) ci.cancel();
    }

    @Inject(method = "getDefaultGravity", at = @At("HEAD"), cancellable = true)
    private void photostudio$float(CallbackInfoReturnable<Double> cir) {
        if (Hooks.itemsFloat()) cir.setReturnValue(0.0);
    }
}
