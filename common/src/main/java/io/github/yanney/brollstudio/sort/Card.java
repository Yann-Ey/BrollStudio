package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.moment.Moments;

import java.util.ArrayList;
import java.util.List;

/** Un plan à trier : sa petite vidéo, ce qui cloche dedans, et ce que le joueur en a décidé. */
public final class Card {
    public enum Choice { YES, NO, LATER }

    /** Le même moment à filmer autrement. {@code hour} : heure du jour, ou -1 pour celle du préréglage. */
    public record Wish(String plan, int hour) {}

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
    /** Trop sombre pour bien se voir à l'écran, et le soleil peut y remédier. */
    public boolean dark;
    /** Ce que le joueur veut voir à la place, en attendant que le replay soit rouvert. */
    public Wish wish;
    /** Le numéro du plan dont celui-ci est un autre angle, ou 0. */
    public int instead;
    /** Les préréglages déjà demandés pour ce moment. */
    public List<String> tried = new ArrayList<>();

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

    /** Le moment filmé, sans le nom du plan. */
    public String moment() {
        int at = name.lastIndexOf(Moments.OF);
        return at < 0 ? name : name.substring(0, at);
    }

    /** Le nom du plan seul, vide s'il a été fait à la main. */
    public String angle() {
        int at = name.lastIndexOf(Moments.OF);
        return at < 0 ? "" : name.substring(at + Moments.OF.length());
    }

    /** Raté, et le joueur n'a pas dit le contraire. */
    public boolean aside() {
        return choice == null && !faults.isEmpty();
    }

    public boolean wanted() {
        return choice == Choice.YES && !done;
    }
}
