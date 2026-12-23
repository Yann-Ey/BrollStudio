package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.film.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Ce qui s'est passé pendant un enregistrement Flashback, une ligne à la fois : si le jeu plante, tout ce qui précède est
 * déjà sur le disque. Les plans sont calculés à partir de là, à l'ouverture du replay.
 */
public final class Journal {
    /** Un moment. {@code from} et {@code to} : passage choisi par le joueur, ou -1. */
    public record Moment(Kind kind, String name, int tick, int from, int to) {}

    /** Un plan prêt à être ajouté à Flashback. {@code hour} : heure du jour, ou -1 pour celle du replay. */
    public record Shot(String name, int start, int end, int fov, int fovEnd, double speed, int hour, List<OutsideShot.Key> keys) {}

    private record Line(OutsideShot.Sample s, Moment m, UUID who, Boolean added, BattleShot.Beat b, Referee.Blow h, Clock t, Boolean exported) {
        static Line of(Clock t) {
            return new Line(null, null, null, null, null, null, t, null);
        }
    }

    /** L'heure de l'ordinateur à ce tick. Le jeu ralentit et se met en pause : une seule heure de départ ne suffit pas. */
    record Clock(int tick, long time) {
        long at(int other) {
            return time + (other - tick) * 1000L / SECOND;
        }
    }

    /** Un passage du replay joué d'une traite, de tick à tick, et l'heure réelle de son début en millisecondes. */
    public record Span(int from, int to, long time) {}

    private static final int SECOND = 20;
    /** En millisecondes : l'avance ou le retard normal d'un tick, et le retard à partir duquel un plan est coupé en deux. */
    private static final int SLACK = 15, CUT = 200;

    public final List<OutsideShot.Sample> samples = new ArrayList<>();
    public final List<Moment> moments = new ArrayList<>();
    final List<BattleShot.Beat> beats = new ArrayList<>();
    final List<Referee.Blow> blows = new ArrayList<>();
    final List<Clock> clocks = new ArrayList<>();
    /** Le premier tick en retard, à l'heure la plus tôt vue depuis, ou {@code null} si le jeu suit. */
    private Clock slip;
    /** Le joueur qui enregistre : son pseudo est caché sur les plans. */
    UUID who;
    /** Les plans ont déjà été ajoutés : ceux qu'on efface dans Flashback ne reviennent pas. */
    boolean added;
    /** L'export automatique a déjà fait ce replay. */
    boolean exported;
    private final Path file;
    private final StringBuilder unsaved = new StringBuilder();

    Journal(Path file) {
        this.file = file;
    }

    static Journal read(Path file) {
        Journal j = new Journal(file);
        try {
            for (String text : Files.readAllLines(file)) {
                Line l;
                try {
                    l = Json.COMPACT.fromJson(text, Line.class);
                } catch (RuntimeException e) {
                    continue; // une ligne coupée par un plantage
                }
                if (l == null) continue;
                if (l.s != null && l.s.free() != null && l.s.free().length == OutsideShot.ANGLES * OutsideShot.SLOPES.length) j.samples.add(l.s);
                if (l.m != null && l.m.kind != null) j.moments.add(l.m);
                if (l.b != null && l.b.bodies() != null) j.beats.add(l.b);
                if (l.h != null) j.blows.add(l.h);
                if (l.who != null) j.who = l.who;
                if (l.t != null) j.clocks.add(l.t);
                j.added |= l.added != null;
                j.exported |= l.exported != null;
            }
        } catch (IOException ignored) {
            // Pas de journal pour ce replay.
        }
        return j;
    }

    void owner(UUID player) {
        who = player;
        write(new Line(null, null, player, null, null, null, null, null));
    }

    void sample(OutsideShot.Sample s) {
        samples.add(s);
        write(new Line(s, null, null, null, null, null, null, null));
        if (samples.size() % 10 == 0) save();
    }

    void beat(BattleShot.Beat b) {
        beats.add(b);
        write(new Line(null, null, null, null, b, null, null, null));
    }

    void blow(Referee.Blow b) {
        blows.add(b);
        write(new Line(null, null, null, null, null, b, null, null));
    }

    void moment(Moment m) {
        moments.add(m);
        write(new Line(null, m, null, null, null, null, null, null));
        save();
    }

    /**
     * À appeler à chaque tick. Le jeu rattrape aussitôt un simple à-coup : un retard ne compte que s'il dure une seconde, parce
     * que la partie a été en pause ou s'est vraiment figée.
     */
    void clock(int tick, long time) {
        Clock now = new Clock(tick, time);
        long late = clocks.isEmpty() ? -SLACK - 1 : time - clocks.getLast().at(tick);
        if (late > SLACK) {
            if (slip == null) slip = now;
            else if (time < slip.at(tick)) slip = new Clock(slip.tick, now.at(slip.tick));
            if (tick - slip.tick < SECOND) return;
            now = slip;
        }
        slip = null;
        if (Math.abs(late) <= SLACK) return;
        clocks.add(now);
        write(Line.of(now));
    }

    /** L'heure réelle de ce tick, en millisecondes depuis 1970, ou -1 si la partie a été enregistrée avant la version 0.5. */
    public long time(int tick) {
        Clock before = null;
        for (Clock c : clocks) if (before == null || c.tick <= tick) before = c;
        return before == null ? -1 : before.at(tick);
    }

    /** Ce plan, coupé partout où le jeu s'est arrêté : pendant une pause la vidéo d'OBS avance, le replay non. Vide sans heure connue. */
    public List<Span> spans(int from, int to) {
        List<Span> all = new ArrayList<>();
        if (clocks.isEmpty()) return all;
        int start = from;
        for (int i = 1; i < clocks.size(); i++) {
            Clock c = clocks.get(i);
            if (c.tick <= start || c.tick >= to || Math.abs(c.time - clocks.get(i - 1).at(c.tick)) < CUT) continue;
            all.add(span(start, c.tick));
            start = c.tick;
        }
        all.add(span(start, to));
        return all;
    }

    /** Un petit retard en route ne coupe pas le plan : l'heure retenue est celle qui convient à sa plus grande partie. */
    private Span span(int from, int to) {
        long[] starts = IntStream.rangeClosed(0, (to - from) / SECOND).mapToLong(s -> time(from + s * SECOND) - s * 1000L).sorted().toArray();
        return new Span(from, to, starts[starts.length / 2]);
    }

    public void exported() {
        exported = true;
        write(new Line(null, null, null, null, null, null, null, true));
        save();
    }

    void added() {
        added = true;
        write(new Line(null, null, null, true, null, null, null, null));
        save();
    }

    private void write(Line l) {
        unsaved.append(Json.COMPACT.toJson(l)).append('\n');
    }

    void save() {
        if (unsaved.isEmpty()) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, unsaved, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            unsaved.setLength(0);
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + file, e);
        }
    }

    /** Une partie de ce qui sera un plan, avant de joindre ceux qui se touchent. */
    private static final class Part {
        final Plan plan;
        final boolean whole;
        String name;
        int from, to;

        Part(Plan plan, String name, int from, int to, boolean whole) {
            this.plan = plan;
            this.name = name;
            this.from = from;
            this.to = to;
            this.whole = whole;
        }
    }

    /** @param plans les préréglages d'un type de moment */
    List<Shot> shots(java.util.function.Function<Kind, List<Plan>> plans, java.util.function.Function<Plan, String> title) {
        List<Part> parts = new ArrayList<>();
        for (Moment m : moments) {
            boolean whole = m.from >= 0;
            for (Plan p : plans.apply(m.kind)) {
                int from = whole ? m.from : m.tick - p.before * SECOND, to = whole ? m.to : m.tick + p.after * SECOND;
                Part last = null;
                for (Part o : parts) if (o.plan == p) last = o;
                if (last != null && !whole && !last.whole && p.joins() && from <= last.to) {
                    last.to = Math.max(last.to, to);
                    if (!last.name.contains(m.name) && last.name.length() < 60) last.name += " + " + m.name;
                } else {
                    parts.add(new Part(p, m.name, from, to, whole));
                }
            }
        }
        List<Shot> all = new ArrayList<>();
        for (Part p : parts) {
            Shot s = shot(p.name + " · " + title.apply(p.plan), p.from, p.to, p.plan);
            if (s != null) all.add(s);
        }
        return all;
    }

    /** @return {@code null} si l'on n'a rien noté à cet endroit */
    public Shot shot(String name, int from, int to, Plan plan) {
        List<OutsideShot.Sample> run = samples.stream().filter(s -> s.tick() >= from - SECOND / 2 && s.tick() <= to + SECOND / 2).toList();
        if (run.size() < 2) return null;
        List<OutsideShot.Key> keys = plan.move == Plan.Move.BATTLE ? BattleShot.path(run, beats, blows, plan) : OutsideShot.path(run, plan);
        return new Shot(name, run.getFirst().tick(), run.getLast().tick(), plan.fov, plan.fovEnd, plan.speed, plan.hour, keys);
    }
}
