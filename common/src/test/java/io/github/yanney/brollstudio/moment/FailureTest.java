package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Ce qui raconte les échecs d'une partie : les chutes, l'heure réelle et les repères des parties d'avant. */
class FailureTest {
    /** Le journal s'écrit en arrière-plan : JUnit ne peut pas effacer un dossier qui se remplit encore. */
    @AfterEach
    void written() {
        Disk.flush();
    }

    /** Tombe avec la vraie gravité du jeu. @return la hauteur déjà perdue au moment du repère, ou -1 */
    private static double drop(Fall fall, double height, double drift) {
        double y = 100, speed = 0, x = 0, told = -1;
        while (y > 100 - height) {
            speed = (speed + .08) * .98;
            y -= speed;
            x += drift;
            if (fall.watch(new Vec(x, y, 0))) {
                assertEquals(-1, told, "un seul repère par chute");
                told = 100 - y;
            }
        }
        fall.watch(new Vec(x, y, 0));
        return told;
    }

    @Test
    void realFallIsMarkedOnceAndEarly() {
        Fall fall = new Fall();
        double told = drop(fall, 72, .1);
        assertTrue(told >= 10 && told < 13, "repère après " + told + " blocs");
        assertTrue(drop(fall, 30, 0) > 0, "la chute suivante compte aussi");
    }

    @Test
    void smallDropsAndFlightsAreNotFalls() {
        assertEquals(-1, drop(new Fall(), 8, 0));
        assertEquals(-1, drop(new Fall(), 60, 5), "en piqué, on avance plus qu'on ne descend");
        Fall fall = new Fall();
        for (int i = 0; i < 200; i++) assertFalse(fall.watch(new Vec(0, 200 - i * .75, 0)), "descente en vol créatif");
    }

    @Test
    void teleportIsNotAFall() {
        Fall fall = new Fall();
        fall.watch(new Vec(0, 300, 0));
        fall.forget();
        assertFalse(fall.watch(new Vec(0, 64, 0)));
        assertFalse(fall.watch(new Vec(0, 64, 0)));
        // Arrivé dans l'End, il est d'abord posé trop haut, puis à sa vraie place.
        fall.forget();
        assertFalse(fall.watch(new Vec(0, 65, 0)));
        assertFalse(fall.watch(new Vec(0, 49, 0)));
        for (int i = 0; i < 40; i++) assertFalse(fall.watch(new Vec(0, 49, 0)));
        assertTrue(drop(fall, 60, 0) > 0, "une vraie chute compte ensuite");
    }

    @Test
    void realTimeSurvivesPauses(@TempDir Path folder) {
        Path file = folder.resolve("a.jsonl");
        Journal j = new Journal(file);
        long start = 1_766_430_000_000L;
        for (int t = 0; t <= 200; t += 20) j.clock(t, start + t * 50L + 30);
        assertEquals(1, j.clocks.size(), "le jeu tourne rond : une seule heure suffit");
        // Dix minutes en pause : le replay n'avance pas, l'horloge si.
        for (int t = 220; t <= 400; t += 20) j.clock(t, start + 600_000 + t * 50L);
        j.save();
        Journal read = Journal.read(file);
        assertEquals(2, read.clocks.size());
        assertEquals(start + 5_030, read.time(100));
        assertEquals(start + 600_000 + 15_000, read.time(300));
        assertEquals(List.of(new Journal.Span(100, 200, start + 5_030)), read.spans(100, 200));
        assertEquals(List.of(new Journal.Span(100, 220, start + 5_030), new Journal.Span(220, 400, start + 600_000 + 11_000)), read.spans(100, 400), "coupé à la pause");
        assertFalse(read.exported);
        read.exported();
        assertTrue(Journal.read(file).exported);
    }

    @Test
    void aHiccupIsNotAPause(@TempDir Path folder) {
        Journal j = new Journal(folder.resolve("a.jsonl"));
        long start = 1_766_430_000_000L;
        for (int t = 0; t < 200; t++) {
            // Au tick 50, l'image se fige 300 ms puis le jeu rattrape ; au 100, il se fige 800 ms et en perd 300 pour de bon.
            long due = start + t * 50L + (t >= 100 ? 300 : 0), stuck = t >= 100 ? start + 100 * 50 + 750 : t >= 50 ? start + 50 * 50 + 300 : 0;
            j.clock(t, Math.max(due, stuck) + t * 7 % 12);
        }
        assertEquals(List.of(0, 100), j.clocks.stream().map(Journal.Clock::tick).toList());
        assertEquals(start + 150 * 50 + 300, j.time(150), 12);
        assertEquals(2, j.spans(0, 199).size());
    }

    @Test
    void oldGamesHaveNoRealTime(@TempDir Path folder) {
        Journal old = new Journal(folder.resolve("a.jsonl"));
        assertEquals(-1, old.time(100));
        assertEquals(List.of(), old.spans(100, 300));
    }

    @Test
    void aPassingErrorInFlashbackDoesNotStopTheMarks() {
        var recorder = new com.moulberry.flashback.record.Recorder();
        com.moulberry.flashback.Flashback.RECORDER = recorder;
        try {
            Flashback flashback = new Flashback();
            recorder.closing = true;
            flashback.mark(Kind.DEATH, "perdu");
            for (int i = 0; i < 5; i++) flashback.tick();
            recorder.closing = false;
            flashback.mark(Kind.SHINY, "Shiny Pikachu");
            for (int i = 0; i < 5; i++, recorder.writtenTicks++) flashback.tick();
            assertEquals(List.of("Shiny Pikachu"), recorder.metadata.replayMarkers.values().stream().map(com.moulberry.flashback.record.ReplayMarker::description).toList());
            flashback.mark(Kind.BATTLE, "fini en quittant");
            recorder.metadata.replayIdentifier = new java.util.UUID(3, 4);
            recorder.metadata.replayMarkers.clear();
            for (int i = 0; i < 9; i++, recorder.writtenTicks++) flashback.tick();
            assertTrue(recorder.metadata.replayMarkers.isEmpty(), "un repère ne passe pas dans la partie suivante");
            recorder.closing = true;
            for (int i = 0; i < 20; i++) {
                flashback.mark(Kind.DEATH, "perdu");
                for (int t = 0; t < 5; t++) flashback.tick();
            }
            assertNull(flashback.recording(), "une erreur qui dure finit par couper cette partie");
        } finally {
            com.moulberry.flashback.Flashback.RECORDER = null;
        }
    }

    @Test
    void marksReachObsInOrder(@TempDir Path folder) throws IOException {
        ObsFile obs = new ObsFile(folder.resolve("pas-encore-la"));
        for (int i = 0; i < 200; i++) obs.add(Kind.SHINY, "n" + i, 0);
        Disk.flush();
        List<String> names = Files.readAllLines(folder.resolve("pas-encore-la/reperes.txt")).stream().map(l -> l.split("\t")[2]).toList();
        assertEquals(java.util.stream.IntStream.range(0, 200).mapToObj(i -> "n" + i).toList(), names);
    }

    /** Pendant une manche, le fichier dirait qui est mort : il attend la fin, sans perdre l'heure ni l'ordre. */
    @Test
    void secretsWaitForTheEnd(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("reperes.txt");
        ObsFile obs = new ObsFile(folder);
        obs.hold(true);
        long now = System.currentTimeMillis() / 1000;
        obs.add(Kind.KILL, "Mort de Bob", 200);
        Disk.flush();
        assertFalse(Files.exists(file));
        obs.hold(false);
        obs.add(Kind.ROUND, "Fin", 0);
        Disk.flush();
        List<String> lines = Files.readAllLines(file);
        assertEquals(2, lines.size());
        assertTrue(Math.abs(Long.parseLong(lines.getFirst().split("\t")[0]) - (now - 10)) <= 1, lines.toString());
    }

    @Test
    void marksOfFormerGamesAreKept(@TempDir Path folder) throws IOException {
        for (String mark : List.of("premier", "second")) {
            Files.writeString(folder.resolve("reperes.txt"), "1766430000\tdeath\t" + mark + "\n");
            new ObsFile(folder);
            assertFalse(Files.exists(folder.resolve("reperes.txt")), "OBS ne doit pas relire ces repères");
        }
        try (var old = Files.list(folder.resolve("anciens-reperes"))) {
            List<Path> all = old.sorted().toList();
            assertEquals(2, all.size(), "deux lancements à la même seconde ne s'écrasent pas");
            assertTrue(all.stream().allMatch(p -> p.getFileName().toString().startsWith("reperes 2025-12-22")));
        }
    }
}
