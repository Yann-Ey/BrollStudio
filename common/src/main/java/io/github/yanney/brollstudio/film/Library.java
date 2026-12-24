package io.github.yanney.brollstudio.film;

import com.google.gson.reflect.TypeToken;
import io.github.yanney.brollstudio.actor.Take;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Les prises et la file de plans, gardées dans le dossier du mod. */
public final class Library {
    public static final String SHOT_LIST = "liste-de-plans.txt";
    private static final String EXAMPLE = """
            # Une ligne par plan. Mouvement ; sujet ; durée ; vitesse ; nom. Seul le mouvement est obligatoire.
            # Mouvements : orbite, demi-tour, zoom avant, zoom arrière, drone, contre-plongée, face, suivi, dessus, côté, vertigo, fixe
            # Sujets : pokemon:pikachu shiny=yes, mob:minecraft:warden, player:Pseudo, player:Pseudo skin=fichier (skins/fichier.png), cible (ce que vous visez), prises. Sans sujet : vous.
            orbite ; 5s ; intro
            contre-plongée ; 4s ; ralenti 2
            """;

    private final Path folder;
    public final List<Take> takes = new ArrayList<>();
    public final List<Shot> queue = new ArrayList<>();

    public Library(Path folder) {
        this.folder = folder;
        try (Stream<Path> files = Files.list(folder.resolve("prises"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                try {
                    Take t = Json.GSON.fromJson(Files.readString(p), Take.class);
                    if (t != null && !t.frames.isEmpty()) takes.add(t);
                } catch (IOException | RuntimeException e) {
                    // Une prise abîmée ne doit pas cacher les suivantes.
                    System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Prise illisible : " + p, e);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Aucune prise pour l'instant.
        }
        try {
            List<Shot> saved = Json.GSON.fromJson(Files.readString(folder.resolve("file.json")), new TypeToken<List<Shot>>() {}.getType());
            if (saved != null) queue.addAll(saved);
        } catch (IOException | RuntimeException ignored) {
            // Aucune file pour l'instant.
        }
    }

    public List<Take> playable(String dimension) {
        return takes.stream().filter(t -> t.enabled && t.dimension.equals(dimension)).toList();
    }

    public void add(Take take) {
        int n = 1;
        while (Files.exists(file("prise-" + n))) n++;
        take.name = "prise-" + n;
        takes.add(take);
        save(take);
    }

    public void save(Take take) {
        Json.write(file(take.name), take);
    }

    public void delete(Take take) {
        takes.remove(take);
        try {
            Files.deleteIfExists(file(take.name));
        } catch (IOException ignored) {
            // Le fichier reviendra au prochain lancement, on pourra le supprimer alors.
        }
    }

    private Path file(String name) {
        return folder.resolve("prises").resolve(name + ".json");
    }

    public void saveQueue() {
        Json.write(folder.resolve("file.json"), queue);
    }

    /** Ajoute à la file les plans du fichier texte. @return les lignes incomprises */
    public List<String> importList() throws IOException {
        Path file = folder.resolve(SHOT_LIST);
        if (Files.notExists(file)) {
            Files.createDirectories(folder);
            Files.writeString(file, EXAMPLE);
        }
        List<String> unknown = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank() || line.strip().startsWith("#")) continue;
            Shot s = Shot.parse(line.replace("\uFEFF", ""));
            if (s == null) unknown.add(line.strip());
            else queue.add(s);
        }
        saveQueue();
        return unknown;
    }
}
