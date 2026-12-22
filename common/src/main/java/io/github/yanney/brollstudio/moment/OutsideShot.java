package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Vec;

import java.util.ArrayList;
import java.util.List;

/**
 * Un plan vu du dehors, calculé tout seul : à chaque seconde on note d'où la caméra verrait bien le joueur (et ce qu'il
 * regarde), puis on choisit le chemin qui reste dégagé en tournant le moins possible.
 */
public final class OutsideShot {
    private static final int ANGLES = 12;
    private static final double[] SLOPES = {17, 42};
    /** Au-delà, le joueur s'est téléporté : la caméra coupe au lieu de traverser le monde. */
    static final double JUMP = 24;

    /** Part du trajet libre entre deux points, de 0 à 1. */
    public interface Sight {
        double clear(Vec from, Vec to);
    }

    /** Ce qu'on sait d'un instant. {@code reach} : jusqu'où la caméra peut reculer dans chaque direction, {@code cost} : défauts de la vue. */
    record Sample(int tick, String dimension, Vec eye, Vec focus, double distance, double[] reach, double[] cost) {}

    /** @param cut la caméra saute au point suivant au lieu d'y glisser */
    public record Key(int tick, double x, double y, double z, float yaw, float pitch, boolean cut) {}

    private OutsideShot() {}

    /** @param other ce que le joueur regarde, ou {@code null} */
    static Sample look(int tick, String dimension, Subject self, Subject other, Sight sight) {
        Vec eye = self.feet().add(0, self.height() * .9, 0);
        Vec focus = self.feet().add(0, self.height() * .6, 0), seen = null;
        double distance = 3.8, axis = 0;
        if (other != null) {
            seen = other.feet().add(0, other.height() * .6, 0);
            Vec apart = seen.sub(focus);
            distance += apart.length() * .6 + other.height() * .8;
            axis = apart.yaw();
            focus = focus.lerp(seen, .5);
        }
        double[] reach = new double[ANGLES * SLOPES.length], cost = new double[reach.length];
        for (int i = 0; i < reach.length; i++) {
            Vec wanted = spot(focus, distance, i);
            double free = sight.clear(eye, wanted);
            // Un peu en avant du mur, sinon on voit à travers.
            reach[i] = free >= 1 ? 1 : Math.max(0, free - .3 / Math.max(.3, wanted.sub(eye).length()));
            Vec at = eye.lerp(wanted, reach[i]);
            cost[i] = (1 - reach[i]) * 6 + (at.sub(eye).length() < 1.8 ? 5 : 0) + i / ANGLES * .5;
            if (seen != null) {
                if (sight.clear(at, seen) < .97) cost[i] += 3;
                // De côté, l'un ne cache pas l'autre.
                cost[i] += 1.5 * Math.abs(Math.cos(Math.toRadians(i % ANGLES * 360. / ANGLES - axis)));
            }
        }
        return new Sample(tick, dimension, eye, focus, distance, reach, cost);
    }

    private static Vec spot(Vec focus, double distance, int i) {
        double slope = Math.toRadians(SLOPES[i / ANGLES]);
        return focus.add(Vec.heading(i % ANGLES * 360. / ANGLES).scale(distance * Math.cos(slope))).add(0, distance * Math.sin(slope), 0);
    }

    /** @param wide recule encore si rien ne gêne, pour montrer le décor */
    static List<Key> path(List<Sample> samples, boolean wide) {
        List<Key> keys = new ArrayList<>();
        int from = 0;
        for (int i = 1; i <= samples.size(); i++) {
            if (i < samples.size() && follows(samples.get(i - 1), samples.get(i))) continue;
            segment(samples.subList(from, i), wide, i < samples.size(), keys);
            from = i;
        }
        return keys;
    }

    private static boolean follows(Sample a, Sample b) {
        return a.dimension.equals(b.dimension) && a.eye.sub(b.eye).length() < JUMP;
    }

    private static void segment(List<Sample> run, boolean wide, boolean cut, List<Key> out) {
        int n = run.size();
        int[] choice = choose(run);
        double[] reach = new double[n], tight = new double[n];
        for (int i = 0; i < n; i++) {
            double r = run.get(i).reach[choice[i]];
            // Aucun obstacle : on ne sait rien au-delà de la distance testée, mais une île est vide autour.
            reach[i] = r >= 1 && wide ? 1.8 : r;
        }
        // La caméra avance avant l'obstacle et recule après, sans jamais dépasser la place libre.
        for (int i = 0; i < n; i++) {
            tight[i] = reach[i];
            for (int j = Math.max(0, i - 2); j <= Math.min(n - 1, i + 2); j++) tight[i] = Math.min(tight[i], reach[j]);
        }
        double yaw = 0;
        for (int i = 0; i < n; i++) {
            Sample s = run.get(i);
            double r = 0;
            Vec focus = Vec.ZERO;
            int near = 0;
            for (int j = Math.max(0, i - 1); j <= Math.min(n - 1, i + 1); j++, near++) {
                r += tight[j];
                focus = focus.add(run.get(j).focus);
            }
            Vec at = s.eye.lerp(spot(s.focus, s.distance, choice[i]), r / near);
            CameraPose pose = CameraPose.lookingAt(at, focus.scale(1. / near), 0);
            // Angle continu : passer de 179 à -179 ferait un tour complet.
            yaw = i == 0 ? pose.yaw() : yaw + io.github.yanney.brollstudio.math.Ease.wrap(pose.yaw() - yaw);
            out.add(new Key(s.tick, at.x(), at.y(), at.z(), (float) yaw, (float) pose.pitch(), cut && i == n - 1));
        }
    }

    /** Le meilleur angle à chaque instant, en comptant ce que coûte de tourner. */
    private static int[] choose(List<Sample> run) {
        int n = run.size(), m = ANGLES * SLOPES.length;
        double[] total = run.getFirst().cost.clone();
        int[][] before = new int[n][m];
        for (int i = 1; i < n; i++) {
            double[] next = new double[m];
            for (int to = 0; to < m; to++) {
                next[to] = Double.MAX_VALUE;
                for (int k = 0; k < m; k++) {
                    double c = total[k] + turn(k, to);
                    if (c < next[to]) {
                        next[to] = c;
                        before[i][to] = k;
                    }
                }
                next[to] += run.get(i).cost[to];
            }
            total = next;
        }
        int best = 0;
        for (int i = 1; i < m; i++) if (total[i] < total[best]) best = i;
        int[] choice = new int[n];
        for (int i = n - 1; i >= 0; i--) {
            choice[i] = best;
            best = before[i][best];
        }
        return choice;
    }

    private static double turn(int a, int b) {
        int steps = Math.abs(a % ANGLES - b % ANGLES);
        steps = Math.min(steps, ANGLES - steps);
        // Sauter plusieurs crans d'un coup donne le tournis : on préfère y aller cran par cran.
        return steps * steps * 2.5 + (a / ANGLES != b / ANGLES ? 1.5 : 0);
    }
}
