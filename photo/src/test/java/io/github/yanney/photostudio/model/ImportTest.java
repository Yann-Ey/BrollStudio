package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Ce que le joueur apporte : skins par lien, objets à lui, et ses réglages. */
class ImportTest {
    @Test
    void skinPagesLeadToTheirImage() {
        assertEquals("https://s.namemc.com/i/0a1b2c3d4e5f6071.png", SkinLink.address("https://fr.namemc.com/skin/0a1b2c3d4e5f6071"));
        assertEquals("https://s.namemc.com/i/0a1b2c3d4e5f6071.png", SkinLink.address("namemc.com/skin/0a1b2c3d4e5f6071"));
        assertEquals("https://www.minecraftskins.com/skin/download/123456", SkinLink.address(" https://www.minecraftskins.com/skin/123456/un-nom/ "));
        assertEquals("https://textures.minecraft.net/texture/abc", SkinLink.address("http://textures.minecraft.net/texture/abc"));
        assertNull(SkinLink.address("file:///etc/passwd"));
        assertNull(SkinLink.address("https://localhost/skin.png"));
        assertNull(SkinLink.address("Yann"));
        String hash = "0123456789abcdef".repeat(4);
        assertEquals("https://textures.minecraft.net/texture/" + hash, SkinLink.inside("{\"url\":\"http:\\/\\/textures.minecraft.net\\/texture\\/" + hash + "\"}"));
        assertNull(SkinLink.inside("<html>rien</html>"));
    }

    @Test
    void skinFilesGetASafeName() {
        assertEquals("Yann_", SkinLink.name("Yann_"));
        assertEquals("epee", SkinLink.name("https://site.fr/a/epee.png?x=../../b"));
        assertEquals("skin", SkinLink.name("https://site.fr/../"));
        assertEquals(20, SkinLink.name("https://a.fr/" + "f".repeat(64)).length());
    }

    private static byte[] png(int w, int h) throws IOException {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) i.setRGB(x, y, 0xFF000000 | x << 8 | y);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(i, "png", out);
        return out.toByteArray();
    }

    @Test
    void oldSkinsGetTheirMissingArmAndLeg() throws IOException {
        byte[] now = png(64, 64);
        assertSame(now, SkinLink.ready(now));
        BufferedImage made = ImageIO.read(new ByteArrayInputStream(SkinLink.ready(png(64, 32))));
        assertEquals(64, made.getHeight());
        // L'avant de la jambe droite devient celui de la gauche, en miroir.
        assertEquals(0xFF000000 | 4 << 8 | 20, made.getRGB(23, 52));
        // L'avant du bras droit devient celui du gauche.
        assertEquals(0xFF000000 | 44 << 8 | 20, made.getRGB(39, 52));
        // Un vieux skin sans chapeau a un fond plein à cet endroit : il cacherait la tête.
        assertEquals(0, made.getRGB(40, 8));
        assertEquals(0xFF000000 | 40 << 8 | 20, made.getRGB(40, 20));
        assertThrows(IOException.class, () -> SkinLink.ready(png(128, 128)));
        assertThrows(IOException.class, () -> SkinLink.ready("<html></html>            ".getBytes()));
    }

    @Test
    void aFlatPictureGetsItsBorder() {
        // Un carré plein de 2x2 : quatre bandes, pas huit.
        assertEquals(4, Cutout.edges(2, 2, (x, y) -> true).size());
        var hollow = Cutout.edges(3, 3, (x, y) -> x != 1 || y != 1);
        assertEquals(8, hollow.size());
        assertTrue(hollow.contains(new Cutout.Edge(1, 1, 2, 1, 0, 1)));
        assertTrue(Cutout.edges(4, 4, (x, y) -> false).isEmpty());
    }

    @Test
    void aBlockbenchItemKeepsItsHold() {
        String cube = "\"elements\":[{\"uuid\":\"a\",\"from\":[7,0,7],\"to\":[9,16,9],\"faces\":{\"north\":{\"uv\":[0,0,1,1]}}}],\"outliner\":[\"a\"]";
        Sculpt s = Sculpt.read("{\"meta\":{\"model_format\":\"java_block\"},\"display\":{\"head\":{\"rotation\":[0,90,0],\"translation\":[0,4,0]},\"gui\":3}," + cube + "}");
        assertTrue(s.javaItem);
        assertArrayEquals(new float[]{0, 90, 0, 0, 4, 0, 1, 1, 1}, s.display.get("head"));
        assertFalse(s.display.containsKey("gui"));
        assertTrue(Sculpt.read("{\"meta\":{\"model_format\":\"free\"},\"display\":{\"head\":{}}," + cube + "}").display.isEmpty());
    }

    @Test
    void screensAndOwnItemsHaveReadableNames() {
        Figure f = new Figure();
        f.role = "screen:2";
        assertEquals(2, f.watches());
        assertTrue(f.isProp());
        f.role = "item:objets/mon_epee.png[enchantment_glint_override=true]";
        assertEquals("Mon epee", f.title());
        assertEquals(0, f.watches());
    }

    @Test
    void settingsFromAnOlderVersionGetTheNewOnes() throws IOException {
        Path file = Files.createTempFile("reglages", ".json");
        Files.writeString(file, "{\"hideMobs\":false,\"zoom\":99,\"asked\":null,\"rulesBefore\":{\"monde\":null}}");
        PhotoSettings s = PhotoSettings.load(file);
        assertEquals(PhotoSettings.ACCENT, s.accent);
        assertTrue(s.hideOrbs);
        assertTrue(s.hideItems);
        assertEquals(PhotoSettings.MOST_ZOOM, s.zoom);
        assertTrue(s.asked.isEmpty() && s.rulesBefore.isEmpty());
        s.pick = 0x123456;
        s.rulesBefore.put("monde", new java.util.TreeMap<>(java.util.Map.of("doMobSpawning", true)));
        s.save(file);
        PhotoSettings again = PhotoSettings.load(file);
        assertEquals(0x123456, again.pick);
        assertEquals(true, again.rulesBefore.get("monde").get("doMobSpawning"));
        Files.delete(file);
    }
}
