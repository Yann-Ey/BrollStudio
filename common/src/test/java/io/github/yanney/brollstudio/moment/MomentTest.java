package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Json;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.AfterEach;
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
    /** Le journal s'écrit en arrière-plan : JUnit ne peut pas effacer un dossier qui se remplit encore. */
    @AfterEach
    void written() {
        Disk.flush();
    }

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
            if (t == 700) j.moment(new Journal.Moment(Kind.MOMENT, "Temps fort", 700, -1, -1));
            if (t == 1800) j.moment(new Journal.Moment(Kind.MOMENT, "Temps fort", 1800, -1, -1));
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
        assertEquals(List.of("Shiny Pikachu · follow", "Shiny Pikachu · orbit", "Temps fort · long", "Capture Pikachu · follow", "Capture Pikachu · orbit", "Mort · follow", "Mort · high"),
                shots.stream().map(Journal.Shot::name).toList());
        assertEquals(560, shots.get(0).start(), "deux secondes avant");
        assertEquals(680, shots.get(0).end(), "quatre secondes après");
        assertEquals(100, shots.get(2).start());
        assertEquals(2400, shots.get(2).end(), "deux longs suivis qui se touchent n'en font qu'un");
        assertEquals(3980, shots.get(5).end(), 20);
        assertFalse(shots.get(0).keys().isEmpty());
    }

    @Test
    void journalSurvivesACrash(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("a.jsonl");
        journal(file);
        Files.writeString(file, "{\"s\":{\"tick\":40", StandardOpenOption.APPEND);
        Journal j = Journal.read(file);
        assertEquals(201, j.samples.size());
        assertEquals(5, j.moments.size());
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
    void oneTreeDoesNotJoltTheCalmCamera() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 40; i++) run.add(OutsideShot.look(i * 20, "a", at(i % 2 == 0 ? 0 : 5, 0), null, (a, b) -> 1));
        double[] wanted = new double[40], far = new double[40];
        java.util.Arrays.fill(wanted, 6);
        java.util.Arrays.fill(far, 6);
        far[20] = 2;
        Vec[] path = OutsideShot.steady(run, far, wanted, 2);
        assertEquals(0, path[20].sub(run.get(20).eye()).length(), 1e-9, "contre l'arbre, elle est sur le joueur : la place libre n'est mesurée que depuis lui");
        double before = 0;
        for (int i = 1; i < 40; i++) {
            double pull = path[i].sub(run.get(i).eye()).length();
            assertTrue(Math.abs(pull - before) < 1.3 || i == 1, "à-coup de " + (pull - before) + " blocs à " + i);
            before = pull;
        }
        for (int calm = 0; calm < 3; calm++) for (Vec v : OutsideShot.steady(run, far, wanted, calm)) assertTrue(Double.isFinite(v.x()));
    }

    @Test
    void islandAsksEachColumnOnce() {
        int[] asked = {0};
        Island.Ground square = (x, z) -> {
            asked[0]++;
            return x >= 0 && z >= 0 && x < 50 && z < 50;
        };
        assertEquals(2500, Island.measure(square, 25, 25));
        assertTrue(asked[0] <= 2500 + 200 + 1, asked[0] + " questions au jeu");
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

    /** Un shiny apparaît après quatre secondes : il doit être en plein cadre dès la première image où on le voit. */
    @Test
    void orbitFramesAPokemonAsSoonAsItAppears() {
        for (int turn = 0; turn < 360; turn += 30) {
            Vec spot = Vec.heading(turn).scale(4);
            Subject shiny = new Subject(new Vec(spot.x(), 64, spot.z()), .6, .8, 0);
            List<OutsideShot.Sample> run = new ArrayList<>();
            for (int i = 0; i < 13; i++) run.add(OutsideShot.look(i * 20, "a", at(0, 0), i < 4 ? null : shiny, (a, b) -> 1));
            Plan orbit = Plan.original("orbit");
            for (OutsideShot.Key k : OutsideShot.path(run, orbit).subList(4, 13)) {
                Vec eye = new Vec(k.x(), k.y(), k.z()), to = shiny.feet().add(0, .4, 0).sub(eye);
                double tall = Math.tan(Math.toRadians(orbit.fov / 2.)), side = Ease.wrap(to.yaw() - k.yaw());
                assertTrue(Math.abs(Math.tan(Math.toRadians(side))) < tall * 16 / 9 * .75, turn + " : trop sur le côté, " + k);
                assertTrue(Math.abs(Math.tan(Math.toRadians(to.pitch() - k.pitch()))) < tall * .75, turn + " : trop haut ou trop bas, " + k);
                assertTrue(Math.abs(Ease.wrap(to.yaw() - new Vec(0, 64, 0).sub(eye).yaw())) > 10, turn + " : caché par le joueur, " + k);
            }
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
        assertEquals(Plan.originals().size() + 1, again.plans.size());
        assertTrue(again.plans(Kind.DEATH).isEmpty());
        again.plan(Kind.DEATH, 0, "x");
        assertEquals(1, again.plans(Kind.DEATH).size());
    }

    private static Fight fight(java.util.UUID us, java.util.UUID them, double ours, double theirs) {
        return new Fight(new java.util.UUID(1, 1), "Pierre", true, false, List.of(new Fight.Fighter(us, "Pikachu", true, ours, at(0, 0)), new Fight.Fighter(them, "Onix", false, theirs, at(0, 6))));
    }

    @Test
    void refereeCountsAWholeBarAsOneBlow() {
        java.util.UUID us = new java.util.UUID(0, 1), them = new java.util.UUID(0, 2);
        Referee r = new Referee();
        List<Referee.Blow> blows = new ArrayList<>();
        // La barre d'en face descend de moitié en dix ticks, puis de tout le reste.
        for (int t = 0; t < 60; t++) blows.addAll(r.watch(fight(us, them, 1, t < 10 ? 1 : t < 20 ? 1 - (t - 9) * .05 : t < 40 ? .5 : Math.max(0, .5 - (t - 39) * .1)), t));
        assertEquals(2, blows.size());
        assertEquals(10, blows.get(0).tick());
        assertEquals(.5, blows.get(0).loss(), 1e-6);
        assertFalse(blows.get(0).ko());
        assertTrue(blows.get(0).strong());
        assertEquals(40, blows.get(1).tick());
        assertTrue(blows.get(1).ko());
        assertEquals("Onix", blows.get(1).name());
    }

    @Test
    void battleCutsBetweenPlacesOnOneSide() {
        java.util.UUID us = new java.util.UUID(0, 1), them = new java.util.UUID(0, 2);
        Subject mine = at(0, 0), foe = at(0, 6);
        List<OutsideShot.Sample> run = new ArrayList<>();
        List<BattleShot.Beat> beats = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            int t = i * 20;
            run.add(OutsideShot.look(t, "a", at(0, -5), null, (a, b) -> 1));
            // Une seconde d'hésitation au milieu d'une attaque ne vaut pas un plan.
            if (i >= 2 && i < 27) beats.add(new BattleShot.Beat(t, i < 10 || i == 15, List.of(new BattleShot.Body(us, true, OutsideShot.fighter(t, "a", mine, foe, (a, b) -> 1)),
                    new BattleShot.Body(them, false, OutsideShot.fighter(t, "a", foe, mine, (a, b) -> 1)))));
        }
        List<OutsideShot.Key> keys = BattleShot.path(run, beats, List.of(new Referee.Blow(400, them, "Onix", false, 1, true), new Referee.Blow(260, them, "Onix", false, .1, false)), Plan.original("battle"));
        assertEquals(List.of(39, 199, 379, 459, 539), keys.stream().filter(OutsideShot.Key::cut).map(OutsideShot.Key::tick).toList());
        double side = 0;
        for (int i = 0; i < keys.size(); i++) {
            OutsideShot.Key k = keys.get(i);
            if (i > 0) {
                assertTrue(k.tick() > keys.get(i - 1).tick());
                if (!keys.get(i - 1).cut()) assertTrue(Math.hypot(k.x() - keys.get(i - 1).x(), k.z() - keys.get(i - 1).z()) < 1.5, "saut au tick " + k.tick());
            }
            if (k.tick() < 40 || k.tick() >= 540) continue;
            if (side == 0) side = Math.signum(k.x());
            assertEquals(side, Math.signum(k.x()), "de l'autre côté au tick " + k.tick());
            Subject shown = k.tick() >= 380 && k.tick() < 460 ? foe : mine;
            double off = shown.feet().sub(new Vec(k.x(), 64, k.z())).yaw() - k.yaw();
            assertTrue(Math.abs(Ease.wrap(off)) < 40, "hors champ au tick " + k.tick());
        }
        assertEquals(1, BattleShot.path(run.subList(0, 1), List.of(), List.of(), Plan.original("battle")).size());
    }

    @Test
    void sunsetOnlyOnTheOrbit() {
        assertEquals(Plan.SUNSET, Plan.original("orbit").hour);
        assertEquals(-1, Plan.original("follow").hour);
        assertEquals(Plan.SUNSET, Plan.original("orbit").copy("x").hour);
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

    @Test
    void oldSettingsGetTheOriginalHour() {
        Plan orbit = new com.google.gson.Gson().fromJson("{\"id\":\"orbit\"}", Plan.class).clean(), mine = new com.google.gson.Gson().fromJson("{\"id\":\"à moi\"}", Plan.class).clean();
        assertEquals(Plan.original("orbit").hour, orbit.hour);
        assertEquals(-1, mine.hour);
    }

    @Test
    void namesFromOtherModsAreCleaned() {
        assertEquals("Portail ouvert", Moments.clean(" §6Portail\nouvert§r "));
        assertEquals("", Moments.clean(null));
        String cut = Moments.clean("a".repeat(200));
        assertTrue(cut.length() <= 80 && cut.endsWith("…"));
    }

    private static final java.util.UUID ME = new java.util.UUID(0, 9), PIKACHU = new java.util.UUID(0, 25);

    /** Debout sur un bloc, puis une vraie chute, mesurée comme pendant une partie. @param floor où le sol l'arrête, ou NaN pour le vide */
    private static Journal fallen(Path file, double floor) {
        Journal j = new Journal(file);
        j.owner(ME);
        double y = 100, x = 0, v = 0;
        int last = -20;
        boolean dropping = false;
        for (int t = 0; t < 400; t++) {
            boolean jumped = false;
            double before = y;
            if (t >= 150 && y != floor) {
                v = (v + .08) * .98;
                y -= v;
                x += .08;
                if (y < floor) y = floor;
            }
            if (Double.isNaN(floor) && t == 260) {
                // Mort dans le vide, il réapparaît en haut.
                y = 100;
                x = v = 0;
                jumped = true;
                floor = 100;
            }
            double down = jumped ? 0 : before - y;
            boolean fast = down > .6 || dropping;
            if (jumped || t - last >= (fast ? 4 : 20)) {
                dropping = down > .6;
                last = t;
                j.sample(OutsideShot.look(t, "a", new Subject(new Vec(x, y, 0), .6, 1.8, 0), null, (a, b) -> 1).landed(jumped));
            }
            if (t == 172) j.moment(new Journal.Moment(Kind.FALL, "Chute", t, -1, -1));
            // Dans le vide, il meurt en tombant et n'a pas d'autre plan.
            if (t == 240 && Double.isNaN(floor)) j.moment(new Journal.Moment(Kind.DEATH, "Mort", t, -1, -1));
        }
        return j;
    }

    @Test
    void fallingCameraRidesThePlayerUntilTheImpact(@TempDir Path folder) {
        for (double floor : new double[] {40, Double.NaN}) {
            List<Journal.Shot> shots = fallen(folder.resolve("a.jsonl"), floor).shots(new Settings()::plans, p -> p.id);
            assertEquals(List.of("Chute · fall", "Chute · bird"), shots.stream().map(Journal.Shot::name).toList());
            for (Journal.Shot s : shots) {
                assertEquals(ME, s.rides());
                assertEquals(110, s.start(), 5, "deux secondes avant de quitter le bord");
                if (floor == 40) assertEquals(191 + 16, s.end(), 6, "l'impact, et presque une seconde après");
                else assertTrue(s.end() > 220 && s.end() < 260, "avant de réapparaître : " + s.end());
                for (OutsideShot.Key k : s.keys()) {
                    Vec eye = new Vec(k.x(), k.y(), k.z());
                    assertFalse(k.cut());
                    assertTrue(eye.length() > 3 && eye.length() < 8, "le joueur reste gros : " + eye);
                    for (double part : new double[] {0, 1.8}) assertTrue(OutsideShot.edge(new Vec(0, part, 0).sub(eye), k.yaw(), k.pitch(), s.fov(), 16 / 9.) < .5, "hors cadre");
                }
                // Il part vers l'est : la caméra est de ce côté, le bloc reste derrière lui.
                assertTrue(s.keys().getFirst().x() > 1);
            }
        }
    }

    @Test
    void fastFallIsNotATeleport() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 6; i++) run.add(OutsideShot.look(i * 20, "a", new Subject(new Vec(0, 300 - 55 * i, 0), .6, 1.8, 0), null, (a, b) -> 1).landed(i == 5));
        List<OutsideShot.Key> keys = OutsideShot.path(run, Plan.original("long"));
        for (int i = 0; i < 6; i++) assertEquals(i == 4, keys.get(i).cut(), "point " + i);
        assertTrue(keys.get(3).y() > 300 - 55 * 3, "la caméra compte le retard d'affichage du replay");
    }

    @Test
    void shinyIsTheStarOfItsOrbit(@TempDir Path folder) {
        Journal j = new Journal(folder.resolve("a.jsonl"));
        j.owner(ME);
        for (int t = 0; t <= 400; t += 20) {
            j.sample(OutsideShot.look(t, "a", at(0, 0), at(9, 0), (a, b) -> 1));
            if (t >= 200) j.star(new Journal.Star(PIKACHU, OutsideShot.fighter(t, "a", new Subject(new Vec(9, 64, 0), .5, .5, 0), null, (a, b) -> 1)));
            if (t == 200) j.moment(new Journal.Moment(Kind.SHINY, "Shiny", t, -1, -1));
        }
        j.save();
        Journal.Shot orbit = Journal.read(folder.resolve("a.jsonl")).shots(new Settings()::plans, p -> p.id).get(1);
        assertEquals(PIKACHU, orbit.subject());
        assertEquals(200, orbit.start(), "pas avant qu'on le voie");
        for (OutsideShot.Key k : orbit.keys()) assertTrue(new Vec(k.x() - 9, k.y() - 64, k.z()).length() < 2.2, "loin du Pokémon : " + k);
    }

    /** Le shiny s'envole, le joueur regarde ailleurs : la caméra reste sur le shiny. */
    @Test
    void namedStarWinsOverTheOneWatched(@TempDir Path folder) {
        java.util.UUID bee = new java.util.UUID(5, 5);
        Journal j = new Journal(folder.resolve("a.jsonl"));
        j.owner(ME);
        for (int t = 0; t <= 400; t += 20) {
            j.sample(OutsideShot.look(t, "a", at(0, 0), at(9, 0), (a, b) -> 1));
            boolean shiny = t >= 160 && t < 260;
            j.star(new Journal.Star(shiny ? PIKACHU : bee, OutsideShot.fighter(t, "a", new Subject(new Vec(shiny ? 9 : -9, 64, 0), .5, .5, 0), null, (a, b) -> 1)));
            if (t == 200) j.moment(new Journal.Moment(Kind.SHINY, "Shiny", t, -1, -1, PIKACHU, null));
        }
        j.save();
        Journal.Shot orbit = Journal.read(folder.resolve("a.jsonl")).shots(new Settings()::plans, p -> p.id).get(1);
        assertEquals(PIKACHU, orbit.subject());
        for (OutsideShot.Key k : orbit.keys()) assertTrue(k.x() > 5, "autour d'un autre : " + k);
        assertEquals(PIKACHU, Journal.read(folder.resolve("a.jsonl")).shots(new Settings()::plans, p -> p.id).getFirst().subject(), "trop loin du joueur pour les montrer ensemble");
    }

    /** Une capture se filme quand la Ball touche le Pokémon, pas quand elle a fini de remuer. */
    @Test
    void captureIsFilmedFromTheHit(@TempDir Path folder) {
        Journal j = new Journal(folder.resolve("a.jsonl"));
        j.owner(ME);
        for (int t = 0; t <= 600; t += 20) {
            j.sample(OutsideShot.look(t, "a", at(0, 0), at(9, 0), (a, b) -> 1));
            if (t <= 400) j.star(new Journal.Star(PIKACHU, OutsideShot.fighter(t, "a", new Subject(new Vec(9, 64, 0), .5, .5, 0), null, (a, b) -> 1)));
            if (t == 400) j.moment(new Journal.Moment(Kind.CAPTURE, "Capture", t, -1, -1, PIKACHU, 240));
        }
        j.save();
        for (Journal.Shot s : Journal.read(folder.resolve("a.jsonl")).shots(new Settings()::plans, p -> p.id)) {
            assertEquals(200, s.start(), s.name());
            assertEquals(320, s.end(), s.name());
        }
    }

    @Test
    void oldDurationsFollowUnlessChanged(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("reglages.json");
        Files.writeString(file, "{\"plans\":[{\"id\":\"orbit\",\"before\":4,\"after\":8},{\"id\":\"push\",\"before\":4,\"after\":9}],\"shots\":{\"MOMENT\":[\"follow\"]}}");
        Settings set = Settings.load(file);
        assertEquals(2, set.plan("orbit").before);
        assertEquals(4, set.plan("orbit").after);
        assertEquals(9, set.plan("push").after, "choisi par le joueur");
        assertEquals("long", set.plans(Kind.MOMENT).getFirst().id);
        set.plan("orbit").before = 4;
        set.plan("orbit").after = 8;
        set.save(file);
        assertEquals(8, Settings.load(file).plan("orbit").after, "une seule fois");
    }

    @Test
    void uprightShotKeepsBothInANarrowImage() {
        List<OutsideShot.Sample> run = new ArrayList<>();
        for (int i = 0; i < 8; i++) run.add(OutsideShot.look(i * 20, "a", at(0, 0), at(4, 0), (a, b) -> 1));
        for (String id : List.of("follow", "push", "orbit")) {
            Plan p = Plan.original(id).upright();
            for (OutsideShot.Key k : OutsideShot.path(run, p)) {
                Vec eye = new Vec(k.x(), k.y(), k.z());
                double edge = OutsideShot.edge(new Vec(0, 65, 0).sub(eye), k.yaw(), k.pitch(), p.fovEnd, 9 / 16.);
                assertTrue(edge < .95, id + " : joueur hors de l'image, " + edge);
            }
        }
    }
}
