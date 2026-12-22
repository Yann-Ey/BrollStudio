package io.github.yanney.brollstudio.film;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class Json {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Gson COMPACT = new Gson();

    private Json() {}

    /** Écrit à côté puis remplace : un plantage pendant l'écriture ne détruit pas l'ancien fichier. */
    public static boolean write(Path file, Object value) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, (value instanceof io.github.yanney.brollstudio.actor.Take ? COMPACT : GSON).toJson(value));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + file, e);
            return false;
        }
    }
}
