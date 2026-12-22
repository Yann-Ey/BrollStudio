package io.github.yanney.photostudio.model;

import com.google.gson.Gson;
import io.github.yanney.photostudio.Studio;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StageToolsTest {
    @Test
    void aKeyDoesOnlyOneThing(@TempDir Path folder) throws Exception {
        PhotoSettings s = new PhotoSettings();
        assertEquals(Shortcut.TOOL, s.shortcut('G'));
        s.bind(Shortcut.SHOOT, 'G');
        assertEquals(Shortcut.SHOOT, s.shortcut('G'));
        assertEquals(Shortcut.NONE, s.key(Shortcut.TOOL));
        assertNull(s.shortcut('P'));
        assertNull(s.shortcut(Shortcut.NONE));
        s.save(folder.resolve("a.json"));
        assertEquals(Shortcut.SHOOT, PhotoSettings.load(folder.resolve("a.json")).shortcut('G'));
        s.bind(Shortcut.SHOOT, 'P');
        s.bind(Shortcut.TOOL, 'G');
        assertTrue(s.keys.isEmpty());
        // Un raccourci d'une version future ne doit pas faire perdre les réglages.
        Files.writeString(folder.resolve("b.json"), "{\"size\": 2, \"keys\": {\"DANCE\": 65, \"HIDE\": 66}}");
        PhotoSettings b = PhotoSettings.load(folder.resolve("b.json"));
        assertEquals(2, b.size);
        assertEquals(Shortcut.HIDE, b.shortcut(66));
    }

    @Test
    void namesCanHoldOneFolder() {
        assertEquals("épée", Studio.path(" épée "));
        assertEquals("combat/épée", Studio.path("combat/épée"));
        assertEquals("combat/épée", Studio.path("combat\\épée"));
        assertEquals("a/bc", Studio.path("a/b/c"));
        assertEquals("passwd", Studio.path("../passwd"));
        assertEquals("", Studio.path("combat/"));
        assertEquals("", Studio.path("../.."));
    }

    @Test
    void aWorldBlockCracksThenHeals() {
        PhotoScene s = new PhotoScene();
        s.crack(1, 2, 3, 4);
        s.crack(1, 2, 3, 12);
        assertEquals(1, s.cracks.size());
        assertEquals(10, PhotoScene.fromJson(new Gson().toJson(s)).crack(1, 2, 3));
        s.crack(1, 2, 3, 0);
        assertTrue(s.cracks.isEmpty());
    }

    @Test
    void aKeptCameraShowsWhereItLooks() {
        PhotoScene.Shot s = new PhotoScene.Shot();
        s.fov = 90;
        // Dans Minecraft, 0 regarde le sud et 90 l'ouest ; une hauteur positive regarde le sol.
        Vector3f[] c = s.corners(2, 1);
        assertEquals(1, middle(c).z, 1e-5);
        assertEquals(1, c[0].y, 1e-5);
        assertEquals(2, c[0].x, 1e-5);
        s.yaw = 90;
        assertEquals(-1, middle(s.corners(2, 1)).x, 1e-5);
        s.pitch = 90;
        assertEquals(-1, middle(s.corners(2, 1)).y, 1e-5);
    }

    private static Vector3f middle(Vector3f[] c) {
        return new Vector3f(c[0]).add(c[1]).add(c[2]).add(c[3]).div(4);
    }

    @Test
    void theMonitorKnowsWhenTheSceneChanged() {
        History h = new History();
        h.reset("a");
        int v = h.version();
        h.commit("a");
        assertEquals(v, h.version());
        h.commit("b");
        assertTrue(h.version() > v);
        v = h.version();
        h.undo();
        assertTrue(h.version() > v);
    }

    @Test
    void aStanceCanNameAPoseOfTheModel() {
        assertEquals("battle-standing", Stance.pose(Stance.named("battle-standing")));
        assertNull(Stance.pose("WALK"));
        assertNull(Stance.pose(""));
        assertFalse(Stance.useful("portrait"));
        assertTrue(Stance.useful("sand-idle"));
    }
}
