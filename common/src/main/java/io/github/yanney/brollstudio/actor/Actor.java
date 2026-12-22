package io.github.yanney.brollstudio.actor;

import io.github.yanney.brollstudio.camera.Subject;

/** Un acteur présent dans le monde, seulement sur l'écran de celui qui filme. */
public interface Actor {
    /** Place l'acteur d'un coup, sans animation (début d'un plan). */
    void place(ActorFrame frame);

    /** Où il doit être à la fin du prochain tick. */
    void moveTo(ActorFrame frame);

    void equip(int slot, String item);

    void visible(boolean visible);

    /** Cri du Pokémon ou bruit du mob. */
    void cry();

    /** Position affichée, entre deux ticks. */
    Subject subject(float partial);

    void remove();
}
