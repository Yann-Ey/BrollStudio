package io.github.yanney.brollstudio.moment;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Mesure l'île sous les pieds du joueur, dans n'importe quel monde vide (One Block, Skyblock, Lucky Skyblock). */
public final class Island {
    /** Plus grand, ce n'est plus une île mais un vrai monde. */
    static final int LIMIT = 6000;
    /** Au-delà en une mesure, il a rejoint une autre île au lieu d'agrandir la sienne. */
    private static final int LEAP = 24;

    public interface Ground {
        boolean at(int x, int z);
    }

    private static final int UNKNOWN = -2;

    private int size = UNKNOWN, best;

    /** Nombre de colonnes qui se touchent, ou -1 si le terrain ne s'arrête pas. */
    static int measure(Ground ground, int x, int z) {
        if (!ground.at(x, z)) return 0;
        int size = 1;
        // Le vide autour aussi : chaque colonne n'est demandée au jeu qu'une fois.
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        seen.add(key(x, z));
        todo.add(new int[]{x, z});
        while (!todo.isEmpty()) {
            if (size > LIMIT) return -1;
            int[] p = todo.poll();
            for (int i = 0; i < 4; i++) {
                int nx = p[0] + (i == 0 ? 1 : i == 1 ? -1 : 0), nz = p[1] + (i == 2 ? 1 : i == 3 ? -1 : 0);
                if (!seen.add(key(nx, nz)) || !ground.at(nx, nz)) continue;
                size++;
                todo.add(new int[]{nx, nz});
            }
        }
        return size;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    static int step(int size, int every) {
        return size >= every ? size / every * every : size >= 50 ? 50 : size >= 25 ? 25 : size >= 9 ? 9 : 0;
    }

    /** @return le palier qui vient d'être atteint, ou 0 */
    int grown(int now, int every) {
        int before = size;
        size = now;
        if (now <= 0) {
            // En l'air ou au-dessus du vide : on garde la mesure d'avant.
            if (now == 0) size = before;
            return 0;
        }
        int step = step(now, every);
        if (before < 0 || now - before > LEAP) {
            best = Math.max(best, step);
            return 0;
        }
        if (step <= best) return 0;
        best = step;
        return step;
    }

    boolean endless() {
        return size == -1;
    }

    void forget() {
        size = UNKNOWN;
        best = 0;
    }
}
