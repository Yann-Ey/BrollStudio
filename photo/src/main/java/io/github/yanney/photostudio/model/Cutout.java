package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.List;

/** Donne une épaisseur à une image plate, comme le jeu le fait pour ses objets : trouve les bords de ce qui est visible. */
public final class Cutout {
    /** Un bout de bord, en pixels depuis le haut gauche. Le vide est du côté {@code (nx, ny)}. */
    public record Edge(int x0, int y0, int x1, int y1, int nx, int ny) {}

    public interface Solid {
        boolean at(int x, int y);
    }

    private Cutout() {}

    /** Les bords, avec les pixels voisins regroupés en une seule bande. */
    public static List<Edge> edges(int w, int h, Solid solid) {
        List<Edge> all = new ArrayList<>();
        for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < h; y++) {
                int from = -1;
                for (int x = 0; x <= w; x++) {
                    boolean edge = x < w && solid.at(x, y) && !(y + side >= 0 && y + side < h && solid.at(x, y + side));
                    if (edge && from < 0) from = x;
                    if (edge || from < 0) continue;
                    int line = side < 0 ? y : y + 1;
                    all.add(new Edge(from, line, x, line, 0, side));
                    from = -1;
                }
            }
            for (int x = 0; x < w; x++) {
                int from = -1;
                for (int y = 0; y <= h; y++) {
                    boolean edge = y < h && solid.at(x, y) && !(x + side >= 0 && x + side < w && solid.at(x + side, y));
                    if (edge && from < 0) from = y;
                    if (edge || from < 0) continue;
                    int line = side < 0 ? x : x + 1;
                    all.add(new Edge(line, from, line, y, side, 0));
                    from = -1;
                }
            }
        }
        return all;
    }
}
