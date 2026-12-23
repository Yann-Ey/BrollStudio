package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlbumTest {
    @TempDir
    Path photos;

    private void photo(String folder, String... files) throws IOException {
        Path to = Files.createDirectories(photos.resolve(folder));
        for (String f : files) Files.writeString(to.resolve(f), "");
    }

    @Test
    void theNewestComesFirstWithTheNameOfItsScene() throws IOException {
        photo("2026-12-22_15-51-42", "sans-shader_1-tout.png", "scene.json");
        photo(Album.folder(LocalDateTime.of(2026, 12, 23, 16, 40, 12), "Salamèche au couchant"), "sans-shader_1-tout.png");
        photo("2026-12-23_16-40-13", "scene.json");
        Files.writeString(photos.resolve("notes.txt"), "");
        List<Album.Photo> all = Album.read(photos);
        // Une série arrêtée avant sa première image n'est pas une photo.
        assertEquals(List.of("2026-12-23_16-40-12_salameche-au-couchant", "2026-12-22_15-51-42"), all.stream().map(Album.Photo::id).toList());
        assertEquals("salameche au couchant", all.getFirst().name());
        assertEquals(LocalDateTime.of(2026, 12, 23, 16, 40, 12), all.getFirst().when());
        assertEquals("", all.getLast().name());
        assertEquals(List.of(false, true), all.stream().map(Album.Photo::scene).toList());
        assertEquals(List.of(), Album.read(photos.resolve("absent")));
    }

    @Test
    void aFolderRenamedByHandKeepsItsNewName() throws IOException {
        photo("Ma miniature - finale", "a.png");
        photo("2026-99-99_99-99-99_x", "a.png");
        assertEquals(List.of("2026-99-99_99-99-99_x", "Ma miniature - finale"), Album.read(photos).stream().map(Album.Photo::name).sorted().toList());
    }

    @Test
    void thePictureShownIsTheWholePhoto() throws IOException {
        photo("a", "nuit_2-decor.png", "nuit_1-tout.png", "nuit_3-sujet.png", "nuit_calques.psd", "nuit_vue-2_1-tout.png", "nuit_vue-2_calques.psd");
        Album.Photo p = Album.read(photos).getFirst();
        assertEquals("nuit_1-tout.png", p.best().getFileName().toString());
        assertEquals(4, p.pages().size());
        assertEquals(p.best(), p.pages().get(p.first()));
        // Chaque image ouvre le fichier Photoshop où elle est un calque.
        assertEquals("nuit_calques.psd", p.sheet(p.best()).getFileName().toString());
        assertEquals("nuit_vue-2_calques.psd", p.sheet(p.folder().resolve("nuit_vue-2_1-tout.png")).getFileName().toString());
        photo("b", "nuit_calques.psd", "jour_calques.psd");
        Album.Photo only = Album.read(photos).stream().filter(o -> o.id().equals("b")).findFirst().orElseThrow();
        assertNull(only.best());
        assertEquals(0, only.first());
        assertEquals(only.sheets(), only.pages());
        assertEquals(only.sheets().get(1), only.sheet(only.sheets().get(1)));
        photo("c", "sans-shader_3-sujet.png");
        assertNull(Album.read(photos).stream().filter(o -> o.id().equals("c")).findFirst().orElseThrow().sheet(null));
    }

    @Test
    void theSmallPictureIsMadeOnceAndKeepsItsShape() throws IOException {
        BufferedImage big = new BufferedImage(3840, 2160, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 2160; y++) for (int x = 0; x < 1920; x++) big.setRGB(x, y, 0xFFFF0000);
        Path from = photos.resolve("grande.png"), small = photos.resolve("apercus/petite.jpg");
        ImageIO.write(big, "png", from.toFile());
        BufferedImage made = Album.small(small, from);
        assertEquals(960, made.getWidth());
        assertEquals(540, made.getHeight());
        assertEquals(0xFFFF0000, made.getRGB(100, 100));
        assertEquals(0, made.getRGB(900, 100));
        // Un fichier JPEG n'a pas de transparence : le vide prend la couleur du menu.
        Files.delete(from);
        BufferedImage again = Album.small(small, from);
        assertEquals(960, again.getWidth());
        assertTrue((again.getRGB(900, 100) & 255) < 60 && again.getRGB(900, 100) >>> 24 == 255);
        assertNull(Album.small(photos.resolve("apercus/autre.jpg"), null));
        // Une photo debout tient aussi dans le cadre.
        assertArrayEquals(new int[] {540, 960}, Pixels.within(2160, 3840, 960, 960));
        assertArrayEquals(new int[] {300, 200}, Pixels.within(300, 200, 960, 960));
    }

    @Test
    void shrinkingAveragesWithoutTheColorOfEmptyPixels() {
        int[] four = {0xFF000000, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF};
        assertArrayEquals(new int[] {0xFF808080}, Pixels.shrink(four, 2, 2, 1, 1));
        int[] edge = {0xFFFF0000, 0x0000FF00, 0xFFFF0000, 0x0000FF00};
        assertArrayEquals(new int[] {0x80FF0000}, Pixels.shrink(edge, 2, 2, 1, 1));
        assertArrayEquals(new int[] {0xFF0000FF, 0xFF7F0080}, new int[] {Pixels.over(new int[] {0}, 0x0000FF)[0], Pixels.over(new int[] {0x7FFF0000}, 0x0000FF)[0]});
    }

    @Test
    void theCoverOfASeriesPrefersAShader() {
        PhotoScene s = new PhotoScene();
        s.add(new Figure()).role = "player:Moi";
        PhotoSettings o = new PhotoSettings();
        Shoot cover = Shoot.cover(Shoot.plan(o, s, List.of(PhotoSettings.PLAIN, "Complementary.zip"), Figure::title));
        assertEquals("Complementary.zip", cover.look());
        assertEquals(Shoot.Kind.WHOLE, cover.kind());
        o.whole = o.empty = o.each = false;
        assertEquals(Shoot.Kind.GROUP, Shoot.cover(Shoot.plan(o, s, List.of(PhotoSettings.PLAIN), Figure::title)).kind());
        assertNull(Shoot.cover(Shoot.clip(o, s, List.of(PhotoSettings.PLAIN), "clip")));
    }
}
