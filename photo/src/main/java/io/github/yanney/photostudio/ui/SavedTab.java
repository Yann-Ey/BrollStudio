package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Compare;

import java.util.ArrayList;
import java.util.List;

/** Ce que le joueur a gardé : ses personnages, ses scènes entières, et les photos déjà prises. */
final class SavedTab {
    private static final int CAST = 0, SCENES = 1, PHOTOS = 2;
    private static final int TILE = 44, LABEL = 13;

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    private int shown;
    private String search = "", name = "";

    SavedTab(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    /** Le choix du dossier, s'il y en a. */
    void folder(Rows r, String kind) {
        List<String> all = new ArrayList<>(studio.folders(kind));
        if (all.isEmpty()) return;
        all.addFirst("");
        r.choice("folder." + kind, e.t("folder"), e.opened(kind), all, s -> s.isEmpty() ? e.t("folder.none") : s, null, s -> e.open(kind, s));
    }

    void draw(Rows r) {
        int to = r.buttons(shown, new Sign[] {Sign.PERSON, Sign.FILM, Sign.CAMERA}, e.t("cast.mine"), e.t("tab.scenes"), e.t("album"));
        if (to >= 0) shown = to;
        if (shown == PHOTOS) photos(r);
        else kept(r, shown == SCENES);
    }

    private void kept(Rows r, boolean scenes) {
        String kind = scenes ? "scenes" : "personnages";
        if (scenes) {
            if (r.strong(e.t("capture"), true)) studio.capture();
            r.text(e.t("capture.hint"));
        }
        name = r.field("saved.name", null, name, e.t(scenes ? "name.folder" : "name"));
        boolean named = !name.isBlank();
        if (scenes) {
            int hit = r.buttons(-1, new Sign[] {Sign.DISK, Sign.BIN}, e.t("scene.save"), e.t("scene.new"));
            if (hit == 0 && named) studio.saveScene(e.into(kind, name));
            if (hit == 1) studio.empty();
        } else if (r.button(Sign.DISK, e.t("cast.save"), named && studio.figure() != null)) {
            studio.saveCast(name);
        }
        r.gap(4);
        search = r.field("saved.search", null, search, e.t("search"));
        r.choice("sort", e.t("sort"), String.valueOf(studio.settings.sort), List.of("0", "1", "2"), s -> e.t("sort." + s), null, s -> studio.settings.sort = Integer.parseInt(s));
        if (scenes) folder(r, kind);
        if (r.button(Sign.FOLDER, e.t("folder.open"))) studio.game.openFolder(studio.folder.resolve(kind));
        String wanted = Picker.plain(search).trim();
        List<String> found = studio.list(scenes ? e.inside(kind) : kind, studio.settings.sort).stream().filter(n -> Picker.plain(n).contains(wanted)).toList();
        if (found.isEmpty()) r.text(e.t(scenes ? "empty.scenes" : "empty.mine"));
        int columns = scenes ? 2 : 3, tall = scenes ? picture(r) : TILE;
        tiles(r, columns, tall, found.size(), (i, x, y, w) -> tile(scenes, found.get(i), x, y, w, tall));
        if (!found.isEmpty()) r.text(e.t(scenes ? "scene.hint" : "cast.hint"));
    }

    /** Les photos déjà prises, la plus récente en premier. */
    private void photos(Rows r) {
        search = r.field("saved.search", null, search, e.t("search"));
        if (r.button(Sign.FOLDER, e.t("photos.folder"))) studio.game.openFolder(studio.photos());
        List<Album.Photo> all = studio.album();
        // Pas encore lues : l'image d'après le sera sans doute.
        if (all == null) return;
        String wanted = Picker.plain(search).trim();
        List<Album.Photo> found = all.stream().filter(p -> Picker.plain(p.name() + " " + e.when(p)).contains(wanted)).toList();
        r.text(e.t(found.isEmpty() ? "empty.photos" : "album.hint"));
        // Toujours là : une ligne qui apparaît ferait descendre les photos sous la souris.
        int ry = found.isEmpty() ? Integer.MIN_VALUE : r.line(Rows.STEP, null);
        if (ry != Integer.MIN_VALUE) {
            int marked = studio.compare.cards.size(), half = (r.w - 2) / 2;
            boolean open = marked > 1 ? k.strong(e.t("compare.open", marked), r.x, ry, half, Rows.TALL, true)
                    : k.button(Sign.COMPARE, e.t("compare.pick"), r.x, ry, half, Rows.TALL, false, false);
            if (open) e.window(Editor.Window.COMPARE);
            if (k.button(Sign.CROSS, e.t("compare.clear"), r.x + half + 2, ry, r.w - half - 2, Rows.TALL, false, marked > 0)) studio.compare.cards.clear();
        }
        int tall = picture(r);
        tiles(r, 2, tall, found.size(), (i, x, y, w) -> photo(found.get(i), x, y, w, tall));
    }

    /** La hauteur d'une case à deux par ligne : une image large et son nom. */
    private static int picture(Rows r) {
        return (r.w / 2 - 1) * 9 / 16 + LABEL;
    }

    private interface Drawn {
        void at(int i, int x, int y, int w);
    }

    private void tiles(Rows r, int columns, int tall, int count, Drawn draw) {
        for (int i = 0; i < count; i += columns) {
            int ry = r.line(tall + 2, null);
            if (ry == Integer.MIN_VALUE) continue;
            for (int n = 0; n < columns && i + n < count; n++) {
                int x = r.x + (r.w + 2) * n / columns;
                draw.at(i + n, x, ry, r.x + (r.w + 2) * (n + 1) / columns - 2 - x);
            }
        }
    }

    /** Une photo de l'album. Un clic l'ouvre en grand. */
    void photo(Album.Photo p, int x, int y, int w, int tall) {
        boolean hover = k.over(x, y, w, tall), marked = studio.compare.has(p);
        k.c.fill(x, y, x + w, y + tall, marked ? k.accent : hover ? Kit.HOVER : Kit.LIFT);
        Game.Shown there = studio.game.picture(studio.small("photos", p.id()), p.best(), x + 1, y + 1, w - 2, tall - LABEL);
        if (there != Game.Shown.YES) Sign.CAMERA.in(k.c, x, y, w, tall - LABEL, there == Game.Shown.SOON ? Kit.OFF : Kit.DIM);
        k.centered(k.fit(p.name().isEmpty() ? e.when(p) : p.name(), w - 4), x + w / 2, y + tall - 10, marked ? Kit.WELL : Kit.TEXT);
        if ((hover || marked) && corner(Sign.COMPARE, marked ? "compare.added" : "compare.add", x + w - 16, y + 2, marked)) {
            compare(studio.compare.toggle(p, p.whole(), studio.small("photos", p.id())));
            return;
        }
        if (hover) k.tip((p.name().isEmpty() ? "" : p.name() + ", ") + e.when(p));
        if (k.hit(x, y, w, tall)) e.windows.show(p);
    }

    /** @param all faux si une image n'a pas trouvé de place */
    void compare(boolean all) {
        if (!all) studio.notice = e.t("compare.full", Compare.MOST);
    }

    private void tile(boolean scenes, String id, int x, int y, int w, int tall) {
        String kind = scenes ? "scenes" : "personnages", at = scenes ? e.into(kind, id) : id;
        boolean hover = k.over(x, y, w, tall);
        k.c.fill(x, y, x + w, y + tall, hover ? Kit.HOVER : Kit.LIFT);
        // Une scène gardée avant que le studio en fasse une image se reconnaît à ses personnages.
        if (!scenes || studio.game.picture(studio.small(kind, at), null, x + 1, y + 1, w - 2, tall - LABEL) != Game.Shown.YES) {
            List<String> faces = studio.faces(kind, at);
            int size = faces.size() > 1 ? 16 : 24, wide = faces.size() * (size + 2) - 2;
            for (int i = 0; i < faces.size(); i++) studio.game.icon(faces.get(i), x + (w - wide) / 2 + i * (size + 2), y + (tall - LABEL - size) / 2 + 1, size);
        }
        k.centered(k.fit(id, w - 4), x + w / 2, y + tall - 11, Kit.TEXT);
        if (hover) {
            k.tip(id);
            if (corner(Sign.BIN, "trash", x + w - 13, y + 1, false)) {
                studio.trash(kind, at);
                return;
            }
            if (scenes && corner(Sign.CAMERA, "scene.here", x + 1, y + 1, false)) {
                name = id;
                studio.loadScene(at, true);
                return;
            }
        }
        if (!k.hit(x, y, w, tall)) return;
        name = id;
        if (scenes) studio.loadScene(at, false);
        else studio.addCast(id);
    }

    /** Un petit bouton posé sur une image : son fond le garde lisible. */
    private boolean corner(Sign sign, String tip, int x, int y, boolean on) {
        int wide = Math.max(12, sign.width + 3);
        k.c.fill(x, y, x + wide, y + 12, 0xB0141119);
        return k.icon(sign, e.t(tip), x, y, wide, 12, on, true);
    }
}
