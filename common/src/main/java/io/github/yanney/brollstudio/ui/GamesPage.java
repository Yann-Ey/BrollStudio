package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.recap.Ready;
import io.github.yanney.brollstudio.recap.Recap;
import io.github.yanney.brollstudio.recap.Recaps;
import io.github.yanney.brollstudio.sort.Deck;
import io.github.yanney.brollstudio.sort.Pile;
import io.github.yanney.brollstudio.ui.Ui.Look;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Les parties filmées, le résumé de l'une d'elles, et le contrôle avant d'en commencer une. */
final class GamesPage {
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("H:mm"), DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final int GAME = 32, MOMENT = 15;

    private final Menu m;
    private final Ui ui;
    private final Deck deck;
    private final Recaps recaps;

    GamesPage(Menu m) {
        this.m = m;
        ui = m.ui;
        deck = m.studio.deck;
        recaps = m.studio.link.recaps;
    }

    void draw(int x, int y, int w, int bottom) {
        if (m.reading() == null) list(x, y, w, bottom);
        else recap(x, y, w, bottom);
    }

    private void list(int x, int y, int w, int bottom) {
        List<Recaps.Party> all = recaps.parties();
        if (all == null || all.isEmpty()) {
            String key = all == null ? "loading" : "games.none";
            m.text(m.tr(key), x + w / 2 - 140, y + (bottom - y) / 2 - 16, 280, Ui.DIM, true);
            return;
        }
        boolean free = !m.studio.link.asked();
        ui.c.text(m.note.isEmpty() ? m.tr(all.size() > 1 ? "games.many" : "games.one", all.size()) : m.note, x + 4, y + 4, m.note.isEmpty() ? Ui.DIM : Ui.ACCENT);
        int visible = Math.max(1, (bottom - y - 22) / GAME), from = m.scroll(all.size(), visible), row = y + 22;
        ui.bar(x + w + 5, row, visible * GAME, from, visible, all.size());
        for (Recaps.Party p : all.subList(from, Math.min(all.size(), from + visible))) {
            game(p, free, x, row, w);
            row += GAME;
        }
    }

    private void game(Recaps.Party p, boolean free, int x, int y, int w) {
        if (ui.over(x, y, w, GAME - 1)) ui.c.fill(x, y, x + w, y + GAME - 1, 0xFF1C1822);
        ui.c.fill(x, y + GAME - 1, x + w, y + GAME, Ui.HAIR);
        int act = Math.clamp(w * 24 / 100, 92, 126), open = 58, ax = x + w - act - 4, by = y + 7;
        ui.c.text(Fair.fit(ui.c, world(p.world()), w - act - open - 24), x + 4, y + 6, Ui.TEXT);
        String under = when(p.when()) + " · " + m.tr("minutes", Math.max(1, Math.round(p.seconds() / 60.))) + " · " + m.tr(p.moments() > 1 ? "moments.many" : "moments.one", p.moments());
        ui.c.text(Fair.fit(ui.c, under, w - act - open - 24), x + 4, y + 17, Ui.DIM);
        if (ui.button(m.tr("games.recap"), ax - open - 4, by, open, 17, Look.PLAIN, false, true)) m.read(p.id());
        Pile pile = deck.find(p.id());
        int n = deck.waiting(p.id());
        if (n > 0) {
            if (ui.button(m.tr("games.sort", n), ax, by, act, 17, Look.CALL, false, true)) {
                deck.sort(p.id());
                m.go(Menu.Tab.SORT);
            }
        } else if (pile == null || !pile.ready || pile.wishing()) {
            if (p.replay() == null) ui.centered(Fair.fit(ui.c, m.tr("games.gone"), act), ax + act / 2, by + 5, Ui.OFF);
            else if (ui.button(m.tr("games.prepare"), ax, by, act, 17, Look.PLAIN, false, free)) {
                m.studio.link.prepare(p.id());
                m.leave();
            }
        } else {
            ui.centered(m.tr(pile.cards.isEmpty() ? "games.empty" : "games.sorted"), ax + act / 2, by + 5, Ui.OFF);
        }
    }

    private String when(long time) {
        ZonedDateTime t = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault());
        long days = t.toLocalDate().until(LocalDate.now(), java.time.temporal.ChronoUnit.DAYS);
        return days == 0 ? m.tr("today", HOUR.format(t)) : days == 1 ? m.tr("yesterday", HOUR.format(t)) : m.tr("day", DAY.format(t), HOUR.format(t));
    }

    /** Tout ce qui s'est passé, dans l'ordre. Un clic sur une ligne montre ses plans. */
    private void recap(int x, int y, int w, int bottom) {
        if (ui.button(m.tr("back.games"), x, y, ui.c.textWidth(m.tr("back.games")) + 12, 16, Look.PLAIN, false, true)) {
            m.read(null);
            return;
        }
        Recap r = recaps.recap(m.reading());
        if (r == null) {
            ui.centered(m.tr("loading"), x + w / 2, y + (bottom - y) / 2, Ui.DIM);
            return;
        }
        int tx = x + ui.c.textWidth(m.tr("back.games")) + 24;
        ui.c.text(Fair.fit(ui.c, world(r.world()), w / 2), tx, y + 4, Ui.TEXT);
        ui.right((r.start() > 0 ? when(r.start()) + " · " : "") + m.tr("minutes", Math.max(1, Math.round(r.seconds() / 60.))), x + w, y + 4, Ui.DIM);
        int top = m.text(recaps.counts(r), x + 4, y + 24, w - 8, Ui.DIM, false) + 5;
        ui.c.fill(x, top - 1, x + w, top, Ui.LIFT);
        List<Recap.Entry> all = r.entries();
        int visible = Math.max(1, (bottom - top) / MOMENT), from = m.scroll(all.size(), visible), row = top;
        ui.bar(x + w + 5, top, visible * MOMENT, from, visible, all.size());
        for (Recap.Entry e : all.subList(from, Math.min(all.size(), from + visible))) {
            entry(e, x, row, w);
            row += MOMENT;
        }
    }

    private void entry(Recap.Entry e, int x, int y, int w) {
        int plans = deck.count(m.reading(), e.filmed()), ty = y + 4;
        boolean star = ui.over(x, y, 18, MOMENT), line = !star && ui.over(x, y, w, MOMENT);
        if (line && plans > 0) ui.c.fill(x, y, x + w, y + MOMENT, 0xFF1C1822);
        star(x + 4, y + 3, e.star() ? Ui.ACCENT : star ? Ui.DIM : Ui.EDGE);
        // L'heure de la vidéo d'OBS se lit mieux que celle du replay, qui sert faute de mieux.
        ui.c.text(Recap.clock(e.at()), x + 22, ty, e.video() == null ? Ui.OFF : Ui.DIM);
        ui.c.fill(x + 68, y + 5, x + 73, y + 10, 0xFF000000 | e.kind().color);
        String count = plans == 0 ? "" : m.tr(plans > 1 ? "recap.plans" : "recap.plan", plans);
        ui.c.text(Fair.fit(ui.c, e.name(), w - 90 - ui.c.textWidth(count)), x + 79, ty, Ui.TEXT);
        ui.right(count, x + w - 4, ty, line ? Ui.ACCENT : Ui.DIM);
        if (ui.hit(x, y, 18, MOMENT)) recaps.star(e);
        else if (plans > 0 && ui.hit(x + 18, y, w - 18, MOMENT)) {
            deck.show(m.reading(), e.filmed());
            m.go(Menu.Tab.SORT);
        }
    }

    /** Une étoile de neuf points de côté. */
    private void star(int x, int y, int color) {
        int[][] lines = {{4, 5}, {4, 5}, {3, 6}, {0, 9}, {1, 8}, {2, 7}, {2, 7}, {1, 8}, {1, 3}};
        for (int i = 0; i < lines.length; i++) ui.c.fill(x + lines[i][0], y + i, x + lines[i][1], y + i + 1, color);
        ui.c.fill(x + 6, y + 8, x + 8, y + 9, color);
        ui.c.fill(x + 4, y + 7, x + 5, y + 8, Ui.BACK | 0xFF000000);
    }

    // ---------------------------------------------------------------- avant de tourner

    void ready(int x, int y, int w, int bottom) {
        List<Ready.Check> all = recaps.checks(System.currentTimeMillis());
        if (all == null) {
            ui.centered(m.tr("loading"), x + w / 2, y + (bottom - y) / 2, Ui.DIM);
            return;
        }
        int high = Math.min(30, (bottom - y - 26) / all.size());
        y += Math.max(0, bottom - y - 26 - high * all.size()) / 3;
        long wrong = all.stream().filter(k -> k.state() != Ready.State.GOOD).count();
        ui.c.text(wrong == 0 ? m.tr("ready.good") : m.tr(wrong > 1 ? "ready.many" : "ready.one", wrong), x, y + 4, wrong == 0 ? Ui.GOOD : Ui.TEXT);
        y += 22;
        ui.c.fill(x, y, x + w, y + 1, Ui.LIFT);
        for (Ready.Check k : all) {
            int color = k.state() == Ready.State.GOOD ? Ui.GOOD : k.state() == Ready.State.CARE ? Ui.ACCENT : Ui.BAD, mid = y + high / 2;
            ui.c.fill(x + 4, mid - 3, x + 10, mid + 3, color);
            ui.c.text(m.tr("ready." + k.key()), x + 20, mid - 9, Ui.TEXT);
            ui.c.text(Fair.fit(ui.c, m.tr("ready." + k.key() + "." + k.say(), k.args()), w - 22), x + 20, mid + 2, Ui.DIM);
            ui.c.fill(x, y + high - 1, x + w, y + high, Ui.HAIR);
            y += high;
        }
    }

    private String world(String name) {
        return name == null ? m.tr("games.unknown") : name;
    }
}
