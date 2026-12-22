package io.github.yanney.brollstudio;

import io.github.yanney.brollstudio.film.Director;
import io.github.yanney.brollstudio.film.Library;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shot;
import io.github.yanney.brollstudio.obs.ObsMarkers;

import java.util.List;
import java.util.function.Consumer;

/** Le mod vu de loin : réglages, bibliothèque et réalisateur. Chaque version de Minecraft en crée un seul. */
public final class Studio {
    public final Platform game;
    public final Settings settings;
    public final Library library;
    public final Director director;

    public Studio(Platform game) {
        this.game = game;
        settings = Settings.load(game.folder().resolve("reglages.json"));
        library = new Library(game.folder());
        director = new Director(game, settings, library);
    }

    public void saveSettings() {
        settings.save(game.folder().resolve("reglages.json"));
    }

    public void film(List<Shot> shots, boolean record) {
        director.start(List.copyOf(shots), record, () -> {});
    }

    public void recordTake(String role) {
        director.startTake(role);
    }

    public void mark(Consumer<String> result) {
        ObsMarkers.mark(settings.obsPort, settings.obsPassword, key -> game.onGameThread(() -> result.accept(key)));
    }

    /** Un événement du jeu mérite un marqueur, sauf si l'option OBS est coupée. */
    public void autoMark(boolean wanted) {
        if (settings.obs && wanted) mark(key -> game.toast(key));
    }
}
