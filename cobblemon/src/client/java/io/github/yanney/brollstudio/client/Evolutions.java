package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.brollstudio.moment.Kind;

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
            BrollStudioClient.studio.moments.happened(Kind.EVOLUTION, before.getTranslatedName().getString(), now.getTranslatedName().getString());
        }
    }

    void clear() {
        team.clear();
    }
}
