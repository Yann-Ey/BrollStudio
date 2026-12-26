package io.github.yanney.brollstudio.link;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.sort.Card;
import io.github.yanney.brollstudio.sort.Pile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Ouvre les parties une après l'autre, pour préparer leurs plans ou exporter les « oui » du tri. Quand le joueur l'a demandé,
 * dès qu'il est au menu. Tout seul, seulement pour préparer, et quand personne n'a touché la souris depuis un moment :
 * relancer une partie juste après un échec ne doit jamais attendre.
 */
final class Rounds {
    enum Work { REELS, FINALS }

    /** Sans personne avant de commencer, puis entre deux parties. */
    static final long ALONE = 180_000, BETWEEN = 5_000;
    /** Au-delà, ce replay ne s'ouvrira pas. */
    private static final long OPENING = 120_000;
    /** Le décor se charge avant la première image. */
    private static final long SETTLING = 4_000;
    /** Une minute en 4K pèse environ 600 Mo : on ne remplit jamais le disque. */
    private static final long ROOM = 20_000_000_000L, SMALL_ROOM = 2_000_000_000L;

    private final Studio studio;
    private final Tools tools;
    /** Les replays déjà regardés, préparés ou sans plan. */
    private final Set<Path> seen = new HashSet<>();
    /** Les parties dont le replay n'existe plus. */
    private final Set<UUID> gone = new HashSet<>();
    private final EnumSet<Work> asked = EnumSet.noneOf(Work.class);
    /** La seule partie à préparer, ou {@code null} pour toutes. */
    private UUID only;
    private String still;
    private long since, wait = ALONE;
    /** Le travail en cours, ou {@code null}, et son replay. */
    private Work work;
    private Path replay;
    /** Ouvert par nous : à refermer ensuite. */
    private boolean opened;
    private boolean started;
    /** Il reste des replays à regarder. */
    private boolean more;
    /** Le joueur a arrêté un export : on ne recommence pas tout seul avant le prochain lancement du jeu. */
    private boolean off;
    /** Une demande du joueur est finie : on lui remontre le tri. */
    private boolean back;

    Rounds(Studio studio, Tools tools) {
        this.studio = studio;
        this.tools = tools;
    }

    /** @param one une seule partie, ou {@code null} */
    void ask(Work w, UUID one) {
        asked.add(w);
        if (w == Work.REELS) only = one;
        gone.clear();
        seen.clear();
        since = System.currentTimeMillis();
    }

    /** Un autre angle vient d'être demandé dans une partie déjà regardée. */
    void again() {
        seen.clear();
    }

    boolean asked() {
        return !asked.isEmpty();
    }

    /** Le joueur est là. */
    void awake() {
        since = System.currentTimeMillis();
        wait = ALONE;
    }

    /** À chaque tick, dans une partie, un replay ou les menus. */
    void tick(long now) {
        try {
            if (work != null) follow(now);
            else if (!asked.isEmpty()) serve(now);
            else idle(now);
        } catch (ReflectiveOperationException | IOException | RuntimeException e) {
            halt();
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export impossible", e);
        }
    }

    /** Le joueur attend : dans son replay s'il en a ouvert un, sinon dès qu'il est au menu. */
    private void serve(long now) throws ReflectiveOperationException, IOException {
        if (tools.busy() || !Replays.installed()) return;
        Work first = asked.iterator().next();
        if (studio.moments.replaying()) {
            UUID here = studio.moments.replayId();
            if (here == null || !due(first, here)) return;
            begin(first, null, false, now - SETTLING);
            return;
        }
        if (studio.game.stillness() == null || now - since < 500) return;
        Path next = next(first);
        if (next != null) {
            begin(first, next, true, now);
            back = true;
        } else if (!more) {
            asked.remove(first);
            if (first == Work.REELS) forget();
            only = null;
            seen.clear();
            if (asked.isEmpty() && back) {
                back = false;
                studio.game.openMenu();
            }
        }
    }

    private void idle(long now) throws ReflectiveOperationException, IOException {
        String posture = studio.settings.autoExport && !off ? studio.game.stillness() : null;
        if (posture == null || !posture.equals(still)) {
            still = posture;
            since = now;
            return;
        }
        if (now - since < wait || tools.busy() || !Replays.installed()) return;
        Path next = next(Work.REELS);
        // Un seul replay relu par tick : au menu, le jeu ne se fige pas même avec des dizaines de parties.
        if (next == null && more) return;
        since = now;
        wait = ALONE;
        if (next != null) begin(Work.REELS, next, true, now);
    }

    private void begin(Work w, Path file, boolean open, long from) throws ReflectiveOperationException {
        work = w;
        replay = file;
        opened = open;
        started = false;
        since = from;
        if (open) Replays.open(file);
    }

    private boolean due(Work w, UUID id) {
        Pile p = studio.deck.find(id);
        if (w == Work.FINALS) return p != null && p.cards.stream().anyMatch(Card::wanted);
        return p == null || !p.ready || p.wishing();
    }

    /** La plus ancienne partie d'abord : les vidéos sortent dans l'ordre du tournage. */
    private Path next(Work w) throws ReflectiveOperationException, IOException {
        more = false;
        if (Files.getFileStore(studio.game.folder()).getUsableSpace() < (w == Work.FINALS ? ROOM : SMALL_ROOM)) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Pas assez de place sur le disque pour les vidéos");
            off = true;
            return null;
        }
        List<Path> all = Replays.all();
        if (w == Work.FINALS) {
            for (Pile p : studio.deck.piles()) {
                if (gone.contains(p.id) || !due(w, p.id)) continue;
                for (Path f : all) if (f.getFileName().toString().equals(p.replay) && p.id.equals(Replays.id(f))) return f;
                // Renommé dans Flashback depuis.
                for (Path f : all) if (p.id.equals(Replays.id(f))) return f;
                gone.add(p.id);
                System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Replay introuvable : " + p.replay);
            }
            return null;
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            if (!seen.add(all.get(i))) continue;
            more = i > 0;
            UUID id = Replays.id(all.get(i));
            if (id == null || !due(w, id)) return null;
            boolean mine = only != null ? only.equals(id) : wished(id) || studio.moments.unexported(id);
            return mine ? all.get(i) : null;
        }
        return null;
    }

    /** Tous les replays ont été regardés : un angle qui attend encore ne viendra plus, et le premier plan revient au tri. */
    private void forget() {
        for (Pile p : studio.deck.piles()) {
            if (!p.wishing() || only != null && !only.equals(p.id)) continue;
            for (Card c : p.cards) c.wish = null;
            p.save();
        }
        studio.deck.refresh();
    }

    private boolean wished(UUID id) {
        Pile p = studio.deck.find(id);
        return p != null && p.wishing();
    }

    /** Rien ne reprend tout seul après un arrêt. */
    private void halt() {
        work = null;
        off = true;
        back = false;
        only = null;
        asked.clear();
    }

    private void follow(long now) throws ReflectiveOperationException, IOException {
        if (!studio.moments.replaying()) {
            // Fermé par le joueur, ou jamais ouvert.
            if (!opened || started || now - since > OPENING) halt();
            return;
        }
        UUID id = studio.moments.replayId();
        if (!started) {
            if (id == null) {
                since = now;
                return;
            }
            if (now - since < SETTLING) return;
            started = true;
            Pile p = studio.deck.pile(id, replay != null ? replay.getFileName().toString() : name(id));
            if ((work == Work.REELS ? tools.reels(p) : tools.finals(p)) > 0) return;
        }
        if (tools.busy()) return;
        if (tools.stopped()) {
            halt();
            studio.deck.refresh();
            return;
        }
        Pile p = studio.deck.find(id);
        if (p != null && work == Work.REELS) p.ready = true;
        if (p != null && work == Work.FINALS) report(p);
        if (p != null) p.save();
        studio.deck.refresh();
        // Dans le replay du joueur, la demande est servie ; les autres parties attendent le menu.
        if (!opened && studio.deck.piles().stream().noneMatch(o -> work == Work.FINALS && due(work, o.id))) asked.remove(work);
        if (!opened) studio.game.toast("brollstudio.tri.done");
        work = null;
        wait = BETWEEN;
        since = now;
        if (opened) studio.game.leave();
    }

    /** Le nom du replay ouvert par le joueur. */
    private static String name(UUID id) throws ReflectiveOperationException, IOException {
        for (Path f : Replays.all()) if (id.equals(Replays.id(f))) return f.getFileName().toString();
        return id + ".zip";
    }

    /** Le temps passé sur cette partie, à côté de ses vidéos. */
    private void report(Pile p) {
        long kept = p.cards.stream().filter(c -> c.choice == Card.Choice.YES).count(), aside = p.cards.stream().filter(Card::aside).count();
        String text = "TEMPS PASSÉ SUR LES PLANS DE CETTE PARTIE\n\n"
                + "Aperçus : " + time(p.preparing) + " pour " + p.cards.size() + " plans\n"
                + "Tri : " + time(p.sorting) + ", " + kept + (kept > 1 ? " gardés, " : " gardé, ") + aside + (aside > 1 ? " ratés mis de côté tout seuls\n" : " raté mis de côté tout seul\n")
                + "Export 4K : " + time(p.exporting) + " pour " + Math.round(p.exported) + " s de vidéo\n"
                + "Total : " + time(p.preparing + p.sorting + p.exporting) + "\n";
        try {
            Path folder = studio.game.folder().resolve("videos").resolve(p.replay.replaceFirst("\\.zip$", ""));
            if (Files.isDirectory(folder)) Files.writeString(folder.resolve("temps.txt"), text);
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Temps non écrits", e);
        }
    }

    static String time(long ms) {
        long s = Math.round(ms / 1000.0);
        return s < 60 ? s + " s" : s < 3600 ? s / 60 + " min " + "%02d".formatted(s % 60) : s / 3600 + " h " + "%02d".formatted(s / 60 % 60);
    }
}
