package io.github.yanney.brollstudio.math;

public final class Ease {
    private Ease() {}

    public static double clamp(double t) {
        return Math.max(0, Math.min(1, t));
    }

    /** Départ et arrivée en douceur, avec une vitesse presque constante au milieu. */
    public static double smooth(double t) {
        t = clamp(t);
        return t * t * (3 - 2 * t);
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Interpole deux angles par le plus court chemin. */
    public static double angle(double a, double b, double t) {
        return a + wrap(b - a) * t;
    }

    public static double wrap(double degrees) {
        double d = degrees % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }
}
