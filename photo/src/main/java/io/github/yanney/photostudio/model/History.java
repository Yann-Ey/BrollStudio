package io.github.yanney.photostudio.model;

import java.util.ArrayDeque;
import java.util.Deque;

/** Annuler et rétablir, par copies complètes de la scène : elles pèsent quelques kilo-octets. */
public final class History {
    private static final int MAX = 100;
    private final Deque<String> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private String current;
    private int version;

    public void reset(String state) {
        past.clear();
        future.clear();
        current = state;
        version++;
    }

    /** À appeler quand un geste est fini : sans vrai changement, rien n'est retenu. */
    public void commit(String state) {
        if (state.equals(current)) return;
        version++;
        past.push(current);
        if (past.size() > MAX) past.removeLast();
        future.clear();
        current = state;
    }

    /** Change à chaque fois que la scène change. */
    public int version() {
        return version;
    }

    public String undo() {
        if (past.isEmpty()) return null;
        version++;
        future.push(current);
        return current = past.pop();
    }

    public String redo() {
        if (future.isEmpty()) return null;
        version++;
        past.push(current);
        return current = future.pop();
    }

    public boolean canUndo() {
        return !past.isEmpty();
    }

    public boolean canRedo() {
        return !future.isEmpty();
    }
}
