package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.actor.Take;
import io.github.yanney.brollstudio.camera.CameraMove;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shaders;
import io.github.yanney.brollstudio.film.Shot;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.moment.ObsFile;
import io.github.yanney.brollstudio.moment.Plan;
import io.github.yanney.brollstudio.scene.Scene;
import io.github.yanney.brollstudio.scene.SceneLibrary;
import io.github.yanney.brollstudio.ui.Ui.Look;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Le menu du studio : un stand de fête foraine avec sept comptoirs. Dessiné pareil dans les deux versions de Minecraft. */
public final class Menu {
    private enum Tab { FILM, SCENES, TAKES, QUEUE, MOMENTS, PLANS, SETTINGS }

    private static final int[] HEIGHTS = {720, 1080, 1440, 2160}, RATES = {24, 30, 60, 120}, STEPS = {50, 100, 250, 500}, SLOPES = {-1, 5, 12, 20, 30, 42, 55, 65, 80};
    /** Heures d'un plan : celle du replay, aube, matin, midi, coucher, nuit. */
    private static final int[] HOURS = {-1, 23200, 1000, 6000, 12200, 18000};
    private static final double[] SPEEDS = {.1, .25, .5, 1, 2, 4}, PACES = {.25, .5, 1, 2, 5, 10, 20, 40};

    private final Studio studio;
    private final Settings set;
    private final Ui ui = new Ui();
    /** Gardé d'une ouverture à l'autre. */
    private static Tab tab = Tab.FILM;
    private static String source = Shot.SELF;
    private static int scene;
    private static final List<String> roles = new ArrayList<>();
    private static int plan;
    private int scroll;
    private String note = "";
    /** « Tout exporter » attend un deuxième clic. */
    private boolean sure;

    public Menu(Studio studio) {
        this.studio = studio;
        this.set = studio.settings;
    }

    private String tr(String key, Object... args) {
        return studio.game.text("brollstudio.menu." + key, args);
    }

    // ---------------------------------------------------------------- entrées

    public void click(double x, double y, int button) {
        ui.click(x, y, button);
    }

    public void scroll(double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
    }

    public boolean type(String s) {
        if (ui.editing()) ui.type(s);
        return ui.editing();
    }

    /** @return vrai si la touche a servi au champ de texte */
    public boolean key(boolean backspace, boolean validate) {
        if (!ui.editing()) return false;
        if (backspace) ui.backspace();
        if (validate) ui.blur();
        return true;
    }

    public boolean takeSound() {
        return ui.takeSound();
    }

    public void closed() {
        studio.saveSettings();
        studio.library.saveQueue();
    }

    // ---------------------------------------------------------------- dessin

    public void draw(Canvas c, int mx, int my) {
        ui.begin(c, mx, my);
        int w = Math.min(396, c.width() - 12), h = Math.min(262, c.height() - 8);
        w = w / 18 * 18;
        int x = (c.width() - w) / 2, y = (c.height() - h) / 2;
        Fair.shadow(c, x, y + 14, w, h - 14);
        Fair.board(c, x, y + 14, w, h - 14, true);
        Fair.awning(c, x, y + 14, w / 18);
        int signW = c.textWidth(tr("title")) + 44, sx = x + (w - signW) / 2;
        Fair.shadow(c, sx, y, signW, 24);
        Fair.board(c, sx, y, signW, 24, false);
        c.sheet(sx - 8, y - 2, 168, 0, 20, 28);
        c.sheet(sx + signW - 14, y + 7, 16, 64, 9, 9);
        Fair.centered(c, tr("title"), sx + signW / 2 + 2, y + 8, Fair.YELLOW);

        int tabW = (w - 12) / Tab.values().length, ty = y + 42;
        for (Tab t : Tab.values()) {
            String label = tr("tab." + t.name().toLowerCase(Locale.ROOT));
            if (t == Tab.QUEUE && !studio.library.queue.isEmpty()) label += " " + studio.library.queue.size();
            if (ui.button(label, x + 6 + t.ordinal() * tabW, ty, tabW - 3, 16, Look.TAB, tab == t, true)) {
                tab = t;
                scroll = 0;
                note = "";
            }
        }
        int cx = x + 8, cy = ty + 24, cw = w - 16, bottom = y + h - 6;
        switch (tab) {
            case FILM -> film(cx, cy, cw, bottom);
            case SCENES -> scenes(cx, cy, cw, bottom);
            case TAKES -> takes(cx, cy, cw, bottom);
            case QUEUE -> queue(cx, cy, cw, bottom);
            case MOMENTS -> moments(cx, cy, cw);
            case PLANS -> plans(cx, cy, cw, bottom);
            case SETTINGS -> settings(cx, cy, cw, bottom);
        }
        if (!note.isEmpty() && tab != Tab.PLANS) Fair.centered(c, Fair.fit(c, note, w - 10), x + w / 2, bottom - 31, Fair.YELLOW);
        ui.end();
    }

    private void film(int x, int y, int w, int bottom) {
        String[] sources = {Shot.SELF, Shot.TARGET, Shot.TAKES};
        int bw = (w + 4) / 3;
        for (int i = 0; i < 3; i++) {
            boolean possible = i == 0 || i == 1 && studio.game.target(1) != null || i == 2 && !studio.library.playable(studio.game.dimension()).isEmpty();
            if (!possible && source.equals(sources[i])) source = Shot.SELF;
            if (ui.button(tr("source." + sources[i]), x + i * bw, y, bw - 4, 16, Look.PAPER, source.equals(sources[i]), possible)) source = sources[i];
        }
        CameraMove[] moves = CameraMove.values();
        int mw = (w + 3) / 4;
        for (int i = 0; i < moves.length; i++) {
            if (ui.button(studio.game.text("brollstudio.move." + moves[i].id()), x + i % 4 * mw, y + 22 + i / 4 * 20, mw - 3, 17, Look.PAPER, set.move.equals(moves[i].id()), true)) {
                set.move = moves[i].id();
            }
        }
        int sy = y + 86, sw = (w + 4) / 3;
        int d = ui.stepper(tr("seconds"), one(set.seconds) + " s", x, sy, sw - 4);
        set.seconds = Math.clamp(set.seconds + d * (set.seconds + d * .1 < 3 ? .5 : 1), .5, 60);
        set.speed = step(SPEEDS, set.speed, ui.stepper(tr("speed"), speed(set.speed), x + sw, sy, sw - 4));
        set.distance = Math.clamp(set.distance + .1 * ui.stepper(tr("distance"), Math.round(set.distance * 100) + " %", x + sw * 2, sy, sw - 4), .3, 5);
        actions(List.of(shot()), x, w, bottom);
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

    private void actions(List<Shot> shots, int x, int w, int bottom) {
        int bw = (w + 4) / 3, y = bottom - 20;
        if (ui.button(tr("preview"), x, y, bw - 4, 20, Look.WOOD, false, true)) studio.film(shots, false);
        if (ui.button(tr("add"), x + bw, y, bw - 4, 20, Look.WOOD, false, true)) {
            studio.library.queue.addAll(shots);
            note = tr("added", shots.size());
        }
        if (ui.button(shots.size() > 1 ? tr("film_all", shots.size()) : tr("film"), x + bw * 2, y, bw - 4, 20, Look.CLOTH, false, true)) studio.film(shots, true);
    }

    private void scenes(int x, int y, int w, int bottom) {
        List<Scene> all = SceneLibrary.all(studio.game.cobblemon());
        scene = Math.min(scene, all.size() - 1);
        int bw = (w + 3) / 4, rows = (all.size() + 3) / 4;
        for (int i = 0; i < all.size(); i++) {
            if (ui.button(studio.game.text("brollstudio.scene." + all.get(i).id), x + i % 4 * bw, y + i / 4 * 20, bw - 3, 17, Look.PAPER, scene == i, true)) {
                scene = i;
                roles.clear();
            }
        }
        Scene s = all.get(scene);
        while (roles.size() < s.roles.size()) roles.add("");
        int top = y + rows * 20 + 4, shown = 0, focused = -1, fw = (w + 4) / 2;
        for (int i = 0; i < s.roles.size(); i++) {
            // Les accessoires (la Poké Ball qui vole) ne se choisissent pas.
            if (s.roles.get(i).startsWith("item:")) continue;
            int fx = x + shown % 2 * fw, fy = top + shown / 2 * 19;
            roles.set(i, ui.field("role" + i, roles.get(i), s.roles.get(i), fx, fy, fw - 4, false));
            if (ui.focused("role" + i)) focused = i;
            shown++;
        }
        if (focused >= 0) suggestions(focused, x, bottom - 46, w);
        Subject me = studio.game.self(1);
        actions(Shot.of(s, roles, me.feet().add(Vec.heading(me.yaw()).scale(3)), me.yaw()), x, w, bottom);
    }

    private void suggestions(int role, int x, int y, int w) {
        int at = x;
        for (String s : studio.game.suggest(roles.get(role))) {
            int bw = ui.c.textWidth(s) + 8;
            if (at + bw > x + w) break;
            Fair.paper(ui.c, at, y, bw, 13, ui.over(at, y, bw, 13) ? 0xFFFFE9A8 : Fair.PAPER_DARK);
            ui.c.text(s, at + 4, y + 2, Fair.PAPER_INK);
            if (ui.hit(at, y, bw, 13)) roles.set(role, s);
            at += bw + 3;
        }
    }

    private void takes(int x, int y, int w, int bottom) {
        List<Take> list = studio.library.takes;
        set.role = ui.field("take", set.role, "player", x, y, w - 124, false);
        if (ui.button(tr("record"), x + w - 120, y - 2, 120, 20, Look.CLOTH, false, true)) studio.recordTake(set.role.isBlank() ? "player" : set.role);
        int row = y + 24, visible = Math.max(1, (bottom - 20 - row) / 19);
        scroll = Math.min(scroll, Math.max(0, list.size() - visible));
        if (list.isEmpty()) help("takes.help", x, row + 6, w);
        for (int i = scroll; i < Math.min(list.size(), scroll + visible); i++, row += 19) {
            Take t = list.get(i);
            boolean here = t.dimension.equals(studio.game.dimension());
            if (ui.button((t.enabled ? "✔ " : "   ") + t.name + "  " + one(t.ticks() / 20.0) + " s", x, row, w / 2 - 14, 16, Look.PAPER, t.enabled && here, here)) {
                t.enabled = !t.enabled;
                studio.library.save(t);
            }
            String role = ui.field("take" + i, t.role, "player", x + w / 2 - 10, row, w / 2 - 14, false);
            if (!role.equals(t.role)) {
                t.role = role;
                studio.library.save(t);
            }
            if (ui.button("x", x + w - 20, row, 20, 16, Look.WOOD, false, true)) {
                studio.library.delete(t);
                break;
            }
        }
    }

    private void queue(int x, int y, int w, int bottom) {
        List<Shot> list = studio.library.queue;
        int row = y, visible = Math.max(1, (bottom - 36 - y) / 19);
        scroll = Math.min(scroll, Math.max(0, list.size() - visible));
        if (list.isEmpty()) help("queue.help", x, row + 6, w);
        for (int i = scroll; i < Math.min(list.size(), scroll + visible); i++, row += 19) {
            Shot s = list.get(i);
            String label = (s.done ? "✔ " : "") + s.name + "  " + one(s.seconds) + " s  " + speed(s.speed);
            if (ui.button(label, x, row, w - 48, 16, Look.PAPER, false, true)) s.done = !s.done;
            if (ui.button(">", x + w - 45, row, 20, 16, Look.WOOD, false, true)) studio.film(List.of(s), false);
            if (ui.button("x", x + w - 22, row, 20, 16, Look.WOOD, false, true)) {
                list.remove(i);
                break;
            }
        }
        int bw = (w + 4) / 3, by = bottom - 20;
        if (ui.button(tr("import"), x, by, bw - 4, 20, Look.WOOD, false, true)) {
            try {
                int before = list.size();
                List<String> unknown = studio.library.importList();
                note = unknown.isEmpty() ? tr("imported", list.size() - before) : tr("unknown", unknown.getFirst());
            } catch (IOException e) {
                note = tr("unreadable");
            }
        }
        if (ui.button(tr("folder"), x + bw, by, bw - 4, 20, Look.WOOD, false, true)) studio.game.openFolder(studio.game.folder());
        List<Shot> todo = list.stream().filter(s -> !s.done).toList();
        if (ui.button(tr("film_all", todo.size()), x + bw * 2, by, bw - 4, 20, Look.CLOTH, false, !todo.isEmpty())) studio.film(todo, true);
    }

    private void settings(int x, int y, int w, int bottom) {
        int bw = (w + 4) / 3;
        set.height = step(HEIGHTS, set.height, ui.stepper(tr("size"), set.width() + "x" + set.height, x, y, bw - 4));
        set.fps = step(RATES, set.fps, ui.stepper(tr("fps"), String.valueOf(set.fps), x + bw, y, bw - 4));
        if (ui.stepper(tr("format"), tr(set.editing ? "format.editing" : "format.light"), x + bw * 2, y, bw - 4) != 0) set.editing = !set.editing;
        int row = y + 40;
        int half = w / 2;
        set.sounds = check("sounds", set.sounds, x, row, half - 4);
        set.lockAmbience = check("ambience", set.lockAmbience, x + half, row, half - 4);
        row += 20;
        set.showSelf = check("show_self", set.showSelf, x, row, bw - 4);
        set.hideWild = check("hide_wild", set.hideWild, x + bw, row, bw - 4);
        set.showNames = check("show_names", set.showNames, x + bw * 2, row, bw - 4);
        row += 20;
        boolean auto = check("auto_record", set.autoRecord, x, row, half - 4);
        if (auto != set.autoRecord) {
            set.autoRecord = auto;
            studio.moments.autoRecord();
        }
        set.replaySound = check("replay_sound", set.replaySound, x + half, row, half - 4);
        row += 20;
        boolean link = check("link", set.link, x, row, half - 4);
        if (link != set.link) {
            set.link = link;
            if (!studio.link.update()) {
                set.link = false;
                note = tr("link.busy");
            }
        }
        set.autoExport = check("auto_export", set.autoExport, x, row + 20, w - 4);
        if (set.link && ui.button(tr("link.how"), x + half, row, half - 4, 17, Look.WOOD, false, true)) studio.game.openFolder(ObsFile.folder());
        if (ui.button(tr("folder"), x, bottom - 20, bw - 4, 20, Look.WOOD, false, true)) studio.game.openFolder(studio.game.folder());
        List<String> packs = Shaders.list();
        if (packs.isEmpty()) return;
        String pack = set.exportShader(packs);
        int d = ui.stepper(tr("export_shader"), pack.isEmpty() ? tr("export_shader.game") : pack.replaceFirst("(?i)\\.zip$", ""), x + bw, bottom - 32, w - bw);
        // Avant le premier : celui du jeu.
        int at = Math.floorMod(packs.indexOf(pack) + 1 + d, packs.size() + 1);
        if (d != 0) set.exportShader = at == 0 ? "" : packs.get(at - 1);
    }

    /** Tout est coché d'origine : décocher un moment le rend muet. */
    private void moments(int x, int y, int w) {
        help("moments.help", x, y, w);
        int row = y + 40, column = 0, mw = (w + 4) / 3;
        for (Kind k : Kind.values()) {
            if (!k.automatic() || k.cobblemon() && !studio.game.cobblemon()) continue;
            if (check("mark." + k.id(), !set.muted.contains(k), x + column * mw, row, mw - 4)) set.muted.remove(k);
            else set.muted.add(k);
            if (++column == 3) {
                column = 0;
                row += 20;
            }
        }
        // La case qui reste après le dernier moment.
        set.platformEvery = step(STEPS, set.platformEvery, ui.stepper(tr("platform_every"), tr("blocks", set.platformEvery), x + 2 * mw, row, mw - 4));
    }

    /** À gauche, les plans que prend chaque moment ; à droite, le préréglage choisi. */
    private void plans(int x, int y, int w, int bottom) {
        int left = w * 52 / 100, label = 58, bw = (left - label) / 2, row = y - 3;
        // Un K.O. est déjà dans le plan de son combat, et un petit moment ne mérite qu'un repère.
        List<Kind> kinds = Arrays.stream(Kind.values()).filter(k -> k != Kind.CUT && k != Kind.KO && k != Kind.NEWS && (!k.cobblemon() || studio.game.cobblemon())).toList();
        int high = Math.min(15, (bottom - row) / kinds.size());
        for (Kind k : kinds) {
            ui.c.text(Fair.fit(ui.c, tr("plan.for." + k.id()), label - 4), x, row + (high - 9) / 2, Fair.CREAM);
            List<Plan> now = set.plans(k);
            for (int slot = 0; slot < 2; slot++) {
                Plan p = slot < now.size() ? now.get(slot) : null;
                boolean open = p != null && set.plans.indexOf(p) == plan;
                if (!ui.button(p == null ? tr("plan.none") : studio.moments.title(p), x + label + slot * bw, row, bw - 3, high - 1, Look.PAPER, open, slot <= now.size())) continue;
                Plan next = other(now, p, ui.rightClick ? -1 : 1);
                set.plan(k, slot, next == null ? Plan.NONE : next.id);
                if (next != null) plan = set.plans.indexOf(next);
            }
            row += high;
        }
        boolean ready = studio.moments.inReplay(), replay = studio.moments.replaying();
        int rx = x + left + 4, rw = w - left - 4, half = (rw + 3) / 2;
        plan = Math.clamp(plan, 0, set.plans.size() - 1);
        Plan p = set.plans.get(plan);
        Plan original = Plan.original(p.id);
        if (ui.button("<", rx, y - 3, 16, 17, Look.WOOD, false, true)) plan = Math.floorMod(plan - 1, set.plans.size());
        if (ui.button(">", rx + rw - 16, y - 3, 16, 17, Look.WOOD, false, true)) plan = (plan + 1) % set.plans.size();
        if (original != null) {
            Fair.paper(ui.c, rx + 18, y - 3, rw - 36, 17, 0xFFFFE9A8);
            String name = studio.moments.title(p);
            ui.c.text(name, rx + (rw - ui.c.textWidth(name)) / 2, y + 2, Fair.PAPER_VALUE);
        } else {
            set.rename(p, ui.field("plan" + plan, p.id, "", rx + 18, y - 3, rw - 36, false).strip());
        }
        int top = y + 17;
        Plan.Move[] moves = Plan.Move.values();
        int last = (rw + 3) / 3;
        int d = ui.stepper(tr("plan.move"), tr("plan.move." + p.move.name().toLowerCase(Locale.ROOT)), rx, top, last - 3);
        p.move = moves[Math.floorMod(p.move.ordinal() + d, moves.length)];
        p.height = step(SLOPES, p.height, ui.stepper(tr("plan.height"), p.height < 0 ? tr("plan.auto") : p.height + "°", rx + last, top, last - 3));
        p.calm = Math.clamp(p.calm + ui.stepper(tr("plan.calm"), tr("plan.calm." + p.calm), rx + 2 * last, top, last - 3), 0, 2);
        top += 33;
        // Tant que le début et la fin sont pareils, un seul réglage suffit.
        boolean still = p.distance == p.distanceEnd, fixed = p.fov == p.fovEnd;
        p.distance = percent(p.distance, ui.stepper(tr("distance"), Math.round(p.distance * 100) + " %", rx, top, half - 3));
        if (still) p.distanceEnd = p.distance;
        p.distanceEnd = percent(p.distanceEnd, ui.stepper(tr("plan.end"), Math.round(p.distanceEnd * 100) + " %", rx + half, top, half - 3));
        top += 33;
        half = last;
        p.fov = Math.clamp(p.fov + 5 * ui.stepper(tr("plan.fov"), String.valueOf(p.fov), rx, top, half - 3), 10, 110);
        if (fixed) p.fovEnd = p.fov;
        p.fovEnd = Math.clamp(p.fovEnd + 5 * ui.stepper(tr("plan.end"), String.valueOf(p.fovEnd), rx + half, top, half - 3), 10, 110);
        int hour = 0;
        for (int i = 0; i < HOURS.length; i++) if (HOURS[i] == p.hour) hour = i;
        hour = Math.floorMod(hour + ui.stepper(tr("plan.hour"), tr("plan.hour." + hour), rx + 2 * half, top, half - 3), HOURS.length);
        // Une heure choisie par Claude ou dans le fichier reste tant qu'on ne touche pas au réglage.
        if (hour > 0 || known(p.hour)) p.hour = HOURS[hour];
        top += 33;
        p.speed = step(PACES, p.speed, ui.stepper(tr("speed"), "x" + one(p.speed), rx + 2 * last, top, last - 3));
        p.before = seconds(p.before, ui.stepper(tr("plan.before"), p.before + " s", rx, top, half - 3), 0);
        p.after = seconds(p.after, ui.stepper(tr("plan.after"), p.after + " s", rx + half, top, half - 3), 1);
        int by = bottom - 20, third = rw / 4, middle = replay ? rw * 56 / 100 : rw + 3;
        set.outside = check("outside", set.outside, rx, by - 20, middle - 3);
        if (replay && ui.button(tr(sure ? "plan.sure" : "plan.all"), rx + middle, by - 20, rw - middle, 17, Look.CLOTH, false, true)) all();
        if (ui.button(tr("plan.copy"), rx, by, third - 2, 20, Look.WOOD, false, true)) {
            set.plans.add(p.copy(set.freeName(tr("plan.new"))));
            plan = set.plans.size() - 1;
        }
        if (ui.button(tr(original == null ? "plan.delete" : "plan.reset"), rx + third, by, third - 2, 20, Look.WOOD, false, true)) {
            if (original == null) set.plans.remove(p);
            else set.plans.set(plan, original);
        }
        if (ui.button(note.isEmpty() ? tr("plan.redo") : note, rx + 2 * third, by, rw - 2 * third, 20, Look.CLOTH, false, ready)) note = tr("plan.done", studio.moments.redo());
    }

    private static boolean known(int hour) {
        for (int h : HOURS) if (h == hour) return true;
        return false;
    }

    /** Un export en 4K occupe le jeu longtemps : on dit d'abord combien il y en a. */
    private void all() {
        int[] all = studio.link.everything();
        if (all[0] == 0) {
            note = tr("plan.nothing");
        } else if (sure) {
            studio.link.exportAll();
            studio.game.closeMenu();
        } else {
            sure = true;
            note = tr("plan.count", all[0], all[1] / 60, String.format("%02d", all[1] % 60));
        }
    }

    /** Le préréglage suivant qui n'est pas déjà pris, ou {@code null} pour aucun. */
    private Plan other(List<Plan> taken, Plan now, int dir) {
        int n = set.plans.size() + 1, at = now == null ? n - 1 : set.plans.indexOf(now);
        do at = Math.floorMod(at + dir, n);
        while (at < n - 1 && taken.contains(set.plans.get(at)));
        return at == n - 1 ? null : set.plans.get(at);
    }

    private static double percent(double v, int dir) {
        return Math.clamp(Math.rint(v * 10 + dir) / 10, .4, 6);
    }

    private static int seconds(int v, int dir, int min) {
        return Math.clamp(v + dir * (v + dir < 10 ? 1 : v + dir < 60 ? 5 : 30), min, 1200);
    }

    private boolean check(String key, boolean value, int x, int y, int w) {
        return ui.button((value ? "✔ " : "") + tr(key), x, y, w, 17, Look.PAPER, value, true) != value;
    }

    private void help(String key, int x, int y, int w) {
        int line = 0;
        StringBuilder current = new StringBuilder();
        for (String word : (tr(key) + " \n").split(" ")) {
            if (word.equals("\n") || ui.c.textWidth(current + " " + word) > w - 8) {
                Fair.centered(ui.c, current.toString().strip(), x + w / 2, y + line++ * 12, Fair.CREAM);
                current.setLength(0);
            }
            current.append(word).append(' ');
        }
    }

    private static String one(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private String speed(double v) {
        return v < 1 ? tr("slow", one(1 / v)) : v == 1 ? tr("normal") : tr("fast", one(v));
    }

    private static int step(int[] values, int now, int dir) {
        if (dir == 0) return now;
        int at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] <= now) at = i;
        return values[Math.clamp(at + dir, 0, values.length - 1)];
    }

    private static double step(double[] values, double now, int dir) {
        if (dir == 0) return now;
        int at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] <= now + 1e-9) at = i;
        return values[Math.clamp(at + dir, 0, values.length - 1)];
    }
}
