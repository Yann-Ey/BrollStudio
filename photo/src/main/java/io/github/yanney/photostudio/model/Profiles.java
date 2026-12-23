package io.github.yanney.photostudio.model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Les autres profils de jeu de l'ordinateur : on filme dans l'un, on fait ses miniatures dans un autre. */
public final class Profiles {
    private Profiles() {}

    /** Celui-ci d'abord, puis tous ceux où Flashback a gardé une partie. */
    public static List<Path> all(Path here) {
        String data = System.getenv("APPDATA");
        Path home = Path.of(System.getProperty("user.home", ""));
        return all(here, home, data == null ? null : Path.of(data));
    }

    /** @param data le dossier des applications sous Windows, ou {@code null} ailleurs */
    static List<Path> all(Path here, Path home, Path data) {
        here = here.toAbsolutePath().normalize();
        List<Path> shelves = new ArrayList<>();
        if (here.getParent() != null) shelves.add(here.getParent());
        shelves.add(home.resolve(".lunarclient/profiles"));
        for (Path apps : data != null ? List.of(data) : List.of(home.resolve(".local/share"), home.resolve("Library/Application Support"))) shelves.add(apps.resolve("ModrinthApp/profiles"));
        Set<Path> all = new LinkedHashSet<>(List.of(here));
        for (Path shelf : shelves) {
            try (Stream<Path> profiles = Files.list(shelf)) {
                profiles.filter(p -> Files.isDirectory(p.resolve(Reel.REPLAYS))).map(p -> p.toAbsolutePath().normalize()).sorted().forEach(all::add);
            } catch (IOException e) {
                // Ce lanceur n'est pas installé.
            }
        }
        for (Path game : List.of((data != null ? data : home).resolve(".minecraft"), home.resolve("Library/Application Support/minecraft"))) if (Files.isDirectory(game.resolve(Reel.REPLAYS))) all.add(game.toAbsolutePath().normalize());
        return List.copyOf(all);
    }
}
