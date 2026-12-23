package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Elbow;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Names;

import java.util.ArrayList;
import java.util.List;

/** Le squelette du personnage et ce qu'on fait de chaque membre. */
final class PoseTab {
    private static final int SHOWN = 9, LINE = 14, FAR = 24;

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    private String search = "", poseName = "";
    private int scroll;
    /** Le membre montré à l'image d'avant : quand il change, la liste le suit. */
    private String followed = "";
    /** Où est la liste des membres, pour la molette. */
    private int listTop, listBottom;

    PoseTab(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    String bone(Figure f, String key) {
        for (Game.Part p : studio.game.parts(f)) if (p.key().equals(key)) return p.name();
        return key.substring(key.lastIndexOf('/') + 1);
    }

    /** @return vrai si la molette était pour la liste des membres */
    boolean scroll(double y, double amount) {
        if (y < listTop || y >= listBottom) return false;
        scroll = Math.max(0, scroll - (int) Math.signum(amount) * 2);
        return true;
    }

    void draw(Rows r) {
        listTop = listBottom = 0;
        Figure f = studio.figure();
        if (f == null) {
            r.text(e.t("choose"));
            return;
        }
        if (!f.bends()) {
            r.text(e.t("no.pose"));
            return;
        }
        List<Game.Part> parts = studio.game.parts(f);
        r.title(studio.name(f));
        if (parts.stream().anyMatch(p -> p.key().equals(Poses.UPPER)) && r.section(Sign.PERSON, "presets", true, null)) {
            r.grid(3, List.copyOf(Poses.ids()), id -> e.t("pose." + id), id -> Poses.apply(f, id));
        }
        if (!parts.isEmpty()) {
            if (parts.stream().noneMatch(p -> p.key().equals(studio.part))) studio.part = parts.getFirst().key();
            if (r.section(Sign.BONES, "limbs", true, null)) skeleton(r, f, parts);
            if (r.section(Sign.AXES, "part.limb", true, bone(f, studio.part))) limb(r, f, parts);
        }
        if (r.section(Sign.DISK, "poses.mine", true, null)) mine(r);
        r.done();
    }

    private void skeleton(Rows r, Figure f, List<Game.Part> parts) {
        search = r.field("bones", null, search, e.t("search"));
        String wanted = Names.plain(search).trim();
        List<Game.Part> found = parts.stream().filter(p -> wanted.isEmpty() || Names.plain(p.name() + " " + p.key()).contains(wanted)).toList();
        int shown = Math.min(SHOWN, found.size()), h = Math.max(1, shown) * LINE + 4;
        int ry = r.line(h + 4, null);
        if (!studio.part.equals(followed)) {
            followed = studio.part;
            for (int i = 0; i < found.size(); i++) if (found.get(i).key().equals(followed) && (i < scroll || i >= scroll + shown)) scroll = i - shown / 2;
        }
        scroll = Math.max(0, Math.min(scroll, found.size() - shown));
        if (ry != Integer.MIN_VALUE) {
            listTop = ry;
            listBottom = ry + h;
            k.c.fill(r.x, ry, r.x + r.w, ry + h, Kit.WELL);
            if (found.isEmpty()) k.c.text(e.t("empty"), r.x + 5, ry + 5, Kit.OFF);
            for (int i = 0; i < shown; i++) {
                Game.Part p = found.get(i + scroll);
                int oy = ry + 2 + i * LINE, deep = wanted.isEmpty() ? Math.min(6, depth(parts, p.key())) * 7 : 0;
                boolean mine = p.key().equals(studio.part), over = k.over(r.x, oy, r.w - 4, LINE), hidden = f.limb(p.key()).hidden;
                if (mine || over) k.c.fill(r.x + 1, oy, r.x + r.w - 4, oy + LINE, mine ? Kit.mix(Kit.LIFT, k.accent, .32f) : Kit.HOVER);
                if (k.icon(hidden ? Sign.SHUT : Sign.EYE, e.t("limb.hidden"), r.x + 2, oy, 14, LINE, false, true)) {
                    Limb l = f.limb(p.key()).copy();
                    l.hidden = !hidden;
                    f.limb(p.key(), l);
                }
                if (deep > 0) k.c.fill(r.x + 14 + deep, oy + 6, r.x + 18 + deep, oy + 7, Kit.EDGE);
                // Un membre déjà réglé se voit dans la liste.
                boolean set = f.limbs.containsKey(p.key());
                k.c.text(k.fit(p.name(), r.w - 32 - deep), r.x + 21 + deep, oy + 3, hidden ? Kit.OFF : mine ? 0xFFFFFFFF : set ? k.accent : Kit.TEXT);
                if (k.hit(r.x, oy, r.w - 4, LINE)) {
                    studio.part = followed = p.key();
                }
            }
            Rows.bar(k, r.x + r.w - 3, ry + 2, shown * LINE, found.size(), shown, scroll);
        }
        int hit = r.buttons(-1, new Sign[] {Sign.MIRROR, Sign.RESET}, e.t("mirror"), e.t("limb.reset.all"));
        if (hit == 0) f.mirror();
        if (hit == 1) f.limbs.clear();
    }

    /** Le nombre de membres montrés au-dessus de celui-ci. */
    private static int depth(List<Game.Part> parts, String key) {
        int n = 0;
        for (Game.Part p : parts) if (key.startsWith(p.key() + "/")) n++;
        return n;
    }

    private void limb(Rows r, Figure f, List<Game.Part> parts) {
        Limb was = f.limb(studio.part), l = was.copy();
        String id = "limb." + studio.part + ".";
        List<String> chain = chain(r);
        r.title(e.t("rotation"));
        l.rx = r.slider(id + "rx", e.t("limb.rx"), l.rx, -180, 180, 0, 5, 0);
        l.rz = r.slider(id + "rz", e.t("limb.rz"), l.rz, -180, 180, 0, 5, 0);
        l.ry = r.slider(id + "ry", e.t("limb.ry"), l.ry, -180, 180, 0, 5, 0);
        if (parts.stream().anyMatch(p -> p.folds() && p.key().equals(studio.part))) {
            l.bend = Math.clamp(r.slider(id + "bend", e.t(Poses.isLeg(studio.part) ? "limb.knee" : "limb.elbow"), l.bend, 0, Elbow.MOST, 0, 5, 0), 0f, Elbow.MOST);
            if (l.bend > 0) l.bendTo = r.slider(id + "bendTo", e.t("limb.bend.to"), l.bendTo, -180, 180, 0, 5, 0);
        }
        r.title(e.t("position"));
        l.px = r.slider(id + "px", "X", l.px, -FAR, FAR, 0, .5, 1);
        l.py = r.slider(id + "py", "Y", l.py, -FAR, FAR, 0, .5, 1);
        l.pz = r.slider(id + "pz", "Z", l.pz, -FAR, FAR, 0, .5, 1);
        r.title(e.t("scale"));
        l.scale = size(r, id + "scale", e.t("scale"), l.scale);
        l.sx = size(r, id + "sx", e.t("limb.sx"), l.sx);
        l.sy = size(r, id + "sy", e.t("limb.sy"), l.sy);
        l.sz = size(r, id + "sz", e.t("limb.sz"), l.sz);
        l.hidden = r.check(e.t("limb.hidden"), l.hidden);
        int hit = r.buttons(-1, new Sign[] {Sign.MIRROR, Sign.RESET}, e.t("limb.invert"), e.t(chain.size() > 1 ? "chain.reset" : "limb.reset"));
        f.limb(studio.part, l);
        studio.curl(was);
        if (hit >= 0) for (String key : chain) f.limb(key, hit == 0 ? f.limb(key).mirrored() : new Limb());
    }

    /** Régler ce membre seul, ou toute la queue avec lui. @return les membres concernés */
    private List<String> chain(Rows r) {
        int most = studio.line().size();
        if (most < 2) return List.of(studio.part);
        studio.settings.chain = r.check(e.t("chain"), studio.settings.chain);
        if (!studio.settings.chain) return List.of(studio.part);
        int now = studio.chain().size(), set = Math.clamp(Math.round(r.slider("chain.links", e.t("chain.links"), now, 1, most, now, 1, 0)), 1, most);
        if (set != now) studio.chain(set);
        r.text(e.t("chain.hint"));
        return studio.chain();
    }

    private static float size(Rows r, String id, String name, float value) {
        return Math.clamp(r.slider(id, name, value, .1f, 4, 1, .1, 2, true), .01f, 50f);
    }

    private void mine(Rows r) {
        poseName = r.field("pose", null, poseName, e.t("name.folder"));
        if (r.button(Sign.DISK, e.t("pose.save"), !poseName.isBlank())) studio.savePose(e.into("poses", poseName));
        e.saved.folder(r, "poses");
        List<String> all = studio.list(e.inside("poses"));
        for (String name : all) {
            int hit = r.item(null, name, Sign.BIN, e.t("trash"));
            if (hit == 1) studio.loadPose(e.into("poses", name));
            if (hit == 2) studio.trash("poses", e.into("poses", name));
        }
        if (all.isEmpty()) r.text(e.t("poses.empty"));
    }
}
