package io.github.yanney.brollstudio.scene;

import java.util.List;

import static io.github.yanney.brollstudio.camera.CameraMove.*;
import static io.github.yanney.brollstudio.scene.Scene.Effect.*;
import static io.github.yanney.brollstudio.scene.Scene.at;
import static io.github.yanney.brollstudio.scene.Scene.facing;
import static io.github.yanney.brollstudio.scene.Scene.key;
import static io.github.yanney.brollstudio.scene.Scene.walking;

/** Les scènes prêtes à tourner. Chacune donne plusieurs plans : large, serré, ralenti. */
public final class SceneLibrary {
    private SceneLibrary() {}

    public static Scene byId(String id, boolean cobblemon) {
        for (Scene s : all(cobblemon)) if (s.id.equals(id)) return s;
        return null;
    }

    public static List<Scene> all(boolean cobblemon) {
        return cobblemon ? pokemon() : vanilla();
    }

    private static List<Scene> pokemon() {
        return List.of(
                entrance("pokemon:rayquaza"),
                new Scene("shiny")
                        .actor("pokemon:gardevoir shiny=yes", key(0, 1.5, 4, 180))
                        .actor("player", walking(0, 0, -5), walking(50, 0, 0), facing(51, 0, 0, 0))
                        .cue(55, SPARKLES, 0).cue(62, CRY, 0).cue(75, SPARKLES, 0)
                        .angle(FOLLOW, 5, 3, 1, 1, 1).angle(PUSH_IN, 50, 4, 1, 1, 0).angle(HALF_TURN, 52, 5, .5, 1, 0),
                new Scene("capture")
                        .actor("player", key(0, 0, 0, 0))
                        .actor("pokemon:charizard", key(0, 0, 6, 180))
                        .actor("item:cobblemon:poke_ball", at(0, 1.4, .6), at(18, 1.4, .6), at(24, 2.6, 3), at(30, 1.4, 5.4), at(35, 1.7, 5.2), at(42, 0, 5))
                        .cue(0, HIDE, 2).cue(18, SHOW, 2).cue(18, SWING, 0).cue(18, BALL_THROW, 0).cue(30, FLASH, 1).cue(31, HIDE, 1)
                        .cue(50, BALL_SHAKE, 2).cue(70, BALL_SHAKE, 2).cue(90, BALL_SHAKE, 2).cue(108, BALL_CLICK, 2).cue(108, SPARKLES, 2)
                        .angle(SIDE, 0, 6, 1, 1, 0, 1).angle(LOW_ANGLE, 6, 3, .5, 1, 0).angle(PUSH_IN, 25, 4.5, 1, 4, 2),
                duel("pokemon:charizard", "pokemon:blastoise"),
                new Scene("equipe")
                        .actor("player", key(0, 0, 2, 180))
                        .actor("pokemon:charizard", key(0, -3, 3.5, 180)).actor("pokemon:lucario", key(0, 2.6, 2.6, 180))
                        .actor("pokemon:pikachu", key(0, 1.3, 1, 180)).actor("pokemon:gengar", key(0, -1.8, 1.4, 180))
                        .actor("pokemon:snorlax", key(0, 4.4, 4.6, 180)).actor("pokemon:gardevoir", key(0, 0, 4.6, 180))
                        .cue(40, CRY, 1).cue(55, CRY, 3)
                        .angle(PUSH_IN, 0, 5, 1, 1, 0, 1, 2, 3, 4, 5, 6).angle(DRONE, 0, 6, 1, 1, 0, 1, 2, 3, 4, 5, 6).angle(LOW_ANGLE, 0, 4, 1, 1, 0),
                new Scene("evolution")
                        .actor("pokemon:charmeleon", key(0, 0, 3, 180)).actor("pokemon:charizard", key(0, 0, 3, 180))
                        .cue(0, HIDE, 1).cue(20, SPARKLES, 0).cue(35, SPARKLES, 0).cue(48, FLASH, 0).cue(50, HIDE, 0).cue(50, SHOW, 1).cue(52, SMOKE, 1).cue(62, CRY, 1).cue(62, SHAKE, 1)
                        .angle(ORBIT, 0, 6, 1, 1, 1).angle(PUSH_IN, 25, 4, 1, 1.2, 1).angle(LOW_ANGLE, 45, 3, .5, 1, 1),
                chase("pokemon:arcanine"));
    }

    private static List<Scene> vanilla() {
        return List.of(entrance("mob:minecraft:warden"), duel("player", "mob:minecraft:iron_golem"), chase("mob:minecraft:ravager"),
                new Scene("equipe").actor("player", key(0, 0, 1, 180)).actor("player", key(0, -1.6, 2.2, 180)).actor("player", key(0, 1.6, 2.2, 180))
                        .actor("player", key(0, -3.2, 3.4, 180)).actor("player", key(0, 3.2, 3.4, 180))
                        .angle(PUSH_IN, 0, 5, 1, 1, 0, 1, 2, 3, 4).angle(DRONE, 0, 6, 1, 1, 0, 1, 2, 3, 4).angle(LOW_ANGLE, 0, 4, 1, 1, 0));
    }

    private static Scene entrance(String boss) {
        Scene s = new Scene("boss")
                .actor(boss, key(0, 0, 9, 180), key(30, 0, 9, 180), key(75, 0, 5, 180))
                .actor("player", key(0, 0, -6, 0), key(70, 0, -6, 0), key(85, 0, -7.2, 0))
                .cue(20, THUNDER, 0).cue(30, SMOKE, 0).cue(45, DUST, 0).cue(60, DUST, 0).cue(75, DUST, 0).cue(80, CRY, 0).cue(80, SHAKE, 0)
                .angle(LOW_ANGLE, 10, 5, 1, 1, 0).angle(FOLLOW, 20, 5, 1, 1.2, 1).angle(PUSH_IN, 60, 4, .5, 1, 0)
                .mood(12200, 2);
        s.depth = 12;
        return s;
    }

    private static Scene duel(String left, String right) {
        return new Scene("duel")
                .actor(left, facing(0, -5.5, 4, 1), facing(20, -5.5, 4, 1), facing(50, -3, 4, 1))
                .actor(right, facing(0, 5.5, 4, 0), facing(20, 5.5, 4, 0), facing(50, 3, 4, 0))
                .cue(58, CRY, 0).cue(72, CRY, 1).cue(72, SHAKE, 1)
                .angle(HALF_TURN, 0, 6, 1, 1, 0, 1).angle(PUSH_IN, 45, 3, 1, 1, 0).angle(PUSH_IN, 60, 3, 1, 1, 1).angle(TOP, 0, 5, 1, 1, 0, 1);
    }

    private static Scene chase(String hunter) {
        Scene s = new Scene("poursuite")
                .actor("player", walking(0, 0, 0), walking(110, 0, 30))
                .actor(hunter, walking(0, 0, -6), walking(110, .6, 26))
                .cue(20, CRY, 1).cue(40, DUST, 1).cue(60, DUST, 1).cue(80, DUST, 1)
                .angle(FRONT, 5, 5, 1, 1, 0, 1).angle(FOLLOW, 5, 5, 1, 1, 1).angle(FRONT, 20, 4, .5, 1, 0);
        s.depth = 32;
        return s;
    }
}
