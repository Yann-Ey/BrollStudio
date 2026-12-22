package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Recopie un personnage en ligne, en carré ou en cercle. Le tirage au sort est toujours le même pour les mêmes réglages. */
public final class Crowd {
    public enum Shape { LINE, SQUARE, CIRCLE }

    public static final int MOST = 200;

    public Shape shape = Shape.LINE;
    /** Combien en tout, l'original compris. */
    public int count = 5;
    /** Blocs entre deux personnages. */
    public float gap = 1.5f;
    /** 0 : rangs parfaits. 1 : chacun s'écarte d'un demi-écart. */
    public float mess;
    /** Chacun regarde un peu ailleurs, en degrés. */
    public float turn;
    /** Une taille un peu différente pour chacun, de 0 à 1. */
    public float sizes;
    /** En cercle, tout le monde regarde le centre. */
    public boolean inward = true;
    public int seed = 1;

    /** Les places par rapport à l'original, qui garde la sienne : la première est toujours zéro. x vers sa gauche, z devant lui. */
    List<Vec> places() {
        List<Vec> all = new ArrayList<>();
        int n = Math.clamp(count, 1, MOST);
        switch (shape) {
            case LINE -> {
                // L'original reste au milieu : le premier à sa gauche, le deuxième à sa droite.
                for (int i = 0; i < n; i++) all.add(new Vec((i + 1) / 2 * (i % 2 == 0 ? -gap : gap), 0, 0));
            }
            case SQUARE -> {
                int wide = (int) Math.ceil(Math.sqrt(n));
                for (int i = 0; i < n; i++) {
                    int column = i % wide;
                    all.add(new Vec((column + 1) / 2 * (column % 2 == 0 ? -gap : gap), 0, -(i / wide) * gap));
                }
            }
            case CIRCLE -> {
                double r = Math.max(gap / 2, n * gap / (2 * Math.PI));
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n;
                    // Le centre du cercle est devant l'original.
                    all.add(new Vec(Math.sin(a) * r, 0, r - Math.cos(a) * r));
                }
            }
        }
        return all;
    }

    /** Les nouveaux personnages, sans l'original et sans numéro. */
    public List<Figure> make(Figure from) {
        Random random = new Random(seed);
        List<Figure> all = new ArrayList<>();
        List<Vec> places = places();
        Vec front = Vec.heading(from.yaw), left = Vec.heading(from.yaw - 90);
        for (int i = 1; i < places.size(); i++) {
            Vec p = places.get(i);
            Figure f = PhotoScene.twin(from);
            double x = p.x() + (random.nextDouble() - .5) * gap * mess, z = p.z() + (random.nextDouble() - .5) * gap * mess;
            f.x += left.x() * x + front.x() * z;
            f.z += left.z() * x + front.z() * z;
            if (shape == Shape.CIRCLE && inward) f.yaw -= 360f * i / places.size();
            f.yaw += (random.nextFloat() - .5f) * 2 * turn;
            f.scale *= 1 + (random.nextFloat() - .5f) * sizes;
            // Une foule qui bouge en même temps se voit tout de suite.
            if (mess > 0 || turn > 0) f.moment += random.nextFloat() * 3;
            all.add(f);
        }
        return all;
    }
}
