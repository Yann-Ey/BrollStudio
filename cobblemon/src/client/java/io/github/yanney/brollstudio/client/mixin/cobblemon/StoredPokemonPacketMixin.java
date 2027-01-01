package io.github.yanney.brollstudio.client.mixin.cobblemon;

import com.cobblemon.mod.common.net.messages.client.storage.party.SetPartyPokemonPacket;
import com.cobblemon.mod.common.net.messages.client.storage.pc.SetPCPokemonPacket;
import io.netty.buffer.ByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Cobblemon ne lit le Pokémon rangé dans l'équipe ou dans le PC qu'au moment de s'en servir, et toujours dans le même tampon.
 * Quand Flashback enregistre, il le lit aussi, depuis un autre fil : le second trouvait un tampon vide. Le Pokémon manquait
 * alors dans l'équipe, et sa prochaine évolution coupait la partie. Chacun lit maintenant depuis le début.
 */
@Mixin({SetPartyPokemonPacket.Companion.class, SetPCPokemonPacket.Companion.class})
abstract class StoredPokemonPacketMixin {
    @ModifyVariable(method = "decode$lambda$0", at = @At("HEAD"), argsOnly = true, remap = false)
    private static ByteBuf brollstudio$readFromStart(ByteBuf buffer) {
        return buffer.duplicate();
    }
}
