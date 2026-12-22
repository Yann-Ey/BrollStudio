package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.math.Vec;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Pose chaque moment important dans la vidéo d'OBS et dans le replay Flashback, sans rien montrer à l'écran. */
public final class Moments {
    private static final int SECOND = 20;

    private final Platform game;
    private final Settings settings;
    private final ObsFile obs = new ObsFile();
    private final Flashback flashback = new Flashback();
    private final Island island = new Island();

    private Journal journal;
    /** Le journal du replay ouvert, ou {@code null}. */
    private Journal replay;
    private UUID recording;
    /** Début d'un passage à garder ou à couper, en ticks de l'enregistrement, ou -1. */
    private int keepFrom = -1, cutFrom = -1;
    private int clock, lastSample;
    private String dimension;
    private Vec last;

    public Moments(Platform game, Settings settings) {
        this.game = game;
        this.settings = settings;
    }

    /** Un événement du jeu. Les paramètres complètent le nom du repère : « Shiny %s ». */
    public void happened(Kind kind, Object... args) {
        if (settings.muted.contains(kind) || flashback.inReplay()) return;
        String name = game.text("brollstudio.moment." + kind.id(), args);
        obs.add(kind, name);
        flashback.mark(kind, name);
        around(kind, name);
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

    /** À chaque tick, dans un monde. */
    public void tick() {
        if (flashback.inReplay()) {
            finish();
            prepare();
            return;
        }
        replay = null;
        clock++;
        String here = game.dimension();
        Vec at = game.self(1).feet();
        boolean jumped = last != null && (!here.equals(dimension) || at.sub(last).length() > OutsideShot.JUMP / 2);
        if (dimension != null && !here.equals(dimension)) {
            island.forget();
            happened(Kind.DIMENSION, place(here));
        }
        dimension = here;
        last = at;
        record(jumped);
        // Dans un vrai monde la mesure va toujours jusqu'à sa limite : on ne la refait que chaque minute.
        if (clock % ((island.endless() ? 60 : 5) * SECOND) == SECOND && !settings.muted.contains(Kind.PLATFORM)) {
            int step = island.grown(Island.measure(game::solid, (int) Math.floor(at.x()), (int) Math.floor(at.z())), settings.platformEvery);
            if (step > 0) happened(Kind.PLATFORM, step);
        }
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
            lastSample = -SECOND;
        }
        if (jumped && now.tick() > lastSample || now.tick() - lastSample >= SECOND) {
            lastSample = now.tick();
            journal.sample(OutsideShot.look(now.tick(), dimension, game.self(1), game.watched(), ((OutsideShot.Sight) game::clear).past(game.crowd())));
        }
        flashback.tick();
    }

    /** Quand on quitte la partie ou que l'enregistrement s'arrête. */
    public void finish() {
        if (journal != null) {
            if (keepFrom >= 0) journal.moment(new Journal.Moment(Kind.KEEP, game.text("brollstudio.moment.keep"), keepFrom, keepFrom, lastSample));
            journal.save();
        }
        journal = null;
        recording = null;
        keepFrom = cutFrom = -1;
    }

    public void left() {
        finish();
        island.forget();
        dimension = null;
        last = null;
    }

    private void prepare() {
        UUID id = flashback.opened();
        if (id == null) return;
        replay = Journal.read(file(id));
        if (settings.outside && !replay.added) redo();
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
        List<Journal.Shot> shots = replay.shots(settings::plans, this::title);
        if (shots.isEmpty() || !flashback.add(shots, settings.showNames ? null : replay.who)) return 0;
        replay.added();
        return shots.size();
    }

    /** Le journal du replay ouvert, vide si la partie a été enregistrée sans ce mod. */
    public Journal journal() {
        return replay;
    }

    /** Un autre replay va s'ouvrir : le journal actuel ne vaut plus. */
    public void closed() {
        replay = null;
    }

    /** Ajoute un plan au replay ouvert, à la suite des autres. */
    public boolean add(Journal.Shot shot) {
        return flashback.inReplay() && flashback.add(List.of(shot), settings.showNames || replay == null ? null : replay.who);
    }

    public String title(Plan p) {
        return Plan.original(p.id) == null ? p.id : game.text("brollstudio.plan." + p.id);
    }

    private Path file(UUID id) {
        return game.folder().resolve("replays").resolve(id + ".jsonl");
    }
}
