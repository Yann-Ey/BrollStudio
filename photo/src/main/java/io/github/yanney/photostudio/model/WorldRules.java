package io.github.yanney.photostudio.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Les règles du jeu qui gênent quand on prépare une photo, et ce qu'il vaut mieux y mettre. */
public final class WorldRules {
    private static final Map<String, Boolean> BEST = new LinkedHashMap<>();

    static {
        BEST.put("doDaylightCycle", false);
        BEST.put("doWeatherCycle", false);
        BEST.put("doMobSpawning", false);
        // Celle de Cobblemon : l'autre n'arrête pas les Pokémon sauvages.
        BEST.put("doPokemonSpawning", false);
        BEST.put("doFireTick", false);
        BEST.put("doTileDrops", false);
        BEST.put("keepInventory", true);
    }

    private WorldRules() {}

    /** Dans l'ordre où elles sont montrées. */
    public static Map<String, Boolean> best() {
        return java.util.Collections.unmodifiableMap(BEST);
    }
}
