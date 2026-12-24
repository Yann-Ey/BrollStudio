package io.github.yanney.brollstudio.link;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Shaders;

/** Le shader des exports en 4K : mis juste avant le premier, retiré après le dernier. Le joueur, lui, joue avec ses réglages. */
final class Dress {
    /** Changer de shader fait redessiner tout le décor : on attend qu'il soit revenu, mais pas sans fin. */
    private static final long SETTLING = 2_000, PATIENCE = 20_000;

    private final Studio studio;
    private long since;
    /** Iris a refusé ce shader : on exporte sans, plutôt que de ne rien exporter. */
    private String refused = "";
    /** Claude a choisi lui-même le shader de ce replay. */
    private boolean chosen;

    Dress(Studio studio) {
        this.studio = studio;
    }

    void chosen() {
        chosen = true;
    }

    /** @return vrai quand on peut filmer */
    boolean on(long now) {
        if (studio.settings.shaderBefore != null) return now - since > PATIENCE || now - since > SETTLING && studio.game.ready();
        String pack = studio.settings.exportShader(Shaders.list());
        if (chosen || pack.isEmpty() || pack.equals(Shaders.current()) || pack.equals(refused)) return true;
        remember(Shaders.state());
        since = now;
        if (Shaders.use(pack)) return false;
        refused = pack;
        off();
        return true;
    }

    /** Remet le shader du joueur. Sans effet s'il n'a pas été changé. */
    void off() {
        String before = studio.settings.shaderBefore;
        if (before == null) return;
        Shaders.restore(before);
        remember(null);
    }

    /** Le replay est fermé : le choix de Claude ne vaut plus. */
    void closed() {
        chosen = false;
    }

    private void remember(String before) {
        studio.settings.shaderBefore = before;
        studio.saveSettings();
    }
}
