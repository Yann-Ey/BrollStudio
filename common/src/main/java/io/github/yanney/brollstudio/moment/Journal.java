package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.film.Json;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Les plans extérieurs d'un enregistrement Flashback, calculés pendant le jeu et ajoutés quand on ouvre le replay. */
final class Journal {
    static final class Shot {
        String name;
        int start, end;
        boolean wide;
        /** Déjà ajouté au replay : s'il est effacé dans Flashback, il ne revient pas. */
        boolean added;
        List<OutsideShot.Key> keys = List.of();
    }

    static final class Shots {
        List<Shot> shots = new ArrayList<>();

        static Shots read(Path file) {
            try {
                Shots s = Json.GSON.fromJson(Files.readString(file), Shots.class);
                if (s != null && s.shots != null) return s;
            } catch (Exception ignored) {
                // Pas de plan pour ce replay.
            }
            return new Shots();
        }
    }

    private final Path file;
    private final Shots shots = new Shots();
    private final List<OutsideShot.Sample> samples = new ArrayList<>();
    /** Le dernier passage demandé, tant que sa fin n'est pas arrivée. */
    private Shot open;

    Journal(Path file) {
        this.file = file;
    }

    void sample(OutsideShot.Sample s) {
        samples.add(s);
    }

    /** Deux passages qui se touchent font un seul plan. */
    void want(String name, int start, int end, boolean wide) {
        if (open != null && start <= open.end) {
            open.start = Math.min(open.start, start);
            open.end = Math.max(open.end, end);
            open.wide |= wide;
            if (!open.name.contains(name) && open.name.length() < 60) open.name += " + " + name;
            return;
        }
        close();
        open = new Shot();
        open.name = name;
        open.start = Math.max(0, start);
        open.end = end;
        open.wide = wide;
    }

    void tick(int now) {
        if (open != null && now >= open.end) close();
    }

    /** Aussi appelé quand l'enregistrement s'arrête avant la fin du passage. */
    void close() {
        if (open == null) return;
        Shot s = open;
        open = null;
        List<OutsideShot.Sample> run = samples.stream().filter(p -> p.tick() >= s.start && p.tick() <= s.end).toList();
        if (run.size() < 2) return;
        s.keys = OutsideShot.path(run, s.wide);
        s.start = run.getFirst().tick();
        s.end = run.getLast().tick();
        shots.shots.add(s);
        Json.write(file, shots);
    }
}
