package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.link.Link;
import io.github.yanney.brollstudio.sort.Card;
import io.github.yanney.brollstudio.sort.Deck;
import io.github.yanney.brollstudio.sort.Fault;
import io.github.yanney.brollstudio.sort.Reel;
import io.github.yanney.brollstudio.ui.Ui.Look;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Un plan à la fois, en grand : oui, non, plus tard, ou le même moment sous un autre angle. */
final class SortPage {
    /** Le milieu de la matinée : tout est clair et rien n'est écrasé. */
    private static final int DAYLIGHT = 4000;

    private final Menu m;
    private final Deck deck;
    private final Settings set;
    private final Sheets sheets = new Sheets();
    /** Depuis quand le plan à l'écran tourne. */
    private Deck.Item playing;
    private long since;

    SortPage(Menu m) {
        this.m = m;
        deck = m.studio.deck;
        set = m.studio.settings;
    }

    void close() {
        sheets.close();
    }

    void key(Menu.Key k, long now) {
        m.note = "";
        switch (k) {
            case RIGHT -> deck.choose(Card.Choice.YES, now);
            case LEFT -> deck.choose(Card.Choice.NO, now);
            case DOWN -> deck.choose(Card.Choice.LATER, now);
            case UP -> {
                String plan = m.studio.angle(deck.current());
                if (plan != null) wish(plan, -1, now);
            }
            default -> deck.undo(now);
        }
    }

    private void wish(String plan, int hour, long now) {
        deck.wish(new Card.Wish(plan, hour), now);
        m.studio.link.wished();
    }

    void draw(PictureCanvas c, int x, int y, int w, int bottom) {
        Deck.Item now = deck.current();
        sheets.keep(c, now, deck.following());
        int side = Math.clamp(w * 22 / 100, 108, 160), room = w - side - 18, high = Math.min(bottom - y - 42, room * 9 / 16), wide = high * 16 / 9;
        x += (w - wide - side - 18) / 2;
        y += Math.max(0, bottom - y - 42 - high) / 3;
        picture(c, now, x, y, wide, high);
        choices(now, x, y + high + 24, wide);
        outcome(now, x + wide + 18, y, side, Math.min(bottom, y + Math.max(high + 42, 200)));
    }

    private void picture(PictureCanvas c, Deck.Item now, int x, int y, int w, int h) {
        c.fill(x, y, x + w, y + h, Ui.WELL);
        int line = y + h + 8;
        if (now == null) {
            boolean asked = deck.count(k -> k.wish != null) > 0;
            String key = deck.view() != Deck.View.NEW ? "sort.none" : asked ? "sort.angles.help" : deck.count(k -> k.choice != null) > 0 ? "sort.over" : "sort.help";
            m.ui.centered(m.tr(key + ".title"), x + w / 2, y + h / 2 - 20, Ui.TEXT);
            m.text(m.tr(key), x + 20, y + h / 2 - 4, w - 40, Ui.DIM, true);
            return;
        }
        Card card = now.card();
        long ms = System.currentTimeMillis();
        if (!now.equals(playing)) {
            playing = now;
            since = ms;
        }
        double rate = Math.max(Reel.FPS, card.frames / Math.max(.1, card.seconds)), shown = card.frames / rate, at = (ms - since) / 1000. % Math.max(.1, shown);
        // Tant que la première image n'est pas là, le plan ne démarre pas.
        if (!sheets.draw(c, now, Math.min(card.frames - 1, (int) (at * rate)), x, y, w, h)) {
            since = ms;
            m.ui.centered(m.tr("loading"), x + w / 2, y + h / 2 - 4, Ui.DIM);
        }
        c.fill(x, y + h, x + w, y + h + 2, Ui.LIFT);
        c.fill(x, y + h, x + (int) (w * at / Math.max(.1, shown)), y + h + 2, Ui.ACCENT);
        int tx = x + 5;
        for (Fault f : card.faults) tx = tag(m.tr("fault." + f.id()), tx, y + 5, Ui.BAD);
        if (card.dark) tx = tag(m.tr("sort.dark"), tx, y + 5, Ui.ACCENT);
        if (deck.view() == Deck.View.MOMENT && card.choice != null) tx = tag(m.tr("sort.was." + card.choice.name().toLowerCase(Locale.ROOT)), tx, y + 5, Ui.TEXT);
        if (card.seconds > shown * 1.2) tag(m.tr("fast", Menu.one(Math.rint(card.seconds / shown * 10) / 10)), tx, y + 5, Ui.TEXT);
        String place = deck.position() + " / " + deck.total();
        m.ui.right(place, x + w, line, Ui.DIM);
        String angle = card.angle(), moment = Fair.fit(c, card.moment(), w - c.textWidth(place) - 12);
        c.text(moment, x, line, Ui.TEXT);
        int left = w - c.textWidth(place) - c.textWidth(moment) - 24;
        if (!angle.isEmpty() && left > 30) c.text(Fair.fit(c, angle, left), x + c.textWidth(moment) + 8, line, Ui.DIM);
    }

    private int tag(String s, int x, int y, int color) {
        int w = m.ui.c.textWidth(s) + 8;
        m.ui.c.fill(x, y, x + w, y + 13, 0xD00C0A10);
        m.ui.c.text(s, x + 4, y + 3, color);
        return x + w + 3;
    }

    private void choices(Deck.Item now, int x, int y, int w) {
        List<String> labels = new ArrayList<>(List.of("no", "later", "angle", "yes"));
        // Refaire de jour n'a de sens que pour un plan trop sombre.
        if (now != null && now.card().dark && m.studio.plan(now.card()) != null) labels.add(3, "day");
        String[] arrows = labels.stream().map(k -> m.tr("sort." + k + ".key")).toArray(String[]::new), plain = labels.stream().map(k -> m.tr("sort." + k)).toArray(String[]::new);
        int gaps = 4 * (labels.size() - 1);
        String[] shown = sum(arrows) + 12 * arrows.length + gaps <= w ? arrows : plain;
        int spare = (w - gaps - sum(shown)) / shown.length;
        long time = System.currentTimeMillis();
        for (int i = 0; i < shown.length; i++) {
            String k = labels.get(i);
            int bw = i == shown.length - 1 ? 0 : m.ui.c.textWidth(shown[i]) + spare;
            // Le « oui » finit pile au bord de l'image.
            int to = bw == 0 ? w : bw;
            boolean possible = now != null && (!k.equals("angle") || m.studio.angle(now) != null);
            if (m.ui.button(shown[i], x, y, to, 18, k.equals("yes") ? Look.STRONG : Look.PLAIN, false, possible)) switch (k) {
                case "yes" -> key(Menu.Key.RIGHT, time);
                case "no" -> key(Menu.Key.LEFT, time);
                case "later" -> key(Menu.Key.DOWN, time);
                case "angle" -> key(Menu.Key.UP, time);
                default -> wish(m.studio.plan(now.card()), DAYLIGHT, time);
            }
            x += to + 4;
            w -= to + 4;
        }
    }

    private int sum(String[] labels) {
        int all = 0;
        for (String s : labels) all += m.ui.c.textWidth(s);
        return all;
    }

    /** Ce qu'on fait des plans choisis, et ceux qu'on ne voit pas. */
    private void outcome(Deck.Item now, int x, int y, int w, int bottom) {
        Ui ui = m.ui;
        boolean free = !m.studio.link.asked();
        int wanted = deck.count(Card::wanted), wishes = deck.count(k -> k.wish != null), row = y;
        if (deck.view() == Deck.View.MOMENT) {
            if (ui.button(m.tr("back.recap"), x, row, w, 16, Look.PLAIN, false, true)) {
                deck.sort(null);
                m.go(Menu.Tab.GAMES);
                return;
            }
            row += 24;
        }
        if (wishes > 0) {
            if (ui.button(m.tr(wishes > 1 ? "sort.angles.many" : "sort.angles", wishes), x, row, w, 20, now == null ? Look.STRONG : Look.PLAIN, false, free)) prepare();
            row += 24;
        }
        if (ui.button(m.tr("sort.export", wanted), x, row, w, 20, now == null && wishes == 0 ? Look.STRONG : Look.PLAIN, false, wanted > 0 && free)) {
            m.studio.link.finish();
            m.leave();
        }
        row += 24;
        Settings.Format[] formats = Settings.Format.values();
        String[] names = new String[formats.length];
        for (int i = 0; i < names.length; i++) names[i] = m.tr("sort.format." + formats[i].name().toLowerCase(Locale.ROOT));
        set.format = formats[ui.choice(names, set.format.ordinal(), x, row, w, 15)];
        row += 20;
        long guess = deck.estimate(deck.wanted() * (set.format == Settings.Format.BOTH ? 2 : 1));
        if (wanted > 0 && guess > 0) ui.c.text(Fair.fit(ui.c, m.tr("sort.guess", Link.time(guess)), w), x, row, Ui.DIM);
        row += 16;
        pile("sort.aside", Deck.View.ASIDE, deck.count(Card::aside), x, row, w);
        pile("sort.refused", Deck.View.REFUSED, deck.count(k -> k.choice == Card.Choice.NO && k.frames > 0), x, row + 16, w);
        row += 36;
        if (ui.button(m.tr("sort.undo"), x, row, w, 16, Look.PLAIN, false, deck.undoable())) key(Menu.Key.BACKSPACE, System.currentTimeMillis());
        row += 24;
        if (row + 16 > bottom) return;
        if (ui.button(m.tr("sort.prepare"), x, bottom - 18, w, 18, Look.PLAIN, false, free)) prepare();
        String waiting = !free && !m.studio.moments.replaying() && m.studio.game.playing() ? m.tr("sort.waiting") : m.note;
        if (!waiting.isEmpty() && row < bottom - 30) ui.c.text(Fair.fit(ui.c, waiting, w), x, bottom - 30, Ui.ACCENT);
        long[] spent = deck.spent();
        String[] steps = {"sort.preparing", "sort.sorting", "sort.exporting"};
        for (int i = 0; i < 3; i++) if (spent[i] > 0 && row < bottom - 44) {
            ui.c.text(m.tr(steps[i]), x, row, Ui.OFF);
            ui.right(Link.time(spent[i]), x + w, row, Ui.OFF);
            row += 11;
        }
    }

    private void prepare() {
        m.studio.link.prepare(null);
        m.leave();
    }

    /** Une ligne : ce que c'est, et combien il y en a. */
    private void pile(String key, Deck.View v, int count, int x, int y, int w) {
        boolean open = deck.view() == v, possible = count > 0 || open, hover = possible && m.ui.over(x, y, w, 15);
        if (open || hover) m.ui.c.fill(x, y, x + w, y + 15, open ? Ui.EDGE : Ui.LIFT);
        m.ui.c.fill(x, y + 15, x + w, y + 16, Ui.HAIR);
        int color = !possible ? Ui.OFF : open || hover ? Ui.TEXT : Ui.DIM;
        m.ui.c.text(m.tr(key), x + 4, y + 4, color);
        m.ui.right(String.valueOf(count), x + w - 4, y + 4, color);
        if (possible && m.ui.hit(x, y, w, 16)) {
            deck.show(open ? Deck.View.NEW : v);
            m.note = "";
        }
    }
}
