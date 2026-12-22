package io.github.yanney.brollstudio.moment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Le fichier que le script OBS relit quatre fois par seconde. Rien à activer ni à régler dans OBS. */
public final class ObsFile {
    private final Path file;

    ObsFile() {
        file = folder().resolve("reperes.txt");
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // Ouvert par OBS à cet instant : on écrira à la suite.
        }
    }

    /** Le dossier commun à tous les profils de jeu de l'ordinateur. */
    public static Path folder() {
        String windows = System.getenv("APPDATA");
        return windows != null ? Path.of(windows, "brollstudio") : Path.of(System.getProperty("user.home"), ".brollstudio");
    }

    void add(Kind kind, String name) {
        String line = System.currentTimeMillis() / 1000 + "\t" + kind.id() + "\t" + name.replaceAll("\\s+", " ") + "\n";
        // Hors du fil du jeu : un antivirus lent ne doit pas faire sauter une image.
        Thread.ofVirtual().start(() -> {
            try {
                synchronized (this) {
                    Files.createDirectories(file.getParent());
                    Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
            } catch (IOException e) {
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Repère OBS non écrit : " + file, e);
            }
        });
    }
}
