package io.github.yanney.photostudio.model;

import java.util.function.Consumer;

/** Les expressions toutes prêtes : un point de départ, ensuite tout se règle. */
public enum Mood {
    OWN(f -> {}),
    HAPPY(f -> {
        eyes(f, 2, 2.1f, 1);
        brows(f, .55f, -.25f);
        mouth(f, Face.LAUGH, 3.4f, 1.7f, .7f);
    }),
    LAUGHING(f -> {
        f.eyes = Face.JOY;
        f.eyeTall = 1.6f;
        f.eyeWide = 2.2f;
        brows(f, .6f, -.2f);
        mouth(f, Face.LAUGH, 4.2f, 2.3f, .7f);
        f.tears = .3f;
    }),
    SURPRISED(f -> {
        eyes(f, 2.3f, 2.8f, .62f);
        brows(f, .5f, -.2f);
        mouth(f, Face.ROUND, 1.7f, 1.9f, 0);
        f.teeth = false;
    }),
    SHOCKED(f -> {
        eyes(f, 2.7f, 3.1f, .3f);
        f.shine = false;
        brows(f, .3f, -.6f);
        mouth(f, Face.ROUND, 3, 2.3f, 0);
        f.dread = .55f;
        f.sweat = .6f;
    }),
    ANGRY(f -> {
        eyes(f, 2.2f, 2, .75f);
        f.slant = .9f;
        brows(f, -.35f, 1);
        f.browThick = .8f;
        mouth(f, Face.TEETH, 3.4f, 1.5f, -.35f);
    }),
    SAD(f -> {
        eyes(f, 2.1f, 2.2f, 1.1f);
        f.slant = -.6f;
        f.lookY = .3f;
        brows(f, .35f, -1);
        mouth(f, Face.LINE, 2.4f, 1, -.7f);
        f.tongue = false;
        f.tears = .75f;
    }),
    SCARED(f -> {
        eyes(f, 2.3f, 2.5f, .4f);
        brows(f, .4f, -1);
        mouth(f, Face.WAVE, 3.2f, 1, 0);
        f.tongue = false;
        f.sweat = .9f;
        f.dread = .35f;
    }),
    SLY(f -> {
        eyes(f, 2.2f, 2, .95f);
        f.lid = .32f;
        f.slant = .25f;
        f.lookX = .5f;
        brows(f, .3f, .45f);
        f.browLift = -.7f;
        mouth(f, Face.LINE, 2.8f, 1, .45f);
        f.skew = .8f;
        f.tongue = false;
    }),
    AMAZED(f -> {
        f.eyes = Face.STAR;
        f.eyeWide = f.eyeTall = 2.8f;
        brows(f, .2f, -.3f);
        mouth(f, Face.LAUGH, 3.2f, 1.9f, .5f);
        f.blush = .6f;
    }),
    BORED(f -> {
        eyes(f, 2.1f, 2, .9f);
        f.lid = .5f;
        brows(f, .1f, 0);
        mouth(f, Face.LINE, 2.2f, 1, 0);
        f.tongue = false;
    }),
    CHEEKY(f -> {
        eyes(f, 2, 2.2f, 1);
        f.wink = 2;
        brows(f, .5f, -.1f);
        mouth(f, Face.LINE, 2.8f, 1, .7f);
        f.blush = .45f;
    });

    private final Consumer<Face> with;

    Mood(Consumer<Face> with) {
        this.with = with;
    }

    private static void eyes(Face f, float wide, float tall, float iris) {
        f.eyes = Face.OPEN;
        f.eyeWide = wide;
        f.eyeTall = tall;
        f.iris = iris;
    }

    private static void brows(Face f, float up, float slant) {
        f.brows = true;
        f.browUp = up;
        f.browSlant = slant;
    }

    private static void mouth(Face f, String kind, float wide, float tall, float smile) {
        f.mouth = kind;
        f.mouthWide = wide;
        f.mouthTall = tall;
        f.smile = smile;
    }

    /** Un visage neuf avec cette expression. Les couleurs, la finesse et la place des yeux et de la bouche restent celles d'avant. */
    public Face face(Face before) {
        Face f = new Face();
        if (before != null) {
            f.eyeY = before.eyeY;
            f.eyeGap = before.eyeGap;
            f.eyeColor = before.eyeColor;
            f.browColor = before.browColor;
            f.mouthY = before.mouthY;
            f.skin = before.skin;
            f.clean = before.clean;
            f.fine = before.fine;
            f.front = before.front;
            f.watches = before.watches;
        }
        with.accept(f);
        return f;
    }
}
