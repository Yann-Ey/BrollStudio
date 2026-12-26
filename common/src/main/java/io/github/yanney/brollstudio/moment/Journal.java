package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.film.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Ce qui s'est passé pendant un enregistrement Flashback, une ligne à la fois : si le jeu plante, tout ce qui précède est
 * déjà sur le disque. Les plans sont calculés à partir de là, à l'ouverture du replay.
 */
public final class Journal {
    /** Un moment. {@code from} et {@code to} : passage choisi par le joueur, ou -1. */
    public record Moment(Kind kind, String name, int tick, int from, int to, UUID star, Integer scene) {
        public Moment(Kind kind, String name, int tick, int from, int to) {
            this(kind, name, tick, from, to, null, null);
        }

        /** Le tick autour duquel filmer. */
        public int filmed() {
            return scene != null ? scene : tick;
        }
    }

    /**
     * Un plan prêt à être ajouté à Flashback.
     *
     * @param hour    heure du jour, ou -1 pour celle du replay
     * @param rides   la caméra est accrochée à ce personnage, et ses points sont comptés depuis ses pieds ; {@code null} : dans le monde
     * @param subject celui que l'on doit bien voir, ou {@code null} quand plusieurs se partagent l'image
     */
    public record Shot(String name, int start, int end, int fov, int fovEnd, double speed, int hour, List<OutsideShot.Key> keys, UUID rides, UUID subject) {
        public Shot named(String other) {
            return new Shot(other, start, end, fov, fovEnd, speed, hour, keys, rides, subject);
        }
    }

    /** Le Pokémon que le joueur regardait, avec la place libre autour de lui. */
    record Star(UUID id, OutsideShot.Sample at) {}

    /** Qui ce plan doit bien montrer, ou {@code null} : gardé pour reconnaître les plans ratés après avoir rouvert le replay. */
    private record Aim(String name, int start, UUID subject) {}

    /** Le joueur a mis ou retiré l'étoile d'un moment du résumé. */
    private record Mark(String moment, boolean on) {}

    /** Une ligne du fichier : une seule case est remplie. */
    private static final class Line {
        OutsideShot.Sample s;
        Moment m;
        UUID who;
        Boolean added, exported;
        BattleShot.Beat b;
        Referee.Blow h;
        Clock t;
        Star star;
        Aim aim;
        String world;
        Mark mark;

        static Line of(java.util.function.Consumer<Line> fill) {
            Line l = new Line();
            fill.accept(l);
            return l;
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
    final List<Star> stars = new ArrayList<>();
    private final List<Aim> aims = new ArrayList<>();
    private final Map<String, Boolean> marks = new HashMap<>();
    /** Le nom du monde, ou {@code null} pour une partie d'avant la version 0.10. */
    public String world;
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

    public static Journal read(Path file) {
        Journal j = new Journal(file);
        Disk.flush();
        try {
            for (String text : Files.readAllLines(file)) {
                Line l;
                try {
                    l = Json.COMPACT.fromJson(text, Line.class);
                } catch (RuntimeException e) {
                    continue; // une ligne coupée par un plantage
                }
                if (l == null) continue;
                if (l.s != null && measured(l.s)) j.samples.add(l.s);
                if (l.star != null && l.star.id != null && l.star.at != null && measured(l.star.at)) j.stars.add(l.star);
                if (l.aim != null && l.aim.name != null) j.aims.add(l.aim);
                if (l.m != null && l.m.kind != null) j.moments.add(l.m);
                if (l.b != null && l.b.bodies() != null) j.beats.add(l.b);
                if (l.h != null) j.blows.add(l.h);
                if (l.who != null) j.who = l.who;
                if (l.world != null) j.world = l.world;
                if (l.mark != null && l.mark.moment != null) j.marks.put(l.mark.moment, l.mark.on);
                if (l.t != null) j.clocks.add(l.t);
                j.added |= l.added != null;
                j.exported |= l.exported != null;
            }
        } catch (IOException ignored) {
            // Pas de journal pour ce replay.
        }
        return j;
    }

    private static boolean measured(OutsideShot.Sample s) {
        return s.free() != null && s.free().length == OutsideShot.ANGLES * OutsideShot.SLOPES.length;
    }

    void owner(UUID player) {
        who = player;
        write(Line.of(l -> l.who = player));
    }

    void place(String name) {
        world = name;
        write(Line.of(l -> l.world = name));
    }

    /** @param moment sa clé dans le résumé. @return {@code null} tant que le joueur n'y a pas touché */
    public Boolean marked(String moment) {
        return marks.get(moment);
    }

    public void mark(String moment, boolean on) {
        marks.put(moment, on);
        write(Line.of(l -> l.mark = new Mark(moment, on)));
        save();
    }

    void sample(OutsideShot.Sample s) {
        samples.add(s);
        write(Line.of(l -> l.s = s));
        if (samples.size() % 10 == 0) save();
    }

    void star(Star s) {
        stars.add(s);
        write(Line.of(l -> l.star = s));
    }

    void beat(BattleShot.Beat b) {
        beats.add(b);
        write(Line.of(l -> l.b = b));
    }

    void blow(Referee.Blow b) {
        blows.add(b);
        write(Line.of(l -> l.h = b));
    }

    void moment(Moment m) {
        moments.add(m);
        write(Line.of(l -> l.m = m));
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
        Clock kept = now;
        write(Line.of(l -> l.t = kept));
    }

    /** L'heure réelle de ce tick, en millisecondes depuis 1970, ou -1 si la partie a été enregistrée avant la version 0.5. */
    public long time(int tick) {
        Clock before = null;
        for (Clock c : clocks) if (before == null || c.tick <= tick) before = c;
        return before == null ? -1 : before.at(tick);
    }

    /** Le tick joué à cette heure, ou -1 si la partie n'était pas enregistrée à ce moment-là. */
    public int tick(long time) {
        for (Span s : spans(0, length())) {
            long tick = s.from + (time - s.time) * SECOND / 1000;
            if (tick >= s.from && tick <= s.to) return (int) tick;
        }
        return -1;
    }

    /** Durée de la partie, en ticks. */
    public int length() {
        return Math.max(samples.isEmpty() ? 0 : samples.getLast().tick(), moments.stream().mapToInt(Moment::tick).max().orElse(0));
    }

    /** La dimension où était le joueur, ou {@code null}. */
    public String dimension(int tick) {
        String now = samples.isEmpty() ? null : samples.getFirst().dimension();
        for (OutsideShot.Sample s : samples) if (s.tick() <= tick) now = s.dimension();
        return now;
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
        write(Line.of(l -> l.exported = true));
        save();
    }

    /** Ces plans viennent d'être ajoutés à Flashback. */
    void aimed(List<Shot> shots) {
        for (Shot s : shots) {
            Aim a = new Aim(s.name, s.start, s.subject);
            aims.add(a);
            write(Line.of(l -> l.aim = a));
        }
        save();
    }

    /** @return celui que ce plan doit bien montrer, ou {@code null} s'il y en a plusieurs ou si on ne le sait pas */
    public UUID subject(String name, int start) {
        // Refait avec d'autres réglages, le même plan est là deux fois : le dernier compte.
        return aims.reversed().stream().filter(a -> a.name.equals(name) && a.start == start).findFirst().map(Aim::subject).orElse(null);
    }

    void added() {
        added = true;
        write(Line.of(l -> l.added = true));
        save();
    }

    private void write(Line l) {
        unsaved.append(Json.COMPACT.toJson(l)).append('\n');
    }

    void save() {
        if (unsaved.isEmpty()) return;
        Disk.append(file, unsaved.toString());
        unsaved.setLength(0);
    }

    /** En ticks : le temps que le lieu où le joueur vient d'arriver soit à l'image. */
    private static final int ARRIVING = 6;

    /** Une partie de ce qui sera un plan, avant de joindre ceux qui se touchent. */
    private static final class Part {
        final Plan plan;
        final boolean whole;
        final Moment moment;
        String name;
        int from, to;

        Part(Plan plan, Moment moment, int from, int to, boolean whole) {
            this.plan = plan;
            this.moment = moment;
            name = moment.name;
            this.from = from;
            this.to = to;
            this.whole = whole;
        }

        boolean joins() {
            return Journal.joins(moment, plan);
        }
    }

    /** Deux passages du joueur qui se touchent n'en font qu'un. Un Pokémon vedette garde son plan à lui. */
    private static boolean joins(Moment m, Plan p) {
        return p.joins() && !m.kind.starring();
    }

    /** @param plans les préréglages d'un type de moment */
    List<Shot> shots(java.util.function.Function<Kind, List<Plan>> plans, java.util.function.Function<Plan, String> title) {
        List<Part> parts = new ArrayList<>();
        for (Moment m : moments) {
            boolean whole = m.from >= 0;
            for (Plan p : plans.apply(m.kind)) {
                int from = whole ? m.from : m.filmed() - p.before * SECOND, to = whole ? m.to : m.filmed() + p.after * SECOND;
                Part last = null;
                for (Part o : parts) if (o.plan == p) last = o;
                if (last != null && !whole && !last.whole && last.joins() && joins(m, p) && from <= last.to) {
                    last.to = Math.max(last.to, to);
                    if (!last.name.contains(m.name) && last.name.length() < 60) last.name += " + " + m.name;
                } else {
                    parts.add(new Part(p, m, from, to, whole));
                }
            }
        }
        List<Shot> all = new ArrayList<>();
        for (Part p : parts) {
            String name = p.name + Moments.OF + title.apply(p.plan);
            Shot s = p.whole || p.joins() ? shot(name, p.from, p.to, p.plan) : shot(name, p.moment, p.from, p.to, p.plan);
            if (s != null) all.add(s);
        }
        return all;
    }

    /** @return {@code null} si l'on n'a rien noté à cet endroit */
    public Shot shot(String name, int from, int to, Plan plan) {
        List<OutsideShot.Sample> run = OutsideShot.paced(between(samples, from, to));
        if (run.size() < 2) return null;
        List<OutsideShot.Key> keys = plan.move == Plan.Move.BATTLE ? BattleShot.path(run, beats, blows, plan) : OutsideShot.path(run, plan);
        // Un combat change sans cesse de sujet, une caméra posée laisse le joueur s'éloigner, et un timelapse montre le décor.
        UUID subject = plan.move == Plan.Move.BATTLE || plan.move == Plan.Move.FIXED || plan.speed >= 4 ? null : who;
        return made(name, plan, keys, run.getFirst().jumped() ? ARRIVING : 0, null, subject);
    }

    /**
     * Le même moment, filmé autrement.
     *
     * @param title le nom du moment, comme dans celui du plan : plusieurs quand un long plan en couvre plusieurs
     * @param from  où commence et finit le plan qu'on a déjà
     * @return {@code null} si l'on n'a pas de quoi le filmer ainsi
     */
    Shot angle(String title, int from, int to, Plan plan, String name) {
        List<String> names = List.of(title.split(" \\+ "));
        Moment m = moments.stream().filter(o -> names.contains(o.name) && o.filmed() >= from - 2 * SECOND && o.filmed() <= to + 2 * SECOND)
                .min(Comparator.comparingInt(o -> Math.abs(o.filmed() - (from + to) / 2))).orElse(null);
        if (m == null) return null;
        // Un combat ou un passage choisi garde sa durée ; ailleurs, c'est le préréglage qui décide.
        return m.from >= 0 ? shot(name, m.from, m.to, plan) : shot(name, m, m.filmed() - plan.before * SECOND, m.filmed() + plan.after * SECOND, plan);
    }

    /** Un plan court autour d'un seul moment : il s'arrête plutôt que de couper, et montre celui dont on parle. */
    public Shot shot(String name, Moment m, int from, int to, Plan plan) {
        // Mort en tombant dans le vide : c'est le même passage que la chute, filmé par une caméra qui ne tombe pas.
        if (m.kind == Kind.DEATH && FallShot.falling(samples, m.tick)
                && moments.stream().anyMatch(o -> o.kind == Kind.FALL && o.tick <= m.tick && m.tick - o.tick < 10 * SECOND)) return null;
        if (plan.move == Plan.Move.FALL && who != null) {
            List<OutsideShot.Key> keys = FallShot.path(samples, m.tick, plan);
            if (keys != null) return made(name, plan, keys, 0, who, who);
        }
        // Le suivi montre le joueur devant lui, sauf s'il est trop loin pour tenir dans la même image.
        if (m.kind.starring() && plan.move != Plan.Move.FIXED && (plan.move != Plan.Move.FREE || apart(m, from, to))) {
            Shot s = star(name, m, from, to, plan);
            // On sait qui filmer, mais il a disparu aussitôt : pas de plan plutôt qu'un plan sans lui.
            if (s != null || m.star != null) return s;
        }
        List<OutsideShot.Sample> run = around(between(samples, from, to), m.filmed());
        return run.size() < 2 ? null : shot(name, run.getFirst().tick(), run.getLast().tick(), plan);
    }

    /** En blocs : au-delà, le joueur et son Pokémon ne tiennent plus dans la même image. */
    private static final double TOGETHER = 9;

    private boolean apart(Moment m, int from, int to) {
        if (m.star == null) return false;
        List<OutsideShot.Sample> mine = between(samples, from, to);
        return stars.stream().filter(s -> s.id.equals(m.star) && s.at.tick() >= from && s.at.tick() <= to)
                .anyMatch(s -> mine.stream().anyMatch(o -> Math.abs(o.tick() - s.at.tick()) < SECOND / 2 && o.eye().sub(s.at.eye()).length() > TOGETHER));
    }

    private static Shot made(String name, Plan plan, List<OutsideShot.Key> keys, int late, UUID rides, UUID subject) {
        return new Shot(name, keys.getFirst().tick() + late, keys.getLast().tick(), plan.fov, plan.fovEnd, plan.speed, plan.hour, keys, rides, subject);
    }

    private static List<OutsideShot.Sample> between(List<OutsideShot.Sample> all, int from, int to) {
        return all.stream().filter(s -> s.tick() >= from - SECOND / 2 && s.tick() <= to + SECOND / 2).toList();
    }

    /** Ce qui se suit sans téléportation autour de ce tick. */
    static List<OutsideShot.Sample> around(List<OutsideShot.Sample> run, int tick) {
        int at = 0;
        for (int i = 1; i < run.size(); i++) if (run.get(i).tick() <= tick) at = i;
        int first = at, last = at;
        while (first > 0 && OutsideShot.follows(run.get(first - 1), run.get(first))) first--;
        while (last + 1 < run.size() && OutsideShot.follows(run.get(last), run.get(last + 1))) last++;
        return run.isEmpty() ? run : run.subList(first, last + 1);
    }

    /** Le même plan, mais autour du Pokémon. @return {@code null} si on l'a trop peu vu */
    private Shot star(String name, Moment m, int from, int to, Plan plan) {
        List<Star> seen = stars.stream().filter(s -> s.at.tick() >= from - SECOND / 2 && s.at.tick() <= to + SECOND / 2).toList();
        UUID id = m.star;
        long most = seen.stream().filter(s -> s.id.equals(m.star)).count();
        // Une évolution sans Pokémon dehors : c'est le joueur qu'on filme.
        if (id == null && m.kind == Kind.EVOLUTION) return null;
        // Les parties d'avant la version 0.9 ne disent pas de qui il s'agit.
        if (id == null) for (Star s : seen) {
            // Celui que le joueur regardait juste après le moment : avant, il ne l'avait peut-être pas encore vu.
            long n = seen.stream().filter(o -> o.id.equals(s.id) && o.at.tick() >= m.tick - SECOND).count();
            if (n > most) {
                most = n;
                id = s.id;
            }
        }
        if (most < 2) return null;
        UUID star = id;
        List<OutsideShot.Sample> run = around(seen.stream().filter(s -> s.id.equals(star)).map(Star::at).toList(), m.filmed());
        if (run.size() < 2) return null;
        Plan p = plan.copy(plan.id);
        double own = run.stream().mapToDouble(OutsideShot.Sample::own).max().orElse(1);
        // Il occupe à peu près la moitié de l'image, qu'il fasse trente centimètres ou neuf mètres.
        double close = Math.max(1.4, .5 + own * (plan.tall ? 1.9 : 1.6)) / (1.6 + own);
        p.distance *= close;
        p.distanceEnd *= close;
        return made(name, plan, OutsideShot.path(run, p), 0, null, star);
    }
}
