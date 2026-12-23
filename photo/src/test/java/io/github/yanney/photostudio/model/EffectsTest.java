package io.github.yanney.photostudio.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les effets posés seuls, et ce que fait une Ball. */
class EffectsTest {
    @Test
    void eachEffectIsReadyToPlay() {
        for (String name : Effects.names()) {
            Strike s = Effects.strike(name);
            assertFalse(s.bursts.isEmpty(), name);
            assertTrue(s.length > 0, name);
            assertFalse(s.aims(), name);
            assertNotNull(Effects.icon(name), name);
            assertTrue(Effects.best(name) > 0, name);
            for (Strike.Burst b : s.bursts) assertTrue(b.effect().matches("cobblemon:[a-z_/]+"), b.effect());
        }
        assertNull(Effects.strike("effect_inconnu"));
        assertNull(Effects.icon("flamethrower"));
        assertEquals(0, Effects.best("flamethrower"));
    }

    @Test
    void aBallGivesItsColors() {
        String great = "effect_send[ball=great_ball,style=casual]";
        assertEquals("cobblemon:greatball/casual/sendflash", Effects.strike(great).bursts.getFirst().effect());
        assertEquals("great_ball", Effects.icon(great));
        assertTrue(Effects.balls(great));
        assertFalse(Effects.balls("effect_heal"));
        assertEquals(Effects.best("effect_send"), Effects.best(great));
        assertEquals("cobblemon:pokeball/battle/sendflash", Effects.strike("effect_send[style=jamais_vue]").bursts.getFirst().effect());
    }

    @Test
    void aBallComesToRest() {
        for (BallState s : BallState.values()) {
            assertEquals(s, BallState.of(s.id));
            assertTrue(s.best >= 0 && s.best <= s.length, s.id);
        }
        assertEquals(BallState.SHUT, BallState.of("jamais vue"));
        // Elle s'ouvre, puis elle est ouverte.
        assertFalse(BallState.OPENING.over(.2f));
        assertEquals("shut", BallState.OPENING.pose(.2f));
        assertTrue(BallState.OPENING.over(.5f));
        assertEquals("open", BallState.OPENING.pose(.5f));
        // En vol, elle tourne sans fin.
        assertFalse(BallState.FLYING.over(60));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr_fr", "en_us"})
    void everyoneHasAName(String language) throws IOException {
        JsonObject words = JsonParser.parseString(Files.readString(Path.of("src/client/resources/assets/photostudio/lang/" + language + ".json"))).getAsJsonObject();
        for (String name : Effects.names()) assertTrue(words.has("photostudio.attack." + name), name);
        for (String style : Effects.STYLES) assertTrue(words.has("photostudio.effect.style." + style), style);
        for (String id : BallState.IDS) assertTrue(words.has("photostudio.ball." + (id.isEmpty() ? "none" : id)), id);
    }
}
