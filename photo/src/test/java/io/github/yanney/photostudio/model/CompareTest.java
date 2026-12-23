package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompareTest {
    @TempDir
    Path photos;

    private Album.Photo photo(String folder, String... files) throws IOException {
        Path to = Files.createDirectories(photos.resolve(folder));
        for (String f : files) Files.writeString(to.resolve(f), "");
        return Album.read(photos).stream().filter(p -> p.id().equals(folder)).findFirst().orElseThrow();
    }

    @Test
    void aSeriesBringsOneImagePerVersion() throws IOException {
        Compare c = new Compare();
        Album.Photo series = photo("serie", "x_version-a_1-tout.png", "x_version-a_3-sujet.png", "x_version-b_1-tout.png", "x_version-b_3-sujet.png", "x_calques.psd");
        assertTrue(c.toggle(series, series.whole(), null));
        assertEquals(List.of("x_version-a_1-tout.png", "x_version-b_1-tout.png"), c.cards.stream().map(k -> k.image().getFileName().toString()).toList());
        assertTrue(c.has(series));
        assertEquals(List.of(1, 2), c.cards.stream().map(c::rank).toList());
        // Une seule de ses images, puis plus aucune.
        assertTrue(c.toggle(series, series.whole().getFirst()));
        assertEquals(0, c.rank(c.cards.getFirst()));
        assertEquals(1, c.cards.size());
        assertTrue(c.toggle(series, series.whole(), null));
        assertFalse(c.has(series));
        // Une photo relue depuis reste la même.
        c.toggle(series, series.best());
        assertTrue(c.has(photo("serie", "x_version-c_1-tout.png")));
    }

    @Test
    void aPhotoWithoutImagesShowsItsSmallOne() throws IOException {
        Compare c = new Compare();
        Album.Photo sheet = photo("feuille", "x_calques.psd");
        assertEquals(List.of(), sheet.whole());
        assertTrue(c.toggle(sheet, sheet.whole(), photos.resolve("petite.jpg")));
        assertTrue(c.has(photos.resolve("petite.jpg")));
        // Les personnages détourés un par un ne sont pas des miniatures différentes.
        assertEquals(1, photo("detoures", "x_4-1-moi.png", "x_4-2-pikachu.png").whole().size());
    }

    @Test
    void thereIsRoomForSix() throws IOException {
        Compare c = new Compare();
        String[] many = new String[8];
        for (int i = 0; i < many.length; i++) many[i] = "vue-" + i + "_1-tout.png";
        Album.Photo big = photo("grande", many), other = photo("autre", "a_1-tout.png");
        assertFalse(c.toggle(big, big.whole(), null));
        assertEquals(Compare.MOST, c.cards.size());
        assertFalse(c.toggle(other, other.best()));
        assertFalse(c.has(other));
        c.toggle(big, big.whole().getFirst());
        assertTrue(c.toggle(other, other.whole(), null));
    }

    @Test
    void theVersionsLeaveWithTheirWindow() throws IOException {
        Compare c = new Compare();
        c.cards.add(new Compare.Card(photos.resolve("a.png"), 0, null));
        Album.Photo p = photo("photo", "a_1-tout.png");
        assertTrue(c.toggle(p, p.best()));
        assertEquals(1, c.cards.size());
        c.cards.add(new Compare.Card(photos.resolve("b.png"), 1, null));
        c.forgetVersions();
        assertTrue(c.has(p));
        assertEquals(1, c.cards.size());
    }

    @Test
    void imagesHaveTheSizeOfYouTube() {
        assertArrayEquals(new int[] {360, 203}, Compare.size(16 / 9., Compare.LARGE, 600));
        assertArrayEquals(new int[] {168, 95}, Compare.size(16 / 9., Compare.SMALL, 600));
        // Un Short est en hauteur ; et quand la place manque, l'image rétrécit sans se déformer.
        assertArrayEquals(new int[] {210, 373}, Compare.size(9 / 16., Compare.LARGE, 600));
        assertArrayEquals(new int[] {180, 101}, Compare.size(16 / 9., Compare.LARGE, 180));
    }

    @Test
    void aTryIsSmallAndKeepsTheShapeOfThePhoto() {
        PhotoSettings s = new PhotoSettings();
        assertFalse(s.isDraft());
        for (s.size = 0; s.size < PhotoSettings.SIZES.length; s.size++) {
            PhotoSettings d = s.draft();
            assertTrue(d.isDraft());
            assertEquals(1280, Math.max(d.width(), d.height()));
            assertEquals(s.aspect(), d.aspect(), .001);
            assertTrue(d.versions && d.png && !d.psd);
        }
    }
}
