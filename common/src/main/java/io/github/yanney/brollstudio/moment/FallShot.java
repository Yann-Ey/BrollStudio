package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.OutsideShot.Key;
import io.github.yanney.brollstudio.moment.OutsideShot.Sample;

import java.util.ArrayList;
import java.util.List;

/**
 * Une chute, filmée par une caméra qui tombe avec le joueur : elle part du bord, le garde à la même place dans l'image et
 * s'arrête juste après l'impact. Un joueur en chute libre fait trois blocs par tick, donc une caméra réglée sur des positions
 * du monde le perdrait au moindre retard : ses points sont comptés depuis les pieds du joueur.
 */
final class FallShot {
    private static final int SECOND = 20;
    /** Le jeu ajoute 0,08 bloc par tick à la vitesse à chaque tick : en n ticks, on tombe d'environ 0,04 n². */
    private static final double GRAVITY = .04;
    /** Hauteur des yeux et du milieu du joueur, en blocs. */
    private static final double EYES = 1.53, MIDDLE = 1;
    /** Le bloc qu'il quitte reste derrière lui, un peu de côté. */
    private static final double ASIDE = 35;
    /** Ce qu'on garde après l'impact, en ticks. */
    private static final int IMPACT = 16;

    private FallShot() {}

    /** @param tick un instant de la chute. @return les points comptés depuis les pieds, ou {@code null} si le joueur ne tombait pas */
    static List<Key> path(List<Sample> all, int tick, Plan plan) {
        int at = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).tick() <= tick) at = i;
        // Le repère arrive en pleine chute : on remonte jusqu'au bord.
        int top = at;
        while (top > 0 && falls(all, top)) top--;
        int bottom = at;
        while (bottom >= 0 && bottom + 1 < all.size() && falls(all, bottom + 1)) bottom++;
        if (at < 0 || top == bottom || all.get(top).eye().y() - all.get(bottom).eye().y() < 3) return null;
        Sample edge = all.get(top), below = all.get(top + 1);
        double down = edge.eye().y() - below.eye().y();
        int leave = Math.max(edge.tick(), below.tick() - (int) Math.round(Math.sqrt(down / GRAVITY)));

        int first = top;
        while (first > 0 && all.get(first).tick() > leave - plan.before * SECOND && OutsideShot.follows(all.get(first - 1), all.get(first))) first--;
        int start = Math.max(all.get(first).tick(), leave - plan.before * SECOND);
        int last = bottom;
        while (last + 1 < all.size() && OutsideShot.follows(all.get(last), all.get(last + 1))) last++;
        int impact = all.get(bottom).tick(), end = leave + plan.after * SECOND;
        boolean lands = last > bottom;
        // Une seconde de plus vaut mieux qu'une chute coupée juste avant le sol.
        if (lands && impact <= end + SECOND) end = impact + IMPACT;
        end = Math.min(end, all.get(last).tick());
        if (end - start < SECOND) return null;

        List<Sample> run = new ArrayList<>();
        for (int i = first; i <= last; i++) if (all.get(i).tick() <= end) run.add(all.get(i));
        double[] wanted = new double[run.size()];
        for (int i = 0; i < wanted.length; i++) {
            double t = Ease.smooth(Math.clamp((run.get(i).tick() - leave) / (double) Math.max(1, end - leave), 0, 1));
            wanted[i] = OutsideShot.normal(alone(run.get(i)), Ease.lerp(plan.fov, plan.fovEnd, t)) * Ease.lerp(plan.distance, plan.distanceEnd, t);
        }
        Vec away = below.eye().sub(edge.eye());
        for (int i = top + 1; i <= bottom && Math.hypot(away.x(), away.z()) < .4; i++) away = all.get(i).eye().sub(edge.eye());
        // Tombé tout droit, le bloc cassé sous ses pieds : sa direction ne dit rien, on prend son regard.
        double heading = Math.hypot(away.x(), away.z()) < .2 ? edge.yaw() : away.yaw(), best = Double.MAX_VALUE, angle = 0;
        for (int off = -180; off < 180; off += 5) {
            double cost = Math.pow((Math.abs(off) - ASIDE) / 60, 2), worst = 1;
            for (int i = 0; i < wanted.length; i++) {
                double room = Math.min(1, free(run.get(i), heading + off, plan.height) / wanted[i]);
                cost += 4 * (1 - room) / wanted.length;
                worst = Math.min(worst, room);
            }
            cost += 4 * (1 - worst);
            if (cost < best) {
                best = cost;
                angle = heading + off;
            }
        }
        double[] room = new double[wanted.length];
        for (int i = 0; i < room.length; i++) room[i] = Math.min(wanted[i], free(run.get(i), angle, plan.height));
        List<Key> keys = new ArrayList<>();
        Vec way = OutsideShot.way(angle, plan.height < 0 ? 25 : plan.height);
        double low = plan.tall ? .1 : 0;
        for (int i = 0; i < room.length; i++) {
            // Devant un obstacle elle se rapproche avant de l'atteindre, sans jamais dépasser la place libre.
            double tight = Double.MAX_VALUE;
            for (int j = Math.max(0, i - 1); j <= Math.min(room.length - 1, i + 1); j++) tight = Math.min(tight, room[j]);
            double far = Math.max(1.2, tight);
            Vec eye = new Vec(0, EYES, 0).add(way.scale(far));
            Vec look = new Vec(0, MIDDLE - low * 2 * far * Math.tan(Math.toRadians(plan.fov / 2.)), 0).sub(eye);
            keys.add(new Key(Math.max(start, run.get(i).tick()), eye.x(), eye.y(), eye.z(), (float) (angle + 180), (float) look.pitch(), false));
        }
        Key k = keys.getLast();
        if (k.tick() < end) keys.add(new Key(end, k.x(), k.y(), k.z(), k.yaw(), k.pitch(), false));
        return keys;
    }

    /** Le joueur seul : reculer pour montrer un Pokémon resté en haut le rendrait minuscule. */
    private static Sample alone(Sample s) {
        return new Sample(s.tick(), s.dimension(), s.eye(), s.yaw(), null, 0, s.free(), 0, 0, false);
    }

    /** Il tombe encore juste après cet instant. */
    static boolean falling(List<Sample> all, int tick) {
        for (int i = 1; i < all.size(); i++) if (all.get(i).tick() > tick) return falls(all, i);
        return false;
    }

    private static boolean falls(List<Sample> all, int i) {
        Sample a = all.get(i - 1), b = all.get(i);
        return OutsideShot.follows(a, b) && a.eye().y() - b.eye().y() > .15 * (b.tick() - a.tick());
    }

    /** La place libre dans cette direction : la plus gênée des mesures voisines décide. */
    private static double free(Sample s, double angle, int height) {
        int slope = 0, n = OutsideShot.ANGLES;
        double wanted = height < 0 ? 25 : height, step = (angle % 360 + 360) % 360 / (360. / n);
        for (int i = 1; i < OutsideShot.SLOPES.length; i++) if (Math.abs(OutsideShot.SLOPES[i] - wanted) < Math.abs(OutsideShot.SLOPES[slope] - wanted)) slope = i;
        int low = (int) Math.floor(step) % n;
        double free = Math.min(s.free()[slope * n + low], s.free()[slope * n + (low + 1) % n]) / 10.;
        return free >= OutsideShot.REACH ? Double.MAX_VALUE : free;
    }
}
