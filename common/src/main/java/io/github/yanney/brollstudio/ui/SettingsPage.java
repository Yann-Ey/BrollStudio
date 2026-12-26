package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shaders;
import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.moment.ObsFile;
import io.github.yanney.brollstudio.moment.Plan;
import io.github.yanney.brollstudio.ui.Ui.Look;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Les réglages : le fichier vidéo, les moments à repérer, et les caméras des plans extérieurs. */
final class SettingsPage {
    private static final int[] HEIGHTS = {720, 1080, 1440, 2160}, RATES = {24, 30, 60, 120}, STEPS = {50, 100, 250, 500}, SLOPES = {-1, 5, 12, 20, 30, 42, 55, 65, 80};
    /** Heures d'un plan : celle du replay, aube, matin, midi, coucher, nuit. */
    private static final int[] HOURS = {-1, 23200, 1000, 6000, 12200, 18000};
    private static final double[] PACES = {.25, .5, 1, 2, 5, 10, 20, 40};
    private static final int GAP = 16;

    /** Gardé d'une ouverture à l'autre. */
    private static int plan;

    private final Menu m;
    private final Ui ui;
    private final Studio studio;
    private final Settings set;
    /** « Tout exporter » attend un deuxième clic. */
    private boolean sure;
    /** La prochaine case de la grille. */
    private int cell, left, top, wide, high;

    SettingsPage(Menu m) {
        this.m = m;
        ui = m.ui;
        studio = m.studio;
        set = studio.settings;
    }

    // Deux colonnes, remplies de gauche à droite.

    private void grid(int x, int y, int w, int h) {
        cell = 0;
        left = x;
        top = y;
        wide = (w - GAP) / 2;
        high = h;
    }

    private int nextX() {
        return left + cell % 2 * (wide + GAP);
    }

    private int nextY() {
        return top + cell++ / 2 * high;
    }

    private boolean toggle(String key, boolean on) {
        int x = nextX();
        return ui.toggle(m.tr(key), on, x, nextY(), wide, high);
    }

    private int stepper(String key, String value) {
        int x = nextX();
        return ui.stepper(m.tr(key), value, x, nextY(), wide, high);
    }

    void general(int x, int y, int w, int bottom) {
        grid(x, y, w, Math.min(20, (bottom - 28 - y) / 7));
        set.height = Menu.step(HEIGHTS, set.height, stepper("size", set.width() + "x" + set.height));
        set.fps = Menu.step(RATES, set.fps, stepper("fps", String.valueOf(set.fps)));
        if (stepper("format", m.tr(set.editing ? "format.editing" : "format.light")) != 0) set.editing = !set.editing;
        shader();
        set.sounds = toggle("sounds", set.sounds);
        set.replaySound = toggle("replay_sound", set.replaySound);
        set.lockAmbience = toggle("ambience", set.lockAmbience);
        set.showSelf = toggle("show_self", set.showSelf);
        set.hideWild = toggle("hide_wild", set.hideWild);
        set.showNames = toggle("show_names", set.showNames);
        boolean auto = toggle("auto_record", set.autoRecord);
        if (auto != set.autoRecord) {
            set.autoRecord = auto;
            studio.moments.autoRecord();
        }
        set.autoExport = toggle("auto_export", set.autoExport);
        boolean link = toggle("link", set.link);
        if (link != set.link) {
            set.link = link;
            if (!studio.link.update()) {
                set.link = false;
                m.note = m.tr("link.busy");
            }
        }
        if (ui.button(m.tr("folder"), x, bottom - 18, wide, 18, Look.PLAIN, false, true)) studio.game.openFolder(studio.game.folder());
        if (set.link && ui.button(m.tr("link.how"), x + wide + GAP, bottom - 18, wide, 18, Look.PLAIN, false, true)) studio.game.openFolder(ObsFile.folder());
        else if (!m.note.isEmpty()) ui.c.text(Fair.fit(ui.c, m.note, wide), x + wide + GAP, bottom - 13, Ui.ACCENT);
    }

    private void shader() {
        List<String> packs = Shaders.list();
        String pack = packs.isEmpty() ? "" : set.exportShader(packs);
        int d = stepper("export_shader", pack.isEmpty() ? m.tr("export_shader.game") : pack.replaceFirst("(?i)\\.zip$", ""));
        if (d == 0 || packs.isEmpty()) return;
        // Avant le premier : celui du jeu.
        int at = Math.floorMod(packs.indexOf(pack) + 1 + d, packs.size() + 1);
        set.exportShader = at == 0 ? "" : packs.get(at - 1);
    }

    /** Tout est allumé d'origine : éteindre un moment le rend muet. */
    void moments(int x, int y, int w, int bottom) {
        int from = m.text(m.tr("moments.help"), x + 4, y, w - 8, Ui.DIM, false) + 5;
        List<Kind> kinds = Arrays.stream(Kind.values()).filter(k -> k.automatic() && (!k.cobblemon() || studio.game.cobblemon())).toList();
        grid(x, from, w, Math.min(20, (bottom - from) / ((kinds.size() + 2) / 2)));
        for (Kind k : kinds) {
            if (toggle("mark." + k.id(), !set.muted.contains(k))) set.muted.remove(k);
            else set.muted.add(k);
        }
        set.platformEvery = Menu.step(STEPS, set.platformEvery, stepper("platform_every", m.tr("blocks", set.platformEvery)));
    }

    /** À gauche, les plans que prend chaque moment ; à droite, le préréglage choisi. */
    void plans(int x, int y, int w, int bottom) {
        int half = (w - GAP) / 2;
        uses(x, y, half, bottom);
        preset(x + half + GAP, y, w - half - GAP, bottom);
    }

    private void uses(int x, int y, int w, int bottom) {
        // Un K.O. est déjà dans le plan de son combat, et un petit moment ou un cri ne mérite qu'un repère.
        List<Kind> kinds = Arrays.stream(Kind.values()).filter(k -> k != Kind.CUT && k != Kind.KO && k != Kind.NEWS && k != Kind.REACTION && (!k.cobblemon() || studio.game.cobblemon())).toList();
        int h = Math.clamp((bottom - y) / kinds.size(), 15, 18), label = Math.min(64, w * 32 / 100), bw = (w - label) / 2;
        int visible = Math.min(kinds.size(), (bottom - y) / h), from = m.scroll(kinds.size(), visible);
        ui.bar(x + w + 4, y, visible * h - 2, from, visible, kinds.size());
        for (Kind k : kinds.subList(from, from + visible)) {
            ui.c.text(Fair.fit(ui.c, m.tr("plan.for." + k.id()), label - 4), x, y + (h - 9) / 2, Ui.DIM);
            List<Plan> now = set.plans(k);
            for (int slot = 0; slot < 2; slot++) {
                Plan p = slot < now.size() ? now.get(slot) : null;
                boolean open = p != null && set.plans.indexOf(p) == plan;
                if (!ui.button(p == null ? m.tr("plan.none") : studio.moments.title(p), x + label + slot * bw, y, bw - 2, h - 2, p == null ? Look.LINK : Look.PLAIN, open, slot <= now.size())) continue;
                Plan next = other(now, p, ui.rightClick ? -1 : 1);
                set.plan(k, slot, next == null ? Plan.NONE : next.id);
                if (next != null) plan = set.plans.indexOf(next);
            }
            y += h;
        }
    }

    private void preset(int x, int y, int w, int bottom) {
        plan = Math.clamp(plan, 0, set.plans.size() - 1);
        Plan p = set.plans.get(plan);
        Plan original = Plan.original(p.id);
        if (ui.button("<", x, y, 16, 16, Look.PLAIN, false, true)) plan = Math.floorMod(plan - 1, set.plans.size());
        if (ui.button(">", x + w - 16, y, 16, 16, Look.PLAIN, false, true)) plan = (plan + 1) % set.plans.size();
        if (original != null) ui.centered(studio.moments.title(p), x + w / 2, y + 4, Ui.TEXT);
        else set.rename(p, ui.field("plan" + plan, p.id, "", x + 18, y, w - 36).strip());
        boolean ready = studio.moments.inReplay(), replay = studio.moments.replaying();
        int by = bottom - 18, row = y + 20, h = Math.min(18, (by - 4 - row) / (replay ? 10 : 9));

        Plan.Move[] moves = Plan.Move.values();
        int d = ui.stepper(m.tr("plan.move"), m.tr("plan.move." + p.move.name().toLowerCase(Locale.ROOT)), x, row, w, h);
        p.move = moves[Math.floorMod(p.move.ordinal() + d, moves.length)];
        row += h;
        p.height = Menu.step(SLOPES, p.height, ui.stepper(m.tr("plan.height"), p.height < 0 ? m.tr("plan.auto") : p.height + "°", x, row, w, h));
        row += h;
        p.calm = Math.clamp(p.calm + ui.stepper(m.tr("plan.calm"), m.tr("plan.calm." + p.calm), x, row, w, h), 0, 2);
        row += h;
        // Tant que le début et la fin sont pareils, un seul réglage suffit.
        boolean still = p.distance == p.distanceEnd, fixed = p.fov == p.fovEnd;
        int[] both = ui.steppers(m.tr("distance"), Math.round(p.distance * 100) + " %", Math.round(p.distanceEnd * 100) + " %", x, row, w, h);
        p.distance = percent(p.distance, both[0]);
        p.distanceEnd = percent(still ? p.distance : p.distanceEnd, both[1]);
        row += h;
        both = ui.steppers(m.tr("plan.fov"), p.fov + "°", p.fovEnd + "°", x, row, w, h);
        p.fov = Math.clamp(p.fov + 5 * both[0], 10, 110);
        p.fovEnd = Math.clamp((fixed ? p.fov : p.fovEnd) + 5 * both[1], 10, 110);
        row += h;
        both = ui.steppers(m.tr("plan.around"), p.before + " s", p.after + " s", x, row, w, h);
        p.before = seconds(p.before, both[0], 0);
        p.after = seconds(p.after, both[1], 1);
        row += h;
        p.speed = Menu.step(PACES, p.speed, ui.stepper(m.tr("speed"), "x" + Menu.one(p.speed), x, row, w, h));
        row += h;
        int hour = 0;
        for (int i = 0; i < HOURS.length; i++) if (HOURS[i] == p.hour) hour = i;
        d = ui.stepper(m.tr("plan.hour"), m.tr("plan.hour." + hour), x, row, w, h);
        // Une heure choisie par Claude ou dans le fichier reste tant qu'on ne touche pas au réglage.
        if (d != 0) p.hour = HOURS[Math.floorMod(hour + d, HOURS.length)];
        row += h;
        set.outside = ui.toggle(m.tr("outside"), set.outside, x, row, w, h);
        row += h;
        if (replay && ui.button(m.tr(sure ? "plan.sure" : "plan.all"), x, row + 1, w, h - 2, Look.CALL, false, true)) all();

        int third = (w - 4) / 4;
        if (ui.button(m.tr("plan.copy"), x, by, third, 18, Look.PLAIN, false, true)) {
            set.plans.add(p.copy(set.freeName(m.tr("plan.new"))));
            plan = set.plans.size() - 1;
        }
        if (ui.button(m.tr(original == null ? "plan.delete" : "plan.reset"), x + third + 2, by, third, 18, Look.PLAIN, false, true)) {
            if (original == null) set.plans.remove(p);
            else set.plans.set(plan, original);
        }
        if (ui.button(m.note.isEmpty() ? m.tr("plan.redo") : m.note, x + 2 * third + 4, by, w - 2 * third - 4, 18, Look.PLAIN, false, ready)) {
            m.note = m.tr("plan.done", studio.moments.redo());
            studio.link.stale();
        }
    }

    /** Un export en 4K occupe le jeu longtemps : on dit d'abord combien il y en a. */
    private void all() {
        int[] all = studio.link.everything();
        if (all[0] == 0) {
            m.note = m.tr("plan.nothing");
        } else if (sure) {
            studio.link.exportAll();
            studio.game.closeMenu();
        } else {
            sure = true;
            m.note = m.tr("plan.count", all[0], all[1] / 60, String.format("%02d", all[1] % 60));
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
        return dir == 0 ? v : Math.clamp(Math.rint(v * 10 + dir) / 10, .4, 6);
    }

    private static int seconds(int v, int dir, int min) {
        return Math.clamp(v + dir * (v + dir < 10 ? 1 : v + dir < 60 ? 5 : 30), min, 1200);
    }
}
