package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Figure;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** La fenêtre « Ajouter » : tout ce qui peut entrer dans la scène, en images, avec une recherche. */
final class Picker {
    /** Les personnages gardés par le joueur ; ce n'est pas un vrai type. */
    static final String MINE = "mine:";
    private static final int COLUMNS = 4;
    private static final String[] KINDS = {Figure.POKEMON, Figure.MOB, Figure.BLOCK, Figure.ITEM, Figure.ENTITY, Figure.PARTICLE, Figure.STRUCTURE, Figure.IMAGE, Figure.MODEL, MINE};
    private static final int CELL = 22, LINE = 17;

    /** @param search nom et identifiant, sans accents ni majuscules */
    private record Entry(String role, String name, String search) {}

    private final Studio studio;
    private final Ui ui;
    private final Map<String, List<Entry>> lists = new HashMap<>();
    private List<Entry> found = List.of();
    private String foundFor;
    boolean open;
    private String kind = Figure.POKEMON, search = "";
    private boolean shiny;
    /** La fiche qu'on remplace, ou 0 pour ajouter. */
    private int replacing;
    private int scroll;

    Picker(Studio studio, Ui ui) {
        this.studio = studio;
        this.ui = ui;
    }

    void show(String kind, int replacing) {
        open = true;
        this.kind = kind;
        this.replacing = replacing;
        search = "";
        scroll = 0;
        // Le joueur a pu déposer des fichiers depuis la dernière fois.
        for (String k : List.of(Figure.ITEM, Figure.STRUCTURE, Figure.IMAGE, Figure.MODEL, MINE)) lists.remove(k);
        foundFor = null;
        ui.focus("search", "");
    }

    String kind() {
        return kind;
    }

    void close() {
        open = false;
        ui.blur();
    }

    void scroll(double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private List<Entry> list() {
        return lists.computeIfAbsent(kind, k -> {
            List<Entry> all = new ArrayList<>();
            for (String role : k.equals(MINE) ? studio.list("personnages").stream().map(MINE::concat).toList() : studio.game.catalog(k)) {
                String name = k.equals(MINE) ? role.substring(MINE.length()) : studio.game.roleName(role);
                all.add(new Entry(role, name, plain(name + " " + role.substring(role.indexOf(':') + 1) + " " + studio.game.keywords(role))));
            }
            return all;
        });
    }

    private void refresh() {
        String key = kind + search;
        if (key.equals(foundFor)) return;
        foundFor = key;
        scroll = 0;
        String[] words = plain(search).trim().split(" +");
        List<Entry> first = new ArrayList<>(), then = new ArrayList<>();
        for (Entry e : list()) {
            boolean all = true;
            for (String w : words) all &= e.search.contains(w);
            if (all) (e.search.startsWith(words[0]) ? first : then).add(e);
        }
        first.addAll(then);
        found = first;
    }

    void draw(Canvas c) {
        int w = Math.min(c.width() - 20, 340), h = Math.min(c.height() - 20, 300), x = (c.width() - w) / 2, y = (c.height() - h) / 2;
        Fair.shadow(c, x, y, w, h);
        Fair.board(c, x, y, w, h, true);
        int inside = w - 12, left = x + 6, ry = y + 6;
        int wide = inside / COLUMNS;
        for (int i = 0; i < KINDS.length; i++) {
            String k = KINDS[i];
            boolean can = replacing == 0 || !k.equals(MINE);
            if (ui.button(t("kind." + k.substring(0, k.length() - 1)), left + i % COLUMNS * wide, ry + i / COLUMNS * LINE, wide - 2, 16, Ui.Look.TAB, kind.equals(k), can)) kind = k;
        }
        ry += (KINDS.length + COLUMNS - 1) / COLUMNS * LINE + 2;
        boolean pokemon = kind.equals(Figure.POKEMON);
        String own = switch (kind) {
            case Figure.ITEM -> "objets";
            case Figure.STRUCTURE -> "constructions";
            case Figure.IMAGE -> "images";
            case Figure.MODEL -> "modeles";
            default -> null;
        };
        int fw = inside - (pokemon || own != null ? 62 : 2) - 22;
        search = ui.field("search", search, t(pokemon ? "search.pokemon" : kind.equals(Figure.MOB) ? "search.mob" : "search"), left, ry, fw, false);
        if (pokemon && ui.button(t("shiny"), left + fw + 2, ry, 58, 16, Ui.Look.PAPER, shiny, true)) shiny = !shiny;
        if (own != null && ui.button(t("folder.open"), left + fw + 2, ry, 58, 16, Ui.Look.WOOD, false, true)) studio.game.openFolder(studio.folder.resolve(own));
        if (ui.button("x", left + inside - 20, ry, 18, 16, Ui.Look.WOOD, false, true)) close();
        ry += 20;
        refresh();
        int bottom = y + h - 18;
        boolean names = kind.equals(Figure.STRUCTURE) || kind.equals(Figure.IMAGE) || kind.equals(Figure.MODEL) || kind.equals(MINE) || kind.equals(Figure.PARTICLE);
        String hover = names ? names(c, left, ry, inside, bottom) : icons(c, left, ry, inside, bottom);
        if (hover == null) hover = found.isEmpty() ? t(kind.equals(Figure.IMAGE) ? "empty.image" : kind.equals(Figure.MODEL) ? "empty.model" : kind.equals(MINE) ? "empty.mine" : "empty") : t("found", found.size());
        Fair.centered(c, Fair.fit(c, hover, inside), x + w / 2, y + h - 13, Fair.CREAM);
    }

    private String icons(Canvas c, int x, int y, int w, int bottom) {
        int columns = (w - 6) / CELL, rows = (bottom - y) / CELL;
        clampScroll((found.size() + columns - 1) / columns, rows);
        bar(c, x + w - 4, y, rows * CELL, (found.size() + columns - 1) / columns, rows);
        String hover = null;
        for (int i = 0; i < rows * columns && i + scroll * columns < found.size(); i++) {
            Entry e = found.get(i + scroll * columns);
            int cx = x + i % columns * CELL, cy = y + i / columns * CELL;
            boolean over = ui.over(cx, cy, CELL - 1, CELL - 1);
            Fair.paper(c, cx, cy, CELL - 1, CELL - 1, over ? 0xFFFFE9A8 : Fair.PAPER);
            String role = decorated(e.role);
            studio.game.icon(role, cx + 2, cy + 2);
            if (over) hover = e.name;
            if (ui.hit(cx, cy, CELL - 1, CELL - 1)) pick(role);
        }
        return hover;
    }

    private String names(Canvas c, int x, int y, int w, int bottom) {
        int half = (w - 8) / 2, rows = (bottom - y) / LINE;
        clampScroll((found.size() + 1) / 2, rows);
        bar(c, x + w - 4, y, rows * LINE, (found.size() + 1) / 2, rows);
        String hover = null;
        for (int i = 0; i < rows * 2 && i + scroll * 2 < found.size(); i++) {
            Entry e = found.get(i + scroll * 2);
            int cx = x + i % 2 * (half + 1), cy = y + i / 2 * LINE;
            if (ui.over(cx, cy, half, 16)) hover = e.name;
            if (ui.button(e.name, cx, cy, half, 16, Ui.Look.PAPER, false, true)) {
                if (ui.rightClick && kind.equals(MINE)) {
                    studio.trash("personnages", e.name);
                    lists.remove(MINE);
                    foundFor = null;
                } else {
                    pick(e.role);
                }
            }
        }
        return hover;
    }

    private void clampScroll(int lines, int rows) {
        scroll = Math.max(0, Math.min(scroll, lines - rows));
    }

    private void bar(Canvas c, int x, int y, int h, int lines, int rows) {
        if (lines <= rows) return;
        int bar = Math.max(10, h * rows / lines), at = y + (h - bar) * scroll / (lines - rows);
        c.fill(x, at, x + 2, at + bar, Fair.YELLOW);
    }

    private String decorated(String role) {
        return shiny && kind.equals(Figure.POKEMON) ? role + " shiny" : role;
    }

    private void pick(String role) {
        Figure old = studio.scene.find(replacing);
        if (role.startsWith(MINE)) {
            studio.addCast(role.substring(MINE.length()));
        } else if (old != null) {
            // Les membres d'une autre créature portent d'autres noms.
            if (!old.kind().equals(kind) || !old.isPlayer()) old.limbs.clear();
            old.stance = old.action = "";
            old.role = role;
        } else {
            studio.add(role);
        }
        close();
    }

    private String t(String key, Object... args) {
        return studio.game.text("photostudio." + key, args);
    }
}
