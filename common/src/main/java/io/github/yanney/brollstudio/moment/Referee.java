package io.github.yanney.brollstudio.moment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Regarde les barres de vie d'un combat : Cobblemon les fait descendre petit à petit, un coup est toute la descente. */
final class Referee {
    /** @param loss part de la vie perdue, de 0 à 1 */
    record Blow(int tick, UUID victim, String name, boolean ally, double loss, boolean ko) {
        boolean strong() {
            return ko || loss >= .35;
        }
    }

    /** La barre s'est arrêtée depuis tant de ticks : le coup est fini. */
    private static final int STILL = 8;
    private static final double DOWN = 1e-3;

    private static final class Bar {
        final Fight.Fighter who;
        double full, now;
        int since = -1, still;

        Bar(Fight.Fighter who) {
            this.who = who;
            full = now = who.health();
        }

        Blow blow() {
            Blow b = new Blow(since, who.id(), who.name(), who.ally(), full - now, now <= DOWN);
            since = -1;
            return b;
        }
    }

    private final Map<UUID, Bar> bars = new HashMap<>();

    void forget() {
        bars.clear();
    }

    /** @return les coups qui viennent de finir */
    List<Blow> watch(Fight fight, int tick) {
        List<Blow> blows = new ArrayList<>();
        for (Fight.Fighter f : fight.fighters()) {
            Bar bar = bars.computeIfAbsent(f.id(), id -> new Bar(f));
            if (f.health() < bar.now - 1e-5) {
                if (bar.since < 0) {
                    bar.since = tick;
                    bar.full = bar.now;
                }
                bar.still = 0;
            } else if (bar.since >= 0) {
                bar.still++;
            }
            bar.now = f.health();
            if (bar.since >= 0 && (bar.now <= DOWN || bar.still >= STILL)) blows.add(bar.blow());
        }
        // Rappelé ou retiré pendant que sa barre descendait.
        for (Iterator<Map.Entry<UUID, Bar>> it = bars.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (fight.fighters().stream().anyMatch(f -> f.id().equals(e.getKey()))) continue;
            if (e.getValue().since >= 0) blows.add(e.getValue().blow());
            it.remove();
        }
        return blows;
    }
}
