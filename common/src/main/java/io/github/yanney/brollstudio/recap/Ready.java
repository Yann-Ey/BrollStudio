package io.github.yanney.brollstudio.recap;

import io.github.yanney.brollstudio.montage.Rushes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tout ce qui doit marcher avant de tourner : mieux vaut le savoir maintenant qu'après deux heures de jeu. */
public final class Ready {
    public enum State { GOOD, CARE, BAD }

    /** @param key le nom de la ligne ; {@code say} : ce qu'elle dit, avec ses valeurs */
    public record Check(String key, State state, String say, Object... args) {}

    /** Le script OBS écrit son état toutes les deux secondes, en secondes. */
    private static final int ALIVE = 10;
    /** Sans vidéo pour le mesurer : du 1080p à 40 Mbit/s, en octets par seconde. */
    private static final double USUAL = 5e6;
    private static final long GIGA = 1_000_000_000L;

    private Ready() {}

    /**
     * @param replays   le dossier du jeu, où Flashback écrit
     * @param flashback installé ; {@code auto} : il enregistre chaque partie tout seul
     * @param spoken    les secondes de voix de la dernière vidéo, ou -1
     */
    static List<Check> look(Path shared, Path replays, boolean flashback, boolean auto, boolean ffmpeg, List<Rushes.Rush> rushes, double spoken, long now) {
        List<Check> all = new ArrayList<>();
        all.add(!flashback ? new Check("replay", State.BAD, "missing") : auto ? new Check("replay", State.GOOD, "auto") : new Check("replay", State.CARE, "manual"));
        Map<String, String> obs = status(shared.resolve("obs-etat.txt"));
        boolean open = !obs.isEmpty() && now / 1000 - number(obs, "heure") <= ALIVE;
        boolean known = !obs.isEmpty();
        if (!open) all.add(new Check("obs", State.BAD, known ? "closed" : "unknown"));
        else if (number(obs, "pause") == 1) all.add(new Check("obs", State.CARE, "paused"));
        else all.add(number(obs, "enregistre") == 1 ? new Check("obs", State.GOOD, "recording") : new Check("obs", State.CARE, "waiting"));
        if (open) all.add(mic(obs, ffmpeg, spoken));
        if (open) all.add(room("video", path(obs.get("dossier")), pace(rushes)));
        all.add(room("disk", replays, 0));
        return all;
    }

    private static Check mic(Map<String, String> obs, boolean ffmpeg, double spoken) {
        String name = obs.getOrDefault("micro", "");
        if (name.isEmpty()) return new Check("mic", State.BAD, "missing");
        if (number(obs, "muet") == 1) return new Check("mic", State.BAD, "muted", name);
        if (number(obs, "piste") < 0) return new Check("mic", State.CARE, "mixed", name);
        // Un vrai enregistrement d'au moins deux secondes de voix : en dessous, le micro était débranché.
        if (spoken >= 0 && spoken < 2) return new Check("mic", State.CARE, "silent", name);
        return ffmpeg ? new Check("mic", State.GOOD, "alone", name) : new Check("mic", State.CARE, "ffmpeg", name);
    }

    /** @param pace octets par seconde, ou 0 pour ne parler que de la place */
    private static Check room(String key, Path folder, double pace) {
        long free;
        try {
            free = folder == null ? -1 : Files.getFileStore(folder).getUsableSpace();
        } catch (IOException | RuntimeException e) {
            free = -1;
        }
        if (free < 0) return new Check(key, State.CARE, "unread");
        long gigas = free / GIGA;
        if (pace <= 0) return new Check(key, gigas < 5 ? State.BAD : gigas < 25 ? State.CARE : State.GOOD, "free", gigas);
        double hours = free / pace / 3600;
        String time = hours >= 10 ? String.valueOf(Math.round(hours)) : String.valueOf(Math.floor(hours * 2) / 2).replace(".0", "").replace('.', ',');
        return new Check(key, hours < 1 ? State.BAD : hours < 3 ? State.CARE : State.GOOD, "hours", gigas, time);
    }

    /** Ce que pèse une seconde de la dernière vidéo assez longue pour le dire. */
    private static double pace(List<Rushes.Rush> rushes) {
        for (int i = rushes.size() - 1; i >= Math.max(0, rushes.size() - 5); i--) {
            Rushes.Rush r = rushes.get(i);
            Path video = r.seconds() < 60 ? null : r.video();
            if (video != null) return video.toFile().length() / r.seconds();
        }
        return USUAL;
    }

    /** Le premier dossier qui existe : OBS crée celui des vidéos à la première. */
    private static Path path(String text) {
        try {
            Path p = text == null || text.isBlank() ? null : Path.of(text);
            while (p != null && !Files.exists(p)) p = p.getParent();
            return p;
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
    }

    static Map<String, String> status(Path file) {
        Map<String, String> all = new HashMap<>();
        try {
            if (Files.exists(file)) for (String line : Files.readAllLines(file)) {
                int tab = line.indexOf('\t');
                if (tab > 0) all.put(line.substring(0, tab), line.substring(tab + 1).strip());
            }
        } catch (IOException e) {
            // Le script est en train de l'écrire : on le relira.
        }
        return all;
    }

    private static long number(Map<String, String> all, String key) {
        try {
            return Long.parseLong(all.getOrDefault(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
