package io.github.yanney.photostudio.model;

/**
 * Maj fait descendre la caméra, comme dans le jeu. Elle sert aussi à choisir plusieurs personnages, à les tourner,
 * à régler finement et à tirer toute une queue : la caméra ne doit pas partir pendant ce temps.
 */
public final class Descent {
    /** Le temps de faire Maj et un clic, en millisecondes. Maj seule ne descend qu'après. */
    public static final long CLICK = 300;

    private boolean held, used;
    private long since;

    /** Un clic ou la molette avec Maj : jusqu'à ce qu'on la lâche, elle ne fait plus descendre. */
    public void use() {
        used = true;
    }

    /**
     * @param flying on pilote déjà la caméra : Maj descend tout de suite
     * @param aimed  la souris est sur quelque chose que Maj change
     */
    public boolean sinks(boolean shift, boolean flying, boolean aimed, long now) {
        if (!shift) {
            held = used = false;
            return false;
        }
        if (!held || aimed) since = now;
        held = true;
        return !used && (flying || now - since >= CLICK);
    }
}
