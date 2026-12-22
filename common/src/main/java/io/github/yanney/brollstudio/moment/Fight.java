package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.Subject;

import java.util.List;
import java.util.UUID;

/**
 * Un combat Pokémon, vu à un instant.
 *
 * @param foe      le dresseur, ou le Pokémon sauvage
 * @param matters  contre un dresseur ou un Pokémon rare : les autres combats sont trop nombreux pour être marqués
 * @param choosing le joueur choisit son attaque
 */
public record Fight(UUID id, String foe, boolean matters, boolean choosing, List<Fighter> fighters) {
    /**
     * @param health de 0 à 1
     * @param body   {@code null} tant que le Pokémon n'est pas sorti
     */
    public record Fighter(UUID id, String name, boolean ally, double health, Subject body) {}
}
