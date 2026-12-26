package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.actor.Take;
import io.github.yanney.brollstudio.camera.CameraMove;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shot;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.scene.Scene;
import io.github.yanney.brollstudio.scene.SceneLibrary;
import io.github.yanney.brollstudio.ui.Ui.Look;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Filmer soi-même : un mouvement, une scène toute faite, des prises jouées, ou une liste de plans. */
final class FilmPage {
    private static final double[] SPEEDS = {.1, .25, .5, 1, 2, 4};
    private static final int ROW = 18;

    /** Gardé d'une ouverture à l'autre. */
    private static String source = Shot.SELF;
    private static int scene;
    private static final List<String> roles = new ArrayList<>();

    private final Menu m;
    private final Ui ui;
    private final Studio studio;
    private final Settings set;

    FilmPage(Menu m) {
        this.m = m;
        ui = m.ui;
        studio = m.studio;
        set = studio.settings;
    }

    void film(int x, int y, int w, int bottom) {
        String[] sources = {Shot.SELF, Shot.TARGET, Shot.TAKES};
        for (int i = 0; i < 3; i++) {
            boolean possible = i == 0 || i == 1 && studio.game.target(1) != null || i == 2 && !studio.library.playable(studio.game.dimension()).isEmpty();
            if (!possible && source.equals(sources[i])) source = Shot.SELF;
            int from = x + w * i / 3, to = x + w * (i + 1) / 3 - (i < 2 ? 1 : 0);
            if (ui.button(m.tr("source." + sources[i]), from, y, to - from, 17, Look.PLAIN, source.equals(sources[i]), possible)) source = sources[i];
        }
        CameraMove[] moves = CameraMove.values();
        int at = 0;
        for (CameraMove move : moves) {
            if (cell(studio.game.text("brollstudio.move." + move.id()), at++, x, y + 25, w, set.move.equals(move.id()))) set.move = move.id();
        }
        int row = y + 31 + (moves.length + 3) / 4 * 19;
        int d = ui.stepper(m.tr("seconds"), Menu.one(set.seconds) + " s", x, row, w, ROW);
        set.seconds = Math.clamp(set.seconds + d * (set.seconds + d * .1 < 3 ? .5 : 1), .5, 60);
        set.speed = Menu.step(SPEEDS, set.speed, ui.stepper(m.tr("speed"), m.speed(set.speed), x, row + ROW, w, ROW));
        set.distance = Math.clamp(set.distance + .1 * ui.stepper(m.tr("distance"), Math.round(set.distance * 100) + " %", x, row + 2 * ROW, w, ROW), .3, 5);
        actions(List.of(shot()), x, w, bottom);
    }

    /** Une case d'une grille de quatre colonnes. */
    private boolean cell(String label, int i, int x, int y, int w, boolean selected) {
        int from = x + w * (i % 4) / 4, to = x + w * (i % 4 + 1) / 4 - (i % 4 < 3 ? 2 : 0);
        return ui.button(label, from, y + i / 4 * 19, to - from, 17, Look.PLAIN, selected, true);
    }

    private Shot shot() {
        Shot s = new Shot();
        s.name = set.move;
        s.source = source;
        s.move = set.move;
        s.seconds = set.seconds;
        s.speed = set.speed;
        s.distance = set.distance;
        return s;
    }

    /** Trois boutons en bas, le plus important à droite. */
    private void actions(List<Shot> shots, int x, int w, int bottom) {
        int bw = (w - 8) / 3, y = bottom - 20;
        if (ui.button(m.tr("preview"), x, y, bw, 20, Look.PLAIN, false, true)) studio.film(shots, false);
        if (ui.button(m.tr("add"), x + bw + 4, y, bw, 20, Look.PLAIN, false, true)) {
            studio.library.queue.addAll(shots);
            m.note = m.tr("added", shots.size());
        }
        if (ui.button(shots.size() > 1 ? m.tr("film_all", shots.size()) : m.tr("film"), x + 2 * bw + 8, y, w - 2 * bw - 8, 20, Look.STRONG, false, true)) studio.film(shots, true);
        note(x, y, w);
    }

    private void note(int x, int y, int w) {
        if (!m.note.isEmpty()) ui.centered(Fair.fit(ui.c, m.note, w), x + w / 2, y - 12, Ui.ACCENT);
    }

    void scenes(int x, int y, int w, int bottom) {
        List<Scene> all = SceneLibrary.all(studio.game.cobblemon());
        scene = Math.min(scene, all.size() - 1);
        for (int i = 0; i < all.size(); i++) {
            if (cell(studio.game.text("brollstudio.scene." + all.get(i).id), i, x, y, w, scene == i)) {
                scene = i;
                roles.clear();
            }
        }
        Scene s = all.get(scene);
        while (roles.size() < s.roles.size()) roles.add("");
        int top = y + (all.size() + 3) / 4 * 19 + 8, shown = 0, focused = -1, fw = (w + 4) / 2;
        for (int i = 0; i < s.roles.size(); i++) {
            // Les accessoires (la Poké Ball qui vole) ne se choisissent pas.
            if (s.roles.get(i).startsWith("item:")) continue;
            int fx = x + shown % 2 * fw, fy = top + shown / 2 * 20;
            roles.set(i, ui.field("role" + i, roles.get(i), s.roles.get(i), fx, fy, fw - 4));
            if (ui.focused("role" + i)) focused = i;
            shown++;
        }
        if (focused >= 0) suggestions(focused, x, bottom - 48, w);
        Subject me = studio.game.self(1);
        actions(Shot.of(s, roles, me.feet().add(Vec.heading(me.yaw()).scale(3)), me.yaw()), x, w, bottom);
    }

    private void suggestions(int role, int x, int y, int w) {
        int at = x;
        for (String s : studio.game.suggest(roles.get(role))) {
            int bw = ui.c.textWidth(s) + 10;
            if (at + bw > x + w) break;
            if (ui.button(s, at, y, bw, 14, Look.PLAIN, false, true)) roles.set(role, s);
            at += bw + 3;
        }
    }

    void takes(int x, int y, int w, int bottom) {
        List<Take> list = studio.library.takes;
        set.role = ui.field("take", set.role, "player", x, y + 1, w - 124);
        if (ui.button(m.tr("record"), x + w - 120, y, 120, 18, Look.STRONG, false, true)) studio.recordTake(set.role.isBlank() ? "player" : set.role);
        int row = y + 26, visible = Math.max(1, (bottom - row) / 19);
        int from = m.scroll(list.size(), visible);
        if (list.isEmpty()) m.text(m.tr("takes.help"), x + 20, row + 20, w - 40, Ui.DIM, true);
        for (int i = from; i < Math.min(list.size(), from + visible); i++, row += 19) {
            Take t = list.get(i);
            boolean here = t.dimension.equals(studio.game.dimension());
            if (ui.button(t.name + "  " + Menu.one(t.ticks() / 20.0) + " s", x, row, w / 2 - 14, 16, Look.PLAIN, t.enabled && here, here)) {
                t.enabled = !t.enabled;
                studio.library.save(t);
            }
            String role = ui.field("take" + i, t.role, "player", x + w / 2 - 10, row, w / 2 - 14);
            if (!role.equals(t.role)) {
                t.role = role;
                studio.library.save(t);
            }
            if (ui.button("x", x + w - 20, row, 20, 16, Look.LINK, false, true)) {
                studio.library.delete(t);
                break;
            }
        }
    }

    void queue(int x, int y, int w, int bottom) {
        List<Shot> list = studio.library.queue;
        int row = y, visible = Math.max(1, (bottom - 36 - y) / 19);
        int from = m.scroll(list.size(), visible);
        if (list.isEmpty()) m.text(m.tr("queue.help"), x + 20, row + 20, w - 40, Ui.DIM, true);
        for (int i = from; i < Math.min(list.size(), from + visible); i++, row += 19) {
            Shot s = list.get(i);
            String label = (s.done ? "✔ " : "") + s.name + "  " + Menu.one(s.seconds) + " s  " + m.speed(s.speed);
            if (ui.button(label, x, row, w - 48, 16, Look.PLAIN, false, true)) s.done = !s.done;
            if (ui.button(">", x + w - 45, row, 20, 16, Look.LINK, false, true)) studio.film(List.of(s), false);
            if (ui.button("x", x + w - 22, row, 20, 16, Look.LINK, false, true)) {
                list.remove(i);
                break;
            }
        }
        int bw = (w - 8) / 3, by = bottom - 20;
        if (ui.button(m.tr("import"), x, by, bw, 20, Look.PLAIN, false, true)) {
            try {
                int before = list.size();
                List<String> unknown = studio.library.importList();
                m.note = unknown.isEmpty() ? m.tr("imported", list.size() - before) : m.tr("unknown", unknown.getFirst());
            } catch (IOException e) {
                m.note = m.tr("unreadable");
            }
        }
        if (ui.button(m.tr("folder"), x + bw + 4, by, bw, 20, Look.PLAIN, false, true)) studio.game.openFolder(studio.game.folder());
        List<Shot> todo = list.stream().filter(s -> !s.done).toList();
        if (ui.button(m.tr("film_all", todo.size()), x + 2 * bw + 8, by, w - 2 * bw - 8, 20, Look.STRONG, false, !todo.isEmpty())) studio.film(todo, true);
        note(x, by, w);
    }
}
