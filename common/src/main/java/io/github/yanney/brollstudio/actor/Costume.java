package io.github.yanney.brollstudio.actor;

import io.github.yanney.brollstudio.film.Inside;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Le pseudo et le skin d'un joueur : {@code Pseudo}, ou {@code Pseudo skin=fichier} pour porter {@code skins/fichier.png}.
 * Un fichier au nom du pseudo est utilisé sans rien préciser.
 */
public record Costume(String pseudo, Path file) {
    private static final String SKIN = "skin=";

    public static Path folder(Path studio) {
        return studio.resolve("skins");
    }

    public static Costume parse(String text, Path studio) {
        String pseudo = text.trim(), skin = "";
        int cut = pseudo.indexOf(SKIN);
        if (cut == 0 || cut > 0 && pseudo.charAt(cut - 1) == ' ') {
            skin = pseudo.substring(cut + SKIN.length()).trim();
            pseudo = pseudo.substring(0, cut).trim();
        }
        String name = (skin.isEmpty() ? pseudo : skin).replaceFirst("(?i)\\.png$", "");
        // Le nom vient d'un champ libre : il ne doit pas pouvoir sortir du dossier des skins.
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains(":")) return new Costume(pseudo, null);
        Path file = Inside.of(folder(studio), name + ".png");
        return new Costume(pseudo, file != null && Files.isRegularFile(file) ? file : null);
    }

    /** Les skins posés dans le dossier, sans leur extension. */
    public static List<String> available(Path studio) {
        try (Stream<Path> files = Files.list(folder(studio))) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.toLowerCase(java.util.Locale.ROOT).endsWith(".png"))
                    .map(f -> f.substring(0, f.length() - 4)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }
}
