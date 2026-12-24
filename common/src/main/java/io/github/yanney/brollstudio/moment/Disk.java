package io.github.yanney.brollstudio.moment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Écrit hors du fil du jeu, dans l'ordre : un antivirus lent ne doit pas faire sauter une image. */
final class Disk {
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("brollstudio-journal").factory());
    private static final int TRIES = 5;

    private Disk() {}

    static void append(Path file, String text) {
        WRITER.execute(() -> {
            for (int i = 1; ; i++) {
                try {
                    Files.createDirectories(file.getParent());
                    Files.writeString(file, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    return;
                } catch (IOException e) {
                    if (i == TRIES) {
                        System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + file, e);
                        return;
                    }
                }
                try {
                    // Un autre logiciel tient le fichier pour un instant.
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }

    /** Attend que tout soit écrit : avant de relire, et avant que le jeu se ferme. */
    static void flush() {
        try {
            WRITER.submit(() -> {}).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Le disque ne répond pas", e);
        }
    }
}
