package io.github.yanney.photostudio.client;

import com.seibel.distanthorizons.api.DhApi;
import net.fabricmc.loader.api.FabricLoader;

/** Distant Horizons remplace les nuages du jeu par les siens, qui n'écoutent pas les réglages du studio. */
final class FarClouds {
    private static boolean hidden;

    private FarClouds() {}

    /** Les cache, ou rend au joueur ce qu'il a choisi dans Distant Horizons. */
    static void hide(boolean hide) {
        if (hide == hidden || !FabricLoader.getInstance().isModLoaded("distanthorizons")) return;
        hidden = hide;
        try {
            Setting.hide(hide);
        } catch (LinkageError | RuntimeException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Nuages de Distant Horizons laissés tels quels", e);
        }
    }

    /** À part : sans Distant Horizons, cette classe n'est jamais chargée. */
    private static final class Setting {
        static void hide(boolean hide) {
            var shown = DhApi.Delayed.configs.graphics().genericRendering().cloudRenderingEnabled();
            // Seulement pour cette partie : le fichier de réglages du joueur ne change pas.
            if (hide) shown.setValue(false);
            else shown.clearValue();
        }
    }
}
