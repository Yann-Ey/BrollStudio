package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.model.Dyes;
import io.github.yanney.photostudio.model.Names;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;

/** Des réglages les uns sous les autres : le nom à gauche, ce qu'on règle à droite. */
final class Rows {
    static final int STEP = 18, TALL = 16;
    private static final int LINES = 11, LINE = 14, PALETTE = 118;

    /** Ce que ces lignes demandent au studio. */
    interface Host {
        String t(String key, Object... args);

        /** Une rubrique est-elle ouverte ? */
        boolean unfolded(String key, boolean usual);

        void unfold(String key, boolean open);

        boolean liked(String key);

        void like(String key, boolean on);
    }

    final Kit k;
    private final Host host;
    int x, y, w;
    /** Largeur de la colonne des noms. */
    int names;
    /** Le trait à gauche d'une rubrique ouverte. */
    private int line = -1;

    Rows(Kit k, Host host, int x, int y, int w) {
        this.k = k;
        this.host = host;
        this.x = x;
        this.y = y;
        this.w = w;
        names = Math.min(112, w * 36 / 100);
    }

    private int next(int h) {
        y += h;
        return y - h;
    }

    // Rubriques

    /** @param state ce que la rubrique dit d'elle-même une fois fermée, ou {@code null} */
    boolean section(Sign sign, String key, boolean usual, String state) {
        done();
        boolean open = host.unfolded(key, usual);
        if (fold(sign, host.t(key), open ? null : state, open)) host.unfold(key, !open);
        if (open) {
            y += 3;
            line = y;
            x += 8;
            w -= 8;
        }
        return open;
    }

    /** Le titre d'une partie qui se replie. @param state écrit à droite, ou {@code null}. @return vrai si on vient de cliquer dessus */
    boolean fold(Sign sign, String label, String state, boolean open) {
        int ry = next(20) + 3;
        if (!k.shows(ry, 16)) return false;
        boolean hover = k.over(x, ry, w, 16);
        k.c.fill(x, ry, x + w, ry + 16, hover ? Kit.HOVER : 0x30FFFFFF);
        sign.in(k.c, x + 2, ry, 14, 16, k.accent);
        String said = state == null ? "" : k.fit(state, w / 2 - 20);
        k.c.text(k.fit(label, w - 40 - k.c.textWidth(said)), x + 20, ry + 4, k.accent);
        k.c.text(said, x + w - 16 - k.c.textWidth(said), ry + 4, Kit.DIM);
        (open ? Sign.DOWN : Sign.RIGHT).in(k.c, x + w - 14, ry, 12, 16, hover ? Kit.TEXT : Kit.DIM);
        return k.hit(x, ry, w, 16);
    }

    /** Ferme la rubrique en cours. */
    void done() {
        if (line < 0) return;
        x -= 8;
        w += 8;
        if (y > line) k.c.fill(x + 2, line, x + 3, y - 2, Kit.EDGE);
        line = -1;
    }

    /** Un petit titre dans une rubrique. */
    void title(String s) {
        int ry = next(15);
        if (!k.shows(ry, 15)) return;
        String shown = k.fit(s, w - 20);
        k.c.text(shown, x, ry + 4, Kit.DIM);
        k.c.fill(x + k.c.textWidth(shown) + 5, ry + 8, x + w, ry + 9, Kit.EDGE);
    }

    void text(String s) {
        StringBuilder row = new StringBuilder();
        y += 2;
        for (String word : (s + " \n").split(" ")) {
            if (word.equals("\n") || k.c.textWidth(row + word) > w - 2) {
                int ry = next(11);
                if (k.shows(ry, 11)) k.c.text(row.toString().trim(), x, ry, Kit.DIM);
                row.setLength(0);
            }
            row.append(word).append(' ');
        }
        y += 4;
    }

    void gap(int h) {
        y += h;
    }

    private void name(String s, int ry) {
        if (s == null) return;
        String shown = k.fit(s, names - 6);
        k.c.text(shown, x, ry + 4, Kit.mix(Kit.DIM, Kit.TEXT, .5f));
        if (!shown.equals(s) && k.over(x, ry, names, TALL)) k.tip(s);
    }

    /** Réserve une ligne haute que l'appelant dessine. @return son haut, ou {@code Integer.MIN_VALUE} si elle n'est pas à l'écran */
    int line(int h, String label) {
        int ry = next(h);
        if (!k.shows(ry, h)) return Integer.MIN_VALUE;
        name(label, ry);
        return ry;
    }

    /** Une ligne d'une liste, avec un petit bouton au bout. @return 1 pour la ligne, 2 pour le bouton */
    int item(Sign sign, String s, Sign end, String tip) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return 0;
        boolean hover = k.over(x, ry, w - 18, TALL);
        k.c.fill(x, ry, x + w - 18, ry + TALL, hover ? Kit.HOVER : Kit.LIFT);
        int at = x + 5;
        if (sign != null) {
            sign.in(k.c, x + 2, ry, 14, TALL, k.accent);
            at = x + 19;
        }
        k.c.text(k.fit(s, x + w - 22 - at), at, ry + 4, Kit.TEXT);
        if (k.icon(end, tip, x + w - 17, ry, 17, TALL, false, true)) return 2;
        return k.hit(x, ry, w - 18, TALL) ? 1 : 0;
    }

    // Boutons

    boolean button(Sign sign, String s, boolean enabled) {
        int ry = next(STEP);
        return k.shows(ry, TALL) && k.button(sign, s, x, ry, w, TALL, false, enabled);
    }

    boolean button(Sign sign, String s) {
        return button(sign, s, true);
    }

    boolean strong(String s, boolean enabled) {
        int ry = next(STEP + 2);
        return k.shows(ry, TALL + 2) && k.strong(s, x, ry, w, TALL + 2, enabled);
    }

    /** Plusieurs boutons côte à côte. @param on ceux qui sont allumés. @return celui qu'on vient de cliquer, ou -1 */
    int buttons(IntPredicate on, Sign[] signs, String... labels) {
        int ry = next(STEP), hit = -1, n = labels.length;
        if (!k.shows(ry, TALL)) return -1;
        for (int i = 0; i < n; i++) {
            int a = x + (w + 2) * i / n, b = x + (w + 2) * (i + 1) / n - 2;
            if (k.button(signs == null ? null : signs[i], labels[i], a, ry, b - a, TALL, on.test(i), true)) hit = i;
        }
        return hit;
    }

    /** @param on le seul allumé, ou -1 */
    int buttons(int on, Sign[] signs, String... labels) {
        return buttons(i -> i == on, signs, labels);
    }

    int buttons(int on, String... labels) {
        return buttons(on, null, labels);
    }

    /** Une valeur entre deux flèches. @return -1, 0 ou 1 */
    int step(String s, String value) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return 0;
        name(s, ry);
        int at = s == null ? 0 : names, bx = x + at, bw = w - at;
        k.c.fill(bx, ry, bx + bw, ry + TALL, Kit.WELL);
        k.centered(k.fit(value, bw - 32), bx + bw / 2, ry + 4, Kit.TEXT);
        boolean back = k.icon(Sign.LEFT, null, bx, ry, 14, TALL, false, true), on = k.icon(Sign.RIGHT, null, bx + bw - 14, ry, 14, TALL, false, true);
        return back ? -1 : on ? 1 : 0;
    }

    /** Dessine une case d'une grille. */
    interface Tile {
        void at(int i, int x, int y, int w);
    }

    /** Des cases côte à côte. Celles qu'on ne voit pas ne sont pas dessinées. */
    void tiles(int columns, int tall, int count, Tile draw) {
        for (int i = 0; i < count; i += columns) {
            int ry = line(tall + 2, null);
            if (ry == Integer.MIN_VALUE) continue;
            for (int n = 0; n < columns && i + n < count; n++) {
                int a = x + (w + 2) * n / columns;
                draw.at(i + n, a, ry, x + (w + 2) * (n + 1) / columns - 2 - a);
            }
        }
    }

    /** Une grille de boutons. */
    void grid(int columns, List<String> ids, UnaryOperator<String> name, Consumer<String> use) {
        for (int i = 0; i < ids.size(); i += columns) {
            int ry = next(STEP);
            if (!k.shows(ry, TALL)) continue;
            for (int n = 0; n < columns && i + n < ids.size(); n++) {
                int a = x + (w + 2) * n / columns, b = x + (w + 2) * (n + 1) / columns - 2;
                if (k.button(name.apply(ids.get(i + n)), a, ry, b - a, TALL, false, true)) use.accept(ids.get(i + n));
            }
        }
    }

    // Réglages

    boolean check(String s, boolean on) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return on;
        boolean hover = k.over(x, ry, w, TALL);
        int bx = x + w - 22;
        String shown = k.fit(s, w - 30);
        k.c.text(shown, x, ry + 4, hover ? Kit.TEXT : Kit.mix(Kit.DIM, Kit.TEXT, .5f));
        if (hover && !shown.equals(s)) k.tip(s);
        k.c.fill(bx, ry + 3, bx + 22, ry + 13, on ? Kit.mix(Kit.WELL, k.accent, .55f) : Kit.LIFT);
        k.c.fill(on ? bx + 12 : bx, ry + 2, on ? bx + 22 : bx + 10, ry + 14, on ? k.accent : hover ? Kit.DIM : Kit.OFF);
        return k.hit(x, ry, w, TALL) != on;
    }

    static String number(double v, int decimals) {
        String s = String.format(Locale.ROOT, "%." + decimals + "f", v);
        return s.matches("-0(\\.0*)?") ? s.substring(1) : s;
    }

    /** « 1,5 » comme « 1.5 » ; ce qui n'est pas un nombre ne change rien. */
    static double parse(String s, double old) {
        try {
            double v = Double.parseDouble(s.trim().replace(',', '.'));
            return Double.isFinite(v) ? v : old;
        } catch (NumberFormatException e) {
            return old;
        }
    }

    /** Un nombre qu'on tape, qu'on tire ou qu'on change avec deux petites flèches. */
    private double box(String id, double value, double min, double max, double step, int decimals, int bx, int ry, int bw) {
        String typed = k.typed(id);
        if (typed != null) value = Math.max(min, Math.min(max, parse(typed, value)));
        String shown = number(value, decimals);
        int at = bx + bw - 9;
        boolean up = k.over(at, ry, 9, TALL / 2), low = k.over(at, ry + TALL / 2, 9, TALL / 2);
        double by = k.fine ? step / 10 : step;
        if (k.hit(at, ry, 9, TALL / 2)) value = Math.min(max, value + by);
        if (k.hit(at, ry + TALL / 2, 9, TALL / 2)) value = Math.max(min, value - by);
        k.field(id, shown, "0", bx, ry, bw - 10, TALL);
        k.c.fill(at, ry, at + 9, ry + TALL, Kit.LIFT);
        Sign.UP.in(k.c, at, ry, 9, TALL / 2, up ? k.accent : Kit.DIM);
        Sign.DOWN.in(k.c, at, ry + TALL / 2, 9, TALL / 2, low ? k.accent : Kit.DIM);
        return value;
    }

    double number(String id, String s, double value, double step, int decimals) {
        return number(id, s, value, -3e7, 3e7, step, decimals);
    }

    double number(String id, String s, double value, double min, double max, double step, int decimals) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return value;
        name(s, ry);
        // Le nom aussi se tire, comme dans les logiciels de montage.
        if (k.hit(x, ry, names - 6, TALL)) k.grab(id, value);
        if (k.holds(id)) value = k.pull(step / 4, min, max);
        return box(id, value, min, max, step, decimals, x + names, ry, w - names);
    }

    float slider(String id, String s, float value, float min, float max, float start, double step, int decimals) {
        return slider(id, s, value, min, max, start, step, decimals, false);
    }

    /** @param doubling la moitié et le double sont à la même distance, pour une taille */
    float slider(String id, String s, float value, float min, float max, float start, double step, int decimals, boolean doubling) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return value;
        name(s, ry);
        int bw = 46, bx = x + names, tx = bx + bw + 4, tw = x + w - tx - 13;
        double typed = box(id, value, doubling ? min : -1e4, 1e4, step, decimals, bx, ry, bw);
        if (typed != value) return (float) typed;
        double lo = doubling ? Math.log(min) : min, hi = doubling ? Math.log(max) : max, v = doubling ? Math.log(value) : value;
        String drag = id + "~";
        boolean mine = k.holds(drag), hover = k.over(tx, ry, tw, TALL);
        int at = tx + (int) Math.round((tw - 3) * Math.max(0, Math.min(1, (v - lo) / (hi - lo))));
        int zero = tx + 1 + (int) Math.round((tw - 3) * Math.max(0, Math.min(1, ((doubling ? Math.log(start) : start) - lo) / (hi - lo))));
        k.c.fill(tx, ry + 6, tx + tw, ry + 10, Kit.WELL);
        k.c.fill(Math.min(at + 1, zero), ry + 6, Math.max(at + 1, zero), ry + 10, Kit.mix(Kit.LIFT, k.accent, .7f));
        k.c.fill(at, ry + 2, at + 3, ry + 14, mine || hover ? 0xFFFFFFFF : k.accent);
        if (k.hit(tx, ry, tw, TALL)) {
            if (k.rightClick) return start;
            // On attrape le curseur là où l'on clique, sauf avec Maj, qui part de la valeur actuelle.
            k.grab(drag, k.fine ? v : lo + (hi - lo) * Math.max(0, Math.min(1, (k.mouseX - tx - 1) / (double) (tw - 3))));
            mine = true;
        }
        boolean moved = Math.abs(value - start) > 1e-4;
        if (moved) {
            if (k.icon(Sign.RESET, host.t("reset"), x + w - 11, ry, 11, TALL, false, true)) return start;
        }
        if (!mine) return value;
        double to = k.pull((hi - lo) / tw, lo, hi);
        return (float) (doubling ? Math.exp(to) : to);
    }

    /** Une part de 0 à 1, montrée de 0 à 100. */
    float percent(String id, String s, float value, float min, float start) {
        float shown = slider(id, s, value * 100, min * 100, 100, start * 100, 5, 0);
        return shown == value * 100 ? value : Math.max(min, Math.min(1, shown / 100));
    }

    String field(String id, String s, String value, String hint) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return value;
        name(s, ry);
        int at = s == null ? 0 : names;
        return k.field(id, value, hint, x + at, ry, w - at, TALL);
    }

    /** Une liste qui s'ouvre, avec une recherche. @param likes le début de la clé des préférés, ou {@code null} */
    void choice(String id, String s, String now, List<String> all, UnaryOperator<String> name, String likes, Consumer<String> use) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return;
        name(s, ry);
        int at = s == null ? 0 : names, bx = x + at, bw = w - at;
        boolean hover = k.over(bx, ry, bw, TALL), open = k.renew(id, p -> list(p, now, all, name, likes, use));
        k.c.fill(bx, ry, bx + bw, ry + TALL, hover || open ? Kit.HOVER : Kit.LIFT);
        k.c.text(k.fit(name.apply(now), bw - 20), bx + 5, ry + 4, Kit.TEXT);
        Sign.DOWN.in(k.c, bx + bw - 14, ry, 12, TALL, hover || open ? k.accent : Kit.DIM);
        if (!k.hit(bx, ry, bw, TALL)) return;
        boolean search = all.size() > LINES - 1;
        int h = Math.min(LINES, all.size()) * LINE + 4 + (search ? 19 : 0);
        k.open(id, bx, ry + TALL + 2, bw, h, ry, p -> list(p, now, all, name, likes, use));
        if (search) k.focus(id + "?", "");
    }

    private void list(Kit.Popup p, String now, List<String> all, UnaryOperator<String> name, String likes, Consumer<String> use) {
        int ry = p.y + 2;
        if (all.size() > LINES - 1) {
            p.search = k.field(p.id + "?", p.search, host.t("search.type"), p.x + 2, ry, p.w - 4, TALL);
            ry += 19;
        }
        String wanted = Names.plain(p.search).trim();
        List<String> first = new ArrayList<>(), then = new ArrayList<>();
        for (String o : all) {
            if (!wanted.isEmpty() && !Names.plain(name.apply(o) + " " + o).contains(wanted)) continue;
            (likes != null && host.liked(likes + o) ? first : then).add(o);
        }
        first.addAll(then);
        int shown = (p.y + p.h - 2 - ry) / LINE;
        p.scroll = Math.max(0, Math.min(p.scroll, first.size() - shown));
        if (first.isEmpty()) k.c.text(host.t("empty"), p.x + 6, ry + 3, Kit.OFF);
        int wide = p.w - (likes == null ? 6 : 20);
        for (int i = 0; i < shown && i + p.scroll < first.size(); i++) {
            String o = first.get(i + p.scroll);
            int oy = ry + i * LINE;
            boolean over = k.over(p.x + 2, oy, wide, LINE), mine = o.equals(now);
            if (over || mine) k.c.fill(p.x + 2, oy, p.x + p.w - 4, oy + LINE, mine ? Kit.mix(Kit.LIFT, k.accent, .32f) : Kit.HOVER);
            String label = name.apply(o), cut = k.fit(label, wide - 6);
            k.c.text(cut, p.x + 6, oy + 3, mine ? 0xFFFFFFFF : Kit.TEXT);
            if (over && !cut.equals(label)) k.tip(label);
            if (likes != null) {
                boolean liked = host.liked(likes + o);
                if (k.icon(liked ? Sign.HEART : Sign.WISH, host.t("like"), p.x + p.w - 17, oy, 12, LINE, liked, true)) host.like(likes + o, !liked);
            }
            if (k.hit(p.x + 2, oy, wide, LINE)) {
                use.accept(o);
                k.shut();
                return;
            }
        }
        bar(k, p.x + p.w - 3, ry, shown * LINE, first.size(), shown, p.scroll);
    }

    static void bar(Kit k, int x, int y, int h, int lines, int shown, int at) {
        if (lines <= shown) return;
        int tall = Math.max(10, h * shown / lines), from = y + (h - tall) * at / (lines - shown);
        k.c.fill(x, from, x + 2, from + tall, k.accent);
    }

    /** Une case de couleur : le texte à droite, la palette en cliquant. */
    void color(String id, String s, int value, int start, IntConsumer set) {
        int ry = next(STEP);
        if (!k.shows(ry, TALL)) return;
        name(s, ry);
        int bx = x + names;
        swatch(id, value, bx, ry, 24, set);
        String typed = k.typed(id + "#");
        if (typed != null) {
            int now = Dyes.parse(typed, value);
            if (now != value) set.accept(now);
        }
        k.field(id + "#", Dyes.hex(value), "FFFFFF", bx + 27, ry, w - names - 27 - 13, TALL);
        if (value != start && k.icon(Sign.RESET, host.t("reset"), x + w - 11, ry, 11, TALL, false, true)) set.accept(start);
    }

    /** La pastille seule, qui ouvre la palette. */
    void swatch(String id, int value, int bx, int ry, int bw, IntConsumer set) {
        k.c.fill(bx, ry, bx + bw, ry + TALL, k.over(bx, ry, bw, TALL) ? 0xFFFFFFFF : Kit.EDGE);
        k.c.fill(bx + 1, ry + 1, bx + bw - 1, ry + TALL - 1, 0xFF000000 | value);
        k.renew(id, p -> palette(p, value, set));
        if (k.hit(bx, ry, bw, TALL)) k.open(id, bx, ry + TALL + 2, 148, PALETTE, ry, p -> palette(p, value, set));
    }

    private void palette(Kit.Popup p, int value, IntConsumer set) {
        for (int i = 0; i < Dyes.COUNT; i++) {
            int bx = p.x + 4 + i % 8 * 18, by = p.y + 4 + i / 8 * 16, color = Dyes.color(i);
            k.c.fill(bx, by, bx + 16, by + 14, color == value ? 0xFFFFFFFF : Kit.EDGE);
            k.c.fill(bx + 1, by + 1, bx + 15, by + 13, 0xFF000000 | color);
            if (k.over(bx, by, 16, 14)) k.tip(host.t("dye." + i));
            if (k.hit(bx, by, 16, 14)) set.accept(color);
        }
        float[] hsv = java.awt.Color.RGBtoHSB(value >> 16 & 255, value >> 8 & 255, value & 255, null);
        // Un gris n'a pas de teinte : on garde celle qu'on était en train de régler.
        if (p.search.isEmpty() || java.awt.Color.HSBtoRGB(memory(p, 0), memory(p, 1), memory(p, 2)) << 8 != value << 8) p.search = hsv[0] + " " + hsv[1] + " " + hsv[2];
        float[] now = {memory(p, 0), memory(p, 1), memory(p, 2)};
        for (int i = 0; i < 3; i++) {
            int by = p.y + 40 + i * 26, bx = p.x + 4, bw = p.w - 8;
            k.c.text(host.t("color." + i), bx, by, Kit.DIM);
            by += 10;
            for (int n = 0; n < 35; n++) {
                float[] at = now.clone();
                at[i] = n / 34f;
                k.c.fill(bx + bw * n / 35, by, bx + bw * (n + 1) / 35, by + 11, 0xFF000000 | java.awt.Color.HSBtoRGB(at[0], at[1], at[2]));
            }
            int cursor = bx + Math.round((bw - 3) * now[i]);
            k.c.fill(cursor - 1, by - 1, cursor + 4, by + 12, Kit.WELL);
            k.c.fill(cursor, by, cursor + 3, by + 11, 0xFFFFFFFF);
            String id = p.id + "~" + i;
            if (k.hit(bx, by - 1, bw, 13)) k.grab(id, (k.mouseX - bx) / (double) bw);
            if (!k.holds(id)) continue;
            now[i] = (float) k.pull(1.0 / bw, 0, 1);
            p.search = now[0] + " " + now[1] + " " + now[2];
            set.accept(java.awt.Color.HSBtoRGB(now[0], now[1], now[2]) & 0xFFFFFF);
        }
    }

    private static float memory(Kit.Popup p, int i) {
        return Float.parseFloat(p.search.split(" ")[i]);
    }
}
