package io.github.yanney.brollstudio.recap;

import io.github.yanney.brollstudio.moment.Journal;
import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.montage.Rushes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** Une partie racontée d'une traite : tout ce qui s'y est passé, réussites et ratés, avec l'heure dans la vidéo d'OBS. */
public record Recap(String world, long start, int seconds, List<Entry> entries, Map<Kind, Integer> counts) {
    private static final int SECOND = 20;
    /** À partir de là, une réaction est parmi les plus fortes. */
    private static final double STRONG = 50;

    /**
     * @param key   ce qui la reconnaît dans le journal, pour garder son étoile
     * @param tick  dans le replay
     * @param filmed le tick que montrent ses plans : une capture se filme au lancer de la Ball
     * @param video la vidéo d'OBS où on la voit, ou {@code null}
     * @param at    où, en secondes depuis le début de cette vidéo
     */
    public record Entry(String key, Kind kind, String name, int tick, int filmed, Rushes.Rush video, double at, boolean star) {
        Entry starred(boolean on) {
            return new Entry(key, kind, name, tick, filmed, video, at, on);
        }
    }

    /** @param title le nom à donner à une réaction */
    static Recap of(Journal j, List<Rushes.Rush> rushes, List<Reactions.Heard> heard, Function<Reactions.Heard, String> title) {
        List<Entry> all = new ArrayList<>();
        for (Journal.Moment m : j.moments) all.add(entry(j, rushes, m.tick() + "|" + m.name(), m.kind(), m.name(), Math.max(0, m.from() >= 0 && m.kind() != Kind.BATTLE ? m.from() : m.tick()), m.filmed(), m.kind().great()));
        for (Reactions.Heard h : heard) {
            int tick = j.tick(h.time());
            if (tick >= 0) all.add(entry(j, rushes, "voix|" + h.time(), Kind.REACTION, title.apply(h), tick, tick, h.strength() >= STRONG));
        }
        all.sort(Comparator.comparingInt(Entry::tick));
        Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        for (Entry e : all) counts.merge(e.kind, 1, Integer::sum);
        return new Recap(j.world, j.time(0), j.length() / SECOND, List.copyOf(all), counts);
    }

    private static Entry entry(Journal j, List<Rushes.Rush> rushes, String key, Kind kind, String name, int tick, int filmed, boolean star) {
        Boolean mine = j.marked(key);
        long time = j.time(tick);
        for (Rushes.Rush r : rushes) {
            double at = time < 0 ? -1 : r.at(time);
            if (at >= 0) return new Entry(key, kind, name, tick, filmed, r, at, mine != null ? mine : star);
        }
        return new Entry(key, kind, name, tick, filmed, null, tick / (double) SECOND, mine != null ? mine : star);
    }

    Recap starred(String key, boolean on) {
        return new Recap(world, start, seconds, entries.stream().map(e -> e.key.equals(key) ? e.starred(on) : e).toList(), counts);
    }

    /** 1:02:03, ou 02:03 avant la première heure. */
    public static String clock(double seconds) {
        long s = Math.max(0, (long) seconds);
        return s < 3600 ? String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60) : String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }
}
