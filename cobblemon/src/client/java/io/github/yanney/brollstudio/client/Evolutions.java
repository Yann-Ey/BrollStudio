package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.brollstudio.moment.Kind;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Remarque un Pokémon de l'équipe qui change d'espèce. Lu dans l'équipe du joueur : marche aussi chez un ami, où le serveur ne dit rien au mod. */
final class Evolutions {
    private final Map<UUID, Species> team = new HashMap<>();

    void tick() {
        for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p == null) continue;
            Species now = p.getSpecies(), before = team.put(p.getUuid(), now);
            if (before == null || before.getResourceIdentifier().equals(now.getResourceIdentifier())) continue;
            PokemonEntity out = out(before, now);
            if (out != null) BrollStudioClient.game.star = out;
            BrollStudioClient.studio.moments.starring(Kind.EVOLUTION, out == null ? null : out.getUUID(), before.getTranslatedName().getString(), now.getTranslatedName().getString());
        }
    }

    /** Le Pokémon du joueur qui évolue, s'il est sorti de sa Ball. Le monde montre encore l'ancienne espèce, ou déjà la nouvelle. */
    private static PokemonEntity out(Species before, Species now) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(48), p -> {
            var species = p.getPokemon().getSpecies().getResourceIdentifier();
            return mc.player.getUUID().equals(p.getOwnerUUID()) && (species.equals(before.getResourceIdentifier()) || species.equals(now.getResourceIdentifier()));
        }).stream().findFirst().orElse(null);
    }

    void clear() {
        team.clear();
    }
}
