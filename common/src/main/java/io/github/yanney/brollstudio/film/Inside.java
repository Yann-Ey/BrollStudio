package io.github.yanney.brollstudio.film;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Les noms de fichiers écrits par le joueur, ou lus dans un autre fichier. Windows en refuse certains, comme « Qui ? ». */
public final class Inside {
    private Inside() {}

    /** @return {@code null} si ce nom est impossible, ou s'il mène hors du dossier */
    public static Path of(Path folder, String name) {
        try {
            Path root = folder.normalize(), file = root.resolve(name).normalize();
            return file.startsWith(root) && !file.equals(root) ? file : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }
}
