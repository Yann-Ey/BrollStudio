package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le calque des flammes : ce qu'on voit au travers ne doit pas y rester. */
class LiftTest {
    private static final int FLAME = 0xFF7800, GRASS = 0xFF406030, SIDE = 9;

    private static int[] plain(int argb) {
        int[] all = new int[SIDE * SIDE];
        Arrays.fill(all, argb);
        return all;
    }

    private static void near(int wanted, int found, int by) {
        for (int c = 0; c <= 24; c += 8) assertTrue(Math.abs((wanted >> c & 255) - (found >> c & 255)) <= by, Integer.toHexString(wanted) + " / " + Integer.toHexString(found));
    }

    @Test
    void whatIsSeenThroughTheFlamesIsRemoved() {
        int[] mask = plain(0x80000000), without = plain(GRASS), with = Pixels.over(plain(0x80000000 | FLAME), without);
        int[] fire = Pixels.lift(with, without, mask, SIDE, SIDE);
        for (int c : fire) near(0x80000000 | FLAME, c, 2);
        // Reposées sur le même décor, elles redonnent la même image.
        int[] back = Pixels.over(fire, without);
        for (int i = 0; i < back.length; i++) near(with[i], back[i], 1);
    }

    @Test
    void solidFlamesKeepTheirColourAndTheRestIsEmpty() {
        int[] mask = new int[SIDE * SIDE], with = plain(GRASS);
        for (int y = 0; y < SIDE; y++) for (int x = 0; x < 5; x++) {
            mask[y * SIDE + x] = 0xFF000000;
            with[y * SIDE + x] = 0xFF000000 | FLAME;
        }
        // Le lissage du shader mélange le bord avec le décor.
        for (int y = 0; y < SIDE; y++) with[y * SIDE + 4] = Pixels.over(new int[] {0x80000000 | FLAME}, new int[] {GRASS})[0];
        int[] fire = Pixels.lift(with, plain(GRASS), mask, SIDE, SIDE);
        assertEquals(0xFF000000 | FLAME, fire[3 * SIDE + 1]);
        assertEquals(0xFF000000 | FLAME, fire[3 * SIDE + 4]);
        assertEquals(0, fire[3 * SIDE + 5]);
    }

    @Test
    void aGlowIsAsVisibleAsItIsStrong() {
        // Une lueur s'ajoute au décor : sur du vide, la carte graphique n'écrit que sa couleur.
        ByteBuffer glow = ByteBuffer.wrap(new byte[] {100, 50, 0, 0});
        assertArrayEquals(new int[] {100 << 24 | 0xFF8000}, Pixels.convert(glow, 1, 1, 1, true));
    }

    @Test
    void theLightAroundTheFlamesIsKeptApart() {
        // Un décor sombre, un ciel clair, un blanc presque plein.
        for (int[] c : new int[][] {{0xFF101820, 0xFF503828}, {0xFFA0B0E0, 0xFFF0C8E4}, {0xFFF8F0E0, 0xFFFFFFF0}}) {
            int light = Pixels.glow(plain(c[1]), plain(c[0]))[40], a = light >>> 24, sum = 0xFF000000;
            for (int s = 0; s <= 16; s += 8) sum |= Math.min(255, (c[0] >> s & 255) + ((light >> s & 255) * a + 127) / 255) << s;
            near(c[1], sum, 1);
        }
        // Contre les flammes, la lueur garde ses derniers pixels ; loin d'elles, un point isolé disparaît.
        int[] around = new int[SIDE * SIDE], flames = new int[SIDE * SIDE];
        for (int i = 0; i < around.length; i++) if (i % SIDE < 6) (i % SIDE < 4 ? flames : around)[i] = 0xFF000000 | FLAME;
        assertArrayEquals(around, Pixels.tidy(around, flames, SIDE, SIDE));
        assertTrue(Pixels.empty(Pixels.tidy(around, SIDE, SIDE)));
        // Une couleur qui baisse n'est pas une lumière, et un écart qu'on ne voit pas n'est que du bruit.
        assertTrue(Pixels.empty(Pixels.glow(plain(0xFF101010), plain(0xFF202020))));
        assertTrue(Pixels.empty(Pixels.glow(plain(0xFF232323), plain(0xFF202020))));
    }

    @Test
    void theVeilIsWhatRemainsInSight() {
        int[] whole = {0xFF000000, 0x80000000, 0x80000000, 0};
        assertArrayEquals(new int[] {0xFF000000, 0x80000000, 0, 0xFF000000}, Pixels.veil(new int[] {0xFF000000, 0x40000000, 0, 0}, whole));
        assertNull(Pixels.veil(whole, whole));
    }

    @Test
    void anEmptyLayerChangesNothing() {
        int[] under = {0x80112233, 0, 0xFF445566};
        assertArrayEquals(under, Pixels.over(new int[3], under));
        assertArrayEquals(new int[] {0x40FF0000, 0xFF00FF00}, Pixels.over(new int[] {0x40FF0000, 0xFF00FF00}, new int[] {0, 0x80112233}));
    }
}
