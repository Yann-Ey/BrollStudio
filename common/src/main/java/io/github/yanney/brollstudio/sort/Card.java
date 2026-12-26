package io.github.yanney.brollstudio.sort;

import java.util.ArrayList;
import java.util.List;

/** Un plan à trier : sa petite vidéo, ce qui cloche dedans, et ce que le joueur en a décidé. */
public final class Card {
    public enum Choice { YES, NO, LATER }

    /** Donne leur nom à ses fichiers. */
    public int number;
    public String name = "";
    /** Où est la scène dans le replay, en ticks : deux plans peuvent porter le même nom. */
    public int start, end;
    /** Durée de la vidéo, en secondes. */
    public double seconds;
    public int frames, sheets;
    public List<Fault> faults = new ArrayList<>();
    /** {@code null} : pas encore vu. */
    public Choice choice;
    /** Déjà exporté en 4K. */
    public boolean done;

    public Card() {}

    Card(int number, String name, int start, int end) {
        this.number = number;
        this.name = name;
        this.start = start;
        this.end = end;
    }

    public boolean is(String name, int start, int end) {
        return this.start == start && this.end == end && this.name.equals(name);
    }

    /** Raté, et le joueur n'a pas dit le contraire. */
    public boolean aside() {
        return choice == null && !faults.isEmpty();
    }

    public boolean wanted() {
        return choice == Choice.YES && !done;
    }
}
