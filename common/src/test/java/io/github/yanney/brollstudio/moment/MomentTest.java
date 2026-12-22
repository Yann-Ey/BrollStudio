package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Json;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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
    void cameraStaysOutOfBigPokemon() {
        // Un gros Pokémon pile là où la caméra irait, et un autre que le joueur regarde.
        Subject shiny = new Subject(new Vec(0, 64, 5), 1.6, 2, 0);
        OutsideShot.Sight open = (a, b) -> 1;
        List<OutsideShot.Sample> free = new ArrayList<>();
        for (int i = 0; i < 20; i++) free.add(OutsideShot.look(i * 20, "a", at(0, 0), shiny, open));
        for (String plan : List.of("follow", "orbit", "face", "shoulder")) {
            OutsideShot.Key spot = OutsideShot.path(free, Plan.original(plan)).get(10);
            Subject big = new Subject(new Vec(spot.x(), 63, spot.z()), 1.6, 4, 0);
            List<OutsideShot.Sample> run = new ArrayList<>();
            for (int i = 0; i < 20; i++) run.add(OutsideShot.look(i * 20, "a", at(0, 0), shiny, open.past(List.of(big, shiny))));
            for (OutsideShot.Key k : OutsideShot.path(run, Plan.original(plan))) {
                for (Subject s : List.of(big, shiny)) {
                    boolean inside = Math.abs(k.x() - s.feet().x()) < s.width() / 2 && Math.abs(k.z() - s.feet().z()) < s.width() / 2 && k.y() < s.feet().y() + s.height();
                    assertFalse(inside, plan + " dans un Pokémon : " + k);
                }
            }
        }
    }

    @Test
    void outsideShotStaysOnTheFreeSideAndSeesBoth() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        Subject shiny = at(6, 0);
        for (int i = 0; i < 40; i++) run.add(OutsideShot.look(i * 20, "a", at(i * .1, 0), shiny, MomentTest::wall));
        List<OutsideShot.Key> keys = OutsideShot.path(run, Plan.original("follow"));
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
        List<OutsideShot.Key> keys = OutsideShot.path(run, Plan.original("follow"));
        for (int i = 0; i < 9; i++) assertEquals(i == 2 || i == 5, keys.get(i).cut(), "point " + i);
    }

    @Test
    void outsideShotLeavesTheTunnelEnds() {
        // Une seule direction libre, celle du sud : la caméra la prend.
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 5; i++) run.add(OutsideShot.look(i, "a", at(0, 0), null, (a, b) -> Math.abs(b.x()) < .5 && b.z() > 0 && b.y() < 67 ? 1 : .1));
        for (OutsideShot.Key k : OutsideShot.path(run, Plan.original("follow"))) {
            assertEquals(0, k.x(), .01);
            assertTrue(k.z() > 3);
        }
    }

    private static Journal journal(Path file) {
        Journal j = new Journal(file);
        for (int t = 0; t <= 4000; t += 20) {
            j.sample(OutsideShot.look(t, "a", at(0, 0), null, (a, b) -> 1));
            if (t == 600) j.moment(new Journal.Moment(Kind.SHINY, "Shiny Pikachu", 600, -1, -1));
            if (t == 900) j.moment(new Journal.Moment(Kind.CAPTURE, "Capture Pikachu", 900, -1, -1));
            if (t == 3900) j.moment(new Journal.Moment(Kind.DEATH, "Mort", 3900, -1, -1));
        }
        j.save();
        return Journal.read(file);
    }

    @Test
    void journalJoinsLongShotsOnly(@TempDir Path folder) {
        Settings set = new Settings();
        List<Journal.Shot> shots = journal(folder.resolve("a.jsonl")).shots(set::plans, p -> p.id);
        assertEquals(List.of("Shiny Pikachu + Capture Pikachu · follow", "Shiny Pikachu · orbit", "Capture Pikachu · push", "Mort · follow", "Mort · high"),
                shots.stream().map(Journal.Shot::name).toList());
        assertEquals(1500, shots.get(0).end());
        assertEquals(4000, shots.get(3).end(), "l'enregistrement s'arrête avant la fin du passage");
        assertEquals(60, shots.get(2).fov());
        assertEquals(50, shots.get(2).fovEnd());
        assertFalse(shots.get(0).keys().isEmpty());
    }

    @Test
    void journalSurvivesACrash(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("a.jsonl");
        journal(file);
        Files.writeString(file, "{\"s\":{\"tick\":40", StandardOpenOption.APPEND);
        Journal j = Journal.read(file);
        assertEquals(201, j.samples.size());
        assertEquals(3, j.moments.size());
        assertFalse(j.added);
    }

    /** Distance de la caméra au regard du joueur, et angle entre elle et le nord, au premier et au dernier point. */
    private static double[] ends(Plan plan, Subject other) {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i <= 10; i++) run.add(OutsideShot.look(i * 20, "a", at(0, 0), other, (a, b) -> 1));
        List<OutsideShot.Key> keys = OutsideShot.path(run, plan);
        double[] r = new double[4];
        for (int i = 0; i < 2; i++) {
            OutsideShot.Key k = i == 0 ? keys.getFirst() : keys.getLast();
            Vec v = new Vec(k.x(), k.y() - 65.53, k.z());
            r[i] = v.length();
            r[i + 2] = v.yaw();
        }
        return r;
    }

    @Test
    void plansMoveAsAsked() {
        double[] push = ends(Plan.original("push"), null), back = ends(Plan.original("reveal"), null), orbit = ends(Plan.original("orbit"), null);
        assertTrue(push[1] < push[0] * .7, "l'approche se rapproche");
        assertTrue(back[1] > back[0] * 2, "le recul s'éloigne");
        assertEquals(80, Math.abs(Ease.wrap(orbit[3] - orbit[2])), 15, "l'orbite tourne doucement");
        double[] face = ends(Plan.original("face"), null), shoulder = ends(Plan.original("shoulder"), null);
        assertTrue(Math.abs(Ease.wrap(face[2])) < 45, "de face, la caméra est du côté où il regarde");
        assertTrue(Math.abs(Ease.wrap(shoulder[2])) > 135, "de dos, elle est derrière");
    }

    /** Chemin parcouru par la caméra pendant que le joueur fait les cent pas. */
    private static double travel(int calm) {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 60; i++) run.add(OutsideShot.look(i * 20, "a", at(i % 2 == 0 ? 0 : 1.5, i % 3), null, (a, b) -> 1));
        Plan p = Plan.original("follow");
        p.calm = calm;
        List<OutsideShot.Key> keys = OutsideShot.path(run, p);
        double sum = 0;
        for (int i = 1; i < keys.size(); i++) sum += Math.hypot(keys.get(i).x() - keys.get(i - 1).x(), keys.get(i).z() - keys.get(i - 1).z());
        return sum;
    }

    @Test
    void calmCameraIgnoresSmallSteps() {
        assertTrue(travel(2) < travel(0) / 10, travel(2) + " contre " + travel(0));
    }

    @Test
    void timelapseStaysPut() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 100; i++) run.add(OutsideShot.look(i * 20, "a", at(i % 8, i % 5), null, (a, b) -> 1));
        List<OutsideShot.Key> keys = OutsideShot.path(run, Plan.original("timelapse"));
        assertEquals(2, keys.size());
        assertEquals(keys.get(0).x(), keys.get(1).x());
        assertEquals(keys.get(0).yaw(), keys.get(1).yaw());
    }

    @Test
    void timelapseKeepsTheWalkerInFrame() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 60; i++) run.add(OutsideShot.look(i * 20, "a", at(i < 40 ? 0 : i - 40, 0), null, (a, b) -> 1));
        OutsideShot.Key k = OutsideShot.path(run, Plan.original("timelapse")).getFirst();
        for (OutsideShot.Sample s : run) {
            double yaw = s.eye().sub(new Vec(k.x(), k.y(), k.z())).yaw();
            assertTrue(Math.abs(Ease.wrap(yaw - k.yaw())) < 51, "hors de l'image au tick " + s.tick());
        }
    }

    @Test
    void orbitTurnsOneWayAndSlowly() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 13; i++) run.add(OutsideShot.look(i * 20, "a", at(0, 0), null, (a, b) -> 1));
        List<OutsideShot.Key> keys = OutsideShot.path(run, Plan.original("orbit"));
        for (int i = 1; i < keys.size(); i++) {
            double turn = keys.get(i).yaw() - keys.get(i - 1).yaw();
            assertTrue(turn > 0 && turn < 20, "virage de " + turn + " degrés en une seconde");
        }
    }

    @Test
    void settingsKeepPlansAfterRenameAndBadFile() {
        Settings set = new Settings().clean();
        Plan mine = set.plan("orbit").copy(set.freeName("Plan"));
        set.plans.add(mine);
        set.plan(Kind.SHINY, 1, mine.id);
        set.rename(mine, "Mon plan");
        set.rename(mine, "orbit");
        assertEquals("Mon plan", set.plans(Kind.SHINY).get(1).id);
        Settings again = Json.GSON.fromJson(Json.GSON.toJson(set), Settings.class).clean();
        assertEquals(List.of("follow", "Mon plan"), again.plans(Kind.SHINY).stream().map(p -> p.id).toList());
        again = Json.GSON.fromJson("{\"plans\":[null,{\"id\":\"x\",\"fov\":900}],\"shots\":{\"RIEN\":[\"x\"],\"DEATH\":[\"perdu\"]}}", Settings.class).clean();
        assertEquals(110, again.plan("x").fov);
        assertEquals(11, again.plans.size());
        assertTrue(again.plans(Kind.DEATH).isEmpty());
        again.plan(Kind.DEATH, 0, "x");
        assertEquals(1, again.plans(Kind.DEATH).size());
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
