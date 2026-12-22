package io.github.yanney.photostudio.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un modèle fait dans Blockbench : son projet ({@code .bbmodel}) ou un modèle Bedrock ({@code .geo.json}).
 * Tout est en pixels, seize par bloc, avec le sol à y = 0 et l'avant vers le nord.
 */
public final class Sculpt {
    public record Corner(float x, float y, float z, float u, float v) {}

    /** Une face à quatre coins ; un triangle répète son dernier coin. */
    public record Face(int texture, Corner[] corners, Vector3f normal) {}

    /** Une image du modèle : dans le fichier lui-même, ou à côté. */
    public record Image(String name, byte[] png) {}

    /** Un os. Les faces sont à leur place quand rien n'est tourné. */
    public static final class Bone {
        /** Chemin depuis la racine, comme pour les membres d'un mob. Vide pour ce qui n'est dans aucun os. */
        public final String key;
        public final Vector3f pivot;
        /** En radians, dans l'ordre de Minecraft. */
        public final Vector3f rotation;
        public final List<Face> faces = new ArrayList<>();
        public final List<Bone> children = new ArrayList<>();
        /** Le milieu du plus gros volume : c'est là qu'on l'attrape. */
        public Vector3f grip;
        private float biggest = -1;

        Bone(String key, Vector3f pivot, Vector3f degrees) {
            this.key = key;
            this.pivot = pivot;
            rotation = degrees.mul((float) Math.PI / 180, new Vector3f());
        }

        public boolean solid() {
            return !faces.isEmpty() || children.stream().anyMatch(Bone::solid);
        }

        private void volume(Vector3f from, Vector3f to) {
            Vector3f size = to.sub(from, new Vector3f()).absolute();
            float s = size.x * size.y + size.y * size.z + size.x * size.z;
            if (s <= biggest) return;
            biggest = s;
            grip = from.add(to, new Vector3f()).mul(.5f);
        }
    }

    private static final String[] SIDES = {"north", "south", "east", "west", "up", "down"};
    /** Un fichier abîmé pourrait emboîter des os sans fin. */
    private static final int DEEP = 64;

    public final List<Bone> roots = new ArrayList<>();
    public final List<Image> images = new ArrayList<>();
    /** Comment tenir l'objet, réglé dans Blockbench : {@code thirdperson_righthand}, {@code head}… → rotation en degrés, déplacement, taille. */
    public final Map<String, float[]> display = new HashMap<>();
    /** Vrai pour un bloc ou un objet Java, fait pour entrer dans un seul bloc. */
    public boolean javaItem;
    public final Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
    private final Map<String, Integer> names = new HashMap<>();

    private Sculpt() {}

    /** @throws JsonParseException si ce n'est pas un modèle, ou s'il est vide */
    public static Sculpt read(String json) {
        Sculpt s = new Sculpt();
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("elements")) s.blockbench(o);
            else s.bedrock(o);
        } catch (IllegalStateException | ClassCastException | NumberFormatException | IndexOutOfBoundsException | UnsupportedOperationException e) {
            throw new JsonParseException("Modèle illisible", e);
        }
        if (s.roots.stream().noneMatch(Bone::solid)) throw new JsonParseException("Modèle vide");
        for (Bone b : s.roots) s.measure(b, new org.joml.Matrix4f());
        return s;
    }

    private void measure(Bone b, org.joml.Matrix4f in) {
        org.joml.Matrix4f at = new org.joml.Matrix4f(in).translate(b.pivot).rotateZYX(b.rotation.z, b.rotation.y, b.rotation.x).translate(-b.pivot.x, -b.pivot.y, -b.pivot.z);
        for (Face f : b.faces) for (Corner c : f.corners) {
            Vector3f p = at.transformPosition(new Vector3f(c.x, c.y, c.z));
            min.min(p);
            max.max(p);
        }
        for (Bone child : b.children) {
            measure(child, at);
            if (b.grip == null) b.grip = child.grip;
        }
        if (b.grip == null) b.grip = b.pivot;
    }

    // Blockbench

    private void blockbench(JsonObject o) {
        String format = o.has("meta") ? text(o.getAsJsonObject("meta"), "model_format", "") : "";
        float[] size = {16, 16};
        if (o.has("resolution")) size = new float[]{number(o.getAsJsonObject("resolution"), "width", 16), number(o.getAsJsonObject("resolution"), "height", 16)};
        List<float[]> sizes = new ArrayList<>();
        for (JsonElement e : array(o, "textures")) {
            JsonObject t = e.getAsJsonObject();
            String source = text(t, "source", "");
            int comma = source.startsWith("data:") ? source.indexOf(',') : -1;
            byte[] png = null;
            try {
                if (comma > 0) png = Base64.getMimeDecoder().decode(source.substring(comma + 1));
            } catch (IllegalArgumentException ignored) {
                // L'image abîmée sera remplacée par celle qui est à côté du fichier, ou par du blanc.
            }
            images.add(new Image(text(t, "name", ""), png));
            // Seul le format libre donne à chaque image sa propre échelle.
            float w = number(t, "uv_width", 0), h = number(t, "uv_height", 0);
            sizes.add(format.equals("free") && w > 0 && h > 0 ? new float[]{w, h} : size);
        }
        javaItem = format.equals("java_block");
        if (javaItem && o.has("display") && o.get("display").isJsonObject()) o.getAsJsonObject("display").entrySet().forEach(e -> {
            if (!e.getValue().isJsonObject()) return;
            JsonObject d = e.getValue().getAsJsonObject();
            Vector3f turn = vector(d, "rotation"), move = vector(d, "translation"), scale = d.has("scale") ? vector(d, "scale") : new Vector3f(1);
            display.put(e.getKey(), new float[]{turn.x, turn.y, turn.z, move.x, move.y, move.z, scale.x, scale.y, scale.z});
        });
        // Les blocs et objets Java sont posés entre 0 et 16, les autres formats autour de zéro.
        Vector3f shift = javaItem ? new Vector3f(-8, 0, -8) : new Vector3f();
        Map<String, JsonObject> elements = new LinkedHashMap<>(), groups = new HashMap<>();
        int n = 0;
        for (JsonElement e : array(o, "elements")) elements.put(text(e.getAsJsonObject(), "uuid", "#" + n++), e.getAsJsonObject());
        // Depuis Blockbench 5, l'arbre ne contient que des numéros et les os sont rangés à part.
        for (JsonElement e : array(o, "groups")) groups.put(text(e.getAsJsonObject(), "uuid", ""), e.getAsJsonObject());

        Bone loose = new Bone("", new Vector3f(), new Vector3f());
        Reading r = new Reading(elements, groups, sizes, size, shift);
        for (JsonElement e : array(o, "outliner")) branch(r, e, loose, roots, 0);
        for (JsonObject e : elements.values()) element(r, e, loose);
        if (loose.solid()) roots.add(loose);
    }

    private record Reading(Map<String, JsonObject> elements, Map<String, JsonObject> groups, List<float[]> sizes, float[] size, Vector3f shift) {}

    private void branch(Reading r, JsonElement e, Bone in, List<Bone> to, int deep) {
        if (deep > DEEP) return;
        if (!e.isJsonObject()) {
            JsonObject found = r.elements.remove(e.getAsString());
            if (found != null) element(r, found, in);
            return;
        }
        JsonObject node = e.getAsJsonObject(), own = r.groups.getOrDefault(text(node, "uuid", ""), node);
        Bone b = bone(in.key, text(own, "name", "os"), vector(own, "origin").add(r.shift), vector(own, "rotation"));
        for (JsonElement child : array(node, "children")) branch(r, child, b, b.children, deep + 1);
        // Un os masqué ne cache rien : dans Blockbench, chaque volume a sa propre case.
        to.add(b);
    }

    private Bone bone(String path, String name, Vector3f pivot, Vector3f degrees) {
        String key = path.isEmpty() ? name.replace('/', '-') : path + "/" + name.replace('/', '-');
        int same = names.merge(key, 1, Integer::sum);
        return new Bone(same == 1 ? key : key + " " + same, pivot, degrees);
    }

    private void element(Reading r, JsonObject e, Bone to) {
        if (!flag(e, "visibility", true)) return;
        switch (text(e, "type", "cube")) {
            case "cube" -> cube(r, e, to);
            case "mesh" -> mesh(r, e, to);
            default -> {}
        }
    }

    private static float[] size(Reading r, int texture) {
        return texture >= 0 && texture < r.sizes.size() ? r.sizes.get(texture) : r.size;
    }

    private void cube(Reading r, JsonObject e, Bone to) {
        float more = number(e, "inflate", 0);
        Vector3f from = vector(e, "from").add(r.shift).sub(more, more, more), upTo = vector(e, "to").add(r.shift).add(more, more, more);
        Quaternionf turn = turn(vector(e, "rotation"));
        Vector3f origin = vector(e, "origin").add(r.shift);
        JsonObject faces = e.getAsJsonObject("faces");
        for (String side : SIDES) {
            if (faces == null || !faces.has(side)) continue;
            JsonObject f = faces.getAsJsonObject(side);
            // Une face sans image n'est pas dessinée ; sans numéro du tout, elle attend encore d'être peinte.
            if (f.has("texture") && f.get("texture").isJsonNull()) continue;
            int texture = (int) number(f, "texture", -1);
            JsonArray uv = f.getAsJsonArray("uv");
            float[] at = {uv.get(0).getAsFloat(), uv.get(1).getAsFloat(), uv.get(2).getAsFloat(), uv.get(3).getAsFloat()};
            side(to, side, from, upTo, turn, origin, texture, at, (int) number(f, "rotation", 0), size(r, texture));
        }
        to.volume(place(from, turn, origin), place(upTo, turn, origin));
    }

    private void mesh(Reading r, JsonObject e, Bone to) {
        Quaternionf turn = turn(vector(e, "rotation"));
        Vector3f origin = vector(e, "origin").add(r.shift), low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
        Map<String, Vector3f> points = new HashMap<>();
        e.getAsJsonObject("vertices").entrySet().forEach(v -> {
            Vector3f p = turn.transform(vector(v.getValue().getAsJsonArray())).add(origin);
            points.put(v.getKey(), p);
            low.min(p);
            high.max(p);
        });
        e.getAsJsonObject("faces").entrySet().forEach(entry -> {
            JsonObject f = entry.getValue().getAsJsonObject();
            if (f.has("texture") && f.get("texture").isJsonNull()) return;
            List<String> keys = new ArrayList<>();
            for (JsonElement v : array(f, "vertices")) if (points.containsKey(v.getAsString())) keys.add(v.getAsString());
            // Deux points font une arête : rien à dessiner.
            if (keys.size() < 3 || keys.size() > 4) return;
            Vector3f a = points.get(keys.get(0)), normal = points.get(keys.get(1)).sub(a, new Vector3f()).cross(points.get(keys.get(2)).sub(a, new Vector3f()));
            if (normal.lengthSquared() < 1e-12f) normal.set(0, 1, 0);
            normal.normalize();
            if (keys.size() == 4) keys.sort(around(points, keys, normal));
            else keys.add(keys.get(2));
            int texture = (int) number(f, "texture", -1);
            float[] size = size(r, texture);
            JsonObject uv = f.getAsJsonObject("uv");
            Corner[] corners = new Corner[4];
            for (int i = 0; i < 4; i++) {
                Vector3f p = points.get(keys.get(i));
                JsonArray at = uv != null && uv.has(keys.get(i)) ? uv.getAsJsonArray(keys.get(i)) : null;
                corners[i] = new Corner(p.x, p.y, p.z, at == null ? 0 : at.get(0).getAsFloat() / size[0], at == null ? 0 : at.get(1).getAsFloat() / size[1]);
            }
            to.faces.add(new Face(texture, corners, normal));
        });
        if (!points.isEmpty()) to.volume(low, high);
    }

    /** Blockbench ne range pas les quatre points d'une face dans l'ordre de son contour. */
    private static Comparator<String> around(Map<String, Vector3f> points, List<String> keys, Vector3f normal) {
        Vector3f middle = new Vector3f();
        for (String k : keys) middle.add(points.get(k));
        middle.div(keys.size());
        Vector3f right = points.get(keys.get(0)).sub(middle, new Vector3f()), up = normal.cross(right, new Vector3f());
        Map<String, Double> angles = new HashMap<>();
        for (String k : keys) {
            Vector3f p = points.get(k).sub(middle, new Vector3f());
            angles.put(k, Math.atan2(p.dot(up) * right.length(), p.dot(right) * Math.max(1e-6f, up.length())));
        }
        return Comparator.comparingDouble(angles::get);
    }

    // Bedrock

    private void bedrock(JsonObject o) {
        JsonObject geometry = null;
        float w = 64, h = 64;
        if (o.has("minecraft:geometry")) {
            geometry = o.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            JsonObject about = geometry.getAsJsonObject("description");
            if (about != null) {
                w = number(about, "texture_width", 64);
                h = number(about, "texture_height", 64);
            }
        } else {
            for (String key : o.keySet()) if (key.startsWith("geometry.")) geometry = o.getAsJsonObject(key);
            if (geometry == null) throw new JsonParseException("Ni projet Blockbench, ni modèle Bedrock");
            w = number(geometry, "texturewidth", 64);
            h = number(geometry, "textureheight", 64);
        }
        images.add(new Image("", null));
        Map<String, JsonObject> bones = new LinkedHashMap<>();
        for (JsonElement e : array(geometry, "bones")) bones.put(text(e.getAsJsonObject(), "name", "os"), e.getAsJsonObject());
        for (JsonObject b : bones.values()) if (!bones.containsKey(text(b, "parent", ""))) roots.add(bone(bones, b, "", new float[]{w, h}, 0));
    }

    private Bone bone(Map<String, JsonObject> all, JsonObject o, String path, float[] size, int deep) {
        String name = text(o, "name", "os");
        // Bedrock a la gauche et la droite inversées.
        Vector3f turned = vector(o, "rotation");
        Bone b = bone(path, name, vector(o, "pivot").mul(-1, 1, 1), new Vector3f(-turned.x, -turned.y, turned.z));
        for (JsonElement e : array(o, "cubes")) {
            JsonObject c = e.getAsJsonObject();
            float more = number(c, "inflate", number(o, "inflate", 0));
            Vector3f at = vector(c, "origin"), dim = vector(c, "size");
            Vector3f from = new Vector3f(-at.x - dim.x, at.y, at.z), to = new Vector3f(-at.x, at.y + dim.y, at.z + dim.z);
            Vector3f r = vector(c, "rotation");
            Quaternionf turn = turn(new Vector3f(-r.x, -r.y, r.z));
            Vector3f origin = c.has("pivot") ? vector(c, "pivot").mul(-1, 1, 1) : b.pivot;
            Vector3f low = from.sub(more, more, more, new Vector3f()), high = to.add(more, more, more, new Vector3f());
            JsonElement uv = c.get("uv");
            for (String side : SIDES) {
                float[] where = null;
                if (uv == null) where = new float[4];
                else if (uv.isJsonArray()) where = unfold(side, dim, uv.getAsJsonArray().get(0).getAsFloat(), uv.getAsJsonArray().get(1).getAsFloat(), flag(c, "mirror", flag(o, "mirror", false)));
                else if (uv.getAsJsonObject().has(side)) {
                    JsonObject f = uv.getAsJsonObject().getAsJsonObject(side);
                    JsonArray start = f.getAsJsonArray("uv"), wide = f.getAsJsonArray("uv_size");
                    float u = start.get(0).getAsFloat(), v = start.get(1).getAsFloat(), du = wide.get(0).getAsFloat(), dv = wide.get(1).getAsFloat();
                    where = side.equals("up") || side.equals("down") ? new float[]{u + du, v + dv, u, v} : new float[]{u, v, u + du, v + dv};
                }
                if (where != null) side(b, side, low, high, turn, origin, 0, where, 0, size);
            }
            b.volume(place(low, turn, origin), place(high, turn, origin));
        }
        if (deep < DEEP) for (JsonObject child : all.values()) if (text(child, "parent", "").equals(name) && child != o) b.children.add(bone(all, child, b.key, size, deep + 1));
        return b;
    }

    /** La place d'une face sur l'image dépliée d'un cube, comme pour les mobs du jeu. */
    static float[] unfold(String side, Vector3f size, float u, float v, boolean mirror) {
        float w = (float) Math.floor(size.x), h = (float) Math.floor(size.y), d = (float) Math.floor(size.z);
        if (mirror) side = side.equals("east") ? "west" : side.equals("west") ? "east" : side;
        float[] f = switch (side) {
            case "east" -> new float[]{0, d, d, h};
            case "west" -> new float[]{d + w, d, d, h};
            case "up" -> new float[]{d + w, d, -w, -d};
            case "down" -> new float[]{d + w * 2, 0, -w, d};
            case "south" -> new float[]{d * 2 + w, d, w, h};
            default -> new float[]{d, d, w, h};
        };
        if (mirror) {
            f[0] += f[2];
            f[2] = -f[2];
        }
        return new float[]{u + f[0], v + f[1], u + f[0] + f[2], v + f[1] + f[3]};
    }

    // Commun

    /** @param uv coin haut gauche puis coin bas droit, vus de l'extérieur */
    private static void side(Bone to, String side, Vector3f a, Vector3f b, Quaternionf turn, Vector3f origin, int texture, float[] uv, int rotation, float[] size) {
        // Haut gauche, bas gauche, bas droite, haut droite, vus de l'extérieur.
        float[][] p = switch (side) {
            case "north" -> new float[][]{{b.x, b.y, a.z}, {b.x, a.y, a.z}, {a.x, a.y, a.z}, {a.x, b.y, a.z}};
            case "south" -> new float[][]{{a.x, b.y, b.z}, {a.x, a.y, b.z}, {b.x, a.y, b.z}, {b.x, b.y, b.z}};
            case "east" -> new float[][]{{b.x, b.y, b.z}, {b.x, a.y, b.z}, {b.x, a.y, a.z}, {b.x, b.y, a.z}};
            case "west" -> new float[][]{{a.x, b.y, a.z}, {a.x, a.y, a.z}, {a.x, a.y, b.z}, {a.x, b.y, b.z}};
            case "up" -> new float[][]{{a.x, b.y, a.z}, {a.x, b.y, b.z}, {b.x, b.y, b.z}, {b.x, b.y, a.z}};
            default -> new float[][]{{a.x, a.y, b.z}, {a.x, a.y, a.z}, {b.x, a.y, a.z}, {b.x, a.y, b.z}};
        };
        Vector3f normal = switch (side) {
            case "north" -> new Vector3f(0, 0, -1);
            case "south" -> new Vector3f(0, 0, 1);
            case "east" -> new Vector3f(1, 0, 0);
            case "west" -> new Vector3f(-1, 0, 0);
            case "up" -> new Vector3f(0, 1, 0);
            default -> new Vector3f(0, -1, 0);
        };
        Corner[] corners = new Corner[4];
        for (int i = 0; i < 4; i++) {
            Vector3f at = place(new Vector3f(p[i]), turn, origin);
            int j = Math.floorMod(i + rotation / 90, 4);
            corners[i] = new Corner(at.x, at.y, at.z, (j < 2 ? uv[0] : uv[2]) / size[0], (j == 0 || j == 3 ? uv[1] : uv[3]) / size[1]);
        }
        to.faces.add(new Face(texture, corners, turn.transform(normal)));
    }

    private static Vector3f place(Vector3f p, Quaternionf turn, Vector3f origin) {
        return turn.transform(p.sub(origin, new Vector3f())).add(origin);
    }

    private static Quaternionf turn(Vector3f degrees) {
        return new Quaternionf().rotationZYX((float) Math.toRadians(degrees.z), (float) Math.toRadians(degrees.y), (float) Math.toRadians(degrees.x));
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static Vector3f vector(JsonObject o, String key) {
        return vector(array(o, key));
    }

    private static Vector3f vector(JsonArray a) {
        return a.size() < 3 ? new Vector3f() : new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static float number(JsonObject o, String key, float otherwise) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsFloat() : otherwise;
    }

    private static String text(JsonObject o, String key, String otherwise) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : otherwise;
    }

    private static boolean flag(JsonObject o, String key, boolean otherwise) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : otherwise;
    }
}
