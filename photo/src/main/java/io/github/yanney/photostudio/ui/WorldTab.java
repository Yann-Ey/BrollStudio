package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Sunlight;

import java.util.ArrayList;
import java.util.List;

/** Le ciel, la lumière, et ce qui se passe dans le monde autour de la scène. */
final class WorldTab {
    private static final int CRACKS = 10;

    private final Editor e;
    private final Studio studio;
    private String blockName = "";

    WorldTab(Editor e) {
        this.e = e;
        this.studio = e.studio;
    }

    void draw(Rows r) {
        PhotoScene s = studio.scene;
        PhotoSettings o = studio.settings;
        if (r.section(Sign.RAIN, "sky", true, null)) {
            boolean own = r.check(e.t("hour.own"), s.hour >= 0);
            if (own != s.hour >= 0) s.hour = own ? studio.game.worldHour() : -1;
            if (own) {
                // Le jeu compte à partir de 6 h du matin ; ici, on lit une vraie horloge.
                float clock = (s.hour + 6000) % 24000 / 1000f, set = r.slider("hour", e.t("hour") + String.format("  %02d:%02d", (int) clock, (int) (clock % 1 * 60)), clock, 0, 24, 12, .25, 2);
                if (set != clock) s.hour = Math.floorMod(Math.round(set * 1000) - 6000, 24000);
            }
            int weather = r.buttons(s.weather, e.t("weather.0"), e.t("weather.1"), e.t("weather.2"));
            // Cliquer sur la météo déjà choisie rend celle du monde.
            if (weather >= 0) s.weather = weather == s.weather ? -1 : weather;
            if (s.weather < 0) r.text(e.t("weather.-1"));
            if (s.weather != 0) {
                s.rain = r.percent("rain", e.t("rain"), s.rain, 0, 1);
                s.rainLean = r.slider("rain.lean", e.t("rain.lean"), s.rainLean, 0, 60, 0, 5, 0);
                if (s.rainLean != 0) s.rainTurn = r.slider("rain.turn", e.t("rain.turn"), s.rainTurn, -180, 180, 0, 5, 0);
            }
            s.noFog = !r.check(e.t("fog"), !s.noFog);
        }
        if (r.section(Sign.SUN, "light", true, null)) {
            boolean own = r.check(e.t("light.own"), s.light >= 0);
            if (own != s.light >= 0) s.light = own ? .5f : -1;
            if (own) s.light = r.percent("light.level", e.t("light.level"), s.light, 0, .5f);
            sunlight(r, s);
            List<String> packs = studio.game.shaders();
            if (!packs.isEmpty()) {
                List<String> all = new ArrayList<>(packs);
                all.addFirst(PhotoSettings.PLAIN);
                String now = studio.game.shader();
                r.choice("shader", e.t("shader"), all.contains(now) ? now : PhotoSettings.PLAIN, all, e::look, "shader:", studio.game::shader);
            }
            r.text(e.t(studio.game.shader().isEmpty() ? "light.plain" : "light.shader"));
        }
        if (r.section(Sign.WHEEL, "sun", false, null)) {
            s.noSun = !r.check(e.t("sun.shown"), !s.noSun);
            if (!s.noSun) {
                s.sunSize = Math.max(.05f, r.slider("sun.size", e.t("scale"), s.sunSize, .1f, 8, 1, .1, 2, true));
                s.sunShine = r.percent("sun.shine", e.t("shine.strength"), s.sunShine, 0, 1);
            }
        }
        if (r.section(Sign.RESET, "moon", false, null)) {
            s.noMoon = !r.check(e.t("moon.shown"), !s.noMoon);
            if (!s.noMoon) {
                s.moon = Math.floorMod(s.moon + 1 + r.step(null, e.t("moon." + s.moon)), 9) - 1;
                s.moonSize = Math.max(.05f, r.slider("moon.size", e.t("scale"), s.moonSize, .1f, 8, 1, .1, 2, true));
                s.moonShine = r.percent("moon.shine", e.t("shine.strength"), s.moonShine, 0, 1);
            }
            s.noStars = !r.check(e.t("stars"), !s.noStars);
        }
        if (r.section(Sign.BRUSH, "clouds", false, null)) {
            int clouds = r.buttons(s.clouds, e.t("clouds.0"), e.t("clouds.1"), e.t("clouds.2"));
            if (clouds >= 0) s.clouds = clouds == s.clouds ? -1 : clouds;
            if (s.clouds < 0) r.text(e.t("clouds.-1"));
            if (s.clouds != 0) {
                s.cloudHeight = Math.round(r.slider("cloud.height", e.t("cloud.height"), s.cloudHeight, -150, 150, 0, 5, 0));
                s.cloudShift = r.slider("cloud.shift", e.t("cloud.shift"), s.cloudShift, -500, 500, 0, 10, 0);
            }
        }
        if (r.section(Sign.HEART, "shine", false, null)) {
            boolean own = r.check(e.t("shine.own"), s.shine >= 0);
            if (own != s.shine >= 0) s.shine = own ? .5f : -1;
            if (own) s.shine = r.percent("shine", e.t("shine.strength"), s.shine, 0, .5f);
            s.shineStill = r.check(e.t("shine.still"), s.shineStill);
            if (s.shineStill) s.shineMoment = Math.max(0, r.slider("shine.moment", e.t("moment"), s.shineMoment, 0, 30, 0, .1, 1));
        }
        if (r.section(Sign.EYE, "view", true, null)) {
            o.freeze = r.check(e.t("freeze"), o.freeze);
            o.hideSelf = r.check(e.t("hide.self"), o.hideSelf);
            o.hideMobs = r.check(e.t("hide.mobs"), o.hideMobs);
            o.hideItems = r.check(e.t("hide.items"), o.hideItems);
            o.hideOrbs = r.check(e.t("hide.orbs"), o.hideOrbs);
        }
        if (r.section(Sign.RULE, "rules", false, null)) rules(r);
        if (r.section(Sign.BAG, "dropped", false, null)) {
            o.itemsStill = r.check(e.t("dropped.still"), o.itemsStill);
            o.itemsFixed = r.check(e.t("dropped.fixed"), o.itemsFixed);
            if (!studio.game.world().isEmpty()) {
                o.itemsKept = r.check(e.t("dropped.kept"), o.itemsKept);
                o.itemsFloat = r.check(e.t("dropped.float"), o.itemsFloat);
            }
            r.text(e.t("dropped.hint"));
        }
        if (r.section(Sign.BOX, "blocks.world", false, null)) blocks(r, s);
        r.done();
    }

    private void sunlight(Rows r, PhotoScene s) {
        float heading = studio.game.sunHeading(), eye = s.camera.yaw;
        float at = s.sunTied ? s.sunAt : Sunlight.side(heading, eye, s.sunTurn);
        r.title(e.t("sun.side"));
        int on = -1, now = -1;
        for (Sunlight.Side side : Sunlight.Side.values()) if (Math.abs(Ease.wrap(at - side.at)) < 1) on = side.ordinal();
        int side = r.buttons(on, e.t("sun.side.0"), e.t("sun.side.1"), e.t("sun.side.2"), e.t("sun.side.3"));
        if (side >= 0) {
            s.sunTied = true;
            s.sunAt = Sunlight.Side.values()[side].at;
        }
        for (Sunlight.Moment moment : Sunlight.Moment.values()) if (moment.hour == s.hour) now = moment.ordinal();
        int moment = r.buttons(now, e.t("sun.moment.0"), e.t("sun.moment.1"), e.t("sun.moment.2"), e.t("sun.moment.3"));
        if (moment >= 0) s.hour = Sunlight.Moment.values()[moment].hour;
        boolean tied = r.check(e.t("sun.tied"), s.sunTied);
        if (tied != s.sunTied) {
            // La lumière ne saute pas quand on change d'avis.
            if (tied) s.sunAt = Math.round(at);
            else s.sunTurn = Math.round(Sunlight.turn(heading, eye, s.sunAt));
            s.sunTied = tied;
        }
        if (s.sunTied) s.sunAt = r.slider("sun.at", e.t("sun.turn"), s.sunAt, -180, 180, 0, 5, 0);
        else s.sunTurn = r.slider("sun.turn", e.t("sun.turn"), s.sunTurn, -180, 180, 0, 5, 0);
    }

    private void rules(Rows r) {
        List<Game.Rule> rules = studio.game.rules();
        if (rules.isEmpty()) {
            r.text(e.t("rules.elsewhere"));
            return;
        }
        for (Game.Rule rule : rules) {
            boolean wanted = r.check(e.t("rule." + rule.id()), rule.on());
            if (wanted != rule.on()) studio.game.rule(rule.id(), wanted);
        }
        if (r.button(Sign.CHECK, e.t("rules.prepare"))) studio.prepareRules();
        if (studio.prepared() && r.button(Sign.RESET, e.t("rules.restore"))) studio.restoreRules();
        r.text(e.t("rules.hint"));
    }

    private void blocks(Rows r, PhotoScene s) {
        r.title(e.t("cracks.title"));
        int[] at = studio.game.aimed();
        if (at == null) {
            r.text(e.t("cracks.hint"));
        } else {
            int now = s.crack(at[0], at[1], at[2]), wanted = Math.clamp(Math.round(r.slider("crack", e.t("cracks.aimed"), now, 0, CRACKS, 0, 1, 0)), 0, CRACKS);
            if (wanted != now) s.crack(at[0], at[1], at[2], wanted);
        }
        if (!s.cracks.isEmpty() && r.button(Sign.RESET, e.t("cracks.clear", s.cracks.size()))) s.cracks.clear();
        r.title(e.t("blocks"));
        r.text(e.t("blocks.hint"));
        if (r.button(null, e.t("blocks.first", studio.game.corner(true)))) studio.game.aimCorner(true);
        if (r.button(null, e.t("blocks.second", studio.game.corner(false)))) studio.game.aimCorner(false);
        blockName = r.field("blocks", null, blockName, e.t("name"));
        if (r.button(Sign.DISK, e.t("blocks.save"))) studio.game.copyBlocks(blockName);
        if (r.button(Sign.FOLDER, e.t("blocks.folder"))) studio.game.openFolder(studio.folder.resolve("constructions"));
    }
}
