package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.camera.CameraMove;

import java.util.Map;

/** Les noms qu'on tape à la main dans une liste de plans. */
final class MoveNames {
    private static final Map<String, CameraMove> NAMES = Map.ofEntries(
            Map.entry("orbite", CameraMove.ORBIT), Map.entry("tour", CameraMove.ORBIT), Map.entry("demi-tour", CameraMove.HALF_TURN),
            Map.entry("zoom avant", CameraMove.PUSH_IN), Map.entry("avance", CameraMove.PUSH_IN), Map.entry("zoom arrière", CameraMove.PULL_OUT),
            Map.entry("recule", CameraMove.PULL_OUT), Map.entry("drone", CameraMove.DRONE), Map.entry("contre-plongée", CameraMove.LOW_ANGLE),
            Map.entry("face", CameraMove.FRONT), Map.entry("suivi", CameraMove.FOLLOW), Map.entry("dessus", CameraMove.TOP),
            Map.entry("côté", CameraMove.SIDE), Map.entry("travelling", CameraMove.SIDE), Map.entry("vertigo", CameraMove.VERTIGO), Map.entry("fixe", CameraMove.FIXED));

    private MoveNames() {}

    static CameraMove find(String name) {
        CameraMove m = NAMES.get(name);
        return m != null ? m : CameraMove.byId(name);
    }
}
