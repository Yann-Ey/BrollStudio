package io.github.yanney.brollstudio.film;

import java.nio.file.Files;
import java.nio.file.Path;

/** Réglages gardés d'une partie à l'autre dans {@code brollstudio/reglages.json}. */
public final class Settings {
    public int height = 1080;
    public int fps = 60;
    /** Une image clé à chaque image : le fichier est plus lourd mais Premiere le lit sans saccade. */
    public boolean editing = true;
    public boolean sounds = true;
    public boolean lockAmbience = true;
    public boolean showSelf = true;
    public boolean hideWild = true;
    /** Le pseudo au-dessus de la tête des acteurs. */
    public boolean showNames = false;
    public String move = "orbit";
    public double seconds = 5, speed = 1, distance = 1;
    public String role = "player";
    public String ffmpeg = "";
    public boolean obs = false;
    public int obsPort = 4455;
    public String obsPassword = "";
    public boolean markShiny = true, markLegendary = true, markCapture = true, markDeath = true;

    public int width() {
        return Math.round(height * 16f / 9 / 2) * 2;
    }

    public static Settings load(Path file) {
        try {
            Settings s = Json.GSON.fromJson(Files.readString(file), Settings.class);
            if (s != null) return s.clean();
        } catch (Exception ignored) {
            // Absent ou illisible : on repart des réglages d'origine.
        }
        return new Settings();
    }

    Settings clean() {
        height = Math.clamp(height, 240, 4320) / 2 * 2;
        fps = Math.clamp(fps, 10, 240);
        seconds = Math.clamp(seconds, .5, 60);
        speed = Math.clamp(speed, .05, 4);
        distance = Math.clamp(distance, .3, 5);
        return this;
    }

    public void save(Path file) {
        Json.write(file, this);
    }
}
