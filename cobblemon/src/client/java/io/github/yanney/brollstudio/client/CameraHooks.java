package io.github.yanney.brollstudio.client;

import net.minecraft.world.entity.Entity;
import io.github.yanney.brollstudio.camera.CameraPose;

/** Ce que les mixins ont le droit de demander au studio. */
public final class CameraHooks {
    private static CameraPose current;

    private CameraHooks() {}

    /** Nouvelle position de caméra, ou {@code null} si on ne filme pas. */
    public static CameraPose pose() {
        current = null;
        if (BrollStudioClient.studio == null || !BrollStudioClient.studio.director.filming()) return null;
        BrollStudioClient.game.applyAmbience();
        return current = BrollStudioClient.studio.director.camera();
    }

    public static CameraPose current() {
        return current;
    }

    public static boolean hidden(Entity e) {
        return BrollStudioClient.studio != null && BrollStudioClient.game.isHidden(e);
    }

    public static boolean named(Entity e) {
        return e instanceof ActorPlayer p && p.shouldShowName();
    }
}
