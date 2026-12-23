package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ModelTest {
    private static Figure figure(String role) {
        Figure f = new Figure();
        f.role = role;
        return f;
    }

    private static PhotoScene scene(int people) {
        PhotoScene s = new PhotoScene();
        for (int i = 1; i <= people; i++) {
            Figure f = figure(Figure.MOB + "minecraft:zombie");
            f.id = i;
            s.figures.add(f);
        }
        return s;
    }

    private static List<String> files(PhotoSettings o, PhotoScene s, String... looks) {
        return Shoot.plan(o, s, List.of(looks), Figure::title).stream().map(Shoot::file).toList();
    }

    // Ombre à part

    @Test
    void theShadowPutBackOnTheEmptyPictureGivesTheRealOne() {
        java.util.Random r = new java.util.Random(4);
        int[] clear = new int[4000], dark = new int[4000];
        for (int i = 0; i < clear.length; i++) {
            float left = .2f + .7f * r.nextFloat();
            clear[i] = dark[i] = 0xFF000000;
            for (int c = 16; c >= 0; c -= 8) {
                int v = r.nextInt(30, 256);
                clear[i] |= v << c;
                // L'ombre d'un shader est un peu bleue : elle n'assombrit pas toutes les couleurs autant.
                dark[i] |= Math.round(v * Math.min(1, left + (c == 0 ? .1f : 0))) << c;
            }
        }
        int[] shade = Pixels.shade(clear, dark);
        for (int i = 0; i < clear.length; i++) {
            float a = (shade[i] >>> 24) / 255f;
            for (int c = 16; c >= 0; c -= 8) {
                int e = clear[i] >> c & 255, w = dark[i] >> c & 255;
                // Un écart entre 3 et 6 est à moitié effacé : il peut n'être que du bruit.
                assertEquals(w, e * (1 - a) + (shade[i] >> c & 255) * a, 6, i + " " + Integer.toHexString(shade[i]));
            }
        }
    }

    @Test
    void theShadowPictureKeepsNeitherNoiseNorLight() {
        int[] out = Pixels.shade(new int[] {0xFF808080, 0xFF808080, 0xFF808080, 0xFF000000}, new int[] {0xFF7E807F, 0xFFFFFFFF, 0xFF404040, 0xFF000000});
        assertEquals(0, out[0]);
        assertEquals(0, out[1]);
        assertEquals(0x80000000, out[2]);
        assertEquals(0, out[3]);
    }

    @Test
    void aCloudThatMovesIsNotAShadow() {
        // Le ciel est vide dans l'image du décor : ce qui y change entre les deux images ne compte pas.
        ByteBuffer empty = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 8; i++) empty.put(i, (byte) 200);
        int[] clear = Pixels.convert(Pixels.skyless(empty, FloatBuffer.wrap(new float[]{1, .5f})), 2, 1, 1, true);
        int[] out = Pixels.shade(clear, new int[] {0xFF505050, 0xFF505050});
        assertEquals(0, out[0]);
        assertTrue(out[1] >>> 24 > 100);
    }

    @Test
    void aShadowKeepsItsShapeButLosesTheSpecksAround() {
        int w = 60, h = 40, ink = 0x60102030;
        int[] a = new int[w * h];
        for (int y = 10; y < 30; y++) for (int x = 0; x < 25; x++) a[y * w + x] = ink;
        // L'horizon tremble d'une image à l'autre, et quelques brins d'herbe aussi.
        for (int x = 0; x < w; x++) a[4 * w + x] = ink;
        a[35 * w + 50] = a[36 * w + 51] = a[39 * w + 59] = a[20 * w + 40] = ink;
        int[] out = Pixels.tidy(a, w, h);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            boolean shadow = y >= 10 && y < 30 && x < 25, corner = x >= 23 && (y < 12 || y >= 28);
            if (!corner) assertEquals(shadow ? ink : 0, out[y * w + x], x + " " + y);
        }
    }

    @Test
    void eachCharacterCanHaveItsOwnShadow() {
        PhotoSettings o = new PhotoSettings();
        o.whole = o.empty = o.group = o.each = false;
        o.shadow = true;
        assertEquals(List.of("sans-shader_6-ombre"), files(o, scene(2), PhotoSettings.PLAIN));
        o.each = true;
        assertEquals(List.of("sans-shader_4-1-zombie", "sans-shader_4-2-zombie", "sans-shader_6-ombre", "sans-shader_6-ombre-1-zombie", "sans-shader_6-ombre-2-zombie"), files(o, scene(2), PhotoSettings.PLAIN));
        assertEquals(List.of("sans-shader_4-1-zombie", "sans-shader_6-ombre"), files(o, scene(1), PhotoSettings.PLAIN));
        assertTrue(files(o, scene(0), PhotoSettings.PLAIN).isEmpty());
    }

    // Foule

    @Test
    void crowdHasTheRightCountAndKeepsTheOriginalInPlace() {
        for (Crowd.Shape shape : Crowd.Shape.values()) {
            Crowd c = new Crowd();
            c.shape = shape;
            c.count = 9;
            assertEquals(0, c.places().getFirst().length());
            assertEquals(9, c.places().stream().distinct().count(), shape.name());
            assertEquals(8, make(c, figure(Figure.MOB + "minecraft:cow")).size());
        }
    }

    @Test
    void neighboursInACrowdAreNeverCloserThanTheGap() {
        for (Crowd.Shape shape : List.of(Crowd.Shape.LINE, Crowd.Shape.SQUARE)) {
            Crowd c = new Crowd();
            c.shape = shape;
            c.count = 25;
            c.gap = 2;
            List<Vec> all = c.places();
            for (int i = 0; i < all.size(); i++) for (int j = 0; j < i; j++) assertTrue(all.get(i).sub(all.get(j)).length() >= 2 - 1e-9);
        }
    }

    @Test
    void aCrowdIsTheSameEachTimeAndIsLimited() {
        Crowd c = new Crowd();
        c.count = 5000;
        c.mess = 1;
        Figure from = figure(Figure.PLAYER);
        List<Figure> a = make(c, from), b = make(c, from);
        assertEquals(Crowd.MOST - 1, a.size());
        for (int i = 0; i < a.size(); i++) assertEquals(a.get(i).x, b.get(i).x);
    }

    private static List<Figure> make(Crowd c, Figure... from) {
        return c.make(List.of(from), List.of("rouge", "bleu"), Figure::isPlayer);
    }

    @Test
    void aMixedCrowdFollowsTheShares() {
        Crowd c = new Crowd();
        c.count = 200;
        Figure player = figure(Figure.PLAYER), cow = figure(Figure.MOB + "cow"), pig = figure(Figure.MOB + "pig");
        player.id = 1;
        cow.id = 2;
        pig.id = 3;
        cow.x = 50;
        c.share(2, 3);
        c.share(3, 0);
        List<Figure> all = make(c, player, cow, pig);
        long cows = all.stream().filter(f -> f.role.equals(cow.role)).count();
        assertTrue(cows > 120 && cows < 175, cows + " vaches");
        assertTrue(all.stream().noneMatch(f -> f.role.equals(pig.role)));
        // Tout le monde se range autour du premier, même les copies d'un modèle posé plus loin.
        assertEquals(0, all.stream().mapToDouble(f -> f.z - player.z).max().orElseThrow(), 1e-6);
    }

    @Test
    void randomSkinsKeepTheName() {
        Crowd c = new Crowd();
        c.skins = true;
        for (Figure f : make(c, figure(Figure.PLAYER))) assertTrue(f.role.matches("player:skin=(rouge|bleu)"), f.role);
        for (Figure f : make(c, figure(Figure.PLAYER + "Ponce"))) assertTrue(f.role.matches("player:Ponce skin=(rouge|bleu)"), f.role);
        for (Figure f : make(c, figure(Figure.PLAYER + "Ponce skin=vert"))) assertTrue(f.role.matches("player:Ponce skin=(rouge|bleu)"), f.role);
        for (Figure f : make(c, figure(Figure.PLAYER + "skin=vert"))) assertTrue(f.role.matches("player:skin=(rouge|bleu)"), f.role);
    }

    @Test
    void everyoneInAnArcLooksAtItsCentre() {
        for (float arc : new float[] {90, 200, 360}) {
            Crowd c = new Crowd();
            c.shape = Crowd.Shape.CIRCLE;
            c.count = 8;
            c.arc = arc;
            Figure from = figure(Figure.PLAYER);
            from.yaw = 30;
            double r = -1;
            for (Figure f : make(c, from)) {
                // Le point visé par l'original et celui visé par chacun sont le même.
                Vec a = Vec.heading(from.yaw), b = Vec.heading(f.yaw), d = new Vec(f.x - from.x, 0, f.z - from.z);
                double cross = a.x() * b.z() - a.z() * b.x();
                if (Math.abs(cross) < 1e-3) continue;
                double t = (d.x() * b.z() - d.z() * b.x()) / cross;
                if (r > 0) assertEquals(r, t, .02);
                assertTrue(t > 0);
                r = t;
            }
        }
    }

    @Test
    void scatteredPeopleDoNotStandInEachOther() {
        Crowd c = new Crowd();
        c.shape = Crowd.Shape.SCATTER;
        c.count = 60;
        List<Vec> all = c.places();
        for (int i = 0; i < all.size(); i++) for (int j = 0; j < i; j++) assertTrue(all.get(i).sub(all.get(j)).length() > .7);
    }

    @Test
    void blocksCanBeWantedOrRefused() {
        Crowd c = new Crowd();
        assertTrue(c.allows("minecraft:stone"));
        c.only = "grass_block, minecraft:dirt";
        assertTrue(c.allows("minecraft:dirt") && c.allows("minecraft:grass_block"));
        assertFalse(c.allows("minecraft:stone"));
        c.only = "";
        c.never = "water,stone";
        assertFalse(c.allows("minecraft:stone"));
        assertTrue(c.allows("minecraft:dirt"));
    }

    // Photos en série

    @Test
    void threeImagesForEachLook() {
        PhotoSettings o = new PhotoSettings();
        assertEquals(List.of("sans-shader_2-decor", "sans-shader_1-tout", "sans-shader_3-sujet", "bsl_2-decor", "bsl_1-tout", "bsl_3-sujet"),
                files(o, scene(1), "BSL.zip", PhotoSettings.PLAIN));
    }

    @Test
    void everyViewHourAndLensGetsItsOwnFile() {
        PhotoSettings o = new PhotoSettings();
        o.group = o.each = o.empty = false;
        o.views = true;
        o.hours = "7h 18h30";
        o.fovs = "30, 70";
        PhotoScene s = scene(2);
        for (int i = 0; i < 3; i++) s.shots.add(new PhotoScene.Shot());
        s.shots.get(1).name = "De près";
        List<String> files = files(o, s, PhotoSettings.PLAIN);
        assertEquals(12, files.size());
        assertEquals(12, files.stream().distinct().count());
        assertTrue(files.contains("sans-shader_vue-2-de-pres_18h30_fov70_1-tout"), files.toString());
    }

    @Test
    void aBatchIsLimitedAndACrowdIsNotCutOneByOne() {
        PhotoSettings o = new PhotoSettings();
        o.views = true;
        PhotoScene s = scene(Shoot.EACH + 1);
        for (int i = 0; i < 100; i++) s.shots.add(new PhotoScene.Shot());
        assertEquals(Batch.MOST, Batch.all(s, true, List.of(), List.of(), Set.of()).size());
        assertTrue(files(o, s, PhotoSettings.PLAIN).stream().noneMatch(f -> f.contains("_4-")));
    }

    @Test
    void hoursAreReadLikeAClock() {
        assertEquals(List.of(1000, 12500, 18000), Batch.hours("7h, 18:30 24"));
        assertEquals(List.of(), Batch.hours("99 abc 7h75"));
        assertEquals(List.of(30, 70), Batch.numbers("30 70 70 400 2", 5, 110));
    }

    @Test
    void twoFiguresWithTheSameNameDoNotShareAFile() {
        List<String> files = files(new PhotoSettings(), scene(3), PhotoSettings.PLAIN);
        assertEquals(files.size(), files.stream().distinct().count());
    }

    // Images

    private static ByteBuffer pixels(int... rgba) {
        ByteBuffer b = ByteBuffer.allocateDirect(rgba.length * 4).order(ByteOrder.nativeOrder());
        for (int c : rgba) b.put((byte) (c >>> 24)).put((byte) (c >>> 16)).put((byte) (c >>> 8)).put((byte) c);
        return b;
    }

    @Test
    void theSkyBecomesTransparentAndTheRestStays() {
        ByteBuffer image = pixels(0x112233FF, 0x99AABB00);
        int[] out = Pixels.convert(Pixels.skyless(image, FloatBuffer.wrap(new float[]{1, .5f})), 2, 1, 1, true);
        assertArrayEquals(new int[]{0, 0xFF99AABB}, out);
    }

    @Test
    void theImageIsTurnedTheRightWayUp() {
        assertArrayEquals(new int[]{0xFF020202, 0xFF010101}, Pixels.convert(pixels(0x010101FF, 0x020202FF), 1, 2, 1, false));
    }

    @Test
    void aHalfCoveredEdgeKeepsItsColour() {
        int[] out = Pixels.convert(pixels(0xC80000FF, 0, 0xC80000FF, 0), 2, 2, 2, true);
        assertEquals(0x80C80000, out[0]);
    }

    // Personnages

    @Test
    void theWholeSelectionFollowsButKeepsItsDifferences() {
        Figure a = figure(Figure.PLAYER), b = figure(Figure.PLAYER);
        b.x = 4;
        b.scale = 2;
        Figure before = a.snapshot();
        a.x += 1;
        a.scale = 1.5f;
        a.gear[0] = "minecraft:stick";
        b.follow(before, a);
        assertEquals(5, b.x);
        assertEquals(3, b.scale);
        assertEquals("minecraft:stick", b.gear[0]);
    }

    @Test
    void namesAreShortAndReadable() {
        assertEquals("Plains small house 1", figure(Figure.STRUCTURE + "minecraft:village/plains/houses/plains_small_house_1").title());
        assertEquals("Charizard", figure(Figure.POKEMON + "charizard shiny level=5").title());
    }

    @Test
    void aSceneComesBackTheSameFromItsFile() {
        PhotoScene s = scene(2);
        Limb l = new Limb();
        l.rx = 30;
        s.figures.getFirst().limb("right_arm", l);
        s.shots.add(new PhotoScene.Shot());
        assertEquals(s.toJson(), PhotoScene.fromJson(s.toJson()).toJson());
    }

    @Test
    void aLimbPointsWhereTheMousePulls() {
        Vector3f r = Grip.drag(new Matrix3f(), new Vector3f(), new Vector3f(0, 1, 0), new Vector3f(1, 0, 0));
        Vector3f tip = new Matrix3f().rotationZYX(r.z, r.y, r.x).transform(new Vector3f(0, 1, 0));
        assertEquals(1, tip.x, 1e-4);
        assertEquals(0, tip.y, 1e-4);
    }

    /** Le jeu calcule mal un des trois angles d'un membre déjà bien tourné : on ne lui demande pas. */
    @Test
    void aLimbAlreadyTurnedAlsoFollowsTheMouse() {
        java.util.Random r = new java.util.Random(11);
        for (int i = 0; i < 200; i++) {
            Vector3f old = new Vector3f(r.nextFloat() * 4 - 2, r.nextFloat() * 2.6f - 1.3f, r.nextFloat() * 4 - 2);
            Matrix3f parent = new Matrix3f().rotationXYZ(r.nextFloat() * 6, r.nextFloat() * 6, r.nextFloat() * 6).scale(1.7f);
            Vector3f tip = new Vector3f(r.nextFloat() - .5f, r.nextFloat() - .5f, r.nextFloat() - .5f).normalize();
            Vector3f from = parent.transform(new Matrix3f().rotationZYX(old.z, old.y, old.x).transform(new Vector3f(tip)));
            Vector3f to = new Vector3f(r.nextFloat() - .5f, r.nextFloat() - .5f, r.nextFloat() - .5f).normalize(from.length());
            Vector3f now = Grip.drag(parent, old, from, to);
            Vector3f got = parent.transform(new Matrix3f().rotationZYX(now.z, now.y, now.x).transform(new Vector3f(tip)));
            assertEquals(0, got.distance(to), 2e-3, "essai " + i);
        }
    }

    @Test
    void undoComesBackOneStepAtATime() {
        History h = new History();
        h.reset("a");
        h.commit("b");
        h.commit("b");
        h.commit("c");
        assertEquals("b", h.undo());
        assertEquals("a", h.undo());
        assertNull(h.undo());
        assertEquals("b", h.redo());
    }

    @Test
    void coloursAreReadFromText() {
        assertEquals(0xB02E26, Dyes.parse(" #b02e26 ", 0));
        assertEquals(7, Dyes.parse("rouge", 7));
        assertEquals(5, Dyes.index(Dyes.color(5)));
    }

    @Test
    void clipPlaysAnActionFromItsStartAndTurns() {
        PhotoScene scene = new PhotoScene(), copy;
        Figure attack = new Figure(), idle = new Figure();
        attack.role = idle.role = "pokemon:pikachu";
        attack.action = "physical";
        attack.moment = idle.moment = 2;
        attack.alive = true;
        attack.yaw = 30;
        scene.add(attack);
        scene.add(idle);
        PhotoSettings s = new PhotoSettings();
        s.clip = 2;
        s.clipRate = 30;
        s.clipTurn = true;
        List<Shoot> plan = Shoot.clip(s, scene, List.of("", "Complementary.zip"), "essai");
        assertEquals(120, plan.size());
        assertEquals("essai_complementary", plan.getLast().file());
        assertEquals(59, plan.getLast().frame());
        copy = PhotoScene.fromJson(scene.toJson());
        Shoot.advance(scene, copy, s, 30);
        assertEquals(1, copy.figures.getFirst().moment, 1e-4);
        assertEquals(3, copy.figures.getLast().moment, 1e-4);
        assertEquals(210, copy.figures.getFirst().yaw, 1e-3);
        assertFalse(copy.figures.getFirst().alive);
        assertTrue(scene.figures.getFirst().alive, "la scène du joueur ne change pas");
    }

    @Test
    void videoColorsReachIntoTheVoid() {
        int[] argb = new int[20 * 20];
        argb[10 * 20 + 10] = 0xFF123456;
        byte[] out = Pixels.video(argb, 20, 20);
        int near = (8 * 20 + 13) * 4, far = 0;
        assertArrayEquals(new byte[] {0x12, 0x34, 0x56, 0}, java.util.Arrays.copyOfRange(out, near - 12, near - 8));
        assertEquals(0, out[far]);
        assertEquals((byte) 255, out[(10 * 20 + 10) * 4 + 3]);
        assertEquals(0, out[near + 3]);
    }

    @Test
    void aCharacterOutOfFrameGivesAnEmptyImage() {
        assertTrue(Pixels.empty(new int[] {0x00FFFFFF, 0}));
        assertFalse(Pixels.empty(new int[] {0, 0x01000000}));
    }
}
