package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Layouts;
import io.github.yanney.photostudio.model.Names;
import io.github.yanney.photostudio.model.PhotoSettings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Tout ce qui peut entrer dans la scène, en images, avec une recherche. Prend la place des réglages dans le panneau. */
final class Picker {
    /** Les personnages gardés par le joueur et les skins de son dossier ; ce ne sont pas de vrais types. */
    static final String MINE = "mine:", SKIN = "skin:";
    private static final String LIKED = "role:";
    private static final int TALL = 40, CHIP = 16, SKY = 0xFF3B4A66, GROUND = 0xFF2B3A2E;
    private static final String[] KINDS = {Layouts.KIND, Figure.POKEMON, Figure.MOB, Figure.PLAYER, Figure.ATTACK, Effects.KIND, Figure.BALL, Figure.BLOCK, Figure.ITEM, Figure.ENTITY, Figure.PARTICLE, Figure.STRUCTURE, Figure.IMAGE, Figure.MODEL, MINE};

    /** Des noms trop longs pour quatre par ligne. */
    private static final Set<String> LONG = Set.of(Figure.ATTACK, Effects.KIND, Figure.BALL);

    /** @param search nom et identifiant, sans accents ni majuscules */
    private record Entry(String role, String name, String search) {}

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    private final Map<String, List<Entry>> lists = new HashMap<>();
    private List<Entry> found = List.of();
    private String foundFor;
    boolean open;
    private String kind = Figure.POKEMON, search = "", link = "";
    private boolean shiny;
    /** La fiche qu'on remplace, ou 0 pour ajouter. */
    private int replacing;
    /** Ce qu'on fait du choix, quand il n'entre pas dans la scène : un objet à porter, un skin. */
    private Consumer<String> use;
    /** Ce qui passe en premier dans la liste. */
    private Predicate<String> suited;
    private int scroll;

    Picker(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    void show(String kind, int replacing) {
        open = true;
        use = null;
        suited = s -> true;
        this.kind = kind;
        this.replacing = replacing;
        search = "";
        scroll = 0;
        fresh();
        ready();
    }

    /** On peut écrire tout de suite ce qu'on cherche, sauf devant les compositions, qui n'ont pas de recherche. */
    private void ready() {
        if (kind.equals(Layouts.KIND)) k.blur();
        else k.focus("search", search);
    }

    /** Choisir une seule chose, sans toucher à la scène. */
    void choose(String kind, Consumer<String> use) {
        choose(kind, s -> true, use);
    }

    void choose(String kind, Predicate<String> suited, Consumer<String> use) {
        show(kind, 0);
        this.suited = suited;
        this.use = use;
    }

    /** Le joueur a pu déposer des fichiers depuis la dernière fois. */
    void fresh() {
        for (String s : List.of(Figure.ITEM, Figure.STRUCTURE, Figure.IMAGE, Figure.MODEL, MINE, SKIN)) lists.remove(s);
        foundFor = null;
    }

    String kind() {
        return kind;
    }

    void close() {
        open = false;
        k.blur();
    }

    void scroll(double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
    }

    private List<String> roles(String k) {
        return switch (k) {
            case MINE -> studio.list("personnages").stream().map(MINE::concat).toList();
            case SKIN -> Costume.available(studio.folder).stream().map(SKIN::concat).toList();
            default -> studio.game.catalog(k);
        };
    }

    private List<Entry> list() {
        return lists.computeIfAbsent(kind, k -> {
            List<Entry> all = new ArrayList<>();
            boolean files = k.equals(MINE) || k.equals(SKIN);
            for (String role : roles(k)) {
                String name = files ? role.substring(k.length()) : studio.game.roleName(role);
                all.add(new Entry(role, name, Names.plain(name + " " + role.substring(role.indexOf(':') + 1) + " " + (files ? "" : studio.game.keywords(role)))));
            }
            return all;
        });
    }

    private void refresh() {
        String key = kind + search;
        if (key.equals(foundFor)) return;
        if (foundFor != null) scroll = 0;
        foundFor = key;
        String[] words = Names.plain(search).trim().split(" +");
        List<Entry> liked = new ArrayList<>(), first = new ArrayList<>(), then = new ArrayList<>(), last = new ArrayList<>();
        for (Entry x : list()) {
            boolean all = true;
            for (String w : words) all &= x.search.contains(w);
            if (all) (e.liked(LIKED + x.role) ? liked : !suited.test(x.role) ? last : x.search.startsWith(words[0]) ? first : then).add(x);
        }
        liked.addAll(first);
        liked.addAll(then);
        liked.addAll(last);
        found = liked;
    }

    /** @return le nom du dossier où le joueur peut poser les siens, ou {@code null} */
    private String own() {
        return switch (kind) {
            case Figure.ITEM -> "objets";
            case Figure.STRUCTURE -> "constructions";
            case Figure.IMAGE -> "images";
            case Figure.MODEL -> "modeles";
            case MINE -> "personnages";
            case SKIN -> "skins";
            default -> null;
        };
    }

    void draw(int x, int y, int w, int bottom) {
        if (k.icon(Sign.BACK, e.t("back"), x, y, 20, 16, false, true)) close();
        String title = kind.equals(SKIN) ? e.t("skin") : use != null ? e.t(kind.equals(Figure.BALL) ? "kind.ball" : "gear") : e.t(replacing != 0 ? "replace" : "key.add");
        k.c.text(k.fit(title, w - 60), x + 24, y + 4, k.accent);
        if (k.icon(Sign.RESET, e.t("refresh"), x + w - 18, y, 18, 16, false, true)) fresh();
        String own = own();
        if (own != null && k.icon(Sign.FOLDER, e.t("folder.open"), x + w - 38, y, 18, 16, false, true)) studio.game.openFolder(studio.folder.resolve(own));
        y += 20;
        if (use == null) y = chips(x, y, w);
        if (kind.equals(Layouts.KIND)) {
            layouts(x, y, w, bottom);
            return;
        }
        boolean pokemon = kind.equals(Figure.POKEMON);
        int fw = w - (pokemon ? 54 : 0);
        search = k.field("search", search, e.t(pokemon ? "search.pokemon" : kind.equals(Figure.MOB) ? "search.mob" : "search"), x, y, fw, CHIP);
        if (pokemon && k.button(e.t("shiny"), x + fw + 3, y, 51, CHIP, shiny, true)) shiny = !shiny;
        y += 19;
        if (kind.equals(SKIN)) y = fetch(x, y, w);
        refresh();
        tiles(x, y, w, bottom - 12);
        String said = found.isEmpty() ? e.t(kind.equals(Figure.IMAGE) ? "empty.image" : kind.equals(Figure.MODEL) ? "empty.model" : kind.equals(MINE) ? "empty.mine" : "empty") : e.t("found", found.size());
        k.c.text(k.fit(said, w), x, bottom - 9, Kit.DIM);
    }

    private int chips(int x, int y, int w) {
        int at = x;
        for (String to : KINDS) {
            if (replacing != 0 && (to.equals(MINE) || to.equals(Layouts.KIND))) continue;
            String name = e.t("kind." + to.substring(0, to.length() - 1));
            int wide = k.c.textWidth(name) + 10;
            if (at + wide > x + w) {
                at = x;
                y += CHIP + 2;
            }
            if (k.button(name, at, y, wide, CHIP, kind.equals(to), true)) {
                if (to.equals(Figure.PLAYER)) {
                    // Un joueur n'est pas dans une liste : il arrive, et on lui donne son pseudo.
                    pick(Figure.PLAYER);
                    return y + CHIP + 4;
                }
                kind = to;
                scroll = 0;
                foundFor = null;
                ready();
            }
            at += wide + 2;
        }
        return y + CHIP + 4;
    }

    /** Un pseudo ou un lien, et le skin arrive dans le dossier. */
    private int fetch(int x, int y, int w) {
        link = k.field("skin.link", link, e.t("skin.link"), x, y, w - 84, CHIP);
        boolean busy = studio.game.fetching();
        if (k.button(e.t(busy ? "skin.wait" : "skin.fetch"), x + w - 81, y, 81, CHIP, false, !busy && !link.isBlank())) {
            Consumer<String> to = use;
            studio.game.fetchSkin(link, file -> {
                link = "";
                fresh();
                if (to != null) to.accept(file);
                studio.commit();
            });
        }
        return y + 19;
    }

    private void tiles(int x, int y, int w, int bottom) {
        int columns = Math.max(3, (w - 4) / (LONG.contains(kind) ? 80 : 58)), rows = Math.max(1, (bottom - y) / (TALL + 2)), lines = (found.size() + columns - 1) / columns;
        scroll = Math.max(0, Math.min(scroll, lines - rows));
        Rows.bar(k, x + w - 2, y, rows * (TALL + 2), lines, rows, scroll);
        for (int i = 0; i < rows * columns && i + scroll * columns < found.size(); i++) {
            Entry it = found.get(i + scroll * columns);
            int cx = x + (w - 2) * (i % columns) / columns, cw = x + (w - 2) * (i % columns + 1) / columns - 2 - cx, cy = y + i / columns * (TALL + 2);
            boolean over = k.over(cx, cy, cw, TALL), liked = e.liked(LIKED + it.role);
            k.c.fill(cx, cy, cx + cw, cy + TALL, over ? Kit.HOVER : Kit.LIFT);
            String role = shiny && kind.equals(Figure.POKEMON) ? it.role + " shiny" : it.role;
            face(role, cx + (cw - 24) / 2, cy + 2);
            k.centered(k.fit(it.name, cw - 4), cx + cw / 2, cy + TALL - 11, over ? 0xFFFFFFFF : Kit.TEXT);
            if (over) k.tip(it.name);
            if ((over || liked) && k.icon(liked ? Sign.HEART : Sign.WISH, over ? e.t("like") : null, cx + cw - 12, cy + 1, 11, 11, liked, true)) {
                e.like(LIKED + it.role, !liked);
                foundFor = null;
                return;
            }
            boolean mine = kind.equals(MINE);
            if (over && mine && k.icon(Sign.BIN, e.t("trash"), cx + 1, cy + 1, 11, 11, false, true)) {
                studio.trash("personnages", it.name);
                fresh();
                return;
            }
            if (k.hit(cx, cy, cw, TALL)) {
                pick(role);
                return;
            }
        }
    }

    /** Les compositions, chacune en petite image : avec les personnages choisis, elle montre déjà le résultat. */
    private void layouts(int x, int y, int w, int bottom) {
        PhotoSettings s = studio.settings;
        List<Figure> chosen = studio.picked();
        int half = (w - 2) / 2;
        if (k.button(e.t("layout.chosen"), x, y, half, CHIP, s.layoutChosen && !chosen.isEmpty(), !chosen.isEmpty())) s.layoutChosen = !s.layoutChosen;
        if (k.button(e.t("layout.alone"), x + half + 2, y, w - half - 2, CHIP, s.layoutAlone, true)) s.layoutAlone = !s.layoutAlone;
        y += CHIP + 2;
        if (k.button(e.t("layout.camera"), x, y, half, CHIP, s.layoutCamera, true)) s.layoutCamera = !s.layoutCamera;
        if (k.button(e.t("layout.faces"), x + half + 2, y, w - half - 2, CHIP, s.layoutFaces, true)) s.layoutFaces = !s.layoutFaces;
        y += CHIP + 4;
        List<String> all = Layouts.names();
        int wide = (w - 6) / 2, high = wide * 9 / 16, tall = high + 13, rows = Math.max(1, (bottom - 12 - y) / (tall + 2)), lines = (all.size() + 1) / 2;
        scroll = Math.max(0, Math.min(scroll, lines - rows));
        Rows.bar(k, x + w - 2, y, rows * (tall + 2), lines, rows, scroll);
        for (int i = scroll * 2; i < all.size() && i < (scroll + rows) * 2; i++) {
            int cx = x + i % 2 * (wide + 2), cy = y + (i / 2 - scroll) * (tall + 2);
            boolean over = k.over(cx, cy, wide, tall);
            String name = e.t("layout." + all.get(i).substring(Layouts.KIND.length()));
            k.c.fill(cx, cy, cx + wide, cy + tall, over ? Kit.HOVER : Kit.LIFT);
            sketch(Layouts.of(all.get(i)), s.layoutChosen ? chosen : List.of(), cx + 1, cy + 1, wide - 2, high - 1);
            k.centered(k.fit(name, wide - 4), cx + wide / 2, cy + tall - 10, over ? 0xFFFFFFFF : Kit.TEXT);
            if (over) k.tip(name);
            if (k.hit(cx, cy, wide, tall)) {
                studio.arrange(all.get(i));
                e.show(Editor.Tab.ACTOR);
                close();
                return;
            }
        }
        k.c.text(k.fit(e.t("layout.hint"), w), x, bottom - 9, Kit.DIM);
    }

    private void sketch(Layouts.Layout l, List<Figure> chosen, int x, int y, int w, int h) {
        int ground = y + Math.clamp(Math.round(l.horizon() * h), 0, h);
        k.c.fill(x, y, x + w, ground, SKY);
        k.c.fill(x, ground, x + w, y + h, GROUND);
        k.clip(x, y, x + w, y + h);
        Figure[] who = l.cast(chosen);
        // Le plus loin d'abord, les autres devant lui.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < who.length; i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> -l.places().get(i).ahead()));
        for (int i : order) {
            Layouts.Place p = l.places().get(i);
            float[] box = p.box(l);
            String role = who[i] == null ? p.role() : who[i].role;
            int middle = x + Math.round((box[0] + box[2]) / 2 * w), top = y + Math.round(box[1] * h), tall = Math.max(6, Math.round((box[3] - box[1]) * h));
            k.c.over();
            if (role.startsWith(Figure.PLAYER)) studio.game.body(role, p.back(), middle, top, tall);
            else studio.game.icon(role, middle - tall / 2, top, tall);
        }
        k.unclip();
    }

    private void face(String role, int x, int y) {
        if (role.startsWith(MINE)) {
            List<String> faces = studio.faces("personnages", role.substring(MINE.length()));
            if (!faces.isEmpty()) studio.game.icon(faces.getFirst(), x, y, 24);
        } else {
            studio.game.icon(role.startsWith(SKIN) ? Editor.costume("", role.substring(SKIN.length())) : role, x, y, 24);
        }
    }

    private void pick(String role) {
        Figure old = studio.scene.find(replacing);
        if (use != null) use.accept(role.substring(role.indexOf(':') + 1));
        else if (role.startsWith(MINE)) studio.addCast(role.substring(MINE.length()));
        else if (old != null) e.turn(old, role);
        else {
            studio.add(role);
            // La première chose à faire est de dire comment il est.
            e.show(Editor.Tab.ACTOR);
        }
        close();
    }
}
