package io.github.yanney.photostudio.model;

import com.google.gson.JsonParseException;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SculptTest {
    private static final String CUBE = """
            {"type":"cube","uuid":"c","name":"cube","from":[0,0,0],"to":[2,4,6],"origin":[0,0,0],"faces":{
            "north":{"uv":[0,0,8,8],"texture":0},"south":{"uv":[8,0,16,8],"texture":0},"east":{"uv":[0,8,8,16],"texture":null}}}""";

    private static String project(String elements, String rest) {
        return "{\"meta\":{\"model_format\":\"bedrock\"},\"resolution\":{\"width\":16,\"height\":16},\"textures\":[{\"name\":\"a.png\",\"source\":\"data:image/png;base64,AAEC\"}],\"elements\":[" + elements + "]," + rest + "}";
    }

    private static String corners(Sculpt.Face f) {
        return Arrays.stream(f.corners()).map(c -> Math.round(c.x()) + " " + Math.round(c.y()) + " " + Math.round(c.z()) + "@" + c.u() + "," + c.v()).collect(Collectors.joining(" | "));
    }

    @Test
    void aFaceKeepsItsPictureTheRightWayRound() {
        Sculpt s = Sculpt.read(project(CUBE, "\"outliner\":[\"c\"]"));
        Sculpt.Bone b = s.roots.getFirst();
        // Une face à qui on a retiré son image n'est pas dessinée.
        assertEquals(2, b.faces.size());
        assertEquals("2 4 0@0.0,0.0 | 2 0 0@0.0,0.5 | 0 0 0@0.5,0.5 | 0 4 0@0.5,0.0", corners(b.faces.getFirst()));
        assertArrayEquals(new byte[]{0, 1, 2}, s.images.getFirst().png());
    }

    @Test
    void bonesAreNestedAndNamedLikeLimbs() {
        String tree = "{\"name\":\"body\",\"uuid\":\"b\",\"origin\":[0,8,0],\"children\":[{\"name\":\"arm_left\",\"uuid\":\"l\",\"origin\":[1,8,0],\"rotation\":[90,0,0],\"children\":[\"c\"]}]}";
        Sculpt s = Sculpt.read(project(CUBE, "\"outliner\":[" + tree + "]"));
        assertEquals("body", s.roots.getFirst().key);
        Sculpt.Bone arm = s.roots.getFirst().children.getFirst();
        assertEquals("body/arm_left", arm.key);
        assertEquals(Math.PI / 2, arm.rotation.x, 1e-6);
        assertEquals(new Vector3f(1, 2, 3), arm.grip);
    }

    @Test
    void theNewProjectFilesOfBlockbenchFiveAreRead() {
        String s = project(CUBE, "\"groups\":[{\"name\":\"tail\",\"uuid\":\"g\",\"origin\":[0,1,0]}],\"outliner\":[{\"uuid\":\"g\",\"isOpen\":true,\"children\":[\"c\"]}]");
        assertEquals("tail", Sculpt.read(s).roots.getFirst().key);
    }

    @Test
    void whatIsHiddenInBlockbenchStaysHidden() {
        String tree = "{\"name\":\"old\",\"uuid\":\"o\",\"visibility\":false,\"children\":[\"c\",\"d\"]}";
        String hidden = CUBE.replace("\"uuid\":\"c\"", "\"uuid\":\"d\",\"visibility\":false");
        Sculpt s = Sculpt.read(project(CUBE + "," + hidden, "\"outliner\":[" + tree + "]"));
        assertEquals(1, s.roots.size());
        assertEquals(2, s.roots.getFirst().faces.size());
    }

    @Test
    void aMeshFaceIsDrawnAroundItsEdge() {
        // Les quatre points sont donnés en croix, comme Blockbench peut le faire.
        String mesh = """
                {"type":"mesh","uuid":"m","origin":[0,0,0],"vertices":{"a":[0,0,0],"b":[4,4,0],"c":[4,0,0],"d":[0,4,0]},
                "faces":{"f":{"uv":{"a":[0,0],"b":[16,16],"c":[16,0],"d":[0,16]},"vertices":["a","b","c","d"],"texture":0}}}""";
        Sculpt.Corner[] c = Sculpt.read(project(mesh, "\"outliner\":[\"m\"]")).roots.getFirst().faces.getFirst().corners();
        for (int i = 0; i < 4; i++) {
            Sculpt.Corner a = c[i], b = c[(i + 1) % 4];
            assertEquals(4, Math.hypot(a.x() - b.x(), a.y() - b.y()), 1e-4, "un côté du carré, jamais sa diagonale");
        }
    }

    @Test
    void aBedrockModelIsMirroredAndUnfolded() {
        String geo = """
                {"format_version":"1.12.0","minecraft:geometry":[{"description":{"texture_width":32,"texture_height":32},"bones":[
                {"name":"head","pivot":[3,0,0]},{"name":"horn","parent":"head","pivot":[0,0,0],"cubes":[{"origin":[1,0,0],"size":[2,4,6],"uv":[0,0]}]}]}]}""";
        Sculpt s = Sculpt.read(geo);
        assertEquals(-3, s.roots.getFirst().pivot.x);
        Sculpt.Bone horn = s.roots.getFirst().children.getFirst();
        assertEquals("head/horn", horn.key);
        // L'avant est à droite du côté : il commence à la profondeur du cube.
        assertEquals("-1 4 0@0.1875,0.1875 | -1 0 0@0.1875,0.3125 | -3 0 0@0.25,0.3125 | -3 4 0@0.25,0.1875", corners(horn.faces.getFirst()));
    }

    @Test
    void aFileThatIsNotAModelIsRefused() {
        for (String bad : new String[]{"", "[]", "{}", "pas du json", "{\"elements\":[]}", "{\"elements\":[{\"from\":\"x\"}],\"outliner\":[]}"}) {
            assertThrows(JsonParseException.class, () -> Sculpt.read(bad), bad);
        }
    }
}
