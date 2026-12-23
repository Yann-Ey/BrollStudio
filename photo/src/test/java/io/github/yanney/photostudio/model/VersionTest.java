package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionTest {
    private static PhotoScene scene() {
        PhotoScene s = new PhotoScene();
        s.add(new Figure()).role = "player:Moi";
        s.hour = 1000;
        return s;
    }

    @Test
    void eachVersionKeepsItsOwnSettings() {
        PhotoScene s = scene();
        s.addVariant();
        assertEquals(1, s.variant);
        s.hour = 13000;
        s.figures.getFirst().role = "pokemon:pikachu";
        s.camera.fov = 30;
        s.toVariant(0);
        assertEquals(1000, s.hour);
        assertEquals("player:Moi", s.figures.getFirst().role);
        // Le cadrage ne saute pas d'une version à l'autre.
        assertEquals(30, s.camera.fov);
        PhotoScene again = PhotoScene.fromJson(s.toJson());
        again.toVariant(1);
        assertEquals(13000, again.hour);
        assertEquals("pokemon:pikachu", again.figures.getFirst().role);
        again.dropVariant(0);
        assertEquals(1, again.versions());
        assertEquals(13000, again.hour);
    }

    @Test
    void aVersionCanHaveItsOwnFraming() {
        PhotoScene s = scene();
        s.camera.fov = 30;
        s.camera.x = 10;
        s.addVariant();
        s.sameCamera = false;
        s.camera.fov = 80;
        s.camera.x = 20;
        s.toVariant(0);
        assertEquals(30, s.camera.fov);
        PhotoSettings o = new PhotoSettings();
        o.versions = true;
        o.whole = true;
        o.empty = o.group = o.each = false;
        assertEquals(List.of(30f, 80f), Shoot.plan(o, s, List.of(PhotoSettings.PLAIN), Figure::title).stream().map(x -> x.batch().camera().fov).toList());
        // La scène déménage d'un bloc : l'écart entre les deux cadrages reste le même.
        PhotoScene.Shot to = new PhotoScene.Shot();
        to.x = 1000;
        s.moveTo(to);
        assertEquals(1000, s.camera.x, 1e-6);
        s.toVariant(1);
        assertEquals(1010, s.camera.x, 1e-6);
    }

    @Test
    void sharedCastFollowsEverywhere() {
        PhotoScene s = scene();
        s.addVariant();
        s.sameCast = true;
        s.figures.getFirst().yaw = 45;
        s.toVariant(0);
        assertEquals(45, s.figures.getFirst().yaw);
    }

    @Test
    void batchTakesEveryVersion() {
        PhotoScene s = scene();
        s.addVariant();
        s.hour = 13000;
        s.variants.get(1).name = "Nuit";
        s.figures.getFirst().hidden = true;
        PhotoSettings o = new PhotoSettings();
        o.versions = true;
        o.whole = o.group = true;
        o.empty = o.each = o.skyless = o.depth = false;
        List<Shoot> all = Shoot.plan(o, s, List.of(PhotoSettings.PLAIN), Figure::title);
        // Le perso caché de la seconde version n'a pas de détourage.
        assertEquals(List.of("sans-shader_version-a_1-tout", "sans-shader_version-a_3-sujet", "sans-shader_version-nuit_1-tout"), all.stream().map(Shoot::file).toList());
        assertEquals(List.of(1000, 1000, 13000), all.stream().map(x -> x.batch().hour()).toList());
        assertEquals(1, s.variant);
        o.versions = false;
        assertTrue(Shoot.plan(o, s, List.of(PhotoSettings.PLAIN), Figure::title).stream().allMatch(x -> x.batch().version() == -1));
    }

    @Test
    void oldGlowNumbersBecomeColors() {
        PhotoScene s = scene();
        s.figures.getFirst().glow = 6;
        Figure f = PhotoScene.fromJson(s.toJson()).figures.getFirst();
        assertEquals(Figure.LIT | Dyes.color(5), f.glow);
        assertEquals(f.glow, PhotoScene.twin(f).glow);
    }
}
