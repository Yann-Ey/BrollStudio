package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * Le jeu range les images de tous ses blocs dans une seule, immense. On n'en garde que les morceaux utilisés, déjà teints :
 * l'herbe et les feuilles y sont grises, et Blockbench n'a pas de couleur par point.
 */
public final class Mosaic {
    /** Un morceau de la grande image, en pixels, et sa teinte (ARGB). */
    public record Piece(int x, int y, int w, int h, int tint) {}

    private static final int EDGE = 1;

    private final Map<Piece, int[]> places = new HashMap<>();
    public final int width, height;
    public final int[] pixels;

    /** @param from la couleur (ARGB) d'un pixel de la grande image */
    public Mosaic(Iterable<Piece> wanted, IntBinaryOperator from) {
        List<Piece> list = new ArrayList<>();
        long area = 0;
        int widest = 16;
        for (Piece p : wanted) {
            if (places.putIfAbsent(p, new int[2]) != null) continue;
            list.add(p);
            area += (long) (p.w + 2 * EDGE) * (p.h + 2 * EDGE);
            widest = Math.max(widest, p.w + 2 * EDGE);
        }
        list.sort(Comparator.comparingInt((Piece p) -> -p.h).thenComparingInt(p -> -p.w).thenComparingInt(Piece::y).thenComparingInt(Piece::x).thenComparingInt(Piece::tint));
        int side = 16;
        while (side < widest || (long) side * side < area) side *= 2;
        width = side;
        int x = 0, y = 0, row = 0;
        for (Piece p : list) {
            int w = p.w + 2 * EDGE, h = p.h + 2 * EDGE;
            if (x + w > width) {
                x = 0;
                y += row;
                row = 0;
            }
            int[] at = places.get(p);
            at[0] = x + EDGE;
            at[1] = y + EDGE;
            x += w;
            row = Math.max(row, h);
        }
        int tall = 16;
        while (tall < y + row) tall *= 2;
        height = tall;
        pixels = new int[width * height];
        for (Piece p : list) copy(p, places.get(p), from);
    }

    /** Le bord est répété d'un pixel tout autour : un rendu qui lisse les images n'y voit pas le morceau voisin. */
    private void copy(Piece p, int[] at, IntBinaryOperator from) {
        for (int dy = -EDGE; dy < p.h + EDGE; dy++) for (int dx = -EDGE; dx < p.w + EDGE; dx++) {
            int sx = p.x + Math.clamp(dx, 0, p.w - 1), sy = p.y + Math.clamp(dy, 0, p.h - 1);
            pixels[(at[1] + dy) * width + at[0] + dx] = tinted(from.applyAsInt(sx, sy), p.tint);
        }
    }

    /** Où ce morceau a été rangé : son coin en haut à gauche, en pixels. */
    public int[] place(Piece p) {
        return places.get(p);
    }

    /** Un pixel presque opaque le devient, un pixel presque invisible disparaît. @param sheer garde la transparence entre les deux */
    public static int settled(int argb, boolean sheer) {
        int a = argb >>> 24;
        if (a < (sheer ? 3 : 26)) return 0;
        return !sheer || a > 252 ? argb | 0xFF000000 : argb;
    }

    public static int tinted(int argb, int tint) {
        if (tint == -1) return argb;
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) out |= (argb >>> shift & 255) * (tint >>> shift & 255) / 255 << shift;
        return out;
    }
}
