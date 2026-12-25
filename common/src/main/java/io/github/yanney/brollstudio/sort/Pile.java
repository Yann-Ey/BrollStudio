package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.film.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

/** Les plans d'une partie. Gardés sur le disque après chaque choix : on peut fermer le jeu au milieu du tri. */
public final class Pile {
    static final String FILE = "tri.json";

    public UUID id;
    /** Le fichier du replay, sans son dossier. */
    public String replay = "";
    /** Dernier changement, en millisecondes. */
    public long changed;
    public List<Card> cards = new ArrayList<>();
    /** Tous les plans ont leur petite vidéo. */
    public boolean ready;
    /** Le temps passé, en millisecondes. */
    public long preparing, sorting, exporting;
    /** Secondes de vidéo sorties en 4K pendant {@link #exporting}. */
    public double exported;
    private transient Path folder;

    public Pile() {}

    Pile(UUID id, Path folder) {
        this.id = id;
        this.folder = folder;
    }

    /** @return {@code null} si le fichier est illisible : les aperçus seront refaits */
    static Pile read(Path folder) {
        try {
            Pile p = Json.GSON.fromJson(Files.readString(folder.resolve(FILE)), Pile.class);
            if (p == null || p.id == null || p.cards == null) return null;
            p.folder = folder;
            p.cards.removeIf(c -> c == null || c.name == null);
            for (Card c : p.cards) if (c.faults == null) c.faults = new ArrayList<>();
            return p;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public Path folder() {
        return folder;
    }

    public void save() {
        changed = System.currentTimeMillis();
        Json.write(folder.resolve(FILE), this);
    }

    public List<Path> sheets(Card c) {
        return IntStream.range(0, c.sheets).mapToObj(i -> Reel.sheet(folder, c.number, i)).toList();
    }

    public Card card(String name, int start, int end) {
        return cards.stream().filter(c -> c.is(name, start, end)).findFirst().orElse(null);
    }

    /** Le plan de cette scène, créé s'il est nouveau. */
    public Card add(String name, int start, int end) {
        Card c = card(name, start, end);
        if (c != null) return c;
        c = new Card(cards.stream().mapToInt(o -> o.number).max().orElse(0) + 1, name, start, end);
        cards.add(c);
        return c;
    }

    /** Il reste à choisir ou à exporter. */
    public boolean open() {
        return cards.stream().anyMatch(c -> c.wanted() || c.frames > 0 && !c.aside() && (c.choice == null || c.choice == Card.Choice.LATER));
    }

    /** Efface les petites vidéos, qui ne servent plus. */
    void clean() {
        for (Card c : cards) {
            for (Path f : sheets(c)) {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // Encore affichée : la prochaine fois.
                }
            }
            c.sheets = c.frames = 0;
        }
        Json.write(folder.resolve(FILE), this);
    }
}
