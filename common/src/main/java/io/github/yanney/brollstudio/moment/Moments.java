package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.film.Json;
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
        if (from >= 0 && kind.outside && settings.outside && journal != null) journal.want(name, from, now.tick(), false);
        from = from < 0 ? now.tick() : -1;
        if (kind == Kind.KEEP) keepFrom = from;
        else cutFrom = from;
    }

    private void around(Kind kind, String name) {
        Flashback.Recording now = flashback.recording();
        if (now == null || journal == null || !kind.outside || !settings.outside) return;
        journal.want(name, now.tick() - settings.before * SECOND, now.tick() + settings.after * SECOND, kind == Kind.PLATFORM);
    }

    /** À chaque tick, dans un monde. */
    public void tick() {
        if (flashback.inReplay()) {
            finish();
            prepare();
            return;
        }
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
            lastSample = -SECOND;
        }
        if (settings.outside && (jumped && now.tick() > lastSample || now.tick() - lastSample >= SECOND)) {
            lastSample = now.tick();
            journal.sample(OutsideShot.look(now.tick(), dimension, game.self(1), game.watched(), game::clear));
        }
        journal.tick(now.tick());
        flashback.tick();
    }

    /** Quand on quitte la partie ou que l'enregistrement s'arrête. */
    public void finish() {
        if (journal != null) {
            if (keepFrom >= 0 && settings.outside) journal.want(game.text("brollstudio.moment.keep"), keepFrom, lastSample, false);
            journal.close();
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
        Journal.Shots all = Journal.Shots.read(file(id));
        List<Journal.Shot> fresh = all.shots.stream().filter(s -> !s.added).toList();
        if (fresh.isEmpty() || !flashback.add(fresh)) return;
        fresh.forEach(s -> s.added = true);
        Json.write(file(id), all);
    }

    private Path file(UUID id) {
        return game.folder().resolve("replays").resolve(id + ".json");
    }
}
