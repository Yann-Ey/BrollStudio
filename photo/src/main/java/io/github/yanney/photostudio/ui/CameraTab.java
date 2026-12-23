package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Les vues gardées, les repères de cadrage, et la photo. */
final class CameraTab {
    private final Editor e;
    private final Studio studio;
    private final Kit k;

    CameraTab(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    void draw(Rows r) {
        PhotoScene s = studio.scene;
        PhotoSettings o = studio.settings;
        if (r.section(Sign.FRAME, "frame", true, null)) frame(r, s.camera, o);
        if (r.section(Sign.CAMERA, "shots", true, s.shots.isEmpty() ? null : String.valueOf(s.shots.size()))) views(r, s, o);
        if (r.section(Sign.AXES, "part.view", true, null)) {
            PhotoScene.Shot c = s.camera;
            c.fov = Math.clamp(r.slider("fov", e.t("fov"), c.fov, 5, 110, 50, 1, 0), 1f, 150f);
            c.roll = r.slider("roll", e.t("roll"), c.roll, -90, 90, 0, 1, 0);
            c.x = r.number("cam.x", "X", c.x, .25, 2);
            c.y = r.number("cam.y", "Y", c.y, .25, 2);
            c.z = r.number("cam.z", "Z", c.z, .25, 2);
            c.yaw = r.slider("cam.yaw", e.t("yaw"), Editor.wrap(c.yaw), -180, 180, 0, 5, 0);
            c.pitch = Math.clamp(r.slider("cam.pitch", e.t("pitch"), c.pitch, -90, 90, 0, 5, 0), -90f, 90f);
        }
        if (r.section(Sign.GRID, "guide", true, null)) guides(r, o);
        if (r.section(Sign.SUN, "tab.photo", true, null)) photo(r, o);
        if (r.section(Sign.FILM, "clip", false, null)) clip(r, o);
        if (r.section(Sign.BOX, "bench", false, null)) {
            o.benchRadius = Math.clamp(Math.round(r.slider("bench", e.t("bench.radius"), o.benchRadius, 0, 32, 10, 1, 0)), 0, 32);
            boolean busy = studio.game.benching();
            if (r.button(Sign.BOX, e.t(busy ? "bench.wait" : "bench.send"), !busy && idle() && !s.figures.isEmpty())) studio.bench();
            if (r.button(Sign.FOLDER, e.t("bench.folder"))) studio.game.openFolder(studio.benches());
        }
        r.done();
    }

    private boolean idle() {
        return studio.game.shooting() == null;
    }

    private void frame(Rows r, PhotoScene.Shot c, PhotoSettings o) {
        List<Figure> who = studio.subject();
        r.text(who.isEmpty() ? e.t("frame.empty") : e.t("frame.who", who.size() == 1 ? studio.name(who.getFirst()) : e.t(studio.figure() == null ? "frame.all" : "frame.chosen", who.size())));
        if (who.isEmpty()) return;
        if (r.strong(e.t("frame.go"), idle())) studio.frame(null, null);
        Fit.Side[] sides = Fit.Side.values();
        float facing = Fit.facing(who);
        int side = -1, pitch = -1;
        for (Fit.Side one : sides) if (Math.abs(Ease.wrap(c.yaw - one.yaw(facing))) < .5) side = one.ordinal();
        for (int i = 0; i < Fit.PITCH.length; i++) if (Math.abs(c.pitch - Fit.PITCH[i]) < .5) pitch = i;
        for (int row = 0; row < sides.length; row += 3) {
            int hit = r.buttons(side - row, e.t("frame.side." + row), e.t("frame.side." + (row + 1)), e.t("frame.side." + (row + 2)));
            if (hit >= 0) studio.frame(sides[row + hit], null);
        }
        int height = r.buttons(pitch, e.t("frame.pitch.0"), e.t("frame.pitch.1"), e.t("frame.pitch.2"));
        if (height >= 0) studio.frame(null, Fit.PITCH[height]);
        r.title(e.t("frame.place"));
        int place = r.buttons(o.fitPlace, e.t("frame.place.0"), e.t("frame.place.1"), e.t("frame.place.2"));
        float margin = r.percent("frame.margin", e.t("frame.margin"), o.fitMargin, 0, .08f);
        margin = Math.min(.4f, margin);
        boolean changed = place >= 0 && place != o.fitPlace || margin != o.fitMargin;
        // Le cadrage suit ces deux réglages tant qu'on n'a pas bougé la caméra soi-même.
        boolean follow = changed && studio.framed();
        if (place >= 0) o.fitPlace = place;
        o.fitMargin = margin;
        if (follow) studio.frame(null, null);
        if (studio.canUnframe() && r.button(Sign.BACK, e.t("frame.back"))) studio.unframe();
    }

    private void views(Rows r, PhotoScene s, PhotoSettings o) {
        if (r.strong(e.t("shot.save"), true)) studio.keepView();
        for (int i = 0; i < s.shots.size(); i++) {
            PhotoScene.Shot shot = s.shots.get(i);
            int ry = r.line(29, null), w = r.w;
            if (ry == Integer.MIN_VALUE) continue;
            boolean here = shot.same(s.camera);
            k.c.fill(r.x, ry, r.x + w, ry + 27, here ? Kit.mix(Kit.LIFT, k.accent, .2f) : Kit.LIFT);
            if (here) k.c.fill(r.x, ry, r.x + 2, ry + 27, k.accent);
            shot.name = k.field("shot" + i, shot.name, e.t("shot", i + 1), r.x + 4, ry + 1, w - 78, 15);
            String at = String.format("%.0f  %.0f  %.0f   %.0f°", shot.x, shot.y, shot.z, shot.fov);
            k.c.text(k.fit(at, w - 82), r.x + 7, ry + 18, Kit.DIM);
            int bx = r.x + w - 72;
            if (k.icon(Sign.EYE, e.t("shot.go"), bx, ry + 5, 18, 17, here, true)) studio.view(i);
            if (k.icon(shot.locked ? Sign.LOCK : Sign.OPEN, e.t(shot.locked ? "shot.unlock" : "shot.lock"), bx + 18, ry + 5, 18, 17, shot.locked, true)) shot.locked = !shot.locked;
            if (k.icon(Sign.CAMERA, e.t("shot.update"), bx + 36, ry + 5, 18, 17, false, !shot.locked)) {
                PhotoScene.Shot now = s.camera.copy();
                now.name = shot.name;
                now.locked = false;
                s.shots.set(i, now);
            }
            if (k.icon(Sign.BIN, e.t("shot.remove"), bx + 54, ry + 5, 18, 17, false, !shot.locked)) studio.dropShot(i--);
        }
        if (s.shots.isEmpty()) return;
        r.text(e.t("shots.hint"));
        o.monitor = Math.min(o.monitor, s.shots.size());
        o.monitor = Math.floorMod(o.monitor + r.step(e.t("monitor"), o.monitor == 0 ? e.t("monitor.none") : studio.shotName(o.monitor - 1)), s.shots.size() + 1);
        o.cameras = r.check(e.t("cameras"), o.cameras);
        if (r.button(Sign.PLUS, e.t("screen.add"))) {
            studio.addScreen(Math.max(1, o.monitor));
            e.show(Editor.Tab.ACTOR);
        }
    }

    private void guides(Rows r, PhotoSettings o) {
        o.grid = r.check(e.t("grid"), o.grid);
        o.cross = r.check(e.t("cross"), o.cross);
        o.thumb = r.check(e.t("thumb"), o.thumb);
        List<String> all = new ArrayList<>(studio.game.files("guides"));
        all.addFirst("");
        r.choice("guide", e.t("guide.image"), all.contains(o.guide) ? o.guide : "", all, s -> s.isEmpty() ? e.t("guide.none") : s, null, s -> o.guide = s);
        if (!o.guide.isEmpty()) o.guideStrength = r.percent("guide.strength", e.t("guide.strength"), o.guideStrength, 0, .5f);
        if (r.button(Sign.FOLDER, e.t("guide.folder"))) studio.game.openFolder(studio.folder.resolve("guides"));
    }

    private void photo(Rows r, PhotoSettings o) {
        r.choice("size", e.t("size"), String.valueOf(o.size), sizes(), CameraTab::size, null, s -> o.size = Integer.parseInt(s));
        if (r.button(Sign.WHEEL, e.t("series"))) e.window(Editor.Window.SERIES);
        e.windows.shoot(r);
        if (r.button(Sign.FOLDER, e.t("photos.folder"))) studio.game.openFolder(studio.photos());
        last(r);
    }

    /** La dernière photo, avec de quoi l'ouvrir. */
    private void last(Rows r) {
        List<Album.Photo> all = studio.album();
        if (all == null || all.isEmpty()) return;
        Album.Photo p = all.getFirst();
        r.title(e.t("album.last"));
        int tall = 4 * Rows.STEP - 4, wide = r.w * 45 / 100, ry = r.line(4 * Rows.STEP, null);
        if (ry == Integer.MIN_VALUE) return;
        e.saved.photo(p, r.x, ry, wide, tall);
        int bx = r.x + wide + 4, bw = r.w - wide - 4;
        if (k.button(Sign.EYE, e.t("album.open"), bx, ry, bw, Rows.TALL, false, true)) e.windows.show(p);
        Path sheet = p.sheet(p.best());
        if (k.button(Sign.TWO, e.t("album.sheet"), bx, ry + Rows.STEP, bw, Rows.TALL, false, sheet != null)) studio.game.openFile(sheet);
        if (k.button(Sign.FOLDER, e.t("folder.open"), bx, ry + 2 * Rows.STEP, bw, Rows.TALL, false, true)) studio.game.openFolder(p.folder());
    }

    static List<String> sizes() {
        return java.util.stream.IntStream.range(0, PhotoSettings.SIZES.length).mapToObj(String::valueOf).toList();
    }

    static String size(String i) {
        PhotoSettings s = new PhotoSettings();
        s.size = Integer.parseInt(i);
        return s.width() + " x " + s.height();
    }

    private void clip(Rows r, PhotoSettings o) {
        o.clip = Math.clamp(Math.round(r.slider("clip", e.t("clip.length"), o.clip, .5f, 20, 3, .5, 1) * 10) / 10f, .5f, 20f);
        o.clipRate = r.check(e.t("clip.smooth"), o.clipRate == 60) ? 60 : 30;
        o.clipTurn = r.check(e.t("clip.turn"), o.clipTurn);
        if (r.button(Sign.FILM, e.t("clip.film"), idle() && !studio.scene.figures.isEmpty())) studio.film();
        if (r.button(Sign.FOLDER, e.t("clip.folder"))) studio.game.openFolder(studio.clips());
    }
}
