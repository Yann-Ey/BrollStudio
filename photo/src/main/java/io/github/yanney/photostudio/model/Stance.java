package io.github.yanney.photostudio.model;

import java.util.Set;

/** L'attitude d'un Pokémon : une attitude générale ({@code WALK}), ou une pose précise de son modèle ({@code pose:battle-standing}). */
public final class Stance {
    private static final String NAMED = "pose:";
    /** Poses réservées aux menus de Cobblemon : le Pokémon y est placé pour un cadre, pas pour le monde. */
    private static final Set<String> MENUS = Set.of("portrait", "profile");

    private Stance() {}

    public static String named(String pose) {
        return NAMED + pose;
    }

    /** @return le nom de la pose du modèle, ou {@code null} pour une attitude générale */
    public static String pose(String stance) {
        return stance != null && stance.startsWith(NAMED) ? stance.substring(NAMED.length()) : null;
    }

    public static boolean useful(String pose) {
        return !MENUS.contains(pose);
    }
}
