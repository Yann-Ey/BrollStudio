package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/** Recopie un ou plusieurs personnages en foule. Le tirage au sort est toujours le même pour les mêmes réglages. */
public final class Crowd {
    public enum Shape { LINE, SQUARE, CIRCLE, SCATTER }

    public static final int MOST = 200;
    /** Les poses où l'on tient debout sans rien faire d'étrange. */
    private static final List<String> STANDING = List.of("stand", "point", "victory", "crossed", "wave", "think", "hips", "flex", "shock");

    public Shape shape = Shape.LINE;
    /** Combien en tout, l'original compris. */
    public int count = 5;
    /** Blocs entre deux personnages. */
    public float gap = 1.5f;
    /** Combien par rang dans une grille, 0 pour un carré. */
    public int wide;
    /** Part du cercle occupée, en degrés. */
    public float arc = 360;
    /** 0 : rangs parfaits. 1 : chacun s'écarte d'un demi-écart. */
    public float mess;
    /** Chacun regarde un peu ailleurs, en degrés : tout le corps, ou la tête seule. */
    public float turn, heads;
    /** Une taille un peu différente pour chacun, de 0 à 1. */
    public float sizes;
    /** En cercle, tout le monde regarde le centre. */
    public boolean inward = true;
    /** Tout le monde regarde la caméra. */
    public boolean camera;
    /** Une pose tirée au sort pour chacun. */
    public boolean poses;
    /** Un skin tiré au sort parmi ceux du dossier. */
    public boolean skins;
    /** Suivre le relief, et ne placer personne dans un mur. */
    public boolean ground = true, walls = true;
    /** Blocs où l'on a le droit d'être, et blocs interdits, séparés par des virgules. Vide : partout. */
    public String only = "", never = "";
    public int seed = 1;
    /** À quel point chaque modèle revient souvent, par numéro. Sans valeur : 1. */
    private final Map<Integer, Float> shares = new HashMap<>();

    public float share(int id) {
        return shares.getOrDefault(id, 1f);
    }

    public void share(int id, float share) {
        if (share == 1) shares.remove(id);
        else shares.put(id, share);
    }

    /** Change dès qu'un réglage change. */
    public String key() {
        return shape + " " + count + " " + gap + " " + wide + " " + arc + " " + mess + " " + turn + " " + heads + " " + sizes + " " + inward + camera + poses + skins + ground + walls + " " + seed + " " + only + "/" + never + " " + shares;
    }

    /** Vrai si l'on peut se tenir sur ce bloc. */
    public boolean allows(String block) {
        return (only.isBlank() || lists(only, block)) && !lists(never, block);
    }

    private static boolean lists(String text, String block) {
        for (String s : text.split("[, ]+")) if (!s.isEmpty() && s.replaceFirst("^minecraft:", "").equals(block.replaceFirst("^minecraft:", ""))) return true;
        return false;
    }

    /** Les places par rapport à l'original, qui garde la sienne : la première est toujours zéro. x vers sa gauche, z devant lui. */
    List<Vec> places() {
        List<Vec> all = new ArrayList<>();
        int n = Math.clamp(count, 1, MOST);
        switch (shape) {
            case LINE -> {
                // L'original reste au milieu : le premier à sa gauche, le deuxième à sa droite.
                for (int i = 0; i < n; i++) all.add(new Vec(beside(i), 0, 0));
            }
            case SQUARE -> {
                int row = wide > 0 ? wide : (int) Math.ceil(Math.sqrt(n));
                for (int i = 0; i < n; i++) all.add(new Vec(beside(i % row), 0, -(i / row) * gap));
            }
            case CIRCLE -> {
                boolean whole = arc >= 360;
                double step = whole ? 2 * Math.PI / n : Math.toRadians(arc) / Math.max(1, n - 1), r = Math.max(gap / 2, gap / Math.max(step, 1e-3));
                for (int i = 0; i < n; i++) {
                    // Un arc s'étend des deux côtés de l'original.
                    double a = whole ? step * i : step * beside(i) / gap;
                    // Le centre du cercle est devant l'original.
                    all.add(new Vec(Math.sin(a) * r, 0, r - Math.cos(a) * r));
                }
            }
            case SCATTER -> {
                Random random = new Random(seed * 7919L);
                double r = gap * Math.sqrt(n) * .75;
                all.add(new Vec(0, 0, 0));
                while (all.size() < n) all.add(farthest(all, r, random));
            }
        }
        return all;
    }

    private double beside(int i) {
        return (i + 1) / 2 * (i % 2 == 0 ? -gap : gap);
    }

    /** De quelques endroits au hasard, le plus loin des autres : personne ne se marche dessus. */
    private static Vec farthest(List<Vec> others, double r, Random random) {
        Vec best = null;
        double most = -1;
        for (int i = 0; i < 12; i++) {
            double a = random.nextDouble() * 2 * Math.PI, d = r * Math.sqrt(random.nextDouble());
            Vec v = new Vec(Math.sin(a) * d, 0, Math.cos(a) * d);
            double near = Double.MAX_VALUE;
            for (Vec o : others) near = Math.min(near, v.sub(o).length());
            if (near > most) {
                most = near;
                best = v;
            }
        }
        return best;
    }

    /** Les nouveaux personnages, sans les originaux et sans numéro. @param from les modèles, le premier garde sa place @param wardrobe les skins du dossier @param standing vrai pour ce qui a deux bras et deux jambes */
    public List<Figure> make(List<Figure> from, List<String> wardrobe, Predicate<Figure> standing) {
        Random random = new Random(seed), looks = new Random(seed * 31L + 5);
        List<Figure> all = new ArrayList<>();
        List<Vec> places = places();
        Figure main = from.getFirst();
        Vec front = Vec.heading(main.yaw), left = Vec.heading(main.yaw - 90);
        for (int i = 1; i < places.size(); i++) {
            Vec p = places.get(i);
            Figure model = pick(from, looks), f = PhotoScene.twin(model);
            double x = p.x() + (random.nextDouble() - .5) * gap * mess, z = p.z() + (random.nextDouble() - .5) * gap * mess;
            f.x = main.x + left.x() * x + front.x() * z;
            f.y = main.y;
            f.z = main.z + left.z() * x + front.z() * z;
            f.yaw = main.yaw;
            if (shape == Shape.CIRCLE && inward) f.yaw += (float) Math.toDegrees(Math.atan2(p.x(), radius(places) - p.z()));
            f.yaw += (random.nextFloat() - .5f) * 2 * turn;
            f.scale *= 1 + (random.nextFloat() - .5f) * sizes;
            // Une foule qui bouge en même temps se voit tout de suite.
            if (mess > 0 || turn > 0) f.moment += random.nextFloat() * 3;
            f.headYaw = Math.clamp(f.headYaw + (looks.nextFloat() - .5f) * 2 * heads, -90, 90);
            f.headPitch = Math.clamp(f.headPitch + (looks.nextFloat() - .5f) * heads * .6f, -90, 90);
            if (poses && standing.test(model)) Poses.apply(f, STANDING.get(looks.nextInt(STANDING.size())));
            if (skins && f.isPlayer() && !wardrobe.isEmpty()) f.role = f.role.replaceFirst("(^" + Figure.PLAYER + "|^.* )skin=.*", "$1").stripTrailing() + (f.role.equals(Figure.PLAYER) || f.role.startsWith(Figure.PLAYER + "skin=") ? "" : " ") + "skin=" + wardrobe.get(looks.nextInt(wardrobe.size()));
            all.add(f);
        }
        return all;
    }

    private double radius(List<Vec> places) {
        Vec p = places.get(1);
        // L'original est sur le cercle, à l'opposé du centre : x² + (r - z)² = r².
        return (p.x() * p.x() + p.z() * p.z()) / Math.max(1e-6, 2 * p.z());
    }

    private Figure pick(List<Figure> from, Random random) {
        float sum = 0;
        for (Figure f : from) sum += share(f.id);
        float at = random.nextFloat() * sum;
        for (Figure f : from) {
            at -= share(f.id);
            if (at < 0) return f;
        }
        return from.getFirst();
    }
}
