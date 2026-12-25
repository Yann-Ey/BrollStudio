package io.github.yanney.brollstudio.sort;

import java.util.Locale;

/** Ce qui fait rater un plan. */
public enum Fault {
    /** Le sujet est trop petit à l'écran. */
    SMALL,
    /** Il sort de l'image. */
    CUT,
    /** Un bloc est devant lui. */
    HIDDEN,
    /** Le décor passe au noir et revient. */
    FLICKER,
    /** Il n'y a rien à voir. */
    BLACK;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
