package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.BrollStudioClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    @Inject(method = "onCraftedBy", at = @At("HEAD"))
    private void brollstudio$mark(Level level, Player player, int amount, CallbackInfo ci) {
        if (player instanceof LocalPlayer) BrollStudioClient.crafted((ItemStack) (Object) this);
    }
}
