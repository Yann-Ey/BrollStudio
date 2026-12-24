package io.github.yanney.photostudio.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tout ce qu'il faut pour refaire une photo : les personnages, les caméras, l'heure et la météo. */
public final class PhotoScene {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Une position de caméra. L'angle de vue est vertical, celui de la photo. */
    public static final class Shot {
        public double x, y, z;
        public float yaw, pitch, roll, fov = 50;
        /** Nom donné par le joueur, vide pour « Vue 1 ». */
        public String name = "";
        /** Ne bouge plus à la souris. */
        public boolean locked;

        public Shot copy() {
            Shot s = new Shot();
            s.locked = locked;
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

    /** Un temps fort d'une partie filmée, monté par le studio : de quoi y retourner. */
    public static final class Take {
        /** Le numéro de la partie, et le nom du temps fort. */
        public String reel = "", name = "";
        /** Son repère, l'instant photographié, et l'angle choisi parmi ceux proposés. */
        public int tick, shot, angle;
        /** Les passants : là à cet instant, mais cachés au départ. */
        public List<Integer> extras = new ArrayList<>();

        /** Le nom de ses fichiers. */
        public String key() {
            return reel + "-" + tick;
        }
    }

    /** Celui sous lequel le joueur l'a gardée, vide sinon. Il sert à reconnaître ses photos. */
    public String name = "";
    /** Le temps fort qu'elle montre, ou {@code null}. Ce qu'on y change est gardé tout seul avec lui. */
    public Take take;
    public List<Figure> figures = new ArrayList<>();
    public List<Crack> cracks = new ArrayList<>();
    public Shot camera = new Shot();
    /** Les cadrages gardés dans cette scène. */
    public List<Shot> shots = new ArrayList<>();
    /** -1 : comme dans le monde. */
    public int hour = -1, weather = -1;
    /** Fait tourner le soleil, la lune et les ombres autour de la scène, en degrés. */
    public float sunTurn;
    /** Vrai : la lumière reste du même côté de la caméra, où qu'elle aille. {@link #sunAt} dit lequel, voir {@link Sunlight.Side}. */
    public boolean sunTied;
    public float sunAt;
    /** Forme de la lune, de 0 (pleine) à 7. Nuages : 0 aucun, 1 plats, 2 épais. -1 : comme dans le monde. */
    public int moon = -1, clouds = -1;
    /** Blocs ajoutés à la hauteur des nuages. */
    public float cloudHeight;
    public boolean noSun, noMoon, noStars, noFog;
    /** Clarté des ombres, de 0 à 1. -1 : celle des options du jeu. */
    public float light = -1;
    /** Taille du soleil et de la lune, et leur éclat de 0 à 1. */
    public float sunSize = 1, moonSize = 1, sunShine = 1, moonShine = 1;
    /** Fait glisser les nuages, en blocs, pour choisir ceux qu'on voit. */
    public float cloudShift;
    /** La pluie ou la neige : sa force de 0 à 1, puis penchée de combien et vers où, en degrés. */
    public float rain = 1, rainLean, rainTurn;
    /** Les reflets des objets enchantés : leur force de 0 à 1 (-1 : celle des options du jeu), puis arrêtés à quel instant. */
    public float shine = -1, shineMoment;
    public boolean shineStill;

    /**
     * Les versions A, B, C… de la scène. Celle qu'on règle est toujours dans les champs du dessus ; sa case ici est vide.
     * Aucune case : une seule version.
     */
    public List<Variant> variants = new ArrayList<>();
    public int variant;
    /** Ce que toutes les versions ont en commun. Un cadrage commun ne saute pas en passant de l'une à l'autre. */
    public boolean sameCast, sameShots = true, sameCracks = true, sameCamera = true;

    /** Une version mise de côté. */
    public static final class Variant {
        public String name = "";
        public PhotoScene scene;
    }

    /** Vrai dès qu'un réglage des nuages a changé : ils ne sont plus « comme dans le jeu ». */
    public boolean ownClouds() {
        return clouds >= 0 || cloudHeight != 0 || cloudShift != 0;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    /** @return {@code null} si le fichier est illisible */
    public static PhotoScene fromJson(String json) {
        try {
            PhotoScene s = GSON.fromJson(json, PhotoScene.class);
            if (s == null) return null;
            s.mend();
            return s;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    /** Un fichier écrit à la main ou par une vieille version peut avoir des trous. */
    private void mend() {
        if (name == null) name = "";
        if (take != null && (take.reel == null || !take.reel.matches("[0-9a-fA-F-]{8,64}"))) take = null;
        if (take != null && take.name == null) take.name = "";
        if (take != null && take.extras == null) take.extras = new ArrayList<>();
        if (figures == null) figures = new ArrayList<>();
        if (shots == null) shots = new ArrayList<>();
        if (camera == null) camera = new Shot();
        if (cracks == null) cracks = new ArrayList<>();
        cracks.removeIf(java.util.Objects::isNull);
        shots.removeIf(java.util.Objects::isNull);
        for (Shot k : shots) if (k.name == null) k.name = "";
        figures.removeIf(f -> f == null || f.role == null || f.role.indexOf(':') < 0);
        for (Figure f : figures) {
            if (f.limbs == null) f.limbs = new java.util.TreeMap<>();
            f.limbs.values().removeIf(java.util.Objects::isNull);
            if (f.stance == null) f.stance = "";
            if (f.action == null) f.action = "";
            if (f.cape == null) f.cape = "";
            if (!(f.scale > 0)) f.scale = 1;
            if (!(f.wide > 0)) f.wide = 1;
            if (!(f.tall > 0)) f.tall = 1;
            if (!(f.deep > 0)) f.deep = 1;
            if (f.tag == null) f.tag = "";
            if (f.coat == null) f.coat = "";
            f.fire = Math.floorMod(f.fire, 32);
            // Avant, le contour était un numéro de teinture.
            if (f.glow > 0 && f.glow <= Dyes.COUNT) f.glow = Figure.LIT | Dyes.color(f.glow - 1);
            f.hooks = whole(f.hooks);
            f.count = Math.clamp(f.count, 1, Figure.MOST);
            f.cracks = Math.clamp(f.cracks, 0, 10);
            f.gear = whole(f.gear);
            if (!(f.reach > 0)) f.reach = 6;
            if (f.room != null && (f.room.length != 3 || !(f.room[0] > 0 && f.room[1] > 0 && f.room[2] > 0))) f.room = null;
            if (f.face != null) f.face.mend();
        }
        unlink();
        if (variants == null) variants = new ArrayList<>();
        variants.removeIf(java.util.Objects::isNull);
        variant = variants.isEmpty() ? 0 : Math.clamp(variant, 0, variants.size() - 1);
        for (Variant v : variants) {
            if (v.name == null) v.name = "";
            if (v.scene == null) continue;
            v.scene.variants = null;
            v.scene.mend();
        }
    }

    private static String[] whole(String[] some) {
        String[] all = new String[Figure.GEAR];
        for (int i = 0; i < all.length; i++) all[i] = some != null && i < some.length && some[i] != null ? some[i] : "";
        return all;
    }

    // Versions

    public int versions() {
        return Math.max(1, variants.size());
    }

    /** Une nouvelle version, copie de celle qu'on règle, tout de suite choisie. */
    public void addVariant() {
        if (variants.isEmpty()) variants.add(new Variant());
        Variant made = new Variant();
        made.scene = aside();
        variants.add(made);
        toVariant(variants.size() - 1);
    }

    public void toVariant(int to) {
        if (to < 0 || to >= variants.size() || to == variant) return;
        PhotoScene next = variants.get(to).scene;
        variants.get(variant).scene = aside();
        if (next != null) take(next);
        variants.get(to).scene = null;
        variant = to;
    }

    public void dropVariant(int which) {
        if (variants.size() < 2 || which < 0 || which >= variants.size()) return;
        if (which == variant) toVariant(which == 0 ? 1 : which - 1);
        variants.remove(which);
        if (variant > which) variant--;
        if (variants.size() == 1) variants.clear();
        variant = variants.isEmpty() ? 0 : variant;
    }

    /** Une copie de cette version, sans les autres. */
    private PhotoScene aside() {
        List<Variant> all = variants;
        variants = List.of();
        String json = GSON.toJson(this);
        variants = all;
        PhotoScene s = GSON.fromJson(json, PhotoScene.class);
        s.variants = new ArrayList<>();
        s.variant = 0;
        return s;
    }

    /** Prend les réglages d'une autre version, sauf ce qui est commun à toutes. */
    private void take(PhotoScene from) {
        for (var field : PhotoScene.class.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            boolean mine = switch (field.getName()) {
                case "name", "take", "variants", "variant", "sameCast", "sameShots", "sameCracks", "sameCamera" -> true;
                case "camera" -> sameCamera;
                case "figures" -> sameCast;
                case "shots" -> sameShots;
                case "cracks" -> sameCracks;
                default -> false;
            };
            if (mine) continue;
            try {
                field.set(this, field.get(from));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        // Les personnages ont pu changer de place d'une version à l'autre : leurs attaques aussi, déjà.
        ties.clear();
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

    /** Vrai si rien ne les distingue, numéro compris. */
    public static boolean same(Figure a, Figure b) {
        return GSON.toJson(a).equals(GSON.toJson(b));
    }

    public Figure copy(Figure f) {
        Figure c = twin(f);
        Vec side = Vec.heading(f.yaw + 90);
        c.x += side.x() * 1.2;
        c.z += side.z() * 1.2;
        return add(c);
    }

    /** Copie plusieurs personnages d'un coup : la copie d'une attaque part de la copie de son lanceur. */
    public List<Figure> copy(List<Figure> all) {
        Map<Integer, Integer> ids = new HashMap<>();
        List<Figure> made = new ArrayList<>();
        for (Figure f : all) {
            Figure c = copy(f);
            ids.put(f.id, c.id);
            made.add(c);
        }
        for (Figure c : made) {
            c.from = ids.getOrDefault(c.from, c.from);
            c.to = ids.getOrDefault(c.to, c.to);
        }
        return made;
    }

    /** Ajoute des personnages venus d'ailleurs. Leurs numéros changent, et leurs attaques les suivent. */
    public List<Figure> join(List<Figure> all) {
        Map<Integer, Integer> ids = new HashMap<>();
        for (Figure f : all) {
            int old = f.id;
            ids.put(old, add(f).id);
        }
        for (Figure f : all) {
            // Resté là-bas, le lanceur n'a pas de remplaçant ici.
            f.from = ids.getOrDefault(f.from, 0);
            if (f.to != Figure.SPOT) f.to = ids.getOrDefault(f.to, 0);
        }
        return List.copyOf(all);
    }

    /** Une attaque reste là où elle est quand son lanceur ou sa cible s'en va. */
    public void unlink() {
        for (Figure f : figures) {
            if (f.from != 0 && find(f.from) == null) f.from = 0;
            if (f.to != 0 && f.to != Figure.SPOT && find(f.to) == null) f.to = 0;
        }
    }

    // Attaques

    /** Celui qu'une attaque suit : son lanceur, sinon sa cible. Un simple coup suit d'abord celui qui le reçoit. */
    public Figure anchor(Figure attack) {
        Figure from = attack.from > 0 ? find(attack.from) : null, to = attack.to > 0 ? find(attack.to) : null;
        return attack.isImpact() ? to != null ? to : from : from != null ? from : to;
    }

    /** Où étaient une attaque et celui qu'elle suit, la dernière fois. */
    private record Tie(int who, double x, double y, double z, float yaw, double ax, double ay, double az, float turn) {
        static Tie of(Figure who, Figure attack) {
            return new Tie(who.id, who.x, who.y, who.z, who.yaw, attack.x, attack.y, attack.z, attack.yaw);
        }

        boolean stayed(Figure attack) {
            return attack.x == ax && attack.y == ay && attack.z == az && attack.yaw == turn;
        }
    }

    private transient Map<Integer, Tie> ties = new HashMap<>();

    /**
     * Une attaque suit celui qui la lance quand il bouge ou se tourne, peu importe comment on l'a déplacé. Si elle a bougé
     * elle aussi, c'est qu'on vient de la placer : elle garde sa nouvelle place. À appeler à chaque image.
     */
    public void tether() {
        for (Figure f : figures) {
            if (!f.isAttack()) continue;
            Figure who = anchor(f);
            if (who == null) {
                ties.remove(f.id);
                continue;
            }
            Tie t = ties.get(f.id);
            if (t != null && t.who == who.id && t.stayed(f)) {
                Vec p = turned(new Vec(f.x - t.x, f.y - t.y, f.z - t.z), who.yaw - t.yaw);
                // Rien n'a bougé : pas d'arrondi qui s'ajoute d'image en image.
                if (who.x != t.x || who.y != t.y || who.z != t.z || who.yaw != t.yaw) {
                    f.x = who.x + p.x();
                    f.y = who.y + p.y();
                    f.z = who.z + p.z();
                    f.yaw += who.yaw - t.yaw;
                }
            }
            ties.put(f.id, Tie.of(who, f));
        }
        ties.keySet().removeIf(id -> find(id) == null);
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

    /** Rien de monté ni de réglé : l'endroit où se trouve la caméra ne compte pas, ni le nom. */
    public boolean blank() {
        PhotoScene none = new PhotoScene();
        none.camera = camera;
        none.name = name;
        return none.toJson().equals(toJson());
    }

    /** Déplace toute la scène, caméras comprises, comme si on l'avait montée depuis ce cadrage. */
    public void moveTo(Shot to) {
        Shot from = camera.copy();
        for (Variant v : variants) if (v.scene != null) v.scene.move(from, to);
        move(from, to);
    }

    private void move(Shot start, Shot to) {
        double turn = to.yaw - start.yaw;
        // Une lumière réglée à la main reste du même côté des personnages. Le ciel tourne dans l'autre sens que les regards.
        if (sunTurn != 0) sunTurn = (float) Ease.wrap(sunTurn - turn);
        // Ces fissures sont sur des blocs du monde : ailleurs, elles tomberaient n'importe où.
        cracks.clear();
        Vec from = start.position(), at = to.position();
        for (Figure f : figures) {
            Vec p = turned(new Vec(f.x, f.y, f.z).sub(from), turn).add(at);
            f.x = p.x();
            f.y = p.y();
            f.z = p.z();
            f.yaw += (float) turn;
            if (f.to != Figure.SPOT) continue;
            Vec aim = turned(new Vec(f.aimX, f.aimY, f.aimZ).sub(from), turn).add(at);
            f.aimX = aim.x();
            f.aimY = aim.y();
            f.aimZ = aim.z();
        }
        ties.clear();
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
