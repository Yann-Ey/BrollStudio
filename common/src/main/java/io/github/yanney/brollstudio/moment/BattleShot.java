package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.moment.OutsideShot.Key;
import io.github.yanney.brollstudio.moment.OutsideShot.Sample;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Un combat filmé comme à la télévision : derrière l'épaule pendant que le joueur choisit, de profil pendant les attaques,
 * de près sur les gros coups. La caméra change de place d'un coup, jamais en tournant, et reste toujours du même côté des
 * deux Pokémon : sinon ils sembleraient avoir échangé leurs places.
 */
final class BattleShot {
    /** Un combattant à cet instant, avec la place libre autour de lui. */
    record Body(UUID id, boolean ally, Sample at) {}

    /** L'état du combat, noté en même temps que le joueur. */
    record Beat(int tick, boolean choosing, List<Body> bodies) {}

    private enum Role {
        /** Personne sur le terrain : on suit le joueur. */
        WIDE(0, 0, 1, -1),
        SHOULDER(152, 0, .95, 16), PROFILE(90, 0, .72, 8), HIT(35, -35, .65, 8);

        /** Angle de la caméra par rapport au regard du combattant, s'il est à nous ou en face. */
        final double ally, foe, distance;
        final int height;

        Role(double ally, double foe, double distance, int height) {
            this.ally = ally;
            this.foe = foe;
            this.distance = distance;
            this.height = height;
        }
    }

    /** Un bout de combat filmé de la même place. */
    private record Take(Role role, UUID who, boolean ally, int from, int to) {}

    /** Un gros coup se voit de juste avant l'impact à un peu après, en ticks. */
    private static final int BEFORE = 20, AFTER = 50;
    /** En dessous, un plan n'a pas le temps d'être compris. */
    private static final int SHORTEST = 3;

    private BattleShot() {}

    /** @param run le joueur, une fois par seconde, sur toute la durée du plan */
    static List<Key> path(List<Sample> run, List<Beat> beats, List<Referee.Blow> blows, Plan plan) {
        Beat[] at = new Beat[run.size()];
        for (int i = 0; i < at.length; i++) for (Beat b : beats) if (b.tick == run.get(i).tick()) at[i] = b;
        List<Take> takes = takes(at, run, blows);
        List<Key> best = null;
        double least = Double.MAX_VALUE;
        for (int side : new int[] {1, -1}) {
            List<Key> keys = new ArrayList<>();
            double cost = 0;
            for (Take t : takes) cost += film(t, run, at, plan, side, keys);
            if (cost < least) {
                least = cost;
                best = keys;
            }
        }
        return best == null ? List.of() : best;
    }

    private static Body body(Beat b, UUID who) {
        if (b != null) for (Body x : b.bodies) if (x.id.equals(who)) return x;
        return null;
    }

    private static List<Take> takes(Beat[] at, List<Sample> run, List<Referee.Blow> blows) {
        int n = at.length;
        Role[] role = new Role[n];
        Body[] who = new Body[n];
        for (int i = 0; i < n; i++) {
            role[i] = Role.WIDE;
            if (at[i] == null) continue;
            Body ours = null;
            for (Body b : at[i].bodies) if (b.ally && b.at.other() != null && ours == null) ours = b;
            if (ours != null) {
                role[i] = at[i].choosing ? Role.SHOULDER : Role.PROFILE;
                who[i] = ours;
            }
            Referee.Blow hit = null;
            for (Referee.Blow b : blows) {
                if (!b.strong() || at[i].tick < b.tick() - BEFORE || at[i].tick >= b.tick() + AFTER || body(at[i], b.victim()) == null) continue;
                if (hit == null || b.ko() && !hit.ko()) hit = b;
            }
            if (hit != null) {
                role[i] = Role.HIT;
                who[i] = body(at[i], hit.victim());
            }
        }
        // Un plan trop court prolonge celui d'avant, quand son Pokémon est encore là.
        for (int i = 1, end; i < n; i = end) {
            for (end = i + 1; end < n && same(role, who, i, end); end++) ;
            if (same(role, who, i, i - 1) || role[i] == Role.HIT || role[i] == Role.WIDE || role[i - 1] == Role.WIDE || end - i >= SHORTEST) continue;
            boolean stays = true;
            for (int j = i; j < end; j++) stays &= body(at[j], who[i - 1].id) != null;
            if (!stays) continue;
            for (int j = i; j < end; j++) {
                who[j] = body(at[j], who[i - 1].id);
                role[j] = role[i - 1];
            }
        }
        List<Take> takes = new ArrayList<>();
        for (int i = 0, end; i < n; i = end) {
            for (end = i + 1; end < n && same(role, who, i, end); end++) ;
            takes.add(new Take(role[i], who[i] == null ? null : who[i].id, who[i] != null && who[i].ally, i, end));
        }
        return takes;
    }

    private static boolean same(Role[] role, Body[] who, int a, int b) {
        return role[a] == role[b] && (role[a] == Role.WIDE || who[a].id.equals(who[b].id));
    }

    /** @return ce que coûtent les obstacles de ce côté */
    private static double film(Take t, List<Sample> run, Beat[] at, Plan plan, int side, List<Key> out) {
        List<Sample> seen = new ArrayList<>();
        // Un point de plus : la caméra vit jusqu'à la coupe au lieu de se figer une seconde avant.
        boolean last = t.to == run.size();
        for (int i = t.from; i < (last ? t.to : t.to + 1); i++) {
            Sample s = run.get(i);
            if (t.who != null) {
                Body b = body(at[i], t.who);
                s = b != null ? b.at : seen.getLast().at(s.tick());
            }
            seen.add(s);
        }
        Plan p = plan.copy(plan.id);
        p.move = Plan.Move.FREE;
        p.distance = plan.distance * t.role.distance;
        p.distanceEnd = plan.distanceEnd * t.role.distance;
        if (p.height < 0) p.height = t.role.height;
        List<Key> keys = new ArrayList<>();
        double cost = 0;
        if (t.who == null) keys.addAll(OutsideShot.path(seen, p));
        else cost = OutsideShot.from(seen, p, side * (t.ally ? t.role.ally : t.role.foe), keys);
        if (!last) {
            Key k = keys.removeLast();
            keys.add(new Key(k.tick() - 1, k.x(), k.y(), k.z(), k.yaw(), k.pitch(), true));
        }
        out.addAll(keys);
        return cost;
    }
}
