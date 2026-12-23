package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Cherche où mettre la caméra pour que le sujet remplisse la photo. */
public final class Fit {
    /** Le côté qu'on voit du sujet. Gauche et droite : vers où il regarde dans l'image. */
    public enum Side {
        LEFT(-40), FRONT(0), RIGHT(40), PROFILE_LEFT(-90), BACK(180), PROFILE_RIGHT(90);

        private final float turn;

        Side(float turn) {
            this.turn = turn;
        }

        /** Vers où la caméra regarde, pour un sujet tourné dans ce sens. */
        public float yaw(float facing) {
            return (float) Ease.wrap(facing + 180 + turn);
        }
    }

    /** L'inclinaison de la caméra : d'en bas, à sa hauteur, d'en haut. */
    public static final float[] PITCH = {-18, 0, 25};
    /** Où va le sujet dans la largeur de la photo. */
    public static final double[] PLACE = {1 / 3., .5, 2 / 3.};
    /** Ce qu'il faut voir autour de la photo pour mesurer un sujet qui en dépasse. */
    public static final double WIDE = 1.5;
    /** Un mur gêne : on s'approche et on ouvre l'angle de vue, mais pas au-delà. */
    static final double MOST = 100;
    private static final int TRIES = 8, ROUNDS = 10;
    /** L'écart accepté, et le pas de côté pour mesurer les distances, en part de la photo. */
    private static final double CLOSE = .003, NUDGE = .1;

    /** Ce qu'on voit du sujet depuis une caméra. */
    public interface Eye {
        /** Le rectangle qu'il occupe : gauche, haut, droite, bas. La photo va de 0 à 1. {@code null} si on ne le voit pas. */
        float[] see(PhotoScene.Shot from);

        /** Quelle part du chemin est libre entre ces deux points, de 0 à 1. */
        double free(Vec from, Vec to);

        /** À peu près son milieu, et la moitié de sa taille. */
        Vec middle();

        double size();
    }

    private final PhotoScene.Shot camera;
    private final Eye eye;
    private final double aspect, place, zoneX, zoneY;
    private final Vector3f ahead, right, up;
    /** D'où l'on est parti, puis le chemin fait depuis : devant, à droite et en haut. */
    private Vec from;
    private double gone, side, rise;
    /** Distance du départ au milieu du sujet, et demi-hauteur de la photo à un bloc. */
    private double away, half;

    private Fit(PhotoScene.Shot camera, double aspect, double place, double margin, Eye eye) {
        this.camera = camera;
        this.eye = eye;
        this.aspect = aspect;
        this.place = place;
        zoneX = Math.max(.05, Math.min(place, 1 - place) - margin / aspect);
        zoneY = Math.max(.05, .5 - margin);
        Quaternionf turn = camera.turn();
        ahead = turn.transform(new Vector3f(0, 0, -1));
        right = turn.transform(new Vector3f(1, 0, 0));
        up = turn.transform(new Vector3f(0, 1, 0));
        half = Math.tan(Math.toRadians(camera.fov) / 2);
        from = eye.middle();
    }

    /**
     * Déplace la caméra sans changer son sens. Elle n'entre pas dans les murs ni dans le sol : elle ouvre alors son angle.
     * @param place  le milieu du sujet dans la largeur, de 0 à 1
     * @param margin l'air laissé autour de lui, en part de la hauteur de la photo
     * @return faux si on ne le voit de nulle part : la caméra n'a alors pas bougé
     */
    public static boolean settle(PhotoScene.Shot camera, double aspect, double place, double margin, Eye eye) {
        PhotoScene.Shot found = camera.copy();
        Fit f = new Fit(found, aspect, place, margin, eye);
        if (!f.start() || !f.tune(false)) return false;
        for (int i = 0; i < 3; i++) {
            double far = f.away - f.gone, off = (place - .5) * 2 * f.half * aspect * far;
            double free = eye.free(f.along(found.position(), far, off, 0), found.position());
            if (free >= 1) break;
            // Juste devant l'obstacle, avec un angle plus grand pour garder la même taille.
            double near = Math.max(.3, far * free * .97);
            f.gone = f.away - near;
            f.half = Math.min(widest(), f.half * far / near);
            f.go();
            if (!f.tune(true)) return false;
        }
        camera.x = found.x;
        camera.y = found.y;
        camera.z = found.z;
        camera.fov = found.fov;
        return true;
    }

    /**
     * Mesure le sujet, vu de très loin pour qu'aucun bout ne paraisse plus gros qu'un autre.
     * @param yaw le sens de la caméra
     * @return sa hauteur et sa largeur en blocs, ou {@code null} si on ne le voit pas
     */
    public static float[] span(Eye eye, double aspect, float yaw) {
        PhotoScene.Shot far = new PhotoScene.Shot();
        far.yaw = yaw;
        double half = eye.size() * 1.3 / Math.min(1, aspect);
        for (int i = 0; i < TRIES; i++, half *= 1.7) {
            double away = half * 12;
            far.fov = (float) Math.toDegrees(2 * Math.atan(1 / 12.));
            Vec at = eye.middle().add(Vec.heading(yaw).scale(-away));
            far.x = at.x();
            far.y = at.y();
            far.z = at.z();
            float[] r = eye.see(far);
            if (r == null) return null;
            if (whole(r)) return new float[] {(float) ((r[3] - r[1]) * 2 * half), (float) ((r[2] - r[0]) * 2 * half * aspect)};
        }
        return null;
    }

    private static double widest() {
        return Math.tan(Math.toRadians(MOST) / 2);
    }

    private Vec along(Vec from, double a, double r, double u) {
        return from.add(ahead.x * a + right.x * r + up.x * u, ahead.y * a + right.y * r + up.y * u, ahead.z * a + right.z * r + up.z * u);
    }

    private void go() {
        place(gone, side, rise);
    }

    private void place(double a, double r, double u) {
        Vec to = along(from, a, r, u);
        camera.x = to.x();
        camera.y = to.y();
        camera.z = to.z();
        camera.fov = (float) Math.toDegrees(2 * Math.atan(half));
    }

    private static boolean whole(float[] r) {
        double edge = (WIDE - 1) / 2 - .004;
        return r != null && r[0] > -edge && r[1] > -edge && r[2] < 1 + edge && r[3] < 1 + edge;
    }

    private boolean fits(float[] r) {
        double k = Math.max((r[2] - r[0]) / (2 * zoneX), (r[3] - r[1]) / (2 * zoneY));
        return Math.abs((r[0] + r[2]) / 2 - place) < CLOSE && Math.abs((r[1] + r[3]) / 2 - .5) < CLOSE && Math.abs(k - 1) < 2 * CLOSE;
    }

    /** Recule jusqu'à voir le sujet en entier. */
    private boolean start() {
        away = Math.max(.5, eye.size() * 1.3 / Math.min(half, half * aspect));
        for (int i = 0; i < TRIES; i++, away *= 1.7) {
            place(-away, 0, 0);
            if (!whole(eye.see(camera))) continue;
            from = camera.position();
            return true;
        }
        return false;
    }

    /**
     * Regarde deux fois, la seconde un peu de côté : ce qui bouge le plus est le plus près. On sait alors où sont les quatre
     * bords du sujet, et d'où ils toucheraient la marge.
     * @param still la distance ne change plus, seulement l'angle de vue
     */
    private boolean tune(boolean still) {
        Axis x = new Axis(aspect, place, zoneX), y = new Axis(1, .5, zoneY);
        double nearest = away - gone;
        double[] good = null;
        for (int i = 0; i < ROUNDS; i++) {
            float[] r = eye.see(camera);
            if (!whole(r)) {
                // Trop près d'un coup : on revient à mi-chemin.
                if (good == null) return still;
                gone = (gone + good[0]) / 2;
                side = (side + good[1]) / 2;
                rise = (rise + good[2]) / 2;
                half = (half + good[3]) / 2;
                go();
                continue;
            }
            if (fits(r)) return true;
            good = new double[] {gone, side, rise, half};
            double nudge = nearest * half * NUDGE;
            place(gone, side + nudge, rise + nudge);
            float[] s = eye.see(camera);
            if (s == null) s = r;
            // La hauteur se compte vers le bas dans une image.
            nearest = Math.min(x.learn(r[0], r[2], s[0], s[2], side, nudge), y.learn(1 - r[3], 1 - r[1], 1 - s[3], 1 - s[1], rise, nudge));
            if (still) half = Math.min(widest(), Math.max(x.lens(), y.lens()));
            else gone = Math.min(x.closest(), y.closest());
            side = x.middle();
            rise = y.middle();
            go();
        }
        return true;
    }

    /** Un point du bord du sujet : de côté et devant, comptés depuis le départ. */
    private record End(double at, double far) {}

    /** Un sens de l'image, avec les bords du sujet déjà vus. D'un peu plus près, un autre bout peut dépasser à son tour. */
    private final class Axis {
        private final List<End> lows = new ArrayList<>(), highs = new ArrayList<>();
        /** Les bornes voulues, si la demi-hauteur de la photo valait un. */
        private final double unit, low, high;

        Axis(double aspect, double place, double zone) {
            unit = 2 * aspect;
            low = (place - zone - .5) * unit;
            high = (place + zone - .5) * unit;
        }

        /** Les deux bords vus d'ici, puis d'un peu à côté. @return la distance du plus proche */
        double learn(double from, double to, double from2, double to2, double here, double nudge) {
            double u = unit * half, a = (from - .5) * u, b = (to - .5) * u, slack = CLOSE * u;
            double aFar = depth((from - from2) * u, nudge), bFar = depth((to - to2) * u, nudge);
            // Un ancien bord qui dépasserait de ce qu'on voit maintenant avait été mal mesuré.
            lows.removeIf(e -> e.far - gone < .05 || (e.at - here) / (e.far - gone) < a - slack);
            highs.removeIf(e -> e.far - gone < .05 || (e.at - here) / (e.far - gone) > b + slack);
            lows.add(new End(here + a * aFar, gone + aFar));
            highs.add(new End(here + b * bFar, gone + bFar));
            return Math.min(aFar, bFar);
        }

        private double depth(double moved, double nudge) {
            double far = away - gone;
            return moved <= 0 ? far : Math.clamp(nudge / moved, far * .05, far * 6);
        }

        /** Jusqu'où avancer sans qu'aucun bord dépasse sa borne. */
        double closest() {
            double a = lows.stream().mapToDouble(e -> e.at - low * half * e.far).min().orElseThrow();
            double b = highs.stream().mapToDouble(e -> e.at - high * half * e.far).max().orElseThrow();
            return (a - b) / ((high - low) * half);
        }

        /** L'angle de vue le plus serré d'où aucun bord ne dépasse, sans avancer. */
        double lens() {
            double most = 0;
            for (End a : lows) for (End b : highs) most = Math.max(most, (b.at - a.at) / (high * (b.far - gone) - low * (a.far - gone)));
            return most;
        }

        /** Où se mettre pour que le sujet soit au milieu de ses bornes. */
        double middle() {
            double from = -1e4, to = 1e4;
            for (int i = 0; i < 60; i++) {
                double at = (from + to) / 2, least = 1e9, most = -1e9;
                for (End e : lows) least = Math.min(least, (e.at - at) / Math.max(.05, e.far - gone));
                for (End e : highs) most = Math.max(most, (e.at - at) / Math.max(.05, e.far - gone));
                if (least + most > half * (low + high)) from = at;
                else to = at;
            }
            return from;
        }
    }

    /** Vers où regarde un groupe : la moyenne de ceux qui ont un visage. */
    public static float facing(List<Figure> who) {
        List<Figure> bodies = who.stream().filter(Figure::isBody).toList();
        if (bodies.isEmpty()) bodies = who;
        Vec sum = Vec.ZERO;
        for (Figure f : bodies) sum = sum.add(Vec.heading(f.yaw));
        // Dos à dos ou en cercle, la moyenne ne veut plus rien dire.
        return sum.length() < .3 * bodies.size() ? bodies.getFirst().yaw : (float) sum.yaw();
    }
}
