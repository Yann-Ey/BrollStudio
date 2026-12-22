package io.github.yanney.brollstudio.film;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Fait marcher le serveur local au pas du film : un tick de client, un tick de serveur. Sans lui, les Pokémon sauvages
 * bougeraient à vitesse normale pendant un ralenti. Toutes les attentes ont une limite : jamais de blocage.
 */
public final class Gate {
    private static final Semaphore PERMITS = new Semaphore(0), DONE = new Semaphore(0);
    private static volatile boolean locked;

    private Gate() {}

    public static void lock(boolean lock) {
        PERMITS.drainPermits();
        DONE.drainPermits();
        locked = lock;
        if (!lock) PERMITS.release();
    }

    /** Fil du serveur, avant un tick. */
    public static void beforeServerTick() {
        if (!locked) return;
        try {
            for (int i = 0; i < 100 && locked; i++) if (PERMITS.tryAcquire(50, TimeUnit.MILLISECONDS)) return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Fil du serveur, après un tick. */
    public static void afterServerTick() {
        if (locked) DONE.release();
    }

    /** Fil du jeu, à chaque tick. */
    public static void clientTick() {
        if (!locked) return;
        PERMITS.release();
        try {
            DONE.tryAcquire(250, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
