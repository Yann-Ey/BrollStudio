package io.github.yanney.brollstudio.montage;

import io.github.yanney.brollstudio.moment.Journal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Écrit « … - montage.xml » à côté de chaque vidéo d'OBS dont on a des plans. Le jeu et OBS ne se ferment pas toujours dans le
 * même ordre : chaque plan et chaque vidéo ont leur ligne dans le dossier commun, et on refait le fichier dès que l'un arrive.
 */
public final class Premiere {
    private static final String MARKS = " - repères.xml", MONTAGE = " - montage.xml";
    private static final Pattern PLAN = Pattern.compile("(?m)^(\\d{1,18})\t(\\d{1,18})\t([\\d.]{1,9})\t([\\d.]{1,9})\t([^\t\n]+)\t([^\t\n]+)$"),
            RUSH = Pattern.compile("(?m)^(\\d{1,18})\t(\\d{1,18})\t(\\d{1,9})\t(\\d{1,9})\t([^\t\n]+)$");

    private final Path plans, rushes;
    private final Runnable ready;
    /** Les fichiers écrits depuis le lancement du jeu. */
    private final Set<Path> made = new LinkedHashSet<>();
    private long seen;

    /** @param ready appelé hors du fil du jeu quand un fichier vient de changer */
    public Premiere(Path folder, Runnable ready) {
        plans = folder.resolve("plans-exportes.txt");
        rushes = folder.resolve("rushs.txt");
        this.ready = ready;
    }

    /** Un plan vient d'être exporté en entier. {@code spans} : tous ses passages, dans l'ordre. */
    public synchronized void add(Path file, String name, List<Journal.Span> spans) {
        if (spans.isEmpty()) return;
        int from = spans.getFirst().from(), length = spans.getLast().to() - from;
        if (length <= 0) return;
        StringBuilder lines = new StringBuilder();
        for (Journal.Span s : spans) {
            lines.append(String.format(Locale.ROOT, "%d\t%d\t%.6f\t%.6f\t", s.time(), s.time() + (s.to() - s.from()) * 50L, (s.from() - from) / (double) length, (s.to() - from) / (double) length))
                    .append(file).append('\t').append(name.replaceAll("\\s+", " ")).append('\n');
        }
        try {
            Files.createDirectories(plans.getParent());
            Files.writeString(plans, lines, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            warn(plans, e);
        }
    }

    /** Refait les fichiers si un plan ou une vidéo d'OBS est arrivé depuis la dernière fois. */
    public void watch() {
        long now = rushes.toFile().lastModified() + plans.toFile().lastModified();
        if (now == seen) return;
        seen = now;
        // Lire l'en-tête de chaque plan ne doit pas faire sauter une image.
        Thread.ofVirtual().start(() -> {
            try {
                if (build()) ready.run();
            } catch (RuntimeException e) {
                warn(rushes, e);
            }
        });
    }

    public synchronized List<Path> made() {
        return List.copyOf(made);
    }

    /** @return vrai si un fichier vient de changer */
    synchronized boolean build() {
        // Le même plan exporté deux fois : le dernier remplace l'autre.
        Map<String, Montage.Clip> clips = new LinkedHashMap<>();
        for (MatchResult l : lines(plans, PLAN)) {
            Path file = Path.of(l.group(5));
            if (Files.exists(file)) clips.put(l.group(1) + l.group(2) + l.group(6), new Montage.Clip(Long.parseLong(l.group(1)), Long.parseLong(l.group(2)), Double.parseDouble(l.group(3)), Double.parseDouble(l.group(4)), file, l.group(6)));
        }
        Map<Path, List<Montage.Part>> parts = new LinkedHashMap<>();
        for (MatchResult l : lines(rushes, RUSH)) {
            Montage.Part p = new Montage.Part(Long.parseLong(l.group(1)), Long.parseLong(l.group(2)), Integer.parseInt(l.group(3)), Integer.parseInt(l.group(4)));
            if (p.to() > p.from()) parts.computeIfAbsent(Path.of(l.group(5)), f -> new ArrayList<>()).add(p);
        }
        boolean changed = false;
        for (var rush : parts.entrySet()) {
            try {
                if (!write(rush.getKey(), rush.getValue(), clips.values())) continue;
                made.add(montage(rush.getKey()));
                changed = true;
            } catch (IOException | RuntimeException e) {
                warn(rush.getKey(), e);
            }
        }
        return changed;
    }

    /** @return faux s'il n'y a rien à poser, ou si le fichier est déjà à jour */
    private static boolean write(Path marks, List<Montage.Part> rush, Collection<Montage.Clip> clips) throws IOException {
        if (!Files.exists(marks)) return false;
        List<Montage.Media> media = new ArrayList<>();
        for (Montage.Clip c : clips) {
            if (rush.stream().noneMatch(p -> p.saw(c))) continue;
            try {
                media.add(new Montage.Media(c, Mp4.read(c.file())));
            } catch (IOException e) {
                warn(c.file(), e); // les autres plans se posent quand même
            }
        }
        String xml = Montage.build(Files.readString(marks), rush, media);
        Path to = montage(marks);
        if (xml == null || Files.exists(to) && Files.readString(to).equals(xml)) return false;
        // Écrit à côté puis remplacé : Premiere ne lit jamais un fichier à moitié fait.
        Path temp = to.resolveSibling(to.getFileName() + ".tmp");
        Files.writeString(temp, xml);
        Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING);
        return true;
    }

    private static Path montage(Path marks) {
        String name = marks.getFileName().toString();
        return marks.resolveSibling((name.endsWith(MARKS) ? name.substring(0, name.length() - MARKS.length()) : name) + MONTAGE);
    }

    private static List<MatchResult> lines(Path file, Pattern shape) {
        try {
            return Files.exists(file) ? shape.matcher(Files.readString(file)).results().toList() : List.of();
        } catch (IOException e) {
            warn(file, e);
            return List.of();
        }
    }

    private static void warn(Path file, Exception e) {
        System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Montage Premiere impossible : " + file, e);
    }
}
