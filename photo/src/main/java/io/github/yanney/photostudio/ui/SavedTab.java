package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;

import java.util.ArrayList;
import java.util.List;

/** Ce que le joueur a gardé : ses personnages, et ses scènes entières. */
final class SavedTab {
    private static final int COLUMNS = 3, TILE = 44;

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    private boolean scenes;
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
        int to = r.buttons(scenes ? 1 : 0, new Sign[] {Sign.PERSON, Sign.FILM}, e.t("cast.mine"), e.t("tab.scenes"));
        if (to >= 0) scenes = to == 1;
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
            if (hit == 1) {
                studio.scene.figures.clear();
                studio.select(0);
            }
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
        for (int i = 0; i < found.size(); i += COLUMNS) {
            int ry = r.line(TILE + 2, null);
            if (ry == Integer.MIN_VALUE) continue;
            for (int n = 0; n < COLUMNS && i + n < found.size(); n++) {
                int x = r.x + (r.w + 2) * n / COLUMNS;
                tile(kind, found.get(i + n), x, ry, r.x + (r.w + 2) * (n + 1) / COLUMNS - 2 - x);
            }
        }
        if (!found.isEmpty()) r.text(e.t(scenes ? "scene.hint" : "cast.hint"));
    }

    private void tile(String kind, String id, int x, int y, int w) {
        String at = scenes ? e.into(kind, id) : id;
        boolean hover = k.over(x, y, w, TILE);
        k.c.fill(x, y, x + w, y + TILE, hover ? Kit.HOVER : Kit.LIFT);
        List<String> faces = studio.faces(kind, at);
        int size = faces.size() > 1 ? 16 : 24, wide = faces.size() * (size + 2) - 2;
        for (int i = 0; i < faces.size(); i++) studio.game.icon(faces.get(i), x + (w - wide) / 2 + i * (size + 2), y + 4 + (24 - size) / 2, size);
        k.centered(k.fit(id, w - 4), x + w / 2, y + TILE - 11, Kit.TEXT);
        if (hover) {
            k.tip(id);
            if (k.icon(Sign.BIN, e.t("trash"), x + w - 13, y + 1, 12, 12, false, true)) {
                studio.trash(kind, at);
                return;
            }
            if (scenes && k.icon(Sign.CAMERA, e.t("scene.here"), x + 1, y + 1, 12, 12, false, true)) {
                name = id;
                studio.loadScene(at, true);
                return;
            }
        }
        if (!k.hit(x, y, w, TILE)) return;
        name = id;
        if (scenes) studio.loadScene(at, false);
        else studio.addCast(id);
    }
}
