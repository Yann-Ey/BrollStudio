package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Ease;

/** D'où vient la lumière du ciel. Les sens se comptent comme le regard d'un joueur : 0 au sud, 90 à l'ouest. */
public final class Sunlight {
    /** Le côté d'où vient la lumière. 0 : droit devant la caméra, donc derrière le sujet. */
    public enum Side {
        BEHIND(0, "derriere"), LEFT(-120, "gauche"), RIGHT(120, "droite"), FRONT(180, "devant");

        public final float at;
        /** Son nom dans celui des photos. */
        final String file;

        Side(float at, String file) {
            this.at = at;
            this.file = file;
        }
    }

    /** Les lumières qu'on cherche pour une miniature : dorée et basse, claire et douce, dure et haute, bleue. */
    public enum Moment {
        DUSK(12100), MORNING(1500), NOON(6000), NIGHT(15000);

        public final int hour;

        Moment(int hour) {
            this.hour = hour;
        }
    }

    private Sunlight() {}

    /** L'angle que le jeu donne à son ciel, en radians : 0 à midi, puis le soleil descend à l'ouest. */
    private static double angle(long hour) {
        double day = Math.floorMod(hour - 6000, 24000L) / 24000.0, ease = .5 - Math.cos(day * Math.PI) / 2;
        return (day * 2 + ease) / 3 * 2 * Math.PI;
    }

    /** Vrai quand la lune éclaire la scène à la place du soleil. */
    public static boolean moon(long hour) {
        return Math.cos(angle(hour)) < 0;
    }

    /**
     * Le sens où se trouve ce qui éclaire la scène, soleil ou lune, avant de tourner le ciel.
     * @param tilt de combien le shader penche la course du soleil, en degrés ; 0 dans le jeu
     */
    public static float heading(long hour, float tilt) {
        double a = angle(hour);
        float sun = (float) Math.toDegrees(Math.atan2(Math.sin(a), -Math.cos(a) * Math.sin(Math.toRadians(tilt))));
        return (float) Ease.wrap(moon(hour) ? sun + 180 : sun);
    }

    /** De combien tourner le ciel pour que cette lumière arrive de ce côté de la caméra. Le ciel tourne dans l'autre sens que les regards. */
    public static float turn(float heading, float camera, float side) {
        return (float) Ease.wrap(heading - camera - side);
    }

    /** L'inverse : de quel côté de la caméra arrive la lumière d'un ciel déjà tourné. */
    public static float side(float heading, float camera, float turn) {
        return (float) Ease.wrap(heading - camera - turn);
    }
}
