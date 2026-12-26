package io.github.yanney.brollstudio.montage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Les vidéos d'OBS, telles que le script les note dans le dossier commun : à quelle heure réelle correspond chaque image. */
public final class Rushes {
    private static final String MARKS = " - repères.xml", TEXT = " - repères.txt";
    private static final Pattern RUSH = Pattern.compile("(?m)^(\\d{1,18})\t(\\d{1,18})\t(\\d{1,9})\t(\\d{1,9})\t([^\t\n]+)$");

    /** Une vidéo. {@code marks} : son fichier de repères, même s'il n'existe pas. */
    public record Rush(Path marks, List<Montage.Part> parts) {
        /** Images par seconde. */
        double fps() {
            long time = 0, frames = 0;
            for (Montage.Part p : parts) {
                time += p.to() - p.from();
                frames += p.last() - p.first();
            }
            return frames * 1000.0 / Math.max(1, time);
        }

        public double seconds() {
            return parts.getLast().last() / fps();
        }

        /** @return où se trouve cette heure dans la vidéo, en secondes, ou -1 si OBS n'enregistrait pas */
        public double at(long time) {
            for (Montage.Part p : parts) if (time >= p.from() && time <= p.to()) return p.frame(time) / fps();
            return -1;
        }

        /** L'heure réelle de cet endroit de la vidéo. */
        public long time(double seconds) {
            double frame = seconds * fps();
            for (Montage.Part p : parts) if (frame <= p.last()) return p.from() + Math.round((Math.max(frame, p.first()) - p.first()) * (p.to() - p.from()) / (double) (p.last() - p.first()));
            return parts.getLast().to();
        }

        /** L'image de cet endroit, sans sortir de la vidéo. */
        public int frame(double seconds) {
            return (int) Math.clamp(Math.round(seconds * fps()), 0, parts.getLast().last());
        }

        /** Le nom de la vidéo, sans son extension. */
        public String name() {
            String name = marks.getFileName().toString();
            return name.endsWith(MARKS) ? name.substring(0, name.length() - MARKS.length()) : name;
        }

        public Path text() {
            return marks.resolveSibling(name() + TEXT);
        }

        /** La vidéo elle-même, ou {@code null} si elle a été déplacée. */
        public Path video() {
            String start = name() + ".";
            try (Stream<Path> files = Files.list(marks.getParent())) {
                // La copie en MP4 d'abord : c'est elle qu'on monte.
                return files.filter(f -> f.getFileName().toString().startsWith(start) && f.getFileName().toString().substring(start.length()).matches("(?i)mp4|mkv|mov"))
                        .max(java.util.Comparator.comparing(f -> f.toString().toLowerCase(java.util.Locale.ROOT).endsWith("mp4"))).orElse(null);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }
    }

    private Rushes() {}

    static Path file(Path folder) {
        return folder.resolve("rushs.txt");
    }

    /** Dans l'ordre où elles ont été filmées. */
    public static List<Rush> read(Path folder) {
        Map<Path, List<Montage.Part>> parts = new LinkedHashMap<>();
        for (MatchResult l : lines(file(folder), RUSH)) {
            Montage.Part p = new Montage.Part(Long.parseLong(l.group(1)), Long.parseLong(l.group(2)), Integer.parseInt(l.group(3)), Integer.parseInt(l.group(4)));
            if (p.to() > p.from() && p.last() > p.first()) parts.computeIfAbsent(Path.of(l.group(5)), f -> new ArrayList<>()).add(p);
        }
        return parts.entrySet().stream().map(e -> new Rush(e.getKey(), e.getValue())).toList();
    }

    /** Un PC qui s'éteint d'un coup laisse parfois des zéros au bout d'un fichier : ils ne doivent pas cacher la suite. */
    public static List<MatchResult> lines(Path file, Pattern shape) {
        try {
            return Files.exists(file) ? shape.matcher(Files.readString(file).replace("\0", "")).results().toList() : List.of();
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Fichier illisible : " + file, e);
            return List.of();
        }
    }
}
