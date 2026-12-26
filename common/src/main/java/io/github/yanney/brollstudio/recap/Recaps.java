package io.github.yanney.brollstudio.recap;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Ffmpeg;
import io.github.yanney.brollstudio.moment.Journal;
import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.montage.Rushes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Les parties enregistrées et leur résumé. Tout se lit hors du fil du jeu : on n'attend jamais, on redemande à l'image suivante. */
public final class Recaps {
    /**
     * Une partie dans la liste, sans rien dire de ce qui s'y est passé.
     *
     * @param world  {@code null} pour les parties enregistrées avant la version 0.10
     * @param replay {@code null} s'il a été effacé
     */
    public record Party(UUID id, String world, long when, int seconds, int moments, Path replay) {}

    private record Cached(long stamp, Party party) {}

    private static final String TITLE = "RÉSUMÉ DE LA PARTIE", READY = "brollstudio.menu.title";
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    /** Les vidéos plus anciennes ne sont plus touchées, en millisecondes. */
    private static final long RECENT = 7L * 24 * 3600 * 1000;
    /** Une partie plus courte n'a rien à raconter, en secondes. */
    private static final int SHORT = 20;

    private final Studio studio;
    private final Path shared;
    private final Reactions reactions;
    /** Les replays présents, par partie. */
    private final Supplier<Map<UUID, Path>> replays;
    private final Supplier<Boolean> flashback;
    /** À appeler quand les repères d'une vidéo ont changé. */
    private final Runnable marked;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().priority(Thread.MIN_PRIORITY).name("brollstudio-resume").factory());
    private final AtomicBoolean working = new AtomicBoolean(), listing = new AtomicBoolean(), looking = new AtomicBoolean();
    private final Map<Path, Cached> cache = new HashMap<>();
    private volatile List<Party> parties;
    private volatile List<Ready.Check> checks;
    private long looked;
    private volatile long seen;
    private volatile UUID openId;
    private volatile Recap open;
    /** Celui du résumé ouvert, pour y écrire les étoiles. */
    private volatile Journal journal;

    public Recaps(Studio studio, Path shared, Supplier<Map<UUID, Path>> replays, Supplier<Boolean> flashback, Runnable marked) {
        this.studio = studio;
        this.shared = shared;
        this.replays = replays;
        this.flashback = flashback;
        this.marked = marked;
        reactions = new Reactions(shared);
    }

    private void later(AtomicBoolean once, Runnable work) {
        if (!once.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Résumé impossible", e);
            } finally {
                once.set(false);
            }
        });
    }

    // ---------------------------------------------------------------- tout seul

    /** De temps en temps : écoute les vidéos finies et tient les résumés à jour. @param quiet personne n'est en train de jouer */
    public void watch(boolean quiet) {
        // Pendant l'écran de chargement, les textes ne sont pas encore là.
        if (studio.game.text(READY).equals(READY)) return;
        boolean listen = quiet && !studio.settings.muted.contains(Kind.REACTION);
        later(working, () -> {
            if (listen) {
                Path ffmpeg = Ffmpeg.find(studio.settings.ffmpeg, studio.game.folder());
                while (ffmpeg != null && reactions.listen(Rushes.read(shared), ffmpeg, this::title)) marked.run();
            }
            long now = shared.resolve("rushs.txt").toFile().lastModified() + reactions.changed();
            if (now == seen) return;
            seen = now;
            write();
            // Des réactions trouvées pendant qu'on lit un résumé s'y ajoutent.
            UUID reading = openId;
            if (reading != null) read(reading);
        });
    }

    private String title(Reactions.Heard h) {
        return studio.game.text("brollstudio.moment." + (h.laugh() ? "laugh" : "shout"));
    }

    private Recap recap(Journal j, List<Rushes.Rush> rushes, List<Reactions.Heard> heard) {
        return Recap.of(j, rushes, studio.settings.muted.contains(Kind.REACTION) ? List.of() : heard, this::title);
    }

    private List<Path> journals() {
        Path folder = studio.moments.folder();
        try (Stream<Path> files = Files.isDirectory(folder) ? Files.list(folder) : Stream.empty()) {
            return files.filter(f -> f.toString().endsWith(".jsonl")).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Complète « … - repères.txt » à côté de chaque vidéo récente. */
    private void write() {
        List<Rushes.Rush> rushes = Rushes.read(shared);
        List<Reactions.Heard> heard = reactions.all();
        Map<Path, Recap> read = new HashMap<>();
        for (Rushes.Rush r : rushes) {
            if (System.currentTimeMillis() - r.time(r.seconds()) > RECENT || !Files.exists(r.text())) continue;
            List<Recap> here = new ArrayList<>();
            for (Path f : journals()) {
                // Un journal fini avant le début de la vidéo n'a rien à y faire.
                if (f.toFile().lastModified() < r.time(0)) continue;
                Recap one = read.computeIfAbsent(f, p -> recap(Journal.read(p), rushes, heard));
                if (one.entries().stream().anyMatch(e -> r.equals(e.video()))) here.add(one);
            }
            if (here.isEmpty()) continue;
            here.sort(Comparator.comparingLong(Recap::start));
            try {
                String before = Files.readString(r.text()), after = join(before, here.stream().map(o -> text(o, r)).collect(Collectors.joining("\n")));
                if (!after.equals(before)) Reactions.replace(r.text(), after);
            } catch (IOException e) {
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Résumé non écrit : " + r.text(), e);
            }
        }
    }

    /** Le résumé vient après la liste du script OBS, et remplace le précédent. */
    static String join(String file, String recaps) {
        int at = file.indexOf("\n" + TITLE);
        return (at < 0 ? file.stripTrailing() + "\n" : file.substring(0, at)) + "\n" + recaps;
    }

    String text(Recap r, Rushes.Rush video) {
        StringBuilder out = new StringBuilder(TITLE);
        if (r.world() != null) out.append(" « ").append(r.world()).append(" »");
        out.append("\nPartie de ").append(Math.max(1, Math.round(r.seconds() / 60.0))).append(" min");
        if (r.start() > 0) out.append(", commencée le ").append(HOUR.format(Instant.ofEpochMilli(r.start()).atZone(ZoneId.systemDefault())));
        out.append("\n").append(counts(r)).append("\nTous les moments dans l'ordre, ratés compris. L'heure est celle de cette vidéo, ★ marque les plus gros.\n\n");
        for (Recap.Entry e : r.entries()) if (video.equals(e.video())) out.append(e.star() ? "★ " : "  ").append(Recap.clock(e.at())).append(" | ").append(e.name()).append('\n');
        return out.toString();
    }

    /** « 3 captures, 1 mort », du plus rare au plus courant dans l'ordre des types de moments. */
    public String counts(Recap r) {
        return r.counts().entrySet().stream().map(e -> studio.game.text("brollstudio.count." + e.getKey().id() + (e.getValue() > 1 ? ".many" : ""), e.getValue())).collect(Collectors.joining(", "));
    }

    // ---------------------------------------------------------------- pour le menu

    /** Les parties, la plus récente d'abord, ou {@code null} pendant la première lecture. */
    public List<Party> parties() {
        return parties;
    }

    public void refresh() {
        later(listing, () -> {
            Map<UUID, Path> there = replays.get();
            List<Party> all = new ArrayList<>();
            for (Path f : journals()) {
                long stamp = f.toFile().lastModified() + f.toFile().length();
                Cached c = cache.get(f);
                if (c == null || c.stamp != stamp) cache.put(f, c = new Cached(stamp, party(f)));
                Party p = c.party;
                if (p != null && p.seconds >= SHORT) all.add(new Party(p.id, p.world, p.when, p.seconds, p.moments, there.get(p.id)));
            }
            all.sort(Comparator.comparingLong(Party::when).reversed());
            parties = List.copyOf(all);
        });
    }

    private static Party party(Path file) {
        try {
            UUID id = UUID.fromString(file.getFileName().toString().replace(".jsonl", ""));
            Journal j = Journal.read(file);
            long start = j.time(0);
            int seconds = j.length() / 20;
            return new Party(id, j.world, start > 0 ? start : file.toFile().lastModified() - seconds * 1000L, seconds, j.moments.size(), null);
        } catch (IllegalArgumentException e) {
            return null; // pas un des nôtres
        }
    }

    /** Le résumé de cette partie, ou {@code null} tant qu'il n'est pas lu. */
    public Recap recap(UUID id) {
        if (id.equals(openId)) return open;
        openId = id;
        open = null;
        worker.execute(() -> read(id));
        return null;
    }

    private void read(UUID id) {
        Journal j = Journal.read(studio.moments.folder().resolve(id + ".jsonl"));
        Recap r = recap(j, Rushes.read(shared), reactions.all());
        if (!id.equals(openId)) return;
        journal = j;
        open = r;
    }

    /** Le résumé sera relu la prochaine fois. */
    public void close() {
        openId = null;
        open = null;
    }

    public void star(Recap.Entry e) {
        Journal j = journal;
        Recap now = open;
        if (now == null || j == null) return;
        j.mark(e.key(), !e.star());
        open = now.starred(e.key(), !e.star());
        // Le texte à côté de la vidéo suit.
        seen = 0;
    }

    /** L'état de tout ce qui sert à tourner, ou {@code null} à la première demande. */
    public List<Ready.Check> checks(long now) {
        if (now - looked > 2000) {
            looked = now;
            boolean auto = studio.settings.autoRecord, installed = flashback.get();
            later(looking, () -> checks = Ready.look(shared, studio.game.folder(), installed, auto, Ffmpeg.find(studio.settings.ffmpeg, studio.game.folder()) != null, Rushes.read(shared), reactions.spoken(), System.currentTimeMillis()));
        }
        return checks;
    }
}
