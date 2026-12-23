package io.github.yanney.photostudio.model;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StrikeTest {
    private static final Map<String, String> WORDS = Map.of("q.move.name", "essai", "q.move.type", "fire", "q.move.damage_category", "special");

    private static Strike read(String steps) {
        return Strike.read(JsonParser.parseString("{\"timeline\":[" + steps.replace('`', '"') + "]}").getAsJsonObject(), WORDS);
    }

    @Test
    void theStepsFollowEachOther() {
        Strike s = read("""
                {`type`:`add_holds`,`holds`:[`effects`]},
                {`type`:`animation`,`animation`:[`souffle`,`special`],`delay`:1.25},
                {`type`:`entity_particles`,`effect`:`cobblemon:jet`,`locators`:[`special`,`target`],`targetLocators`:[`middle`]},
                {`type`:`pause`,`pause`:0.25},
                {`type`:`entity_particles`,`effect`:`cobblemon:choc`,`entityCondition`:`q.entity.is_user == false && q.missed(q.entity.uuid) == false`},
                {`type`:`animation`,`animation`:[`recoil`],`entityCondition`:`q.entity.is_user == false && q.hurt(q.entity.uuid)`},
                {`type`:`pause`,`pause`:2}""");
        assertEquals(3.5f, s.length, 1e-4);
        assertEquals(List.of(new Strike.Burst(1.25f, false, "cobblemon:jet", List.of("special", "target"), List.of("middle")),
                new Strike.Burst(1.5f, true, "cobblemon:choc", List.of("target"), List.of())), s.bursts);
        assertEquals(List.of("souffle", "special"), s.playing(1, false).names());
        assertNull(s.playing(1, true));
        assertEquals(List.of("recoil"), s.playing(2, true).names());
        assertTrue(s.aims());
    }

    @Test
    void namesCanBeWorkedOut() {
        Strike s = read("""
                {`type`:`animation`,`animation`:[`q.move.name`,`q.move.damage_category`],`delay`:1},
                {`type`:`sequence`,`condition`:`q.move.damage_category != 'status'`,`keyframes`:[
                  {`type`:`entity_particles`,`effect`:`'cobblemon:impact_' + q.move.type`,`entityCondition`:`q.entity.is_user == false`},
                  {`type`:`entity_molang`,`expressions`:[`q.sound('bruit');`,`q.particle('cobblemon:hit', 'root')`],`entityCondition`:`q.entity.is_user == false`}]},
                {`type`:`sequence`,`condition`:`q.move.damage_category == 'status'`,`keyframes`:[{`type`:`pause`,`pause`:9}]}""");
        assertEquals(List.of("essai", "special"), s.moves.getFirst().names());
        assertEquals(List.of("cobblemon:impact_fire", "cobblemon:hit"), s.bursts.stream().map(Strike.Burst::effect).toList());
        assertEquals(List.of("root"), s.bursts.get(1).from());
        assertEquals(1, s.length, 1e-4);
    }

    @Test
    void branchesDoNotHoldBackTheRest() {
        Strike s = read("""
                {`type`:`fork`,`keyframes`:[{`type`:`pause`,`pause`:3},{`type`:`entity_particles`,`effect`:`a`}]},
                {`type`:`parallel`,`keyframes`:[{`type`:`pause`,`pause`:1},{`type`:`pause`,`pause`:0.5}]},
                {`type`:`entity_particles`,`effect`:`b`,`delay`:0.1}""");
        assertEquals(3, s.bursts.get(0).at(), 1e-4);
        assertEquals(1, s.bursts.get(1).at(), 1e-4);
        assertEquals(3, s.length, 1e-4);
        assertFalse(s.aims());
    }

    @Test
    void conditions() {
        Strike s = read("");
        assertTrue(s.holds("q.entity.is_user == true && q.hit_count >= 4", false));
        assertFalse(s.holds("q.entity.is_user == true && q.hit_count <= 2", false));
        assertFalse(s.holds("q.entity.is_user", true));
        assertTrue(s.holds("!q.failed", false));
        assertTrue(s.holds("q.failed || q.entity.is_on_ground", null));
        // Une question inconnue ne fait pas disparaître l'effet.
        assertTrue(s.holds("q.nouvelle_question > 3", false));
        assertTrue(s.holds("true", true));
    }
}
