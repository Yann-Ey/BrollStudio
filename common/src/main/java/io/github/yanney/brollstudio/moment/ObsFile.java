package io.github.yanney.brollstudio.moment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Le fichier que le script OBS relit quatre fois par seconde. Rien à activer ni à régler dans OBS. */
public final class ObsFile {
    private final Path file;
    /** Ce qui attend la fin de la manche, ou {@code null}. */
    private StringBuilder held;

    ObsFile() {
        this(folder());
    }

    ObsFile(Path folder) {
        file = folder.resolve("reperes.txt");
        try {
            keep();
        } catch (IOException | RuntimeException ignored) {
            // Ouvert par OBS à cet instant : on écrira à la suite.
        }
    }

    /** Le script OBS n'attend que les repères de la partie en cours : ceux d'avant vont dans un dossier, à la date de leur premier repère. */
    private void keep() throws IOException {
        if (!Files.exists(file)) return;
        if (Files.size(file) == 0) {
            Files.delete(file);
            return;
        }
        String first;
        try (var lines = Files.lines(file)) {
            first = lines.findFirst().orElse("");
        }
        Instant when = first.matches("\\d{9,11}\t.*") ? Instant.ofEpochSecond(Long.parseLong(first.substring(0, first.indexOf('\t')))) : Files.getLastModifiedTime(file).toInstant();
        String name = "reperes " + DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss").format(when.atZone(ZoneId.systemDefault()));
        Path old = Files.createDirectories(file.resolveSibling("anciens-reperes")), to = old.resolve(name + ".txt");
        for (int i = 2; Files.exists(to); i++) to = old.resolve(name + " " + i + ".txt");
        Files.move(file, to);
    }

    /** Le dossier commun à tous les profils de jeu de l'ordinateur. */
    public static Path folder() {
        String windows = System.getenv("APPDATA");
        return windows != null ? Path.of(windows, "brollstudio") : Path.of(System.getProperty("user.home"), ".brollstudio");
    }

    /** Tant que c'est vrai, les repères restent en mémoire. Écrits plus tard, ils gardent leur heure, et OBS les met au bon endroit. */
    void hold(boolean on) {
        if (on == (held != null)) return;
        if (!on && !held.isEmpty()) Disk.append(file, held.toString());
        held = on ? new StringBuilder() : null;
    }

    /** @param ago il y a combien de ticks */
    void add(Kind kind, String name, int ago) {
        write((System.currentTimeMillis() - ago * 50L) / 1000 + "\t" + kind.id() + "\t" + name.replaceAll("\\s+", " ") + "\n");
    }

    private void write(String line) {
        if (held != null) held.append(line);
        else Disk.append(file, line);
    }
}
