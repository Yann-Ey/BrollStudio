package io.github.yanney.brollstudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cardinal Components envoie ses données dans un tampon qui ne se lit qu'une fois. Flashback garde le même paquet pour l'écrire
 * dans le replay : le premier des deux le vidait, et soit le jeu soit le replay ne recevait rien. Chacun lit ici sa copie.
 */
@Pseudo
@Mixin(targets = "org.ladysnake.cca.internal.base.ComponentUpdatePayload", remap = false)
abstract class ComponentUpdatePayloadMixin {
    @ModifyReturnValue(method = "buf", at = @At("RETURN"), require = 0)
    private RegistryFriendlyByteBuf brollstudio$copy(RegistryFriendlyByteBuf buf) {
        return new RegistryFriendlyByteBuf(Unpooled.copiedBuffer(buf), buf.registryAccess());
    }
}
