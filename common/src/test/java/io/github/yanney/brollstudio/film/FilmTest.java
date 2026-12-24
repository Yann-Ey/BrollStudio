package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.scene.Scene;
import io.github.yanney.brollstudio.scene.SceneLibrary;
import io.github.yanney.brollstudio.scene.Staging;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FilmTest {
    @Test
    void readsShotLines() {
        Shot s = Shot.parse("contre-plongée ; pokemon:pikachu shiny=yes ; 4,5s ; ralenti 4 ; intro");
        assertEquals("low_angle", s.move);
        assertEquals(List.of("pokemon:pikachu shiny=yes"), s.roles);
        assertEquals(4.5, s.seconds);
        assertEquals(.25, s.speed);
        assertEquals("intro", s.name);
        assertEquals(2, Shot.parse("drone;x2").speed);
        assertNull(Shot.parse("n'importe quoi ; 5s"));
    }

    @Test
    void scenesAreConsistent() {
        for (boolean cobblemon : new boolean[]{true, false}) for (Scene scene : SceneLibrary.all(cobblemon)) {
            Staging staging = new Staging(scene, Vec.ZERO, 30, (x, y, z) -> 64);
            for (int a = 0; a < scene.roles.size(); a++) for (int t = 0; t < 200; t++) assertTrue(staging.frame(a, t).y() >= 64);
            for (Scene.Cue c : scene.cues) assertTrue(c.actor() < scene.roles.size(), scene.id);
            for (Scene.Angle angle : scene.angles) for (int a : angle.actors()) assertTrue(a < scene.roles.size(), scene.id);
        }
    }

    @Test
    void facingActorsLookAtEachOther() {
        Staging s = new Staging(SceneLibrary.byId("duel", true), Vec.ZERO, 0, (x, y, z) -> 0);
        var left = s.frame(0, 60);
        var right = s.frame(1, 60);
        Vec toRight = right.position().sub(left.position());
        assertEquals(0, io.github.yanney.brollstudio.math.Ease.wrap(toRight.yaw() - left.yaw()), .01);
    }

    @Test
    void encodesEveryFrameAndMixesSounds(@TempDir Path dir) throws Exception {
        Path ffmpeg = Ffmpeg.find("", dir);
        org.junit.jupiter.api.Assumptions.assumeTrue(ffmpeg != null, "ffmpeg absent");
        Encoder e = new Encoder(ffmpeg, dir.resolve("a.mp4"), 64, 36, 30, true);
        for (int i = 0; i < 45; i++) {
            ByteBuffer b = e.buffer();
            while (b.hasRemaining()) b.put((byte) i);
            e.submit(b);
        }
        e.finish();
        assertEquals("45", run("ffprobe", "-v", "error", "-count_packets", "-show_entries", "stream=nb_read_packets", "-of", "csv=p=0", e.file.toString()));

        Path tone = dir.resolve("t.ogg");
        run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=d=0.2:r=44100", "-c:a", "libvorbis", tone.toString());
        SoundTrack track = new SoundTrack();
        track.add(new SoundTrack.Hit(.5, tone, 1, 1, -1));
        track.add(new SoundTrack.Hit(1, tone, .5, 2, .5));
        track.render(ffmpeg, dir.resolve("a.wav"), 1.5);
        assertEquals(1.5, Double.parseDouble(run("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", dir.resolve("a.wav").toString())), .01);
        assertTrue(Files.size(dir.resolve("a.wav")) > 200_000);
    }

    @Test
    void manySoundsStayUnderTheWindowsLimit(@TempDir Path dir) throws Exception {
        Path cache = Path.of("/Users/quelqu-un/AppData/Roaming/ModrinthApp/profiles/un-profil-au-nom-assez-long/brollstudio/cache").toAbsolutePath();
        List<Path> files = java.util.stream.IntStream.range(0, 400).mapToObj(i -> cache.resolve("cobblemon_sounds_pokemon_dracaufeu_dracaufeu_cri_" + i + ".ogg")).toList();
        int length = String.join(" ", SoundTrack.command(cache.resolve("ffmpeg.exe"), files, cache, "-/filter_complex", dir.resolve("s.txt"), cache.resolve("a.wav"))).length();
        assertTrue(length < 32_000, "commande de " + length + " caractères");

        Path ffmpeg = Ffmpeg.find("", dir);
        org.junit.jupiter.api.Assumptions.assumeTrue(ffmpeg != null, "ffmpeg absent");
        Path tone = dir.resolve("t.ogg");
        run("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "sine=d=0.05:r=44100", "-c:a", "libvorbis", tone.toString());
        SoundTrack track = new SoundTrack();
        for (int i = 0; i < 400; i++) track.add(new SoundTrack.Hit(i * .01, tone, .5, 1, 0));
        track.render(ffmpeg, dir.resolve("b.wav"), 4);
        assertEquals(4, Double.parseDouble(run("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", dir.resolve("b.wav").toString())), .01);
    }

    @Test
    void damagedFilesDoNotTakeTheOthersAway(@TempDir Path dir) throws Exception {
        Path takes = Files.createDirectories(dir.resolve("prises"));
        Files.writeString(takes.resolve("prise-1.json"), "{\"frames\": [");
        Files.writeString(takes.resolve("prise-2.json"), "{\"name\": \"prise-2\", \"frames\": [{\"x\": 1, \"y\": 2, \"z\": 3}]}");
        assertEquals(List.of("prise-2"), new Library(dir).takes.stream().map(t -> t.name).toList());

        Path file = dir.resolve("reglages.json");
        Files.writeString(file, "{\"fps\": 30, \"height\" 720}");
        assertEquals(60, Settings.load(file).fps);
        assertEquals("{\"fps\": 30, \"height\" 720}", Files.readString(dir.resolve("reglages-illisibles.json")), "à corriger à la main");
        Files.writeString(file, "{\"fps\": 30}");
        assertEquals(30, Settings.load(file).fps);
    }

    private static String run(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes()).trim();
        assertEquals(0, p.waitFor(), out);
        return out;
    }

    @Test
    void complementaryDressesTheExportsUntilThePlayerChooses() {
        Settings set = new Settings();
        List<String> packs = List.of("BSL_v8.zip", "ComplementaryReimagined_r5.zip");
        assertEquals("ComplementaryReimagined_r5.zip", set.exportShader(packs));
        assertEquals("", set.exportShader(List.of("BSL_v8.zip")));
        assertEquals("Complementary_r5.10.1.zip", set.exportShader(List.of("Complementary_r5.10.1.zip", "Complementary_r5.4.zip", "Complementary_r5.9.zip")), "la plus récente");
        set.exportShader = "";
        assertEquals("", set.exportShader(packs), "comme en jeu");
        set.exportShader = "BSL_v8.zip";
        assertEquals("BSL_v8.zip", set.exportShader(packs));
        assertEquals("", set.exportShader(List.of()), "le fichier a été enlevé");
    }
}
