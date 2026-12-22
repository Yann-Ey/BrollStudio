package io.github.yanney.brollstudio.camera;

import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;

import java.util.Locale;

/**
 * Les mouvements de caméra prêts à l'emploi. Les distances dépendent de la taille du sujet et du format de l'image :
 * un Pichu et un Wailord remplissent l'image de la même façon.
 */
public enum CameraMove {
    ORBIT, HALF_TURN, PUSH_IN, PULL_OUT, DRONE, LOW_ANGLE, FRONT, FOLLOW, TOP, SIDE, VERTIGO, FIXED;

    private static final double FOV = 50;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static CameraMove byId(String id) {
        for (CameraMove m : values()) if (m.id().equals(id)) return m;
        return null;
    }

    /** Distance à laquelle le sujet tient en entier dans l'image, avec de l'air autour. */
    static double framing(Subject s, double aspect, double fov) {
        double half = Math.tan(Math.toRadians(fov / 2));
        double byHeight = s.height() / 2 / half, byWidth = s.width() / 2 / (half * aspect);
        return Math.max(1.6, Math.max(byHeight, byWidth) * 1.25 + s.width() / 2);
    }

    /**
     * @param t        avancement du plan, de 0 à 1
     * @param aspect   largeur / hauteur de l'image
     * @param distance 1 = cadrage normal, 2 = deux fois plus loin
     * @param startYaw orientation du sujet au début du plan : seuls les plans de suivi tournent avec lui
     */
    public CameraPose at(double t, Subject s, double aspect, double distance, double startYaw) {
        double d = framing(s, aspect, FOV) * distance, e = Ease.smooth(t);
        Vec center = s.feet().add(0, s.height() * .55, 0);
        return switch (this) {
            case ORBIT -> around(center, startYaw + 25 + 360 * t, 12, d, FOV);
            case HALF_TURN -> around(center, startYaw - 70 + 140 * e, 8, d, FOV);
            case PUSH_IN -> around(center.add(0, s.height() * .15 * e, 0), startYaw + 12, 6, d * Ease.lerp(1.7, .7, e), FOV);
            case PULL_OUT -> around(center, startYaw + 15, Ease.lerp(4, 18, e), d * Ease.lerp(.7, 2.6, e), FOV);
            case DRONE -> around(center, startYaw + 160 + 50 * e, Ease.lerp(12, 48, e), d * Ease.lerp(1.2, 3.6, e), FOV + 10);
            case LOW_ANGLE -> {
                Vec from = s.feet().add(Vec.heading(startYaw + Ease.lerp(28, 10, e)).scale(d * Ease.lerp(1.05, .8, e))).add(0, .25, 0);
                yield CameraPose.lookingAt(from, s.feet().add(0, s.height() * .7, 0), FOV + 8);
            }
            case FRONT -> around(center, s.yaw() + 8, 4, d * 1.1, FOV);
            // Par-dessus l'épaule : le sujet est au tiers gauche et laisse voir ce qu'il regarde.
            case FOLLOW -> around(center.add(Vec.heading(s.yaw() + 90).scale(d * .35)).add(0, s.height() * .2, 0), s.yaw() + 180, 10, d * 1.25, FOV + 10);
            case TOP -> around(center, startYaw + 180 + 40 * e, 78, d * 1.6, FOV);
            case SIDE -> {
                Vec along = Vec.heading(startYaw + 180).scale(d * Ease.lerp(-.22, .22, t));
                Vec from = center.add(Vec.heading(startYaw + 90).scale(d * .85)).add(along);
                yield new CameraPose(from, startYaw - 90, 0, FOV);
            }
            case VERTIGO -> {
                // Le sujet garde la même taille : seule la perspective du décor change.
                double fov = Ease.lerp(24, 82, e), near = framing(s, aspect, fov);
                yield around(center, startYaw + 6, 3, near * distance, fov);
            }
            case FIXED -> around(center, startYaw + 25, 8, d * 1.15, FOV);
        };
    }

    private static CameraPose around(Vec center, double yaw, double elevation, double distance, double fov) {
        double up = Math.toRadians(elevation);
        Vec from = center.add(Vec.heading(yaw).scale(distance * Math.cos(up))).add(0, distance * Math.sin(up), 0);
        return CameraPose.lookingAt(from, center, fov);
    }
}
