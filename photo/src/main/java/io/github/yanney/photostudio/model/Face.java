package io.github.yanney.photostudio.model;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.stream.Stream;

/** Un visage dessiné par-dessus celui du skin d'un joueur. Les mesures sont en pixels de skin : la tête en fait huit de côté. */
public final class Face {
    public static final int SIDE = 8;
    /** Pour une couleur : la prendre sur le skin. */
    public static final int OWN = -1;

    public static final String OPEN = "open", JOY = "joy", SHUT = "shut", CROSS = "cross", STAR = "star", HEART = "heart";
    public static final List<String> EYES = List.of("", OPEN, JOY, SHUT, CROSS, STAR, HEART);
    public static final String LINE = "line", LAUGH = "laugh", ROUND = "round", TEETH = "teeth", WAVE = "wave";
    public static final List<String> MOUTHS = List.of("", LINE, LAUGH, ROUND, TEETH, WAVE);
    /** Points dessinés pour un pixel de skin : de gros pixels, ou un trait plus fin. */
    public static final int BIG = 2, FINE = 4;

    /** Vide : ceux du skin. */
    public String eyes = "";
    /** Plus bas et plus écartés que ceux du skin. */
    public float eyeY, eyeGap;
    public float eyeWide = 2, eyeTall = 2;
    /** De 0, carrés comme dans le jeu, à 1. */
    public float eyeRound = .5f;
    /** Paupière du haut : de 0, levée, à 1. Son inclinaison : -1 triste, 1 fâchée. */
    public float lid, slant;
    public float iris = 1;
    /** De -1 à 1, tels qu'on les voit de face : à droite, puis en bas. */
    public float lookX, lookY;
    /** Les yeux suivent la caméra. */
    public boolean watches;
    public int eyeColor = OWN;
    public boolean shine = true;
    /** Un œil fermé : 0 pour aucun, 1 pour celui de gauche sur l'image, 2 pour l'autre. */
    public int wink;

    public boolean brows;
    /** L'espace entre l'œil et le sourcil. */
    public float browUp = .5f;
    /** -1 triste, 1 fâché. */
    public float browSlant;
    public float browWide = 2.4f, browThick = .6f;
    /** Un sourcil plus haut que l'autre, de -1 à 1. */
    public float browLift;
    public int browColor = OWN;

    /** Vide : celle du skin. */
    public String mouth = "";
    /** Plus à droite et plus bas que celle du skin. */
    public float mouthX, mouthY;
    public float mouthWide = 3, mouthTall = 1.4f;
    /** -1 triste, 1 grand sourire. */
    public float smile = .5f;
    /** Un coin plus haut que l'autre, de -1 à 1. */
    public float skew;
    public boolean teeth = true, tongue = true;

    /** Joues rouges, larmes, goutte de sueur et front assombri, de 0 à 1. */
    public float blush, tears, sweat, dread;

    public int fine = FINE;
    /** Efface les yeux et la bouche du skin qui sont remplacés, avec la couleur de la peau. */
    public boolean clean = true;
    public int skin = OWN;
    /** Devant la deuxième couche du skin : cheveux, lunettes, masque. */
    public boolean front;

    /** Vrai quand il n'y a rien à dessiner. */
    public boolean neutral() {
        return eyes.isEmpty() && mouth.isEmpty() && !brows && blush <= 0 && tears <= 0 && sweat <= 0 && dread <= 0;
    }

    private static final List<Field> ALL = Stream.of(Face.class.getFields()).filter(f -> !Modifier.isStatic(f.getModifiers())).toList();

    private Object get(Field f) {
        try {
            return f.get(this);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    /** Tout ce qui change le dessin : deux visages qui ont la même liste sont les mêmes. */
    public List<Object> values() {
        return ALL.stream().map(this::get).toList();
    }

    /** Refait sur celui-ci ce qui a changé entre deux autres. */
    public void follow(Face before, Face after) {
        for (Field f : ALL) {
            if (after.get(f).equals(before.get(f))) continue;
            try {
                f.set(this, after.get(f));
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        }
    }

    public Face copy() {
        Face f = new Face();
        f.follow(f, this);
        return f;
    }

    /** Le même visage dans un miroir. */
    public Face mirrored() {
        Face f = copy();
        f.lookX = -lookX;
        f.wink = wink == 0 ? 0 : 3 - wink;
        f.browLift = -browLift;
        f.mouthX = -mouthX;
        f.skew = -skew;
        return f;
    }

    void mend() {
        if (eyes == null) eyes = "";
        if (mouth == null) mouth = "";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Face f && values().equals(f.values());
    }

    @Override
    public int hashCode() {
        return values().hashCode();
    }
}
