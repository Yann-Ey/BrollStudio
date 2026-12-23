package io.github.yanney.photostudio.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.yanney.photostudio.math.Vec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les compositions prêtes : chacun a une place visible, et un rôle que n'importe qui peut prendre. */
class LayoutsTest {
    private static Figure figure(String role) {
        Figure f = new Figure();
        f.role = role;
        return f;
    }

    @Test
    void everyPlaceIsInThePicture() {
        assertTrue(Layouts.names().containsAll(List.of("layout:duel", "layout:choice", "layout:giant")));
        for (String name : Layouts.names()) {
            Layouts.Layout l = Layouts.of(name);
            assertTrue(l.horizon() > 0 && l.horizon() < 1, name);
            for (Layouts.Place p : l.places()) {
                String who = name + " " + p.role();
                float[] box = p.box(l);
                float middle = (box[0] + box[2]) / 2;
                assertTrue(middle > .04 && middle < .96, who + " " + middle);
                // Un corps peut sortir par le bas, pas une tête par le haut.
                assertTrue(box[1] > -.02 && box[1] < .75, who + " " + box[1]);
                assertTrue(box[3] - box[1] > .12, who + " " + (box[3] - box[1]));
                assertTrue(p.looks() < l.places().size(), who);
                assertTrue(Poses.ids().contains(p.pose()) || BallState.IDS.contains(p.pose()), who);
            }
        }
        assertSame(Layouts.of("duel"), Layouts.of("layout:duel"));
        assertNull(Layouts.of("layout:jamais_vue"));
    }

    @Test
    void theChosenOnesTakeTheirOwnKindOfPlace() {
        Figure giant = figure("pokemon:onix"), me = figure("player:Yann"), extra = figure("mob:creeper");
        Layouts.Layout l = Layouts.of("giant");
        // L'ordre du choix ne compte pas : le joueur est devant, le Pokémon est le géant.
        Figure[] cast = l.cast(List.of(giant, me));
        assertSame(me, cast[0]);
        assertSame(giant, cast[1]);
        cast = l.cast(List.of(giant));
        assertNull(cast[0]);
        assertSame(giant, cast[1]);
        // Deux Pokémon : le second prend la place qui reste. Un troisième n'en a pas.
        Figure other = figure("pokemon:mew");
        cast = l.cast(List.of(giant, other, extra));
        assertSame(other, cast[0]);
        assertSame(giant, cast[1]);
    }

    @Test
    void placesAreCountedFromTheCamera() {
        Layouts.Layout l = Layouts.of("duel");
        Layouts.Place left = l.places().getFirst();
        // Vers le sud, la droite est à l'ouest.
        Vec at = l.at(left, new Vec(100, 64, 200), 0, 1);
        assertEquals(100 - left.right(), at.x(), 1e-6);
        assertEquals(200 + left.ahead(), at.z(), 1e-6);
        at = l.at(left, new Vec(100, 64, 200), 0, .5);
        assertEquals(200 + left.ahead() / 2, at.z(), 1e-6);
        assertTrue(left.box(l)[0] < .5);
    }

    @Test
    void aPokemonTakesThePoseItsModelHas() {
        assertEquals("pose:battle-standing", Layouts.Act.BATTLE.stance(List.of("", "WALK", "pose:battle-idle", "pose:battle-standing")));
        assertEquals("pose:battle_idle", Layouts.Act.BATTLE.stance(List.of("", "pose:battle_idle")));
        assertEquals("", Layouts.Act.BATTLE.stance(List.of("", "WALK", "pose:standing")));
        assertEquals("", Layouts.Act.STILL.stance(List.of("", "pose:standing")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr_fr", "en_us"})
    void everyoneHasAName(String language) throws IOException {
        JsonObject words = JsonParser.parseString(Files.readString(Path.of("src/client/resources/assets/photostudio/lang/" + language + ".json"))).getAsJsonObject();
        for (String name : Layouts.names()) assertNotNull(words.get("photostudio.layout." + name.substring(Layouts.KIND.length())), name);
        assertNotNull(words.get("photostudio.kind.layout"));
    }
}
