package io.github.yanney.photostudio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** De fausses parties filmées, telles que Flashback et le mod B-roll les laissent sur le disque. */
public final class Film {
    private Film() {}

    /** Un replay sans image : le studio n'en lit que la fiche et, si on lui en donne, les déplacements. */
    public static Path replay(Path profile, String file, String meta, byte[]... parts) throws IOException {
        Path to = Files.createDirectories(profile.resolve("flashback/replays")).resolve(file);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(to))) {
            zip.putNextEntry(new ZipEntry("metadata.json"));
            zip.write(meta.getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < parts.length; i++) {
                zip.putNextEntry(new ZipEntry("c" + i + ".flashback"));
                zip.write(parts[i]);
            }
        }
        return to;
    }

    /** Ce que le mod B-roll a noté pendant cette partie. */
    public static void journal(Path profile, String id, String... lines) throws IOException {
        Files.write(Files.createDirectories(profile.resolve("brollstudio/replays")).resolve(id + ".jsonl"), List.of(lines));
    }

    public static String mark(String kind, String name, int tick, int from, int to) {
        return "{\"m\":{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"tick\":" + tick + ",\"from\":" + from + ",\"to\":" + to + "}}";
    }
}
