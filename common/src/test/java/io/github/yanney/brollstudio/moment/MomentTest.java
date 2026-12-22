package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MomentTest {
    private static Subject at(double x, double z) {
        return new Subject(new Vec(x, 64, z), .6, 1.8, 0);
    }

    /** Un mur infini au nord : la caméra ne peut pas passer z = -1. */
    private static double wall(Vec from, Vec to) {
        return to.z() >= -1 ? 1 : Math.clamp((from.z() + 1) / (from.z() - to.z()), 0, 1);
    }

    @Test
    void outsideShotStaysOnTheFreeSideAndSeesBoth() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        Subject shiny = at(6, 0);
        for (int i = 0; i < 40; i++) run.add(OutsideShot.look(i * 20, "a", at(i * .1, 0), shiny, MomentTest::wall));
        List<OutsideShot.Key> keys = OutsideShot.path(run, false);
        assertEquals(40, keys.size());
        for (OutsideShot.Key k : keys) {
            assertTrue(k.z() > -1, "dans le mur : " + k);
            assertFalse(k.cut());
            // Les deux dans l'image : moins de 45 degrés entre l'axe de la caméra et chacun.
            for (Subject s : List.of(at(k.tick() / 20 * .1, 0), shiny)) {
                double off = s.feet().sub(new Vec(k.x(), 64, k.z())).yaw() - k.yaw();
                assertTrue(Math.abs(io.github.yanney.brollstudio.math.Ease.wrap(off)) < 45, "hors champ : " + off);
            }
        }
        for (int i = 1; i < keys.size(); i++) assertTrue(Math.hypot(keys.get(i).x() - keys.get(i - 1).x(), keys.get(i).z() - keys.get(i - 1).z()) < 2, "saut");
    }

    @Test
    void outsideShotCutsOnTeleportAndDimension() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 9; i++) run.add(OutsideShot.look(i * 20, i < 6 ? "a" : "b", at(i < 3 ? 0 : 500, 0), null, (a, b) -> 1));
        List<OutsideShot.Key> keys = OutsideShot.path(run, false);
        for (int i = 0; i < 9; i++) assertEquals(i == 2 || i == 5, keys.get(i).cut(), "point " + i);
    }

    @Test
    void outsideShotLeavesTheTunnelEnds() {
        // Une seule direction libre, celle du sud : la caméra la prend.
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 5; i++) run.add(OutsideShot.look(i, "a", at(0, 0), null, (a, b) -> Math.abs(b.x()) < .5 && b.z() > 0 && b.y() < 67 ? 1 : .1));
        for (OutsideShot.Key k : OutsideShot.path(run, false)) {
            assertEquals(0, k.x(), .01);
            assertTrue(k.z() > 3);
        }
    }

    @Test
    void journalJoinsTouchingMoments(@TempDir Path folder) {
        Path file = folder.resolve("a.json");
        Journal j = new Journal(file);
        for (int t = 0; t <= 4000; t += 20) {
            j.sample(OutsideShot.look(t, "a", at(0, 0), null, (a, b) -> 1));
            if (t == 600) j.want("Shiny Pikachu", 0, 1200, false);
            if (t == 900) j.want("Capture Pikachu", 300, 1500, false);
            if (t == 3900) j.want("Mort", 3300, 4500, false);
            j.tick(t);
        }
        j.close();
        List<Journal.Shot> shots = Journal.Shots.read(file).shots;
        assertEquals(2, shots.size());
        assertEquals("Shiny Pikachu + Capture Pikachu", shots.get(0).name);
        assertEquals(1500, shots.get(0).end);
        assertEquals(4000, shots.get(1).end, "l'enregistrement s'arrête avant la fin du passage");
        assertFalse(shots.get(0).keys.isEmpty());
    }

    @Test
    void islandCountsStepsOnce() {
        assertEquals(9, Island.measure((x, z) -> Math.abs(x) < 2 && Math.abs(z) < 2, 0, 0));
        assertEquals(-1, Island.measure((x, z) -> true, 0, 0));
        Island i = new Island();
        assertEquals(0, i.grown(1, 100));
        assertEquals(9, i.grown(10, 100));
        assertEquals(0, i.grown(8, 100));
        assertEquals(0, i.grown(9, 100), "le même palier n'est annoncé qu'une fois");
        assertEquals(25, i.grown(26, 100));
        assertEquals(0, i.grown(0, 100), "le joueur saute");
        assertEquals(0, i.grown(400, 100), "il a rejoint une autre île");
        int steps = 0;
        for (int size = 410; size <= 530; size += 20) steps += i.grown(size, 100);
        assertEquals(500, steps);
    }
}
