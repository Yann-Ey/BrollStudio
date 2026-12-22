package io.github.yanney.photostudio.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchTest {
    private static Bench.Corner[] square(float y) {
        return new Bench.Corner[] {new Bench.Corner(0, y, 0, 0, 0), new Bench.Corner(0, y, 1, 0, 1), new Bench.Corner(1, y, 1, 1, 1), new Bench.Corner(1, y, 0, 1, 0)};
    }

    private static Bench.Corner[] reversed(Bench.Corner[] c) {
        return new Bench.Corner[] {c[3], c[2], c[1], c[0]};
    }

    private static JsonObject written(Bench b) throws IOException {
        StringWriter to = new StringWriter();
        b.write(to, "essai");
        return JsonParser.parseString(to.toString()).getAsJsonObject();
    }

    @Test
    void theNormalPointsOutOfTheVisibleSide() {
        assertTrue(Bench.normal(square(0))[1] > 0);
        assertTrue(Bench.normal(reversed(square(0)))[1] < 0);
    }

    @Test
    void theBackOfAPlantIsDroppedAndEyesAreLiftedOffTheFace() {
        List<Bench.Corner[]> faces = List.of(square(0), reversed(square(0)));
        assertEquals(1, Bench.settle(faces, new HashMap<>(), true).size());
        var seen = new HashMap<String, Integer>();
        Bench.settle(List.<Bench.Corner[]>of(square(0)), seen, false);
        List<Bench.Corner[]> above = Bench.settle(List.<Bench.Corner[]>of(square(0)), seen, false);
        assertEquals(.02f / 16, above.getFirst()[0].y(), 1e-6);
    }

    @Test
    void aFlatFaceDisappearsAndAPinchedOneBecomesATriangle() {
        Bench.Corner[] c = square(0);
        assertEquals(3, Bench.clean(new Bench.Corner[] {c[0], c[1], c[2], c[2]}).length);
        assertEquals(0, Bench.settle(List.<Bench.Corner[]>of(new Bench.Corner[] {c[0], c[1], c[1], c[0]}), new HashMap<>(), true).size());
    }

    @Test
    void aMeshSharesItsPointsAndCountsInSixteenths() throws IOException {
        Bench b = new Bench(0, 0, 0, 1920, 1080);
        int skin = b.skin(new Bench.Skin("terre", 32, 16, new byte[] {1}, false));
        Bench.Corner[] side = {new Bench.Corner(0, 0, 1, 0, 0), new Bench.Corner(0, -1, 1, 0, 1), new Bench.Corner(1, -1, 1, 1, 1), new Bench.Corner(1, 0, 1, 1, 0)};
        List<Bench.Corner[]> faces = new ArrayList<>(List.of(square(0), side));
        b.mesh("Décor", "dirt", skin, faces);
        JsonObject o = written(b);
        JsonObject mesh = o.getAsJsonArray("elements").get(0).getAsJsonObject();
        assertEquals(6, mesh.getAsJsonObject("vertices").size());
        JsonObject face = mesh.getAsJsonObject("faces").getAsJsonObject("f0");
        String third = face.getAsJsonArray("vertices").get(2).getAsString();
        JsonArray at = mesh.getAsJsonObject("vertices").getAsJsonArray(third), uv = face.getAsJsonObject("uv").getAsJsonArray(third);
        assertEquals("[16.0,0.0,16.0]", at.toString());
        assertEquals("[32.0,16.0]", uv.toString());
        assertEquals(mesh.get("uuid"), o.getAsJsonArray("outliner").get(0).getAsJsonObject().getAsJsonArray("children").get(0));
    }

    @Test
    void lampsAreMeasuredFromTheCentre() throws IOException {
        Bench b = new Bench(100, 64, -20, 1920, 1080);
        b.lamp("Torche", 101, 65, -20, 0xFF8040, 1, 14);
        b.sun("Soleil", 0, 1, 0, 0xFFFFFF, 1);
        JsonArray all = written(b).getAsJsonArray("elements");
        JsonObject torch = all.get(0).getAsJsonObject(), sun = all.get(1).getAsJsonObject();
        assertEquals("[16.0,16.0,0.0]", torch.get("position").toString());
        assertEquals("[255.0,128.0,64.0]", torch.get("color").toString());
        assertEquals("point", torch.get("light_type").getAsString());
        assertEquals("directional", sun.get("light_type").getAsString());
        assertNotEquals(torch.get("uuid"), sun.get("uuid"));
    }

    @Test
    void theCameraLooksWhereThePhotoLooks() throws IOException {
        Bench b = new Bench(0, 0, 0, 3840, 2160);
        PhotoScene.Shot s = new PhotoScene.Shot();
        s.x = 1;
        s.yaw = 90;
        s.fov = 40;
        b.eye("Photo", s);
        JsonObject preset = JsonParser.parseString(written(b).get("studio_render_camera_presets_json").getAsString()).getAsJsonObject().getAsJsonArray("presets").get(0).getAsJsonObject();
        JsonObject camera = preset.getAsJsonObject("camera");
        JsonArray q = camera.getAsJsonArray("quaternion");
        Vector3f ahead = new Quaternionf(q.get(0).getAsFloat(), q.get(1).getAsFloat(), q.get(2).getAsFloat(), q.get(3).getAsFloat()).transform(new Vector3f(0, 0, -1));
        // Dans Minecraft, 90 degrés regarde vers l'ouest.
        assertEquals(-1, ahead.x, 1e-3);
        assertEquals(40, camera.get("fov").getAsFloat());
        assertEquals("[3840.0,2160.0]", preset.getAsJsonObject("output").get("resolution").toString());
    }

    @Test
    void aMosaicKeepsEachPieceWithItsColour() {
        int[] big = new int[64 * 64];
        for (int i = 0; i < big.length; i++) big[i] = 0xFF000000 | i;
        Mosaic.Piece grass = new Mosaic.Piece(16, 32, 16, 16, -1), dyed = new Mosaic.Piece(16, 32, 16, 16, 0xFFFF0000), small = new Mosaic.Piece(3, 5, 2, 1, -1);
        Mosaic m = new Mosaic(List.of(small, grass, dyed, grass), (x, y) -> big[y * 64 + x]);
        for (Mosaic.Piece p : List.of(grass, small)) {
            int[] at = m.place(p);
            for (int y = 0; y < p.h(); y++) for (int x = 0; x < p.w(); x++) assertEquals(big[(p.y() + y) * 64 + p.x() + x], m.pixels[(at[1] + y) * m.width + at[0] + x]);
        }
        int[] at = m.place(dyed);
        assertEquals(0, m.pixels[at[1] * m.width + at[0]] & 0xFFFF);
        assertTrue(m.width * m.height <= 64 * 64);
        assertArrayEquals(new int[] {0x80402010, 0x80000010}, new int[] {Mosaic.tinted(0x80402010, -1), Mosaic.tinted(0x80402010, 0xFF0000FF)});
    }

    @Test
    void onlyWhatIsSeeThroughKeepsHalfTransparentPixels() {
        // Un seul pixel à moitié transparent, et Lightflow ne pose plus d'ombre sur tout ce qui porte cette image.
        assertArrayEquals(new int[] {0, 0xFF102030, 0xFF102030}, new int[] {Mosaic.settled(0x01102030, false), Mosaic.settled(0xB4102030, false), Mosaic.settled(0xFF102030, false)});
        assertArrayEquals(new int[] {0, 0xB4102030, 0xFF102030}, new int[] {Mosaic.settled(0x01102030, true), Mosaic.settled(0xB4102030, true), Mosaic.settled(0xFE102030, true)});
    }
}
