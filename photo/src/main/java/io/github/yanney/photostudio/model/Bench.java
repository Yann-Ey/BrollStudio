package io.github.yanney.photostudio.model;

import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Une scène au format de Blockbench : des formes, leurs images, des lampes et des cadrages.
 * Les lampes et les cadrages sont ceux de l'extension Lightflow, que Blockbench ignore si elle est absente.
 * Tout est donné en blocs du monde ; le fichier compte en seizièmes de bloc autour du centre.
 */
public final class Bench {
    private static final float UNIT = 16;
    /** Deux couches posées au même endroit, comme des yeux lumineux, se battraient pour le même pixel. */
    private static final float LAYER = .02f;

    /** Une image. @param glow elle brille toute seule */
    public record Skin(String name, int width, int height, byte[] png, boolean glow) {}

    /** Un coin de face : sa place, puis sa place dans l'image, de 0 à 1. */
    public record Corner(float x, float y, float z, float u, float v) {}

    private record Mesh(String name, int skin, List<Corner[]> faces) {}

    private record Lamp(String name, boolean sun, float[] at, float[] target, int color, float power, float reach) {}

    private record Eye(String name, PhotoScene.Shot shot) {}

    private final double cx, cy, cz;
    private final int width, height;
    private final List<Skin> skins = new ArrayList<>();
    private final Map<String, List<Mesh>> groups = new LinkedHashMap<>();
    private final List<Lamp> lamps = new ArrayList<>();
    private final List<Eye> eyes = new ArrayList<>();

    /** @param width taille de la photo, comme {@code height} */
    public Bench(double cx, double cy, double cz, int width, int height) {
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.width = width;
        this.height = height;
    }

    /** @return son numéro, à donner à {@link #mesh} */
    public int skin(Skin s) {
        skins.add(s);
        return skins.size() - 1;
    }

    /** @param faces des faces de trois ou quatre coins, déjà comptées depuis le centre, en blocs */
    public void mesh(String group, String name, int skin, List<Corner[]> faces) {
        if (!faces.isEmpty()) groups.computeIfAbsent(group, k -> new ArrayList<>()).add(new Mesh(name, skin, faces));
    }

    /** @param dx direction vers le soleil */
    public void sun(String name, float dx, float dy, float dz, int color, float power) {
        float far = 10 * UNIT;
        lamps.add(new Lamp(name, true, new float[] {dx * far, dy * far, dz * far}, new float[3], color, power, 0));
    }

    /** @param reach portée en blocs */
    public void lamp(String name, double x, double y, double z, int color, float power, float reach) {
        lamps.add(new Lamp(name, false, new float[] {(float) (x - cx) * UNIT, (float) (y - cy) * UNIT, (float) (z - cz) * UNIT}, null, color, power, reach * UNIT));
    }

    public void eye(String name, PhotoScene.Shot shot) {
        eyes.add(new Eye(name, shot.copy()));
    }

    /**
     * Enlève les faces dessinées deux fois, une par côté, et écarte à peine celles qui se superposent.
     *
     * @param seen ce qui est déjà pris, à garder pour tout un personnage
     * @param twice vrai si une même place avec la même image est un doublon
     */
    public static List<Corner[]> settle(List<Corner[]> faces, Map<String, Integer> seen, boolean twice) {
        List<Corner[]> kept = new ArrayList<>(faces.size());
        Map<String, Integer> mine = new HashMap<>();
        for (Corner[] f : faces) {
            Corner[] c = clean(f);
            if (c == null) continue;
            String place = key(c, false);
            if (twice && mine.putIfAbsent(key(c, true), 1) != null) continue;
            int layer = seen.merge(place, 1, Integer::sum) - 1;
            kept.add(layer == 0 ? c : pushed(c, layer * LAYER / UNIT));
        }
        return kept;
    }

    /** Une face dont deux coins se touchent devient un triangle. @return {@code null} si elle est plate */
    static Corner[] clean(Corner[] f) {
        List<Corner> kept = new ArrayList<>(4);
        for (Corner c : f) if (kept.stream().noneMatch(o -> near(o, c))) kept.add(c);
        if (kept.size() < 3) return null;
        Corner[] c = kept.toArray(Corner[]::new);
        float[] n = normal(c);
        return n[0] * n[0] + n[1] * n[1] + n[2] * n[2] < 1e-12f ? null : c;
    }

    private static boolean near(Corner a, Corner b) {
        return Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z) < 1e-5f;
    }

    /** Pas forcément de longueur 1. Les diagonales marchent aussi pour une face un peu tordue. */
    public static float[] normal(Corner[] c) {
        Corner d = c.length > 3 ? c[3] : c[0];
        float ax = c[2].x - c[0].x, ay = c[2].y - c[0].y, az = c[2].z - c[0].z, bx = d.x - c[1].x, by = d.y - c[1].y, bz = d.z - c[1].z;
        return new float[] {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    private static Corner[] pushed(Corner[] c, float by) {
        float[] n = normal(c);
        float s = by / (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        Corner[] out = new Corner[c.length];
        for (int i = 0; i < c.length; i++) out[i] = new Corner(c[i].x + n[0] * s, c[i].y + n[1] * s, c[i].z + n[2] * s, c[i].u, c[i].v);
        return out;
    }

    private static String key(Corner[] face, boolean image) {
        String[] all = new String[face.length];
        for (int i = 0; i < face.length; i++) {
            Corner c = face[i];
            all[i] = Math.round(c.x * 2000) + "," + Math.round(c.y * 2000) + "," + Math.round(c.z * 2000);
        }
        Arrays.sort(all);
        if (!image) return String.join(";", all);
        // Le dos d'une plante montre la même zone de l'image, mais ses coins peuvent y être échangés.
        float u0 = 9, v0 = 9, u1 = -9, v1 = -9;
        for (Corner c : face) {
            u0 = Math.min(u0, c.u);
            v0 = Math.min(v0, c.v);
            u1 = Math.max(u1, c.u);
            v1 = Math.max(v1, c.v);
        }
        return String.join(";", all) + "|" + Math.round(u0 * 8192) + "," + Math.round(v0 * 8192) + "," + Math.round(u1 * 8192) + "," + Math.round(v1 * 8192);
    }

    // Écrire

    /** @param name nom du projet dans Blockbench */
    public void write(Writer to, String name) throws IOException {
        JsonWriter j = new JsonWriter(to);
        j.beginObject();
        j.name("meta").beginObject().name("format_version").value("4.10").name("model_format").value("free").name("box_uv").value(false).endObject();
        j.name("name").value(name);
        if (!eyes.isEmpty()) j.name("studio_render_camera_presets_json").value(cameras());
        j.name("resolution").beginObject().name("width").value(16).name("height").value(16).endObject();
        Map<Object, String> ids = new java.util.IdentityHashMap<>();
        j.name("elements").beginArray();
        for (var g : groups.entrySet()) for (Mesh m : g.getValue()) mesh(j, m, id(ids, m, g.getKey() + "/" + m.name + "/" + m.skin));
        for (int i = 0; i < lamps.size(); i++) lamp(j, lamps.get(i), id(ids, lamps.get(i), "lampe" + i));
        j.endArray();
        j.name("outliner").beginArray();
        for (var g : groups.entrySet()) {
            j.beginObject().name("name").value(g.getKey()).name("origin").beginArray().value(0).value(0).value(0).endArray();
            j.name("uuid").value(uuid("groupe/" + g.getKey())).name("export").value(true).name("isOpen").value(false).name("visibility").value(true);
            j.name("children").beginArray();
            for (Mesh m : g.getValue()) j.value(ids.get(m));
            j.endArray().endObject();
        }
        for (Lamp l : lamps) j.value(ids.get(l));
        j.endArray();
        j.name("textures").beginArray();
        for (int i = 0; i < skins.size(); i++) {
            Skin s = skins.get(i);
            j.beginObject().name("name").value(s.name + ".png").name("id").value(Integer.toString(i));
            j.name("width").value(s.width).name("height").value(s.height).name("uv_width").value(s.width).name("uv_height").value(s.height);
            j.name("render_mode").value(s.glow ? "emissive" : "default").name("render_sides").value("double").name("wrap_mode").value("limited");
            j.name("visible").value(true).name("internal").value(true).name("saved").value(false).name("uuid").value(uuid("image/" + i + s.name));
            j.name("source").value("data:image/png;base64," + Base64.getEncoder().encodeToString(s.png)).endObject();
        }
        j.endArray();
        j.endObject();
        j.flush();
    }

    private static String id(Map<Object, String> ids, Object o, String seed) {
        String id = uuid(seed + "#" + ids.size());
        ids.put(o, id);
        return id;
    }

    private static String uuid(String seed) {
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static double round(double v) {
        return Math.round(v * 10000) / 10000d;
    }

    private void mesh(JsonWriter j, Mesh m, String id) throws IOException {
        Skin s = skins.get(m.skin);
        j.beginObject().name("name").value(m.name).name("type").value("mesh").name("uuid").value(id);
        j.name("color").value(0).name("shading").value("flat").name("export").value(true).name("visibility").value(true).name("locked").value(false);
        array(j.name("origin"), 0, 0, 0);
        array(j.name("rotation"), 0, 0, 0);
        Map<String, String> points = new HashMap<>();
        List<Corner> order = new ArrayList<>();
        List<String[]> names = new ArrayList<>();
        for (Corner[] f : m.faces) {
            String[] n = new String[f.length];
            for (int i = 0; i < f.length; i++) {
                Corner c = f[i];
                n[i] = points.computeIfAbsent(round(c.x * UNIT) + "," + round(c.y * UNIT) + "," + round(c.z * UNIT), k -> {
                    order.add(c);
                    return "v" + Integer.toString(order.size(), 36);
                });
            }
            names.add(n);
        }
        j.name("vertices").beginObject();
        for (int i = 0; i < order.size(); i++) {
            Corner c = order.get(i);
            array(j.name("v" + Integer.toString(i + 1, 36)), c.x * UNIT, c.y * UNIT, c.z * UNIT);
        }
        j.endObject();
        j.name("faces").beginObject();
        for (int i = 0; i < names.size(); i++) {
            String[] n = names.get(i);
            Corner[] f = m.faces.get(i);
            j.name("f" + Integer.toString(i, 36)).beginObject().name("uv").beginObject();
            for (int k = 0; k < n.length; k++) array(j.name(n[k]), f[k].u * s.width, f[k].v * s.height);
            j.endObject().name("vertices").beginArray();
            for (String v : n) j.value(v);
            j.endArray().name("texture").value(m.skin).endObject();
        }
        j.endObject().endObject();
    }

    private static void lamp(JsonWriter j, Lamp l, String id) throws IOException {
        j.beginObject().name("name").value(l.name).name("type").value("light").name("uuid").value(id).name("light_type").value(l.sun ? "directional" : "point");
        array(j.name("position"), l.at);
        array(j.name("rotation"), 0, 0, 0);
        j.name("aim_target_enabled").value(l.sun);
        if (l.sun) array(j.name("aim_target"), l.target);
        int r = l.color >> 16 & 255, g = l.color >> 8 & 255, b = l.color & 255;
        array(j.name("color"), r, g, b);
        array(j.name("render_color"), r, g, b);
        j.name("intensity").value(l.power).name("render_intensity").value(l.power).name("visibility").value(true).name("export").value(true);
        if (!l.sun) j.name("distance").value(l.reach);
        j.name("has_shadow").value(l.sun);
        if (l.sun) j.name("shadow_resolution").value(4096).name("shadow_scene_fit").value(true);
        j.endObject();
    }

    private String cameras() throws IOException {
        StringWriter text = new StringWriter();
        JsonWriter j = new JsonWriter(text);
        j.beginObject().name("version").value(2).name("presets").beginArray();
        for (int i = 0; i < eyes.size(); i++) {
            PhotoScene.Shot s = eyes.get(i).shot;
            float px = (float) (s.x - cx) * UNIT, py = (float) (s.y - cy) * UNIT, pz = (float) (s.z - cz) * UNIT;
            var turn = s.turn();
            var ahead = turn.transform(new org.joml.Vector3f(0, 0, -5 * UNIT));
            j.beginObject().name("id").value(uuid("vue" + i)).name("name").value(eyes.get(i).name).name("schema").value(2);
            j.name("camera").beginObject().name("projection").value("perspective");
            array(j.name("position"), px, py, pz);
            array(j.name("quaternion"), turn.x, turn.y, turn.z, turn.w);
            array(j.name("up"), 0, 1, 0);
            array(j.name("target"), px + ahead.x, py + ahead.y, pz + ahead.z);
            // Une caméra penchée sur le côté se redresserait en suivant sa cible.
            j.name("controls_unlinked").value(s.roll != 0).name("near").value(1).name("far").value(20000);
            j.name("reference_aspect").value(width / (double) height).name("fov").value(s.fov).name("zoom").value(1).endObject();
            j.name("frame").beginObject().name("x").value(0).name("y").value(0).name("width").value(1).name("height").value(1).name("reference_aspect").value(width / (double) height).endObject();
            j.name("output").beginObject().name("resolution_preset").value("custom");
            array(j.name("resolution"), width, height);
            j.name("output_scale").value(1).name("capture_area").value("frame").name("match_frame_ratio").value(true).endObject().endObject();
        }
        j.endArray().endObject();
        j.flush();
        return text.toString();
    }

    private static void array(JsonWriter j, float... all) throws IOException {
        j.beginArray();
        for (float v : all) j.value(round(v));
        j.endArray();
    }
}
