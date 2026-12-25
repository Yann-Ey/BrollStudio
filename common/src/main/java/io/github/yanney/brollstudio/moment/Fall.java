package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.math.Vec;

/** Reconnaît une vraie chute pendant qu'elle a lieu : le joueur peut quitter la partie avant de mourir. */
final class Fall {
    /** Assez haut pour ne pas compter un saut, assez tôt pour prévenir avant le vide. */
    private static final double HEIGHT = 10;
    /** Blocs par tick : plus vite qu'un vol en créatif ou qu'une chute ralentie. */
    private static final double FAST = .9;
    /** En ticks : à l'arrivée quelque part, le jeu pose souvent le joueur en l'air avant de connaître sa vraie place. */
    private static final int ARRIVING = 20;

    private Vec last;
    private double top;
    private boolean told;
    private int arriving;

    /** À chaque tick. @return vrai une seule fois par chute */
    boolean watch(Vec at) {
        Vec before = last;
        last = at;
        if (arriving > 0) {
            arriving--;
            top = at.y();
            return false;
        }
        if (before == null || before.y() - at.y() < .02) {
            top = at.y();
            told = false;
            return false;
        }
        double down = before.y() - at.y();
        // En piqué sur un Pokémon ou en élytres, on avance autant qu'on descend.
        if (told || top - at.y() < HEIGHT || down < FAST || down < Math.hypot(at.x() - before.x(), at.z() - before.z())) return false;
        return told = true;
    }

    /** Après une téléportation ou une nouvelle vie. */
    void forget() {
        last = null;
        told = false;
        arriving = ARRIVING;
    }
}
