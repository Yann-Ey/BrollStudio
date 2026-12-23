package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FaceTest {
    private static final int HAIR = 0xFF3A2410, SKIN = 0xFFC08A68, SHADE = 0xFFB07C5C, WHITE = 0xFFFFFFFF, BLUE = 0xFF3A5FC8, LIPS = 0xFF7A4434;

    /** Un skin d'essai : {@code #} cheveux, {@code .} peau, {@code ,} peau à l'ombre, {@code o} blanc de l'œil, {@code b} iris, {@code m} bouche. */
    private static int[] skin(String... rows) {
        return Arrays.stream(rows).flatMapToInt(String::chars).map(c -> switch (c) {
            case '#' -> HAIR;
            case ',' -> SHADE;
            case 'o' -> WHITE;
            case 'b' -> BLUE;
            case 'm' -> LIPS;
            default -> SKIN;
        }).toArray();
    }

    private static final int[] PLAIN = skin("########", "########", "#......#", ".,....,.", ".ob..bo.", "...,....", "..mmmm..", ".,....,.");
    private static final int[] LOW = skin("########", "########", "########", "########", "#......#", "ob....bo", "........", "...mm...");
    /** Une barbe qui touche le bord, et la bouche au milieu. */
    private static final int[] BEARD = skin("########", "#......#", "........", "........", ".ob..bo.", "########", "##mmmm##", "########");

    @Test
    void findsTheEyesTheMouthAndTheirColours() {
        FacePaint.Traits t = FacePaint.traits(PLAIN, Face.OWN);
        assertEquals(BLUE, t.iris());
        assertEquals(4.5, t.eyeY(), .01);
        assertEquals(4, t.eyeGap(), .01);
        assertEquals(6.6, t.mouthY(), .01);
        assertTrue(near(t.tone(), SKIN, 12), Integer.toHexString(t.tone()));
        assertTrue(near(t.hair(), HAIR, 12), Integer.toHexString(t.hair()));
        for (int i = 0; i < 64; i++) {
            assertEquals(PLAIN[i] == WHITE || PLAIN[i] == BLUE, t.eyes()[i], "œil en " + i);
            assertEquals(PLAIN[i] == LIPS, t.mouth()[i], "bouche en " + i);
            if (t.eyes()[i] || t.mouth()[i]) assertTrue(near(t.clean()[i], SKIN, 30), "la peau revient en " + i);
            else assertEquals(PLAIN[i], t.clean()[i]);
        }
        FacePaint.Traits low = FacePaint.traits(LOW, Face.OWN);
        assertEquals(5.5, low.eyeY(), .01);
        assertEquals(5, low.eyeGap(), .01, "des yeux au bord de la tête restent assez près pour être dessinés");
    }

    @Test
    void aMouthErasedInABeardLeavesTheBeard() {
        FacePaint.Traits t = FacePaint.traits(BEARD, Face.OWN);
        for (int x = 2; x < 6; x++) assertTrue(near(t.clean()[6 * 8 + x], HAIR, 40), Integer.toHexString(t.clean()[6 * 8 + x]));
    }

    @Test
    void anUntouchedFaceDrawsNothing() {
        assertTrue(new Face().neutral());
        assertTrue(Mood.OWN.face(null).neutral());
        for (int c : FacePaint.paint(PLAIN, new Face())) assertEquals(0, c);
    }

    @Test
    void everyMoodCanBeSeenOnEverySkinAndLooksLikeNoOther() {
        for (int[] skin : List.of(PLAIN, LOW, BEARD, new int[64])) for (int fine : new int[] {Face.BIG, Face.FINE}) {
            Set<String> seen = new HashSet<>();
            for (Mood m : Mood.values()) {
                Face f = m.face(null);
                f.fine = fine;
                assertEquals(m == Mood.OWN, f.neutral());
                int[] dots = FacePaint.paint(skin, f);
                assertEquals(64 * fine * fine, dots.length);
                for (int c : dots) assertTrue(c == 0 || c >>> 24 == 255, "ni trou ni voile");
                assertTrue(seen.add(Arrays.toString(dots)), m + " ressemble à un autre");
                if (m != Mood.OWN) assertTrue(Arrays.stream(dots).filter(c -> c != 0).count() > dots.length / 10, m + " se voit");
            }
        }
    }

    @Test
    void aStraightFaceIsTheSameOnBothSides() {
        int[] skin = skin("########", "########", "#......#", "........", ".ob..bo.", "........", "..mmmm..", "........");
        Face f = Mood.HAPPY.face(null);
        // Le reflet blanc des yeux est du même côté, comme une vraie lumière.
        f.shine = false;
        for (int fine : new int[] {Face.BIG, Face.FINE}) {
            f.fine = fine;
            int[] dots = FacePaint.paint(skin, f);
            int n = 8 * fine;
            for (int y = 0; y < n; y++) for (int x = 0; x < n / 2; x++) assertEquals(dots[y * n + x], dots[y * n + n - 1 - x], x + ", " + y + " en " + n);
        }
    }

    @Test
    void theSkinsOwnTraitsAreErasedOnlyWhenReplaced() {
        Face f = new Face();
        f.mouth = Face.LINE;
        f.mouthY = -1.5f;
        int[] dots = FacePaint.paint(PLAIN, f);
        assertTrue(near(dots[at(3, 6)], SKIN, 30), "l'ancienne bouche a disparu");
        assertEquals(0, dots[at(2, 4)], "les yeux du skin restent");
        f.clean = false;
        assertEquals(0, FacePaint.paint(PLAIN, f)[at(3, 6)]);
        f.clean = true;
        f.skin = 0x00FF00;
        assertEquals(0xFF00FF00, FacePaint.paint(PLAIN, f)[at(3, 6)]);
    }

    @Test
    void theEyesLookWhereTheyAreTold() {
        Face f = Mood.SURPRISED.face(null);
        f.brows = false;
        f.mouth = "";
        double middle = pupils(f);
        f.lookX = 1;
        assertTrue(pupils(f) > middle + 1);
        f.lookX = -1;
        assertTrue(pupils(f) < middle - 1);
    }

    private static double pupils(Face f) {
        int[] dots = FacePaint.paint(PLAIN, f);
        double sum = 0, many = 0;
        for (int i = 0; i < dots.length; i++) if ((dots[i] & 255) > (dots[i] >> 16 & 255) + 60) {
            sum += i % 32;
            many++;
        }
        assertTrue(many > 0, "on voit la couleur des yeux");
        return sum / many;
    }

    @Test
    void extremeSettingsNeverBreakTheDrawing() {
        java.util.Random r = new java.util.Random(4);
        for (int i = 0; i < 3000; i++) {
            Face f = Mood.values()[r.nextInt(Mood.values().length)].face(null);
            f.eyes = Face.EYES.get(r.nextInt(Face.EYES.size()));
            f.mouth = Face.MOUTHS.get(r.nextInt(Face.MOUTHS.size()));
            f.eyeWide = r.nextFloat() * 20 - 2;
            f.eyeTall = r.nextFloat() * 20 - 2;
            f.eyeY = r.nextFloat() * 20 - 10;
            f.eyeGap = r.nextFloat() * 20 - 10;
            f.iris = r.nextFloat() * 4 - 1;
            f.lid = r.nextFloat() * 3 - 1;
            f.slant = r.nextFloat() * 4 - 2;
            f.mouthX = r.nextFloat() * 20 - 10;
            f.mouthY = r.nextFloat() * 20 - 10;
            f.mouthWide = r.nextFloat() * 20 - 2;
            f.mouthTall = r.nextFloat() * 20 - 2;
            f.sweat = r.nextFloat() * 3;
            f.tears = r.nextFloat() * 3;
            f.fine = r.nextInt(12);
            assertDoesNotThrow(() -> FacePaint.paint(PLAIN, f));
        }
    }

    @Test
    void aMoodKeepsWhatIsNotPartOfIt() {
        Face f = new Face();
        f.eyeColor = 0x112233;
        f.eyeY = .7f;
        f.front = true;
        f.fine = Face.BIG;
        Face angry = Mood.ANGRY.face(f);
        assertEquals(0x112233, angry.eyeColor);
        assertEquals(.7f, angry.eyeY);
        assertTrue(angry.front);
        assertEquals(Face.BIG, angry.fine);
        assertEquals(angry, Mood.ANGRY.face(angry), "l'expression choisie se reconnaît");
        assertNotEquals(angry, Mood.SAD.face(angry));
        assertFalse(Mood.OWN.face(angry).brows);
    }

    @Test
    void theSceneKeepsAFaceAndAnOldSceneHasNone() {
        PhotoScene s = new PhotoScene();
        Figure f = new Figure();
        f.face = Mood.CHEEKY.face(null);
        s.add(f);
        s.add(new Figure());
        PhotoScene read = PhotoScene.fromJson(s.toJson());
        assertEquals(f.face, read.figures.getFirst().face);
        assertNull(read.figures.get(1).face);
        assertFalse(s.toJson().contains("ALL"), "seulement des réglages");
        assertEquals("", PhotoScene.fromJson("{\"figures\":[{\"role\":\"player:\",\"face\":{\"eyes\":null}}]}").figures.getFirst().face.eyes);
    }

    @Test
    void aMirrorSwapsTheWink() {
        Figure f = new Figure();
        f.face = Mood.CHEEKY.face(null);
        f.face.lookX = .5f;
        assertEquals(2, f.face.wink);
        f.mirror();
        assertEquals(1, f.face.wink);
        assertEquals(-.5f, f.face.lookX);
        f.mirror();
        assertEquals(2, f.face.wink);
    }

    @Test
    void severalPlayersChangeTogetherAndKeepTheirDifferences() {
        Figure main = new Figure(), other = new Figure(), plain = new Figure();
        main.face = Mood.HAPPY.face(null);
        other.face = Mood.SAD.face(null);
        Figure before = main.snapshot();
        main.face.watches = true;
        other.follow(before, main);
        plain.follow(before, main);
        assertTrue(other.face.watches);
        assertTrue(other.face.tears > 0, "le reste de son expression ne change pas");
        assertTrue(plain.face.watches);
        before = main.snapshot();
        main.face = null;
        other.follow(before, main);
        assertNull(other.face);
        assertNotSame(main.face, plain.face);
    }

    private static int at(int x, int y) {
        return (y * Face.FINE + 1) * 8 * Face.FINE + x * Face.FINE + 1;
    }

    private static boolean near(int a, int b, int most) {
        for (int s = 0; s <= 16; s += 8) if (Math.abs((a >> s & 255) - (b >> s & 255)) > most) return false;
        return true;
    }
}
