package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.Film;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La place de chacun, relue dans un replay écrit comme le fait Flashback. */
class TapeTest {
    private static final int PIKACHU = 7, PLAYER = 300;

    @TempDir
    Path profile;

    /** Un morceau de replay : une entête, une image de départ que le studio saute, puis des actions. */
    private static final class Part {
        private static final String[] ACTIONS = {"flashback:action/game_packet", "flashback:action/next_tick", "flashback:action/move_entities"};
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);

        Part() throws IOException {
            out.writeInt(-679417724);
            number(out, ACTIONS.length);
            for (String a : ACTIONS) text(out, a);
            out.writeInt(40);
            out.write(new byte[40]);
        }

        private static void number(DataOutputStream to, int n) throws IOException {
            for (; n > 127; n >>>= 7) to.writeByte(n & 127 | 128);
            to.writeByte(n);
        }

        private static void text(DataOutputStream to, String s) throws IOException {
            number(to, s.length());
            to.write(s.getBytes(StandardCharsets.UTF_8));
        }

        private Part action(int which, byte[] about) throws IOException {
            number(out, which);
            out.writeInt(about.length);
            out.write(about);
            return this;
        }

        /** Du temps passe, avec un message du jeu à chaque tick. */
        Part ticks(int n) throws IOException {
            for (; n > 0; n--) action(0, new byte[200]).action(1, new byte[0]);
            return this;
        }

        Part move(int id, double x, double z, float yaw, float head) throws IOException {
            ByteArrayOutputStream about = new ByteArrayOutputStream();
            DataOutputStream to = new DataOutputStream(about);
            number(to, 1);
            text(to, "minecraft:overworld");
            number(to, 1);
            number(to, id);
            for (double d : new double[] {x, 64, z}) to.writeDouble(d);
            for (float f : new float[] {yaw, -10, head}) to.writeFloat(f);
            to.writeBoolean(true);
            return action(2, about.toByteArray());
        }

        byte[] done() {
            return bytes.toByteArray();
        }
    }

    private Path film(int first, Part... parts) throws IOException {
        byte[][] all = new byte[parts.length][];
        for (int i = 0; i < parts.length; i++) all[i] = parts[i].done();
        return Film.replay(profile, "a.zip", "{\"chunks\":{\"c0.flashback\":{\"duration\":" + first + "},\"c1.flashback\":{\"duration\":100}}}", all);
    }

    @Test
    void everyoneIsWhereTheyWereAtThatTick() throws IOException {
        Path film = film(200, new Part().move(PIKACHU, 1, 2, 90, 80).ticks(50).move(PIKACHU, 5, 6, 45, 40).move(PLAYER, 0, 0, 0, 0).ticks(150));
        assertEquals(Map.of(PIKACHU, new Tape.Place(1, 64, 2, 90, -10, 80, 0)), Tape.places(film, 1));
        // Le cinquantième tick n'a pas encore vu ce qui bouge pendant le suivant.
        assertEquals(1, Tape.places(film, 50).get(PIKACHU).x());
        assertEquals(5, Tape.places(film, 51).get(PIKACHU).x());
        assertEquals(40, Tape.places(film, 51).get(PIKACHU).head());
        assertEquals(Set.of(PIKACHU, PLAYER), Tape.places(film, 199).keySet());
        assertEquals(Map.of(), Tape.places(film, 0));
    }

    @Test
    void theOnesWhoStandStillAreFoundInAnEarlierPart() throws IOException {
        Path film = film(200, new Part().move(PIKACHU, 1, 2, 90, 80).ticks(200), new Part().ticks(30).move(PLAYER, 3, 3, 0, 0).ticks(70));
        assertEquals(Set.of(PIKACHU), Tape.places(film, 230).keySet());
        assertEquals(3, Tape.places(film, 231).get(PLAYER).x());
        assertEquals(1, Tape.places(film, 231).get(PIKACHU).x());
    }

    @Test
    void stepsGrowWhileWalkingAndFadeOnceStopped() throws IOException {
        Part part = new Part();
        for (int i = 0; i < 20; i++) part.move(PLAYER, i * .15, 0, -90, -90).ticks(1);
        Path film = film(200, part.ticks(100));
        assertTrue(Tape.places(film, 3).get(PLAYER).stride() < .4);
        assertEquals(.6, Tape.places(film, 20).get(PLAYER).stride(), .01);
        assertEquals(.6 * .6 * .6, Tape.places(film, 22).get(PLAYER).stride(), .01);
        assertEquals(0, Tape.places(film, 60).get(PLAYER).stride(), .001);
    }

    @Test
    void aBodyFollowsItsHeadUnlessItIsJustLookingAside() {
        assertEquals(170, new Tape.Place(0, 0, 0, 170, 0, -165, 0).body());
        assertEquals(34, new Tape.Place(0, 0, 0, -90, 0, 34, 0).body());
    }

    @Test
    void aBrokenFilmGivesNobody() throws IOException {
        assertEquals(Map.of(), Tape.places(profile.resolve("rien.zip"), 10));
        assertEquals(Map.of(), Tape.places(Film.replay(profile, "b.zip", "{\"chunks\":{\"c0.flashback\":{\"duration\":9}}}", new byte[] {1, 2, 3}), 5));
        assertEquals(Map.of(), Tape.places(Film.replay(profile, "c.zip", "{}"), 5));
    }
}
