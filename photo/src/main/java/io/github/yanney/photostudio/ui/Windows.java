package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Compare;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Shortcut;
import io.github.yanney.photostudio.model.Sunlight;
import io.github.yanney.photostudio.model.Names;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Les fenêtres au milieu de l'écran : réglages du studio, versions de la scène, photos en série. */
final class Windows {
    private static final int HELP = 9, HEAD = 22, FOOT = 26, MARK = 108;

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    /** Le raccourci qui attend sa nouvelle touche. */
    Shortcut listening;
    private String search = "";
    private int scroll, content, x, y, w, h;
    /** La photo ouverte en grand, et son image à l'écran. */
    private Album.Photo photo;
    private int page;

    Windows(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    void opened() {
        scroll = 0;
        listening = null;
        search = "";
    }

    void scroll(double amount) {
        if (e.window() == Editor.Window.PHOTO) turn(amount > 0 ? -1 : 1);
        scroll = Math.max(0, scroll - (int) (amount * Rows.STEP));
    }

    private void frame(String title, int wide, int high) {
        w = Math.min(wide, k.c.width() - 20);
        h = Math.min(high, k.c.height() - 20);
        x = (k.c.width() - w) / 2;
        y = (k.c.height() - h) / 2;
        k.c.fill(0, 0, k.c.width(), k.c.height(), 0x90000000);
        k.c.fill(x - 1, y - 1, x + w + 1, y + h + 1, k.accent);
        k.panel(x, y, w, h);
        k.c.fill(x, y, x + w, y + HEAD - 2, 0xFF1B1722);
        k.c.text(k.fit(title, w - 40), x + 8, y + 6, k.accent);
    }

    void draw(Editor.Window which) {
        switch (which) {
            case ASK -> ask();
            case FOUND -> found();
            case LEAVE -> leave();
            case SETTINGS -> page(e.t("tab.help"), 380, 400, this::settings);
            case VERSIONS -> page(e.t("versions"), 300, 250, this::versions);
            case SERIES -> page(e.t("series"), 340, 400, this::series);
            case PHOTO -> photo();
            case COMPARE -> compare();
            case REELS -> page(e.t("reels.window"), 640, 480, e.saved.reels::draw);
            case NONE -> {}
        }
    }

    private void page(String title, int wide, int high, java.util.function.Consumer<Rows> body) {
        frame(title, wide, high);
        if (k.icon(Sign.CROSS, e.t("close"), x + w - 20, y + 2, 18, 16, false, true)) e.window(Editor.Window.NONE);
        int top = y + HEAD, bottom = y + h - FOOT;
        scroll = Math.max(0, Math.min(scroll, content - (bottom - top)));
        k.clip(x, top, x + w, bottom);
        Rows r = e.rows(x + 8, top + 2 - scroll, w - 20);
        body.accept(r);
        r.done();
        content = r.y + scroll - top + 4;
        k.unclip();
        Rows.bar(k, x + w - 4, top, bottom - top, content, bottom - top, scroll);
        if (k.button(e.t("done.button"), x + w / 2 - 50, y + h - 21, 100, 16, false, true)) e.window(Editor.Window.NONE);
    }

    /** Une question. @return vrai pour le premier bouton, faux pour le second, {@code null} tant qu'on n'a pas choisi */
    private Boolean choose(String title, String why, String yes, String no) {
        frame(title, 290, 120);
        e.rows(x + 8, y + HEAD + 2, w - 16).text(why);
        int half = (w - 20) / 2;
        if (k.strong(yes, x + 8, y + h - 24, half, 17, true)) return true;
        return k.button(no, x + 12 + half, y + h - 24, half, 17, false, true) ? false : null;
    }

    /** La première fois dans un monde : faut-il y arrêter le temps et les apparitions ? */
    private void ask() {
        Boolean said = choose(e.t("rules.ask"), e.t("rules.ask.why"), e.t("rules.ask.yes"), e.t("rules.ask.no"));
        if (said == null) return;
        if (said) studio.prepareRules();
        studio.answered();
    }

    /** Au retour, après un arrêt du jeu : remonter la scène, ou la laisser dans les scènes gardées. */
    private void found() {
        Boolean said = choose(e.t("found.title"), e.t("found.why", studio.found), e.t("found.yes"), e.t("found.no"));
        if (said != null) studio.answerFound(said);
    }

    /** Une partie filmée ne s'ouvre pas à côté d'un monde : elle prend sa place. */
    private void leave() {
        Boolean said = choose(e.t("reels.leave"), e.t(studio.game.world().isEmpty() ? "reels.leave.server" : "reels.leave.world"), e.t("reels.leave.yes"), e.t("reels.leave.no"));
        if (said == null) return;
        e.window(Editor.Window.NONE);
        if (said) e.saved.reels.go();
    }

    // Album

    /** Ouvre une photo en grand. */
    void show(Album.Photo p) {
        e.window(Editor.Window.PHOTO);
        photo = p;
        page = p.first();
    }

    void turn(int way) {
        page = Math.floorMod(page + way, photo.pages().size());
    }

    private void photo() {
        List<Path> pages = photo.pages();
        Path now = pages.get(page);
        frame((photo.name().isEmpty() ? "" : photo.name() + ", ") + e.when(photo), k.c.width() - 40, k.c.height() - 20);
        int top = y + HEAD, high = h - HEAD - 44, row = top + high + 4;
        k.c.fill(x + 6, top, x + w - 6, top + high, Kit.WELL);
        // Un fichier Photoshop ne se lit pas ici : sa photo a une petite image, qu'on agrandit.
        boolean flat = photo.images().isEmpty();
        Game.Shown shown = studio.game.picture(flat ? studio.small("photos", photo.id()) : null, flat ? null : now, x + 6, top, w - 12, high);
        if (shown != Game.Shown.YES) k.centered(e.t(shown == Game.Shown.SOON ? "album.soon" : "album.none"), x + w / 2, top + high / 2 - 4, Kit.DIM);
        if (pages.size() > 1) {
            if (k.icon(Sign.LEFT, e.t("album.back"), x + 6, row, 18, 16, false, true)) turn(-1);
            if (k.icon(Sign.RIGHT, e.t("album.next"), x + w - 24, row, 18, 16, false, true)) turn(1);
        }
        k.centered(k.fit((page + 1) + "/" + pages.size() + "   " + now.getFileName(), w - 64 - 2 * MARK), x + w / 2, row + 4, Kit.TEXT);
        Path seen = flat ? studio.small("photos", photo.id()) : now;
        boolean marked = studio.compare.has(seen);
        int count = studio.compare.cards.size();
        if (count > 1 && k.strong(e.t("compare.open", count), x + 28, row, MARK, 16, true)) {
            e.window(Editor.Window.COMPARE);
            return;
        }
        if (k.button(Sign.COMPARE, e.t(marked ? "compare.added" : "compare.add"), x + w - 28 - MARK, row, MARK, 16, marked, true)) e.saved.compare(studio.compare.toggle(photo, seen));
        int by = row + 19, step = (w - 12 + 4) / 4, wide = step - 4;
        if (k.strong(e.t("album.scene"), x + 6, by, wide, 16, photo.scene())) load(false);
        if (k.button(Sign.CAMERA, e.t("album.here"), x + 6 + step, by, wide, 16, false, photo.scene())) load(true);
        Path sheet = photo.sheet(now);
        if (k.button(Sign.TWO, e.t("album.sheet"), x + 6 + 2 * step, by, wide, 16, false, sheet != null)) studio.game.openFile(sheet);
        if (k.button(Sign.FOLDER, e.t("folder.open"), x + 6 + 3 * step, by, wide, 16, false, true)) studio.game.openFolder(photo.folder());
        if (k.icon(Sign.CROSS, e.t("close"), x + w - 20, y + 2, 18, 16, false, true)) e.window(Editor.Window.NONE);
    }

    private void load(boolean here) {
        studio.loadPhoto(photo, here);
        e.window(Editor.Window.NONE);
    }

    // Comparer

    /** Des miniatures côte à côte, à la taille où YouTube les montre. */
    private void compare() {
        Compare c = studio.compare;
        boolean light = studio.settings.lightPage;
        frame(e.t("compare.window"), k.c.width() - 12, k.c.height() - 12);
        int top = y + HEAD, from = top + 20, to = y + h - 6, n = c.cards.size();
        c.title = k.field("compare.title", c.title, e.t("compare.title"), x + 6, top, w - 16 - MARK, 16);
        if (k.button(light ? Sign.SUN : Sign.MOON, e.t(light ? "compare.light" : "compare.dark"), x + w - 6 - MARK, top, MARK, 16, false, true)) studio.settings.lightPage = !light;
        k.c.fill(x + 6, from, x + w - 6, to, light ? 0xFFFFFFFF : 0xFF0F0F0F);
        if (n == 0) k.centered(k.fit(e.t("compare.none"), w - 20), x + w / 2, (from + to) / 2 - 4, Kit.DIM);
        for (int i = 0; i < n; i++) {
            int a = x + 8 + (w - 16) * i / n, b = x + 8 + (w - 16) * (i + 1) / n;
            // La liste vient de changer : la suite attend l'image d'après.
            if (card(c.cards.get(i), a + 2, from + 4, b - a - 4, to - from - 8)) return;
        }
        if (k.icon(Sign.CROSS, e.t("close"), x + w - 20, y + 2, 18, 16, false, true)) e.window(Editor.Window.NONE);
    }

    /** @return vrai si l'image s'en va, ou si l'on a choisi */
    private boolean card(Compare.Card card, int cx, int cy, int cw, int ch) {
        Album.Photo of = card.photo();
        int low = cy + ch - 16, half = (cw - 2) / 2, rank = studio.compare.rank(card);
        String name = of == null ? version(card.version()) : (rank > 0 ? rank + ". " : "") + (of.name().isEmpty() ? e.when(of) : of.name());
        k.c.fill(cx, cy, cx + cw, cy + 14, Kit.LIFT);
        k.c.text(k.fit(name, cw - 22), cx + 4, cy + 3, Kit.TEXT);
        Game.Shown shown = studio.game.card(card.image(), studio.compare.title, studio.settings.lightPage, cx, cy + 18, cw, ch - 38);
        if (shown != Game.Shown.YES) k.centered(e.t(shown == Game.Shown.SOON ? "album.soon" : "album.none"), cx + cw / 2, cy + 40, Kit.DIM);
        if (k.icon(Sign.CROSS, e.t("compare.drop"), cx + cw - 16, cy, 16, 14, false, true)) return studio.compare.cards.remove(card);
        if (of == null) {
            if (!k.strong(e.t("compare.keep"), cx, low, cw, 16, true)) return false;
            studio.version(card.version());
        } else {
            Path sheet = of.sheet(card.image());
            if (k.button(Sign.TWO, e.t("album.sheet"), cx + half + 2, low, cw - half - 2, 16, false, sheet != null)) studio.game.openFile(sheet);
            if (!k.button(Sign.CAMERA, e.t("album.scene"), cx, low, half, 16, false, of.scene())) return false;
            studio.loadPhoto(of, false);
        }
        e.window(Editor.Window.NONE);
        return true;
    }

    private String version(int i) {
        String name = i < studio.scene.variants.size() ? studio.scene.variants.get(i).name : "";
        return e.t("compare.version", letter(i)) + (name.isBlank() ? "" : " : " + name);
    }

    // Réglages

    private boolean wanted(String name) {
        return search.isBlank() || Names.plain(name).contains(Names.plain(search).trim());
    }

    private void settings(Rows r) {
        PhotoSettings o = studio.settings;
        search = r.field("settings", null, search, e.t("search"));
        boolean all = search.isBlank();
        if (all) r.title(e.t("interface"));
        if (wanted(e.t("zoom"))) o.zoom = Math.floorMod(o.zoom + r.step(e.t("zoom"), o.zoom == 0 ? e.t("zoom.game") : "x" + o.zoom), PhotoSettings.MOST_ZOOM + 1);
        if (wanted(e.t("color.menu"))) r.color("accent", e.t("color.menu"), o.accent, PhotoSettings.ACCENT, c -> o.accent = c);
        if (wanted(e.t("color.pick"))) r.color("pick", e.t("color.pick"), o.pick, PhotoSettings.PICK, c -> o.pick = c);
        if (wanted(e.t("color.others"))) r.color("others", e.t("color.others"), o.others, PhotoSettings.OTHERS, c -> o.others = c);
        if (wanted(e.t("gizmo"))) o.gizmo = r.check(e.t("gizmo"), o.gizmo);
        if (wanted(e.t("cameras"))) o.cameras = r.check(e.t("cameras"), o.cameras);
        if (all && r.button(Sign.RESET, e.t("interface.reset"))) {
            o.zoom = 0;
            o.accent = PhotoSettings.ACCENT;
            o.pick = PhotoSettings.PICK;
            o.others = PhotoSettings.OTHERS;
            o.sections.clear();
            for (Shortcut s : Shortcut.values()) o.bind(s, s.usual);
        }
        if (all) {
            r.title(e.t("keys"));
            r.text(e.t("keys.hint"));
        }
        for (Shortcut s : Shortcut.values()) if (wanted(e.t("key." + s.name().toLowerCase(Locale.ROOT)))) key(r, s);
        for (int i = 1; i <= HELP; i++) {
            if (!wanted(e.t("help." + i + ".title") + " " + e.t("help." + i))) continue;
            r.title(e.t("help." + i + ".title"));
            r.text(e.t("help." + i));
        }
    }

    private void key(Rows r, Shortcut s) {
        int ry = r.line(Rows.STEP, null);
        if (ry == Integer.MIN_VALUE) return;
        int key = studio.settings.key(s), wide = 74;
        String shown = listening == s ? e.t("keys.press") : key == Shortcut.NONE ? e.t("keys.none") : studio.game.keyName(key);
        k.c.text(k.fit(e.t("key." + s.name().toLowerCase(Locale.ROOT)), r.w - wide - 24), r.x, ry + 4, Kit.TEXT);
        if (k.button(shown, r.x + r.w - wide - 14, ry, wide, Rows.TALL, listening == s, true)) listening = listening == s ? null : s;
        if (key != s.usual && k.icon(Sign.RESET, e.t("reset"), r.x + r.w - 12, ry, 12, Rows.TALL, false, true)) studio.settings.bind(s, s.usual);
    }

    // Versions

    static String letter(int i) {
        return i < 26 ? String.valueOf((char) ('A' + i)) : String.valueOf(i + 1);
    }

    private void versions(Rows r) {
        PhotoScene s = studio.scene;
        r.text(e.t("versions.hint"));
        for (int i = 0; i < s.versions(); i++) {
            int ry = r.line(20, null);
            if (ry == Integer.MIN_VALUE) continue;
            boolean now = i == s.variant;
            if (k.button(letter(i), r.x, ry, 24, 17, now, true)) studio.version(i);
            if (s.variants.isEmpty()) {
                k.c.text(e.t("versions.one"), r.x + 30, ry + 5, Kit.DIM);
                continue;
            }
            PhotoScene.Variant v = s.variants.get(i);
            v.name = k.field("version" + i, v.name, e.t("name"), r.x + 27, ry, r.w - 47, 17);
            if (k.icon(Sign.BIN, e.t("versions.drop"), r.x + r.w - 18, ry, 18, 17, false, true)) {
                studio.dropVersion(i);
                return;
            }
        }
        if (r.strong(e.t("versions.add"), true)) studio.addVersion();
        if (r.button(Sign.COMPARE, e.t("versions.compare"), s.versions() > 1 && studio.game.shooting() == null)) {
            e.window(Editor.Window.NONE);
            studio.compareVersions();
            return;
        }
        r.title(e.t("versions.same"));
        s.sameCast = r.check(e.t("versions.cast"), s.sameCast);
        s.sameShots = r.check(e.t("shots"), s.sameShots);
        s.sameCracks = r.check(e.t("cracks.title"), s.sameCracks);
        s.sameCamera = r.check(e.t("versions.camera"), s.sameCamera);
    }

    // Série

    /** Le bouton qui prend la photo, avec le nombre d'images. */
    void shoot(Rows r) {
        int[] done = studio.game.shooting();
        int count = studio.plan().size();
        if (r.strong(done != null ? e.t("shooting", done[0], done[1]) : count == 1 ? e.t("key.shoot") : e.t("shoot", count), done == null && count > 0)) {
            e.window(Editor.Window.NONE);
            studio.shoot();
        }
    }

    private void series(Rows r) {
        PhotoSettings o = studio.settings;
        r.choice("series.size", e.t("size"), String.valueOf(o.size), CameraTab.sizes(), CameraTab::size, null, s -> o.size = Integer.parseInt(s));
        r.title(e.t("images"));
        o.whole = r.check(e.t("image.whole"), o.whole);
        o.empty = r.check(e.t("image.empty"), o.empty);
        o.group = r.check(e.t("image.group"), o.group);
        o.each = r.check(e.t("image.each"), o.each);
        o.shadow = r.check(e.t("image.shadow"), o.shadow);
        o.glow = r.check(e.t("image.glow"), o.glow);
        o.skyless = r.check(e.t("image.skyless"), o.skyless);
        o.depth = r.check(e.t("image.depth"), o.depth);
        r.title(e.t("files"));
        int files = r.buttons(!o.psd ? 0 : o.png ? 2 : 1, e.t("files.0"), e.t("files.1"), e.t("files.2"));
        if (files >= 0) {
            o.png = files != 1;
            o.psd = files != 0;
        }
        if (o.psd) r.text(e.t("files.psd"));
        r.title(e.t("batch"));
        o.views = r.check(e.t("batch.views", studio.scene.shots.size()), o.views);
        o.versions = r.check(e.t("batch.versions", studio.scene.versions()), o.versions);
        o.hours = r.field("hours", e.t("hour"), o.hours, e.t("batch.hours"));
        o.fovs = r.field("fovs", e.t("fov"), o.fovs, e.t("batch.fovs"));
        r.title(e.t("batch.lights"));
        Sunlight.Side[] sides = Sunlight.Side.values();
        int side = r.buttons(i -> o.lights.contains(sides[i]), null, e.t("sun.side.0"), e.t("sun.side.1"), e.t("sun.side.2"), e.t("sun.side.3"));
        if (side >= 0 && !o.lights.remove(sides[side])) o.lights.add(sides[side]);
        r.text(e.t(o.lights.isEmpty() ? "batch.lights.none" : o.lights.size() > 1 && o.psd ? "batch.lights.psd" : "batch.lights.some"));
        r.title(e.t("looks"));
        look(r, PhotoSettings.SCREEN);
        look(r, PhotoSettings.PLAIN);
        for (String pack : studio.game.shaders()) look(r, pack);
        r.title(e.t("quality"));
        o.smooth = r.check(e.t("smooth"), o.smooth);
        o.settle = Math.clamp(Math.round(r.slider("settle", e.t("settle"), o.settle, 1, 200, 40, 5, 0)), 1, 200);
        shoot(r);
        if (r.button(Sign.FOLDER, e.t("photos.folder"))) studio.game.openFolder(studio.photos());
    }

    private void look(Rows r, String pack) {
        boolean on = studio.settings.looks.contains(pack), wanted = r.check(e.look(pack), on);
        if (wanted && !on) studio.settings.looks.add(pack);
        if (!wanted && on) studio.settings.looks.remove(pack);
    }
}
