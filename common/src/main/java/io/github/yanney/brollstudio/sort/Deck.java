package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.sort.Card.Choice;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Le tri : les plans de toutes les parties, montrés un par un, et ce que le joueur en a dit. Rien ici ne touche au jeu. */
public final class Deck {
    /** Ce qu'on fait défiler : les nouveaux, les ratés mis de côté, ceux qu'on a refusés, ou tous ceux d'un seul moment. */
    public enum View { NEW, ASIDE, REFUSED, MOMENT }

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
    /** Pour {@link View#MOMENT} : la partie, et l'instant en ticks. */
    private UUID game;
    private int tick;
    /** La seule partie à trier, ou {@code null} pour toutes. */
    private UUID only;
    /** Combien de fois chaque genre de plan a été gardé et refusé. */
    private final Map<String, int[]> taste = new HashMap<>();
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

    /** Les nouveaux plans d'une partie, ou de toutes. */
    public void sort(UUID game) {
        only = game;
        show(View.NEW);
    }

    /** @param game une seule partie, ou {@code null}. @return combien de plans attendent un premier avis */
    public int waiting(UUID game) {
        return (int) piles.stream().filter(p -> game == null || p.id.equals(game)).flatMap(p -> p.cards.stream())
                .filter(c -> c.frames > 0 && !c.done && c.choice == null && c.wish == null && c.faults.isEmpty()).count();
    }

    /** Tous les plans où l'on voit cet instant, même déjà triés. */
    public void show(UUID game, int tick) {
        this.game = game;
        this.tick = tick;
        show(View.MOMENT);
    }

    /** @return combien de plans montrent cet instant */
    public int count(UUID game, int tick) {
        Pile p = find(game);
        return p == null ? 0 : (int) p.cards.stream().filter(c -> c.frames > 0 && c.start <= tick && tick <= c.end).count();
    }

    /** Des plans viennent d'arriver, ou d'être exportés. */
    public void refresh() {
        Item now = queue.peek();
        queue.clear();
        learn();
        List<Item> later = new ArrayList<>();
        for (Pile p : piles) for (Card c : p.ordered(k -> liking(k.angle()))) {
            if (c.frames == 0 || c.wish != null || c.done && view != View.MOMENT) continue;
            if (view == View.NEW && only != null && !p.id.equals(only)) continue;
            Item i = new Item(p, c);
            if (view == View.NEW && c.choice == Choice.LATER) later.add(i);
            else if (view == View.MOMENT ? p.id.equals(game) && c.start <= tick && tick <= c.end : view == View.NEW ? c.choice == null && c.faults.isEmpty() : view == View.ASIDE ? c.aside() : c.choice == Choice.NO) queue.add(i);
        }
        queue.addAll(later);
        // Celui qu'on est en train de regarder ne change pas sous les yeux, sauf pour l'autre angle qu'il attendait.
        if (now != null && queue.contains(now) && queue.stream().noneMatch(i -> i.card.instead == now.card.number && i.pile == now.pile)) {
            queue.remove(now);
            queue.addFirst(now);
        }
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

    /** Refaire ce plan autrement : il attend que le replay soit rouvert, et revient avec le nouveau. */
    public void wish(Card.Wish w, long now) {
        Item i = queue.poll();
        if (i == null) return;
        history.push(new Step(i, i.card.choice));
        i.card.wish = w;
        i.card.tried.add(w.plan());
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
        if (s.item.card.wish != null) {
            s.item.card.tried.remove(s.item.card.wish.plan());
            s.item.card.wish = null;
        }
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

    // ---------------------------------------------------------------- goûts

    private void learn() {
        taste.clear();
        for (Pile p : piles) for (Card c : p.cards) {
            if (c.angle().isEmpty() || c.choice != Choice.YES && c.choice != Choice.NO) continue;
            taste.computeIfAbsent(c.angle(), a -> new int[2])[c.choice == Choice.YES ? 0 : 1]++;
        }
    }

    /** De 0 à 1 : la part de ces plans que le joueur garde. Un demi tant qu'on n'en sait rien. */
    public double liking(String angle) {
        int[] n = taste.getOrDefault(angle, new int[2]);
        return (n[0] + 1.0) / (n[0] + n[1] + 2);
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
