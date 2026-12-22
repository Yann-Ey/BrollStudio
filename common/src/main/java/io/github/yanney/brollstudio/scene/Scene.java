package io.github.yanney.brollstudio.scene;

import io.github.yanney.brollstudio.camera.CameraMove;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Une mise en scène : des rôles, des trajets et des effets, dans un repère où z va devant et x à droite.
 * Tout est relatif : la même scène se rejoue avec d'autres personnages, ailleurs.
 */
public final class Scene {
    public enum Effect { CRY, SWING, HIDE, SHOW, SMOKE, FLASH, SPARKLES, BALL_THROW, BALL_SHAKE, BALL_CLICK, THUNDER, DUST, SHAKE }

    /** @param face numéro de l'acteur regardé, ou -1 pour regarder où il va, -2 pour garder {@code yaw}. */
    public record Key(int tick, double x, double y, double z, double yaw, int face) {}

    public record Cue(int tick, Effect effect, int actor) {}

    /** @param actors acteurs cadrés ; @param from tick de la scène où le plan commence. */
    public record Angle(CameraMove move, List<Integer> actors, int from, double seconds, double speed, double distance) {}

    public final String id;
    public final List<String> roles = new ArrayList<>();
    public final List<List<Key>> paths = new ArrayList<>();
    public final List<Cue> cues = new ArrayList<>();
    public final List<Angle> angles = new ArrayList<>();
    /** Heure du jeu (0 à 23999) ou -1 pour garder celle du monde ; pluie de 0 à 2 (orage) ou -1. */
    public int time = -1, weather = -1;
    /** L'espace de sol plat que la scène occupe devant soi, en blocs. */
    public int depth = 8;

    public Scene(String id) {
        this.id = id;
    }

    Scene actor(String role, Key... keys) {
        roles.add(role);
        paths.add(Arrays.asList(keys));
        return this;
    }

    Scene cue(int tick, Effect effect, int actor) {
        cues.add(new Cue(tick, effect, actor));
        return this;
    }

    Scene angle(CameraMove move, int from, double seconds, double speed, double distance, Integer... actors) {
        angles.add(new Angle(move, List.of(actors), from, seconds, speed, distance));
        return this;
    }

    Scene mood(int time, int weather) {
        this.time = time;
        this.weather = weather;
        return this;
    }

    static Key key(int tick, double x, double z, double yaw) {
        return new Key(tick, x, 0, z, yaw, -2);
    }

    /** Un objet en l'air, droit devant. */
    static Key at(int tick, double y, double z) {
        return new Key(tick, 0, y, z, 0, -2);
    }

    static Key facing(int tick, double x, double z, int actor) {
        return new Key(tick, x, 0, z, 0, actor);
    }

    static Key walking(int tick, double x, double z) {
        return new Key(tick, x, 0, z, 0, -1);
    }
}
