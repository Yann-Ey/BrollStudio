package io.github.yanney.brollstudio.film;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Trouve ffmpeg : le chemin réglé, le dossier du mod, le PATH, puis l'endroit où winget l'installe. */
public final class Ffmpeg {
    private Ffmpeg() {}

    public static Path find(String configured, Path modFolder) {
        String exe = File.separatorChar == '\\' ? "ffmpeg.exe" : "ffmpeg";
        List<Path> candidates = new ArrayList<>();
        if (!configured.isBlank()) candidates.add(Path.of(configured));
        candidates.add(modFolder.resolve(exe));
        String path = System.getenv("PATH");
        if (path != null) for (String dir : path.split(File.pathSeparator)) {
            try {
                if (!dir.isBlank()) candidates.add(Path.of(dir).resolve(exe));
            } catch (java.nio.file.InvalidPathException ignored) {
                // Un PATH de Windows contient parfois des entrées invalides.
            }
        }
        for (Path p : candidates) if (Files.isRegularFile(p)) return p;
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) {
            try (Stream<Path> files = Files.find(Path.of(local, "Microsoft", "WinGet"), 6, (p, a) -> p.getFileName().toString().equalsIgnoreCase(exe))) {
                return files.findFirst().orElse(null);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }
}
