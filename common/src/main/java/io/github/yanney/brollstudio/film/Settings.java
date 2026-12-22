package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.moment.Kind;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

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
    /** Moments que l'on ne veut pas voir marqués. */
    public Set<Kind> muted = new HashSet<>();
    /** Préparer un plan extérieur dans Flashback pour les grands moments. */
    public boolean outside = true;
    /** Secondes filmées de dehors autour d'un moment. */
    public int before = 30, after = 30;
    /** Une plateforme agrandie est marquée tous les tant de blocs, après 9, 25 et 50. */
    public int platformEvery = 100;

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
        before = Math.clamp(before, 0, 300);
        after = Math.clamp(after, 0, 300);
        platformEvery = Math.clamp(platformEvery, 50, 1000);
        muted = muted == null ? new HashSet<>() : new HashSet<>(muted);
        muted.remove(null);
        return this;
    }

    public void save(Path file) {
        Json.write(file, this);
    }
}
