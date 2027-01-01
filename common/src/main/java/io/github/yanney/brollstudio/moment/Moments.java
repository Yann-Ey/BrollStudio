package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.math.Vec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Pose chaque moment important dans la vidéo d'OBS et dans le replay Flashback, sans rien montrer à l'écran. */
public final class Moments {
    private static final int SECOND = 20;
    /** Un monde plus jeune que ça à l'arrivée du joueur vient d'être créé. */
    private static final int NEWBORN = 30 * SECOND;
    private static final int LONGEST = 80;
    /** Entre deux mesures pendant une chute, en ticks. */
    private static final int DROPPING = 4;

    private final Platform game;
    private final Settings settings;
    private final ObsFile obs = new ObsFile();
    private final Flashback flashback = new Flashback();
    private final Island island = new Island();
    private final Referee referee = new Referee();
    private final Fall fall = new Fall();

    private Journal journal;
    /** Le journal du replay ouvert, ou {@code null}. */
    private Journal replay;
    private UUID replayId;
    /** Des plans viennent d'être ajoutés, et Flashback ne les écrit pas tout de suite. */
    private boolean unsaved;
    private UUID recording;
    /** Début d'un passage à garder ou à couper, en ticks de l'enregistrement, ou -1. */
    private int keepFrom = -1, cutFrom = -1;
    private int clock, lastSample;
    /** De combien le joueur est descendu pendant ce tick, et s'il tombait à la dernière mesure. */
    private double down;
    private boolean wasDropping;
    /** Le dernier tick commencé pendant un enregistrement. */
    private Journal.Clock begun;
    /** Le combat en cours, ou {@code null}, et le tick de l'enregistrement où il a commencé. */
    private Fight fight;
    private int fightFrom;
    private boolean fightMatters;
    private String dimension;
    private Vec last;
    /** Le monde qui vient d'être créé, en attendant que Flashback enregistre, ou {@code null}. */
    private String newborn;
    private int patience;

    /** Le dernier Pokémon touché par une Ball, et quand. */
    private UUID caught;
    private Integer hit;

    public Moments(Platform game, Settings settings) {
        this.game = game;
        this.settings = settings;
    }

    /** Un événement du jeu. Les paramètres complètent le nom du repère : « Shiny %s ». */
    public void happened(Kind kind, Object... args) {
        starring(kind, null, args);
    }

    /** Un événement dont un Pokémon est la vedette. @param who son identifiant dans le monde, ou {@code null} s'il n'est pas dehors */
    public void starring(Kind kind, UUID who, Object... args) {
        if (settings.muted.contains(kind) || flashback.inReplay()) return;
        put(kind, who, game.text("brollstudio.moment." + kind.id(), args), 0);
    }

    /** Un moment d'une manche, dont le nom est déjà écrit. @param ago il y a combien de ticks */
    public void recounted(Kind kind, String name, int ago) {
        if (!settings.muted.contains(kind) && !flashback.inReplay()) put(kind, null, name, ago);
    }

    /**
     * Pendant une manche, les repères disent qui est qui et qui vient de mourir. Dans le replay, personne ne les voit ; le fichier
     * d'OBS, lui, attend la fin.
     */
    public void secret(boolean on) {
        obs.hold(on);
    }

    private void put(Kind kind, UUID who, String name, int ago) {
        obs.add(kind, name, ago);
        flashback.mark(kind, name);
        Flashback.Recording now = flashback.recording();
        if (now != null && journal != null) journal.moment(new Journal.Moment(kind, name, Math.max(0, now.tick() - ago), -1, -1, who, who != null && who.equals(caught) ? hit : null));
    }

    /** Une Ball vient de toucher ce Pokémon. La capture se joue maintenant : quand elle réussit, il a disparu depuis six secondes. */
    public void hit(UUID pokemon) {
        Flashback.Recording now = flashback.recording();
        caught = now == null ? null : pokemon;
        hit = now == null ? null : now.tick();
    }

    /** Un moment annoncé par un autre mod, sous le nom qu'il lui donne. @param big avec des plans extérieurs, pas seulement un repère */
    public void told(String name, boolean big) {
        String clean = clean(name);
        if (!clean.isEmpty()) happened(big ? Kind.EVENT : Kind.NEWS, clean);
    }

    /** Sans les codes de couleur du jeu ni les retours à la ligne, et assez court pour un nom de repère. */
    static String clean(String name) {
        String one = name == null ? "" : name.replaceAll("§.", "").replaceAll("\\s+", " ").strip();
        return one.length() <= LONGEST ? one : one.substring(0, LONGEST - 1).strip() + "…";
    }

    /** Les trois touches. OBS a les siennes, qui marchent aussi dans les autres jeux : ici on ne marque que le replay. */
    public void pressed(Kind kind) {
        Flashback.Recording now = flashback.recording();
        if (now == null) return;
        String name = game.text("brollstudio.moment." + kind.id());
        if (kind == Kind.MOMENT) {
            flashback.mark(kind, name);
            around(kind, name);
            return;
        }
        int from = kind == Kind.KEEP ? keepFrom : cutFrom;
        flashback.mark(kind, game.text("brollstudio.moment." + (from < 0 ? "start" : "end"), name));
        if (from >= 0 && journal != null) journal.moment(new Journal.Moment(kind, name, from, from, now.tick()));
        from = from < 0 ? now.tick() : -1;
        if (kind == Kind.KEEP) keepFrom = from;
        else cutFrom = from;
    }

    private void around(Kind kind, String name) {
        Flashback.Recording now = flashback.recording();
        if (now != null && journal != null) journal.moment(new Journal.Moment(kind, name, now.tick(), -1, -1));
    }

    /**
     * Au tout début d'un tick : Flashback ne l'a pas encore compté, alors qu'à la fin cela dépend de l'ordre des mods. En pause,
     * le même tick recommence sans être écrit : seul son dernier début compte.
     */
    public void starting() {
        Flashback.Recording now = flashback.recording();
        int next = now == null ? 0 : now.tick() + 1;
        if (begun != null && begun.tick() != next && journal != null) journal.clock(begun.tick(), begun.time());
        begun = now == null ? null : new Journal.Clock(next, System.currentTimeMillis());
    }

    /** À chaque tick, dans un monde. */
    public void tick() {
        if (flashback.inReplay()) {
            finish();
            prepare();
            return;
        }
        closed();
        clock++;
        String here = game.dimension();
        Vec at = game.self(1).feet();
        boolean jumped = last != null && (!here.equals(dimension) || at.sub(last).length() > OutsideShot.JUMP / 2);
        if (dimension == null && game.worldAge() < NEWBORN) {
            newborn = game.worldName();
            patience = 5 * SECOND;
        }
        if (newborn != null && (flashback.recording() != null || --patience < 0)) {
            String world = newborn;
            newborn = null;
            record(false);
            happened(Kind.TRY, world);
        }
        if (jumped) fall.forget();
        if (fall.watch(at)) happened(Kind.FALL);
        if (dimension != null && !here.equals(dimension)) {
            island.forget();
            happened(Kind.DIMENSION, place(here));
        }
        down = last == null || jumped ? 0 : last.y() - at.y();
        dimension = here;
        last = at;
        fight(game.fight());
        record(jumped);
        // Dans un vrai monde la mesure va toujours jusqu'à sa limite : on ne la refait que chaque minute.
        if (clock % ((island.endless() ? 60 : 5) * SECOND) == SECOND && !game.mystery() && !settings.muted.contains(Kind.PLATFORM)) {
            int step = island.grown(Island.measure(game::solid, (int) Math.floor(at.x()), (int) Math.floor(at.z())), settings.platformEvery);
            if (step > 0) happened(Kind.PLATFORM, step);
        }
    }

    private void fight(Fight now) {
        if (fight != null && (now == null || !now.id().equals(fight.id()))) fightOver();
        if (now == null) return;
        Flashback.Recording r = flashback.recording();
        // Sans Flashback, l'horloge suffit : les coups servent encore aux repères d'OBS.
        int tick = r == null ? clock : r.tick();
        if (fight == null) {
            fightFrom = r == null ? -1 : tick;
            fightMatters = false;
            referee.forget();
        }
        fight = now;
        fightMatters |= now.matters();
        for (Referee.Blow b : referee.watch(now, tick)) {
            if (journal != null && r != null) journal.blow(b);
            if (!b.ko()) continue;
            // Perdre un Pokémon compte toujours, même contre un sauvage ordinaire.
            fightMatters |= b.ally();
            if (fightMatters) happened(Kind.KO, b.name());
        }
    }

    private void fightOver() {
        Fight over = fight;
        fight = null;
        if (!fightMatters || settings.muted.contains(Kind.BATTLE)) return;
        String name = game.text("brollstudio.moment.battle", over.foe());
        obs.add(Kind.BATTLE, name, 0);
        Flashback.Recording r = flashback.recording();
        // Fini en quittant : l'enregistrement en cours peut déjà être celui de la partie suivante.
        if (r != null && !r.id().equals(recording)) r = null;
        if (r != null) flashback.mark(Kind.BATTLE, name);
        int end = r != null ? r.tick() : lastSample;
        // Un peu d'air autour : l'envoi des Pokémon au début, la réaction du joueur à la fin.
        if (journal != null && fightFrom >= 0) journal.moment(new Journal.Moment(Kind.BATTLE, name, end, Math.max(0, fightFrom - 2 * SECOND), end + 3 * SECOND));
    }

    /** Ce que le joueur regarde, vu comme le sujet d'un plan. */
    private void star(int tick, OutsideShot.Sight sight) {
        Subject seen = game.star();
        UUID id = game.starId();
        if (seen == null) {
            seen = game.watched();
            id = game.watchedId();
        }
        if (seen != null && id != null) journal.star(new Journal.Star(id, OutsideShot.fighter(tick, dimension, seen, null, sight)));
    }

    /** Le combat au même instant que le joueur : chaque Pokémon, et la place libre autour de lui. */
    private void beat(int tick) {
        if (fight == null) return;
        List<Subject> crowd = new ArrayList<>(game.crowd());
        crowd.add(game.self(1));
        OutsideShot.Sight sight = ((OutsideShot.Sight) game::clear).past(crowd);
        List<BattleShot.Body> bodies = new ArrayList<>();
        for (Fight.Fighter f : fight.fighters()) {
            if (f.body() == null) continue;
            Subject other = fight.fighters().stream().filter(o -> o.ally() != f.ally() && o.body() != null).map(Fight.Fighter::body).findFirst().orElse(null);
            bodies.add(new BattleShot.Body(f.id(), f.ally(), OutsideShot.fighter(tick, dimension, f.body(), other, sight)));
        }
        journal.beat(new BattleShot.Beat(tick, fight.choosing(), bodies));
    }

    /** « aether:the_aether » se lit « The aether » quand on ne connaît pas la dimension. */
    private String place(String id) {
        String key = "brollstudio.dimension." + id.replace(':', '.'), known = game.text(key);
        if (!known.equals(key)) return known;
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
    }

    private void record(boolean jumped) {
        Flashback.Recording now = flashback.recording();
        if (now == null || !now.id().equals(recording)) finish();
        if (now == null) return;
        if (journal == null) {
            recording = now.id();
            journal = new Journal(file(recording));
            journal.owner(game.player());
            journal.place(game.worldName());
            begun = null;
            lastSample = -SECOND;
        }
        // En pleine chute, une mesure par seconde manquerait cinquante blocs, et l'instant où il touche le sol.
        boolean dropping = down > .6 || wasDropping;
        if (jumped && now.tick() > lastSample || now.tick() - lastSample >= (dropping ? DROPPING : SECOND)) {
            wasDropping = down > .6;
            lastSample = now.tick();
            OutsideShot.Sight sight = ((OutsideShot.Sight) game::clear).past(game.crowd());
            journal.sample(OutsideShot.look(now.tick(), dimension, game.self(1), game.watched(), sight).landed(jumped));
            if (!dropping) star(now.tick(), sight);
            beat(now.tick());
        }
        flashback.tick();
    }

    /** Quand on quitte la partie ou que l'enregistrement s'arrête. */
    public void finish() {
        if (journal != null) {
            if (fight != null) fightOver();
            if (keepFrom >= 0) journal.moment(new Journal.Moment(Kind.KEEP, game.text("brollstudio.moment.keep"), keepFrom, keepFrom, lastSample));
            journal.save();
        }
        journal = null;
        recording = null;
        keepFrom = cutFrom = -1;
    }

    /** Où en est le replay ouvert, ou -1 s'il n'y en a pas. */
    public int replayTick() {
        return flashback.replayTick();
    }

    /** Flashback est en train d'exporter une vidéo. */
    public boolean exporting() {
        return flashback.exporting();
    }

    public void left() {
        closed();
        finish();
        if (fight != null) fightOver();
        island.forget();
        fall.forget();
        dimension = null;
        newborn = null;
        last = null;
        flashback.closed();
        secret(false);
        // Le jeu est peut-être en train de se fermer.
        Disk.flush();
    }

    private void prepare() {
        UUID id = flashback.opened();
        if (id == null) return;
        replay = Journal.read(file(id));
        replayId = id;
        if (settings.outside && !replay.added) add(true);
    }

    /** Au démarrage et à chaque changement du réglage. */
    public void autoRecord() {
        flashback.automatic(settings.autoRecord);
    }

    public boolean replaying() {
        return flashback.inReplay();
    }

    /** Le replay ouvert a-t-il été enregistré avec ce mod ? */
    public boolean inReplay() {
        return replay != null && !replay.samples.isEmpty() && flashback.inReplay();
    }

    /** Ajoute au replay ouvert les plans de tous ses moments, avec les préréglages du moment. @return leur nombre */
    public int redo() {
        return add(false);
    }

    /** @param missing seulement ceux qui n'y sont pas : après un plantage, on ne sait pas si Flashback les avait gardés */
    private int add(boolean missing) {
        List<Journal.Shot> shots = replay.shots(settings::plans, this::title);
        if (missing) {
            Set<String> there = flashback.names();
            shots = shots.stream().filter(s -> !there.contains(s.name())).toList();
            unsaved = true;
        }
        if (shots.isEmpty() || !flashback.add(shots, settings.showNames ? null : replay.who)) return 0;
        unsaved = true;
        replay.aimed(shots);
        return shots.size();
    }

    /** Le journal du replay ouvert, vide si la partie a été enregistrée sans ce mod. */
    public Journal journal() {
        return replay;
    }

    /** Un autre replay va s'ouvrir : le journal actuel ne vaut plus. */
    public void closed() {
        if (replay != null && unsaved) replay.added();
        unsaved = false;
        replay = null;
    }

    /** Ajoute un plan au replay ouvert, à la suite des autres. */
    public boolean add(Journal.Shot shot) {
        if (!flashback.inReplay() || !flashback.add(List.of(shot), settings.showNames || replay == null ? null : replay.who)) return false;
        if (replay != null) replay.aimed(List.of(shot));
        return true;
    }

    /** L'identifiant du replay ouvert, ou {@code null} s'il n'est pas encore prêt. */
    public UUID replayId() {
        return replay == null ? null : replayId;
    }

    /** Le même plan, cadré pour un téléphone tenu debout. @return {@code null} s'il ne vient pas d'un moment, ou si ses réglages ont changé */
    public Journal.Shot upright(String name, int start) {
        if (replay == null) return null;
        return replay.shots(k -> settings.plans(k).stream().map(Plan::upright).toList(), this::title).stream()
                .filter(s -> s.name().equals(name) && Math.abs(s.start() - start) <= 5 * SECOND).findFirst().orElse(null);
    }

    /** Entre le nom du moment et celui du plan, dans le nom d'une scène. */
    public static final String OF = " · ";

    /**
     * Refait un plan du replay ouvert sous un autre angle, et l'ajoute à Flashback.
     *
     * @param hour heure du jour, ou -1 pour celle du préréglage
     * @return {@code null} s'il ne vient pas d'un moment, ou si on n'a pas de quoi le filmer ainsi
     */
    public Journal.Shot angle(String title, int start, int end, String plan, int hour) {
        Plan p = settings.plan(plan);
        if (replay == null || p == null) return null;
        String name = title + OF + title(p);
        if (hour >= 0) {
            p = p.copy(p.id);
            p.hour = hour;
            name += " " + game.text("brollstudio.plan.day");
        }
        Journal.Shot s = replay.angle(title, start, end, p, name);
        return s != null && add(s) ? s : null;
    }

    public String title(Plan p) {
        return Plan.original(p.id) == null ? p.id : game.text("brollstudio.plan." + p.id);
    }

    /** Une partie enregistrée avec l'heure réelle, dont les plans n'ont pas encore été exportés tout seuls. */
    public boolean unexported(UUID id) {
        Path file = file(id);
        if (!Files.exists(file)) return false;
        Journal j = Journal.read(file);
        return !j.clocks.isEmpty() && !j.exported && !j.shots(settings::plans, this::title).isEmpty();
    }

    private Path file(UUID id) {
        return folder().resolve(id + ".jsonl");
    }

    /** Au moins une partie a été enregistrée. */
    public boolean any() {
        String[] files = folder().toFile().list();
        return files != null && files.length > 0;
    }

    /** Un journal par partie enregistrée. */
    public Path folder() {
        return game.folder().resolve("replays");
    }
}
