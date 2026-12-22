package io.github.yanney.photostudio.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Tout ce qu'il faut pour refaire une photo : les personnages, les caméras, l'heure et la météo. */
public final class PhotoScene {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Une position de caméra. L'angle de vue est vertical, celui de la photo. */
    public static final class Shot {
        public double x, y, z;
        public float yaw, pitch, roll, fov = 50;
        /** Nom donné par le joueur, vide pour « Vue 1 ». */
        public String name = "";

        public Shot copy() {
            Shot s = new Shot();
            s.x = x;
            s.y = y;
            s.z = z;
            s.yaw = yaw;
            s.pitch = pitch;
            s.roll = roll;
            s.fov = fov;
            s.name = name;
            return s;
        }

        /** Le même cadrage, quel que soit son nom. */
        public boolean same(Shot s) {
            return x == s.x && y == s.y && z == s.z && yaw == s.yaw && pitch == s.pitch && roll == s.roll && fov == s.fov;
        }

        public Vec position() {
            return new Vec(x, y, z);
        }

        /** La rotation d'une caméra qui regardait vers le nord. */
        public Quaternionf turn() {
            return new Quaternionf().rotationYXZ((float) Math.toRadians(180 - yaw), (float) Math.toRadians(-pitch), (float) Math.toRadians(roll));
        }

        /** Les quatre coins de l'image à cette distance, puis un point au-dessus du bord haut, comptés depuis l'œil. */
        public Vector3f[] corners(double aspect, float far) {
            Quaternionf turn = turn();
            float h = (float) Math.tan(Math.toRadians(fov) / 2) * far, w = (float) (h * aspect);
            Vector3f[] all = {new Vector3f(-w, h, -far), new Vector3f(w, h, -far), new Vector3f(w, -h, -far), new Vector3f(-w, -h, -far), new Vector3f(0, h * 1.6f, -far)};
            for (Vector3f v : all) turn.transform(v);
            return all;
        }
    }

    /** Un vrai bloc du monde, fissuré comme si quelqu'un était en train de le casser. */
    public record Crack(int x, int y, int z, int level) {}

    public List<Figure> figures = new ArrayList<>();
    public List<Crack> cracks = new ArrayList<>();
    public Shot camera = new Shot();
    /** Les cadrages gardés dans cette scène. */
    public List<Shot> shots = new ArrayList<>();
    /** -1 : comme dans le monde. */
    public int hour = -1, weather = -1;
    /** Fait tourner le soleil, la lune et les ombres autour de la scène, en degrés. */
    public float sunTurn;
    /** Forme de la lune, de 0 (pleine) à 7. Nuages : 0 aucun, 1 plats, 2 épais. -1 : comme dans le monde. */
    public int moon = -1, clouds = -1;
    /** Blocs ajoutés à la hauteur des nuages. */
    public float cloudHeight;
    public boolean noSun, noMoon, noStars, noFog;
    /** Clarté des ombres, de 0 à 1. -1 : celle des options du jeu. */
    public float light = -1;

    public String toJson() {
        return GSON.toJson(this);
    }

    /** @return {@code null} si le fichier est illisible */
    public static PhotoScene fromJson(String json) {
        try {
            PhotoScene s = GSON.fromJson(json, PhotoScene.class);
            if (s == null) return null;
            // Un fichier écrit à la main ou par une vieille version peut avoir des trous.
            if (s.figures == null) s.figures = new ArrayList<>();
            if (s.shots == null) s.shots = new ArrayList<>();
            if (s.camera == null) s.camera = new Shot();
            if (s.cracks == null) s.cracks = new ArrayList<>();
            s.cracks.removeIf(java.util.Objects::isNull);
            s.shots.removeIf(java.util.Objects::isNull);
            for (Shot k : s.shots) if (k.name == null) k.name = "";
            s.figures.removeIf(f -> f == null || f.role == null || f.role.indexOf(':') < 0);
            for (Figure f : s.figures) {
                if (f.limbs == null) f.limbs = new java.util.TreeMap<>();
                f.limbs.values().removeIf(java.util.Objects::isNull);
                if (f.stance == null) f.stance = "";
                if (f.action == null) f.action = "";
                if (f.cape == null) f.cape = "";
                if (!(f.scale > 0)) f.scale = 1;
                f.count = Math.clamp(f.count, 1, Figure.MOST);
                f.cracks = Math.clamp(f.cracks, 0, 10);
                String[] gear = new String[Figure.GEAR];
                for (int i = 0; i < gear.length; i++) gear[i] = f.gear != null && i < f.gear.length && f.gear[i] != null ? f.gear[i] : "";
                f.gear = gear;
            }
            return s;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    public Figure add(Figure f) {
        f.id = figures.stream().mapToInt(o -> o.id).max().orElse(0) + 1;
        figures.add(f);
        return f;
    }

    public Figure find(int id) {
        for (Figure f : figures) if (f.id == id) return f;
        return null;
    }

    /** Un double exact, pas encore dans la scène. */
    public static Figure twin(Figure f) {
        return GSON.fromJson(GSON.toJson(f), Figure.class);
    }

    public Figure copy(Figure f) {
        Figure c = twin(f);
        Vec side = Vec.heading(f.yaw + 90);
        c.x += side.x() * 1.2;
        c.z += side.z() * 1.2;
        return add(c);
    }

    /** @return 0 pour un bloc intact */
    public int crack(int x, int y, int z) {
        for (Crack c : cracks) if (c.x == x && c.y == y && c.z == z) return c.level;
        return 0;
    }

    public void crack(int x, int y, int z, int level) {
        cracks.removeIf(c -> c.x == x && c.y == y && c.z == z);
        if (level > 0) cracks.add(new Crack(x, y, z, Math.min(10, level)));
    }

    /** L'instant du monde à montrer : le jour choisit la forme de la lune. */
    public long time(long real) {
        long day = moon >= 0 ? moon : Math.floorDiv(real, 24000L);
        return day * 24000 + (hour >= 0 ? hour : Math.floorMod(real, 24000L));
    }

    /** Déplace toute la scène, caméras comprises, comme si on l'avait montée depuis ce cadrage. */
    public void moveTo(Shot to) {
        double turn = to.yaw - camera.yaw;
        // Une lumière réglée à la main reste du même côté des personnages. Le ciel tourne dans l'autre sens que les regards.
        if (sunTurn != 0) sunTurn = (float) Ease.wrap(sunTurn - turn);
        // Ces fissures sont sur des blocs du monde : ailleurs, elles tomberaient n'importe où.
        cracks.clear();
        Vec from = camera.position(), at = to.position();
        for (Figure f : figures) {
            Vec p = turned(new Vec(f.x, f.y, f.z).sub(from), turn).add(at);
            f.x = p.x();
            f.y = p.y();
            f.z = p.z();
            f.yaw += (float) turn;
        }
        List<Shot> all = new ArrayList<>(shots);
        all.add(camera);
        for (Shot s : all) {
            Vec p = turned(s.position().sub(from), turn).add(at);
            s.x = p.x();
            s.y = p.y();
            s.z = p.z();
            s.yaw += (float) turn;
        }
    }

    private static Vec turned(Vec v, double degrees) {
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        return new Vec(v.x() * c - v.z() * s, v.y(), v.x() * s + v.z() * c);
    }
}
