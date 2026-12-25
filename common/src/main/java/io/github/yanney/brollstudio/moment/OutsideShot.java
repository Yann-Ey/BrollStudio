package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;

import java.util.ArrayList;
import java.util.List;

/**
 * Un plan vu du dehors, calculé tout seul. Pendant le jeu on note chaque seconde la place libre autour du joueur ; le
 * chemin de la caméra n'est choisi qu'à l'ouverture du replay, donc on peut le refaire avec un autre préréglage.
 */
public final class OutsideShot {
    static final int ANGLES = 12;
    static final int[] SLOPES = {5, 20, 42, 66};
    /** Jusqu'où l'on cherche un obstacle, en blocs. */
    static final double REACH = 16;
    /** Au-delà, le joueur s'est téléporté : la caméra coupe au lieu de traverser le monde. */
    static final double JUMP = 24;
    /** Le plus vite qu'un joueur puisse tomber, en blocs par tick. */
    private static final double FALLING = 4;
    /** Dans un replay, un personnage est affiché avec ce retard, en ticks : en pleine chute, il est plusieurs blocs plus haut. */
    private static final double LAG = 2.5;
    /** Selon le calme demandé : vitesse d'une orbite en degrés par seconde, et pas que le joueur peut faire sans que la caméra bouge. */
    private static final double[] TURN = {20, 13, 8}, LEASH = {0, .8, 1.8};

    /** Part du trajet libre entre deux points, de 0 à 1. */
    public interface Sight {
        double clear(Vec from, Vec to);

        /** La même vue, arrêtée aussi par ceux qui se trouvent sur le trajet. Celui qu'on regarde ne se cache pas lui-même. */
        default Sight past(List<Subject> crowd) {
            return (from, to) -> {
                double clear = clear(from, to);
                for (Subject s : crowd) clear = Math.min(clear, reach(s, from, to));
                return clear;
            };
        }
    }

    /** Ailes et queues dépassent du volume que donne le jeu, en blocs. */
    private static final double WINGS = .5;

    /** Part du trajet avant d'entrer dans ce personnage, ou 1 si le trajet l'évite, en part ou s'y termine. */
    private static double reach(Subject s, Vec from, Vec to) {
        double r = s.width() / 2 + WINGS, in = 0, out = 1;
        double[] a = {from.x(), from.y(), from.z()}, b = {to.x(), to.y(), to.z()};
        double[] low = {s.feet().x() - r, s.feet().y(), s.feet().z() - r}, high = {s.feet().x() + r, s.feet().y() + s.height() + WINGS, s.feet().z() + r};
        for (int i = 0; i < 3; i++) {
            double d = b[i] - a[i];
            if (Math.abs(d) < 1e-9) {
                if (a[i] < low[i] || a[i] > high[i]) return 1;
                continue;
            }
            double t0 = (low[i] - a[i]) / d, t1 = (high[i] - a[i]) / d;
            in = Math.max(in, Math.min(t0, t1));
            out = Math.min(out, Math.max(t0, t1));
        }
        return in <= 0 || in >= out || out >= 1 ? 1 : in;
    }

    /**
     * Ce qu'on sait d'un instant.
     *
     * @param other ce que le joueur regarde, ou {@code null}
     * @param free  place libre depuis les yeux dans chaque direction, en décimètres
     * @param blind un bit par direction d'où l'on ne verrait pas l'autre
     * @param own   taille de celui qu'on filme, ou 0 pour le joueur
     * @param jumped il vient d'arriver là d'un coup : téléporté, ou réapparu
     */
    public record Sample(int tick, String dimension, Vec eye, double yaw, Vec other, double size, int[] free, long blind, double own, boolean jumped) {
        /** Le même instant, plus tard. */
        Sample at(int later) {
            return new Sample(later, dimension, eye, yaw, other, size, free, blind, own, false);
        }

        Sample landed(boolean jumped) {
            return new Sample(tick, dimension, eye, yaw, other, size, free, blind, own, jumped);
        }

        double apart() {
            return other == null ? 0 : other.sub(eye).length();
        }

        /** 1 : l'autre fait partie du plan. Trop loin il ne compte plus, sinon le joueur devient minuscule pour montrer un point. */
        double together() {
            return other == null ? 0 : Math.clamp((14 - apart()) / 5, 0, 1);
        }
    }

    /** @param cut la caméra saute au point suivant au lieu d'y glisser */
    public record Key(int tick, double x, double y, double z, float yaw, float pitch, boolean cut) {}

    private OutsideShot() {}

    /** @param other ce que le joueur regarde, ou {@code null} */
    static Sample look(int tick, String dimension, Subject self, Subject other, Sight sight) {
        return look(tick, dimension, self, other, sight, 0);
    }

    /** Un Pokémon peut faire trente centimètres ou neuf mètres : la distance suit sa taille. */
    static Sample fighter(int tick, String dimension, Subject self, Subject other, Sight sight) {
        return look(tick, dimension, self, other, sight, Math.max(self.height(), self.width()));
    }

    private static Sample look(int tick, String dimension, Subject self, Subject other, Sight sight, double own) {
        Vec eye = self.feet().add(0, self.height() * .85, 0);
        Vec seen = other == null ? null : other.feet().add(0, other.height() * .6, 0);
        int[] free = new int[ANGLES * SLOPES.length];
        long blind = 0;
        double size = other == null ? 0 : other.height();
        for (int i = 0; i < free.length; i++) {
            Vec way = way(i % ANGLES * 360. / ANGLES, SLOPES[i / ANGLES]);
            double clear = sight.clear(eye, eye.add(way.scale(REACH))) * REACH;
            // Un peu en avant du mur, sinon on voit à travers.
            free[i] = (int) Math.max(0, (clear >= REACH ? REACH : clear - .35) * 10);
            if (seen != null && sight.clear(eye.add(way.scale(Math.min(free[i] / 10., 5))), seen) < .97) blind |= 1L << i;
        }
        return new Sample(tick, dimension, round(eye), Math.rint(self.yaw()), seen == null ? null : round(seen), size, free, blind, Math.rint(own * 100) / 100, false);
    }

    /** Un journal d'une heure tient en un ou deux mégaoctets. */
    private static Vec round(Vec v) {
        return new Vec(Math.rint(v.x() * 100) / 100, Math.rint(v.y() * 100) / 100, Math.rint(v.z() * 100) / 100);
    }

    /** Direction qui part du joueur, à cet angle et à cette hauteur. */
    static Vec way(double angle, double slope) {
        double s = Math.toRadians(slope);
        return Vec.heading(angle).scale(Math.cos(s)).add(0, Math.sin(s), 0);
    }

    static List<Key> path(List<Sample> known, Plan plan) {
        List<Sample> samples = foreseen(known);
        List<Key> keys = new ArrayList<>();
        int from = 0;
        for (int i = 1; i <= samples.size(); i++) {
            if (i < samples.size() && follows(samples.get(i - 1), samples.get(i))) continue;
            if (plan.move == Plan.Move.FIXED) still(samples.subList(from, i), plan, i < samples.size(), keys);
            else segment(samples, from, i, plan, Double.NaN, keys);
            from = i;
        }
        return keys;
    }

    /** Le replay connaît la suite : la caméra se tourne vers un Pokémon une mesure avant qu'il apparaisse, il entre donc en plein cadre. */
    private static List<Sample> foreseen(List<Sample> samples) {
        List<Sample> out = new ArrayList<>(samples);
        for (int i = 1; i < samples.size(); i++) {
            Sample s = samples.get(i - 1), next = samples.get(i);
            if (s.other == null && next.other != null && follows(s, next)) {
                out.set(i - 1, new Sample(s.tick, s.dimension, s.eye, s.yaw, next.other, next.size, s.free, s.blind, s.own, s.jumped));
            }
        }
        return out;
    }

    /** Filme tout le passage d'une seule place : à cet angle du regard de celui qu'on suit. @return ce que coûtent les obstacles */
    static double from(List<Sample> run, Plan plan, double lean, List<Key> out) {
        return segment(run, 0, run.size(), plan, lean, out);
    }

    /** Une chute de cent blocs en deux secondes n'est pas une téléportation. */
    static boolean follows(Sample a, Sample b) {
        if (b.jumped || !a.dimension.equals(b.dimension)) return false;
        Vec d = b.eye.sub(a.eye);
        return d.length() < JUMP || Math.hypot(d.x(), d.z()) < JUMP && d.y() < 0 && -d.y() <= FALLING * (b.tick - a.tick) + 2;
    }

    /** Une mesure par seconde : les plans qui durent sont réglés sur ce rythme, et une chute est mesurée plus souvent. */
    static List<Sample> paced(List<Sample> all) {
        List<Sample> out = new ArrayList<>();
        for (Sample s : all) if (out.isEmpty() || s.jumped || s == all.getLast() || s.tick - out.getLast().tick >= 20) out.add(s);
        return out;
    }

    /** Distance qui montre le joueur en entier, et l'autre s'il n'est pas trop loin, avec cet angle de vue. */
    static double normal(Sample s, double fov) {
        double wide = (s.own == 0 ? 3.4 : 1.6 + s.own) + (Math.min(s.apart(), 9) * .3 + Math.min(s.size, 8) * .5) * s.together();
        return wide * Math.tan(Math.toRadians(35)) / Math.tan(Math.toRadians(fov / 2));
    }

    /** @param lean angle imposé par rapport au regard, ou NaN pour celui du préréglage */
    private static double segment(List<Sample> all, int from, int to, Plan plan, double lean, List<Key> out) {
        List<Sample> run = all.subList(from, to);
        int n = run.size(), first = all.getFirst().tick, length = Math.max(1, all.getLast().tick - first);
        double[] wanted = new double[n];
        for (int i = 0; i < n; i++) {
            double t = Ease.smooth((run.get(i).tick - first) / (double) length);
            wanted[i] = normal(run.get(i), Ease.lerp(plan.fov, plan.fovEnd, t)) * Ease.lerp(plan.distance, plan.distanceEnd, t);
        }
        // Une orbite peut partir de n'importe où et un profil a deux côtés : on garde le départ d'où l'on voit le mieux.
        double[] starts = !Double.isNaN(lean) ? new double[] {lean} : switch (plan.move) {
            case ORBIT -> new double[] {0, 30, 60, 90, 120, 150, 180, 210, 240, 270, 300, 330};
            case SIDE -> plan.tall ? new double[] {150, -150} : new double[] {90, -90};
            default -> new double[] {0};
        };
        double best = Double.MAX_VALUE;
        List<Key> kept = List.of();
        for (double start : starts) {
            double[] a = angles(run, plan.move, TURN[plan.calm], start, !Double.isNaN(lean));
            int[] c = new int[n];
            double cost = choose(run, wanted, a, plan, c);
            List<Key> keys = new ArrayList<>(n);
            place(run, plan, wanted, a, c, to < all.size(), keys);
            if (starts.length > 1) cost += missed(run, keys, plan);
            if (cost < best) {
                best = cost;
                kept = keys;
            }
        }
        out.addAll(kept);
        return best;
    }

    /** Ce que coûte de mal voir l'autre : au bord de l'image, ou dans l'alignement du joueur, où l'un cache l'autre. */
    private static double missed(List<Sample> run, List<Key> keys, Plan plan) {
        double sum = 0;
        for (int i = 0; i < run.size(); i++) {
            Sample s = run.get(i);
            if (s.other == null) continue;
            Key k = keys.get(i);
            Vec at = new Vec(k.x, k.y, k.z);
            double edge = edge(s.other.sub(at), k.yaw, k.pitch, Math.min(plan.fov, plan.fovEnd), plan.aspect());
            double line = Math.abs(Math.cos(Math.toRadians(at.sub(s.eye).yaw() - s.other.sub(s.eye).yaw())));
            sum += s.together() * (3 * Math.clamp((edge - .55) / .45, 0, 1) + 1.5 * (plan.tall ? aligned(line) : line));
        }
        return sum;
    }

    /** Où tombe un point dans l'image : 0 au centre, 1 au bord, davantage en dehors. */
    static double edge(Vec to, double yaw, double pitch, double fov, double aspect) {
        double tall = Math.tan(Math.toRadians(fov / 2)), side = Math.toRadians(Ease.wrap(to.yaw() - yaw)), up = Math.toRadians(to.pitch() - pitch);
        return Math.abs(side) > 1.5 ? 9 : Math.max(Math.abs(Math.tan(side)) / (tall * aspect), Math.abs(Math.tan(up)) / tall);
    }

    /** Une seule place pour tout le passage : là où l'on voit le mieux l'endroit où le joueur est resté. */
    private static void still(List<Sample> run, Plan plan, boolean cut, List<Key> out) {
        Vec sum = Vec.ZERO;
        for (Sample s : run) sum = sum.add(s.eye);
        Vec middle = sum.scale(1. / run.size());
        Sample at = run.getFirst();
        double around = 0;
        for (Sample s : run) {
            if (s.eye.sub(middle).length() < at.eye.sub(middle).length()) at = s;
            around += s.eye.sub(middle).length() / run.size();
        }
        // Plus le joueur se promène, plus on recule.
        double wanted = Math.min(REACH, normal(at, Math.min(plan.fov, plan.fovEnd)) * plan.distance + around);
        double best = Double.MAX_VALUE;
        Vec eye = at.eye;
        for (int i = 0; i < at.free.length; i++) {
            double slope = plan.height >= 0 && Math.abs(plan.height - SLOPES[i / ANGLES]) < 13 ? plan.height : SLOPES[i / ANGLES];
            Vec here = at.eye.add(way(i % ANGLES * 360. / ANGLES, slope).scale(Math.min(wanted, at.free[i] / 10.)));
            double c = cost(at, i, wanted, Double.NaN, plan) + 12 * lost(run, here, at.eye, Math.min(plan.fov, plan.fovEnd), plan.aspect());
            if (c < best) {
                best = c;
                eye = here;
            }
        }
        Vec d = at.eye.sub(eye);
        for (Sample s : run.size() == 1 ? run : List.of(run.getFirst(), run.getLast())) {
            out.add(new Key(s.tick, eye.x(), eye.y(), eye.z(), (float) d.yaw(), (float) d.pitch(), cut && s == run.getLast()));
        }
    }

    /** La part du passage où le joueur sort de l'image d'une caméra qui ne bouge pas. */
    private static double lost(List<Sample> run, Vec eye, Vec look, double fov, double aspect) {
        Vec d = look.sub(eye);
        int out = 0;
        for (Sample s : run) if (edge(s.eye.sub(eye), d.yaw(), d.pitch(), fov, aspect) > .85) out++;
        return (double) out / run.size();
    }

    /** L'angle voulu à chaque instant, ou {@code null} si tout convient. */
    private static double[] angles(List<Sample> run, Plan.Move move, double turn, double start, boolean lean) {
        if (!lean && (move == Plan.Move.FREE || move == Plan.Move.BATTLE)) return null;
        double[] a = new double[run.size()];
        for (int i = 0; i < a.length; i++) {
            Sample s = run.get(i);
            if (move == Plan.Move.ORBIT) {
                a[i] = start + (s.tick - run.getFirst().tick) / 20. * turn;
                continue;
            }
            Vec facing = Vec.ZERO;
            // La souris bouge sans arrêt : la caméra suit la direction moyenne.
            for (int j = Math.max(0, i - 2); j <= Math.min(a.length - 1, i + 2); j++) {
                Sample o = run.get(j);
                Vec at = o.other == null ? Vec.heading(o.yaw) : new Vec(o.other.x() - o.eye.x(), 0, o.other.z() - o.eye.z());
                facing = facing.add(at.length() < .1 ? Vec.heading(o.yaw) : at.scale(1 / at.length()));
            }
            if (lean) {
                a[i] = facing.yaw() + start;
                continue;
            }
            a[i] = facing.yaw() + (move == Plan.Move.BEHIND ? 180 : move == Plan.Move.SIDE ? start : 0);
            // Pile derrière, le joueur cache ce qu'il regarde ; pile devant, c'est l'autre qui le cache.
            if (move != Plan.Move.SIDE) a[i] += 22;
        }
        return a;
    }

    /** Le meilleur passage d'une direction à l'autre, en comptant ce que coûte de tourner. @return le coût total */
    private static double choose(List<Sample> run, double[] wanted, double[] angle, Plan plan, int[] choice) {
        int n = run.size(), m = ANGLES * SLOPES.length;
        double[] total = new double[m];
        int[][] before = new int[n][m];
        for (int i = 0; i < n; i++) {
            double[] next = new double[m];
            for (int to = 0; to < m; to++) {
                if (i > 0) {
                    next[to] = Double.MAX_VALUE;
                    for (int k = 0; k < m; k++) {
                        double c = total[k] + turn(k, to) * (angle == null ? 2.5 : .5);
                        if (c < next[to]) {
                            next[to] = c;
                            before[i][to] = k;
                        }
                    }
                }
                next[to] += cost(run.get(i), to, wanted[i], angle == null ? Double.NaN : angle[i], plan);
            }
            total = next;
        }
        int best = 0;
        for (int i = 1; i < m; i++) if (total[i] < total[best]) best = i;
        double cost = total[best];
        for (int i = n - 1; i >= 0; i--) {
            choice[i] = best;
            best = before[i][best];
        }
        return cost;
    }

    private static double cost(Sample s, int i, double wanted, double angle, Plan plan) {
        int height = plan.height;
        double at = Math.min(Math.min(wanted, REACH), s.free[i] / 10.);
        double c = (1 - at / Math.min(wanted, REACH)) * 6 + (at < 1.8 ? 5 : 0) + ((s.blind >> i & 1) != 0 ? 3 : 0);
        double here = i % ANGLES * 360. / ANGLES;
        if (!Double.isNaN(angle)) {
            double off = Math.abs(Ease.wrap(here - angle)) / 30;
            c += off < .51 ? 0 : off * off * 1.2;
        } else if (s.other != null) {
            // De côté, l'un ne cache pas l'autre. Dans une image haute et étroite, ils se tiennent plutôt en profondeur.
            double line = Math.abs(Math.cos(Math.toRadians(here - s.other.sub(s.eye).yaw())));
            c += 1.5 * s.together() * (plan.tall ? aligned(line) : line);
        }
        return c + Math.abs(SLOPES[i / ANGLES] - (height < 0 ? 10 : height)) * (height < 0 ? .04 : .08);
    }

    /** Presque l'un derrière l'autre, sans se cacher : 0 à trente degrés de leur alignement. */
    private static double aligned(double line) {
        return Math.min(1, Math.abs(line - .87) * 2);
    }

    private static double turn(int a, int b) {
        int steps = Math.abs(a % ANGLES - b % ANGLES);
        steps = Math.min(steps, ANGLES - steps);
        // Sauter plusieurs crans d'un coup donne le tournis : on préfère y aller cran par cran.
        return steps * steps + (a / ANGLES != b / ANGLES ? .6 : 0);
    }

    private static void place(List<Sample> run, Plan plan, double[] wanted, double[] angle, int[] choice, boolean cut, List<Key> out) {
        int n = run.size();
        double[] far = new double[n], tight = new double[n], around = new double[n], up = new double[n];
        for (int i = 0; i < n; i++) {
            Sample s = run.get(i);
            int step = choice[i] % ANGLES, slope = choice[i] / ANGLES;
            around[i] = step * 360. / ANGLES;
            up[i] = SLOPES[slope];
            double free = s.free[choice[i]] / 10.;
            // Entre deux directions mesurées, la plus gênée des deux décide.
            if (angle != null && Math.abs(Ease.wrap(angle[i] - around[i])) <= 15.1) {
                int side = Ease.wrap(angle[i] - around[i]) < 0 ? ANGLES - 1 : 1;
                free = Math.min(free, s.free[slope * ANGLES + (step + side) % ANGLES] / 10.);
                around[i] = angle[i];
            }
            if (plan.height >= 0 && Math.abs(plan.height - up[i]) < 13) up[i] = plan.height;
            // Rien vu jusqu'au bout de la mesure : au-dessus du vide ou d'une plaine, on peut aller plus loin.
            far[i] = free >= REACH ? wanted[i] : Math.min(wanted[i], free);
            if (i > 0) around[i] = around[i - 1] + Ease.wrap(around[i] - around[i - 1]);
        }
        // La caméra avance avant l'obstacle et recule après, sans jamais dépasser la place libre.
        for (int i = 0; i < n; i++) {
            tight[i] = far[i];
            for (int j = Math.max(0, i - 2); j <= Math.min(n - 1, i + 2); j++) tight[i] = Math.min(tight[i], far[j] < wanted[j] - .01 ? far[j] : Double.MAX_VALUE);
        }
        Vec[] middle = steady(run, far, wanted, plan.calm);
        double yaw = 0;
        for (int i = 0; i < n; i++) {
            Sample s = run.get(i);
            double r = 0, a = 0, u = 0, w = 0;
            Vec aside = Vec.ZERO;
            for (int j = Math.max(0, i - 1); j <= Math.min(n - 1, i + 1); j++) {
                double k = j == i ? 2 : 1;
                r += tight[j] * k;
                a += around[j] * k;
                u += up[j] * k;
                w += k;
                // Regarde un peu vers l'autre ; quand il arrive ou s'en va, l'image glisse au lieu de sauter.
                Sample o = run.get(j);
                if (o.other != null) aside = aside.add(o.other.sub(o.eye).scale(k * o.together() * Math.min(.45, 4 / Math.max(.1, o.apart()))));
            }
            double fall = i == 0 || !follows(run.get(i - 1), s) ? 0 : (run.get(i - 1).eye.y() - s.eye.y()) / (s.tick - run.get(i - 1).tick);
            Vec seen = fall > .5 ? middle[i].add(0, fall * LAG, 0) : middle[i];
            Vec at = seen.add(way(a / w, u / w).scale(r / w));
            // En vertical, le bas de l'image est caché par le texte et les boutons des applications : le sujet se tient un peu plus haut.
            double low = plan.tall ? .35 + .1 * r / w * 2 * Math.tan(Math.toRadians(plan.fov / 2.)) : .35;
            Vec self = seen.add(0, -low, 0), look = framed(at, self, self.add(aside.scale(1 / w)), Math.min(plan.fov, plan.fovEnd), plan.aspect());
            Vec d = look.sub(at);
            // Angle continu : passer de 179 à -179 ferait un tour complet.
            yaw = i == 0 ? d.yaw() : yaw + Ease.wrap(d.yaw() - yaw);
            out.add(new Key(s.tick, at.x(), at.y(), at.z(), (float) yaw, (float) d.pitch(), cut && i == n - 1));
        }
    }

    /**
     * Le point que la caméra suit. Comme un cadreur, elle laisse le joueur bouger un peu dans l'image, puis l'accompagne en
     * douceur. Près d'un mur elle colle au joueur : la place libre n'est mesurée que depuis lui.
     */
    static Vec[] steady(List<Sample> run, double[] far, double[] wanted, int calm) {
        int n = run.size(), window = calm * 2;
        Vec[] held = new Vec[n], out = new Vec[n];
        for (int i = 0; i < n; i++) {
            Vec eye = run.get(i).eye;
            Vec away = i == 0 ? Vec.ZERO : held[i - 1].sub(eye);
            held[i] = away.length() <= LEASH[calm] ? eye.add(away) : eye.add(away.scale(LEASH[calm] / away.length()));
        }
        for (int i = 0; i < n; i++) {
            Vec sum = Vec.ZERO;
            double weight = 0;
            for (int j = Math.max(0, i - window); j <= Math.min(n - 1, i + window); j++) {
                double w = window + 1 - Math.abs(i - j);
                sum = sum.add(held[j].scale(w));
                weight += w;
            }
            // Loin d'un mur, elle est libre ; en approchant elle rejoint le joueur petit à petit, sinon un simple tronc la ferait sursauter.
            double room = 1;
            for (int j = Math.max(0, i - window); j <= Math.min(n - 1, i + window); j++) {
                if (far[j] < wanted[j] - .01) room = Math.min(room, Math.max(0, Math.abs(i - j) - 1.) / Math.max(1, window));
            }
            Vec eye = run.get(i).eye, drift = sum.scale(1 / weight).sub(eye);
            // Un joueur qui court garde sa place dans l'image.
            out[i] = eye.add(drift.scale(room * Math.min(1, 2.5 / Math.max(.01, drift.length()))));
        }
        return out;
    }

    /** Le joueur reste toujours dans l'image : on tourne vers l'autre seulement autant que l'angle de vue le permet. */
    private static Vec framed(Vec at, Vec self, Vec look, double fov, double aspect) {
        double half = Math.toDegrees(Math.atan(Math.tan(Math.toRadians(fov / 2)) * aspect)) * .6;
        double off = Math.abs(Ease.wrap(look.sub(at).yaw() - self.sub(at).yaw()));
        return off <= half ? look : self.lerp(look, half / off);
    }
}
