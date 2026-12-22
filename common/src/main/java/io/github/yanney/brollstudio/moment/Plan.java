package io.github.yanney.brollstudio.moment;

import java.util.ArrayList;
import java.util.List;

/** Un préréglage de caméra pour les plans extérieurs. Tout se règle dans le menu ; un moment en utilise un ou deux. */
public final class Plan {
    public enum Move {
        /** L'endroit le mieux dégagé, en bougeant le moins possible. */
        FREE,
        BEHIND, FRONT,
        /** De profil : perpendiculaire à l'autre personnage, ou au regard du joueur. */
        SIDE,
        /** Tourne autour. */
        ORBIT,
        /** Posée une fois pour toutes, comme sur un trépied. */
        FIXED,
        /** Change de place selon le combat. Hors d'un combat, comme FREE. */
        BATTLE
    }

    public static final String NONE = "";
    /** Le soleil est bas et la lumière dorée. */
    static final int SUNSET = 12200;

    /** Nom interne d'un préréglage d'origine, ou nom donné par le joueur. */
    public String id = "";
    public Move move = Move.FREE;
    /** 1 : cadrage normal, quel que soit l'angle de vue. La fin différente du début donne une approche ou un recul. */
    public double distance = 1, distanceEnd = 1;
    /** Hauteur de la caméra en degrés, ou -1 pour laisser choisir. */
    public int height = -1;
    public int fov = 70, fovEnd = 70;
    /** Secondes filmées autour du moment. */
    public int before = 4, after = 6;
    /** 1 : temps réel. Au-delà, un timelapse ; en dessous, un ralenti. */
    public double speed = 1;
    /** L'heure du jour pendant ce plan, en ticks, ou -1 pour celle du replay. */
    public int hour = UNKNOWN;
    /** Des réglages gardés avant la version 0.4.0 n'ont pas d'heure : ils prennent celle d'origine. */
    private static final int UNKNOWN = -2;
    /** 0 : la caméra suit chaque pas. 2 : elle ne bouge que si le joueur s'éloigne vraiment, et sans à-coups. */
    public int calm = 2;

    Plan() {}

    private Plan(String id, Move move, double distance, double distanceEnd, int height, int fov, int fovEnd, int before, int after, double speed) {
        this.id = id;
        this.move = move;
        this.distance = distance;
        this.distanceEnd = distanceEnd;
        this.height = height;
        this.fov = fov;
        this.fovEnd = fovEnd;
        this.before = before;
        this.after = after;
        this.speed = speed;
        hour = -1;
    }

    private Plan at(int hour) {
        this.hour = hour;
        return this;
    }

    public static List<Plan> originals() {
        return new ArrayList<>(List.of(
                new Plan("follow", Move.FREE, 1, 1, -1, 70, 70, 30, 30, 1),
                new Plan("orbit", Move.ORBIT, .9, .9, 12, 60, 60, 4, 8, 1).at(SUNSET),
                new Plan("push", Move.SIDE, 1.6, .7, 12, 60, 50, 4, 5, 1),
                new Plan("reveal", Move.BEHIND, .7, 2.6, 18, 70, 70, 3, 7, 1),
                new Plan("shoulder", Move.BEHIND, .75, .75, 12, 70, 70, 10, 15, 1),
                new Plan("face", Move.FRONT, .7, .6, 5, 45, 40, 2, 5, 1),
                new Plan("profile", Move.SIDE, 1, 1, 6, 55, 55, 8, 12, 1),
                new Plan("high", Move.FREE, 1.4, 2.2, 65, 60, 60, 3, 6, 1),
                new Plan("island", Move.ORBIT, 3, 3, 42, 70, 70, 4, 10, 1),
                new Plan("battle", Move.BATTLE, 1, 1, -1, 55, 55, 10, 15, 1),
                new Plan("timelapse", Move.FIXED, 2, 2, 30, 70, 70, 120, 5, 10)));
    }

    public static Plan original(String id) {
        return originals().stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
    }

    public Plan copy(String name) {
        Plan p = new Plan(name, move, distance, distanceEnd, height, fov, fovEnd, before, after, speed);
        p.calm = calm;
        p.hour = hour;
        return p;
    }

    /** Un fichier modifié à la main ne doit pas envoyer la caméra n'importe où. */
    public Plan clean() {
        if (move == null) move = Move.FREE;
        distance = clamp(distance, .4, 6);
        distanceEnd = clamp(distanceEnd, .4, 6);
        height = Math.clamp(height, -1, 80);
        fov = Math.clamp(fov, 10, 110);
        fovEnd = Math.clamp(fovEnd, 10, 110);
        before = Math.clamp(before, 0, 1200);
        after = Math.clamp(after, 1, 1200);
        calm = Math.clamp(calm, 0, 2);
        if (hour == UNKNOWN) {
            Plan original = original(id);
            hour = original == null ? -1 : original.hour;
        }
        hour = Math.clamp(hour, -1, 23999);
        speed = clamp(speed, .1, 60);
        return this;
    }

    private static double clamp(double v, double min, double max) {
        return Double.isNaN(v) ? 1 : Math.clamp(v, min, max);
    }

    /** Un long suivi peut couvrir plusieurs moments d'un coup, un mouvement court appartient à un seul. */
    boolean joins() {
        return before + after >= 20;
    }
}
