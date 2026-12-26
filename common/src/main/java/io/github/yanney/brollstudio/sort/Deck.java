package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.sort.Card.Choice;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** Le tri : les plans de toutes les parties, montrés un par un, et ce que le joueur en a dit. Rien ici ne touche au jeu. */
public final class Deck {
    /** Ce qu'on fait défiler : les nouveaux, les ratés mis de côté, ou ceux qu'on a refusés. */
    public enum View { NEW, ASIDE, REFUSED }

    /** Un plan entièrement réglé garde sa petite vidéo une semaine, au cas où. */
    private static final long KEPT = 7L * 24 * 3600 * 1000;
    /** Entre deux choix, au-delà de ce temps le joueur était parti. */
    private static final long AWAY = 30_000;

    public record Item(Pile pile, Card card) {}

    private record Step(Item item, Choice before) {}

    private final Path folder;
    private final List<Pile> piles = new ArrayList<>();
    private final Deque<Item> queue = new ArrayDeque<>();
    private final Deque<Step> history = new ArrayDeque<>();
    private View view = View.NEW;
    private int total;
    private long last;

    public Deck(Path folder, long now) {
        this.folder = folder;
        try (Stream<Path> all = Files.isDirectory(folder) ? Files.list(folder) : Stream.empty()) {
            for (Path p : all.filter(p -> Files.exists(p.resolve(Pile.FILE))).toList()) {
                Pile pile = Pile.read(p);
                if (pile == null) continue;
                if (pile.ready && !pile.open() && now - pile.changed > KEPT && pile.cards.stream().anyMatch(c -> c.sheets > 0)) pile.clean();
                piles.add(pile);
            }
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Tri illisible", e);
        }
        piles.sort(Comparator.comparing(p -> p.replay));
        show(View.NEW);
    }

    public List<Pile> piles() {
        return piles;
    }

    /** @return {@code null} si ses plans n'ont pas encore été préparés */
    public Pile find(UUID id) {
        return piles.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
    }

    public Pile pile(UUID id, String replay) {
        Pile p = find(id);
        if (p == null) {
            p = new Pile(id, folder.resolve(id.toString()));
            piles.add(p);
        }
        p.replay = replay;
        piles.sort(Comparator.comparing(o -> o.replay));
        return p;
    }

    // ---------------------------------------------------------------- défiler

    public View view() {
        return view;
    }

    public void show(View v) {
        view = v;
        history.clear();
        refresh();
    }

    /** Des plans viennent d'arriver, ou d'être exportés. */
    public void refresh() {
        Item now = queue.peek();
        queue.clear();
        List<Item> later = new ArrayList<>();
        for (Pile p : piles) for (Card c : p.cards) {
            if (c.frames == 0 || c.done) continue;
            Item i = new Item(p, c);
            if (view == View.NEW && c.choice == Choice.LATER) later.add(i);
            else if (view == View.NEW ? c.choice == null && c.faults.isEmpty() : view == View.ASIDE ? c.aside() : c.choice == Choice.NO) queue.add(i);
        }
        queue.addAll(later);
        // Celui qu'on est en train de regarder ne change pas sous les yeux.
        if (now != null && queue.remove(now)) queue.addFirst(now);
        total = queue.size() + (int) history.stream().map(Step::item).distinct().filter(i -> !queue.contains(i)).count();
    }

    /** Le plan à l'écran, ou {@code null} quand tout est vu. */
    public Item current() {
        return queue.peek();
    }

    /** Celui d'après, pour préparer ses images. */
    public Item following() {
        return queue.stream().skip(1).findFirst().orElse(null);
    }

    public int position() {
        return total - queue.size() + 1;
    }

    public int total() {
        return total;
    }

    public void choose(Choice c, long now) {
        Item i = queue.poll();
        if (i == null) return;
        history.push(new Step(i, i.card.choice));
        i.card.choice = c;
        if (c == Choice.LATER) queue.add(i);
        spend(i.pile, now);
        i.pile.save();
    }

    /** Annule le dernier choix et remontre ce plan. */
    public void undo(long now) {
        Step s = history.poll();
        if (s == null) return;
        queue.remove(s.item);
        queue.addFirst(s.item);
        s.item.card.choice = s.before;
        spend(s.item.pile, now);
        s.item.pile.save();
    }

    public boolean undoable() {
        return !history.isEmpty();
    }

    /** Le joueur commence ou reprend le tri. */
    public void open(long now) {
        last = now;
    }

    private void spend(Pile p, long now) {
        p.sorting += Math.clamp(now - last, 0, AWAY);
        last = now;
    }

    // ---------------------------------------------------------------- comptes

    public int count(java.util.function.Predicate<Card> which) {
        int n = 0;
        for (Pile p : piles) for (Card c : p.cards) if (which.test(c)) n++;
        return n;
    }

    /** Secondes de vidéo des « oui » qui attendent. */
    public double wanted() {
        return piles.stream().flatMap(p -> p.cards.stream()).filter(Card::wanted).mapToDouble(c -> c.seconds).sum();
    }

    /** Combien de temps demanderait l'export de ces secondes, en millisecondes, d'après les dernières parties. -1 avant la première. */
    public long estimate(double seconds) {
        double made = 0;
        long spent = 0;
        for (int i = piles.size() - 1; i >= 0 && made < 60; i--) {
            made += piles.get(i).exported;
            spent += piles.get(i).exporting;
        }
        return made < 1 ? -1 : (long) (spent / made * seconds);
    }

    /** Le temps passé sur les parties en cours : aperçus, tri, export. Celles de la dernière s'il n'y en a plus. */
    public long[] spent() {
        List<Pile> now = piles.stream().filter(p -> p.open()).toList();
        if (now.isEmpty() && !piles.isEmpty()) now = List.of(piles.stream().max(Comparator.comparingLong(p -> p.changed)).get());
        long[] all = new long[3];
        for (Pile p : now) {
            all[0] += p.preparing;
            all[1] += p.sorting;
            all[2] += p.exporting;
        }
        return all;
    }
}
