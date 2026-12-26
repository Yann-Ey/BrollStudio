package io.github.yanney.brollstudio.recap;

import io.github.yanney.brollstudio.montage.Rushes;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Écoute le micro de chaque vidéo d'OBS une fois qu'elle est finie. Le script OBS dit quelle piste ne contient que lui ;
 * sans piste à part, on ne cherche rien, le son du jeu passerait pour des cris.
 */
final class Reactions {
    /** @param time heure réelle, en millisecondes */
    record Heard(long time, boolean laugh, double seconds, double strength, Path marks) {}

    private static final Pattern MIC = Pattern.compile("(?m)^(\\d)\t([^\t\n]*)\t([^\t\n]+)$"),
            HEARD = Pattern.compile("(?m)^(\\d{1,18})\t(cri|rire)\t([\\d.]{1,9})\t([\\d.]{1,9})\t([^\t\n]+)$"),
            DONE = Pattern.compile("(?m)^entendu\t(-?[\\d.]{1,9})\t([^\t\n]+)$");
    /** Autour d'une réaction, en secondes : ce qui l'a déclenchée est juste avant. */
    private static final int BEFORE = 4, AFTER = 3;
    /** Une vidéo changée il y a moins de temps est peut-être encore en train d'être convertie, en millisecondes. */
    private static final long SETTLED = 10_000;

    private final Path mics, found;

    Reactions(Path folder) {
        mics = folder.resolve("micros.txt");
        found = folder.resolve("reactions.txt");
    }

    long changed() {
        return found.toFile().lastModified();
    }

    List<Heard> all() {
        List<Heard> all = new ArrayList<>();
        for (MatchResult l : Rushes.lines(found, HEARD)) all.add(new Heard(Long.parseLong(l.group(1)), l.group(2).equals("rire"), Double.parseDouble(l.group(3)), Double.parseDouble(l.group(4)), Path.of(l.group(5))));
        return all;
    }

    /** @return les secondes de voix dans la dernière vidéo écoutée, ou -1 si aucune ne l'a été */
    double spoken() {
        List<MatchResult> all = Rushes.lines(found, DONE);
        return all.isEmpty() ? -1 : Double.parseDouble(all.getLast().group(1));
    }

    /** Écoute la plus ancienne vidéo qui ne l'a pas été. Prend quelques secondes. @return faux s'il n'y avait rien à faire */
    boolean listen(List<Rushes.Rush> rushes, Path ffmpeg, Function<Heard, String> title) {
        List<String> done = Rushes.lines(found, DONE).stream().map(l -> l.group(2)).toList();
        for (MatchResult l : Rushes.lines(mics, MIC)) {
            Path marks = Path.of(l.group(3));
            if (done.contains(l.group(3))) continue;
            Rushes.Rush rush = rushes.stream().filter(r -> r.marks().equals(marks)).findFirst().orElse(null);
            Path video = rush == null ? null : rush.video();
            if (video == null || System.currentTimeMillis() - video.toFile().lastModified() < SETTLED) continue;
            try {
                Voice.Heard heard = hear(ffmpeg, video, Integer.parseInt(l.group(1)));
                List<Heard> all = heard.reactions().stream().map(r -> new Heard(rush.time(r.at()), r.sound() == Voice.Sound.LAUGH, r.seconds(), r.strength(), marks)).toList();
                mark(rush, all, title);
                StringBuilder out = new StringBuilder();
                for (Heard h : all) out.append(String.format(Locale.ROOT, "%d\t%s\t%.1f\t%.0f\t%s\n", h.time, h.laugh ? "rire" : "cri", h.seconds, h.strength, marks));
                out.append(String.format(Locale.ROOT, "entendu\t%.0f\t%s\n", heard.spoken(), marks));
                Files.writeString(found, out, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Réactions impossibles à chercher dans " + video, e);
                // Une vidéo abîmée ne doit pas être relue toutes les cinq secondes.
                write(String.format(Locale.ROOT, "entendu\t-1\t%s\n", marks));
            }
            return true;
        }
        return false;
    }

    private void write(String line) {
        try {
            Files.writeString(found, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + found, e);
        }
    }

    private static Voice.Heard hear(Path ffmpeg, Path video, int track) throws IOException {
        Process p = new ProcessBuilder(ffmpeg.toString(), "-nostdin", "-v", "error", "-i", video.toString(), "-map", "0:a:" + track, "-ac", "1", "-ar", String.valueOf(Voice.RATE), "-f", "s16le", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (InputStream in = new BufferedInputStream(p.getInputStream(), 1 << 16)) {
            Voice.Heard heard = Voice.listen(in);
            if (p.waitFor() != 0) throw new IOException("ffmpeg s'est arrêté avec le code " + p.exitValue());
            return heard;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            p.destroy();
        }
    }

    /** Un repère blanc par réaction dans le fichier pour Premiere. */
    private static void mark(Rushes.Rush rush, List<Heard> all, Function<Heard, String> title) throws IOException {
        if (all.isEmpty() || !Files.exists(rush.marks())) return;
        String xml = Files.readString(rush.marks());
        int end = xml.lastIndexOf("</sequence>");
        if (end < 0) return;
        StringBuilder out = new StringBuilder();
        for (Heard h : all) {
            double at = rush.at(h.time);
            out.append("<marker><name>").append(title.apply(h).replace("&", "&amp;").replace("<", "&lt;")).append("</name><comment>À garder</comment><in>").append(rush.frame(at - BEFORE))
                    .append("</in><out>").append(rush.frame(at + h.seconds + AFTER)).append("</out><pproColor>4294967295</pproColor></marker>");
        }
        replace(rush.marks(), xml.substring(0, end) + out + xml.substring(end));
    }

    /** Écrit à côté puis remplacé : Premiere ne lit jamais un fichier à moitié fait. */
    static void replace(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
