package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.FacePaint;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Mood;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/** Le visage d'un joueur : des expressions toutes prêtes, dessinées sur son propre skin, puis chaque trait un par un. */
final class FacePanel {
    private static final int COLUMNS = 4, HEAD = 32, TALL = HEAD + 15;

    private final Editor e;
    private final Studio studio;
    private final Kit k;

    FacePanel(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
    }

    void draw(Rows r, Figure f) {
        Face now = now(f);
        if (r.section(Sign.SMILE, "part.face", true, now.neutral() ? null : e.t(mood(now)))) moods(r, f, now);
        if (r.section(Sign.EYE, "face.eyes", false, null)) eyes(r, f, now);
        if (r.section(Sign.LIPS, "face.mouth", false, null)) mouth(r, f, now);
        if (r.section(Sign.DROP, "face.extras", false, null)) {
            now.blush = r.percent("face.blush", e.t("face.blush"), now.blush, 0, 0);
            now.tears = r.percent("face.tears", e.t("face.tears"), now.tears, 0, 0);
            now.sweat = r.percent("face.sweat", e.t("face.sweat"), now.sweat, 0, 0);
            now.dread = r.percent("face.dread", e.t("face.dread"), now.dread, 0, 0);
        }
        if (r.section(Sign.BRUSH, "face.style", false, null)) style(r, f, now);
        keep(f, now);
    }

    /** Une copie à modifier. */
    private static Face now(Figure f) {
        return f.face == null ? new Face() : f.face.copy();
    }

    /** Un visage qui ne change rien ne prend pas de place dans la scène. */
    private static void keep(Figure f, Face face) {
        f.face = face.equals(new Face()) ? null : face;
    }

    /** Une petite fenêtre répond tout de suite ou bien plus tard : on change le visage en cours et celui qui est gardé. */
    private static void change(Figure f, Face now, Consumer<Face> how) {
        how.accept(now);
        Face kept = now(f);
        how.accept(kept);
        keep(f, kept);
    }

    private static String mood(Face now) {
        for (Mood m : Mood.values()) if (m.face(now).equals(now)) return key(m);
        return "face.mine";
    }

    private static String key(Mood m) {
        return "face.mood." + m.name().toLowerCase(Locale.ROOT);
    }

    private void moods(Rows r, Figure f, Face now) {
        Mood[] all = Mood.values();
        for (int i = 0; i < all.length; i += COLUMNS) {
            int ry = r.line(TALL + 2, null);
            if (ry == Integer.MIN_VALUE) continue;
            for (int n = 0; n < COLUMNS && i + n < all.length; n++) {
                Mood m = all[i + n];
                Face shown = m.face(now);
                int a = r.x + (r.w + 2) * n / COLUMNS, w = r.x + (r.w + 2) * (n + 1) / COLUMNS - 2 - a;
                boolean on = shown.equals(now), over = k.over(a, ry, w, TALL);
                String name = e.t(key(m));
                k.c.fill(a, ry, a + w, ry + TALL, on ? Kit.mix(Kit.LIFT, k.accent, .45f) : over ? Kit.HOVER : Kit.LIFT);
                studio.game.face(f, shown, a + (w - HEAD) / 2, ry + 2, HEAD);
                k.centered(k.fit(name, w - 2), a + w / 2, ry + TALL - 11, on || over ? 0xFFFFFFFF : Kit.TEXT);
                if (over) k.tip(name);
                if (!k.hit(a, ry, w, TALL)) continue;
                now.follow(now, shown);
                // Une expression est un tout : les autres joueurs choisis la prennent entière.
                for (Figure other : studio.chosen()) if (other != f && other.isPlayer()) keep(other, m.face(other.face));
            }
        }
    }

    private void eyes(Rows r, Figure f, Face now) {
        r.choice("face.kind", e.t("face.kind"), now.eyes, Face.EYES, s -> e.t(s.isEmpty() ? "face.own" : "face.eyes." + s), null, s -> change(f, now, face -> face.eyes = s));
        if (!now.eyes.isEmpty()) {
            now.eyeWide = r.slider("face.eyeWide", e.t("face.wide"), now.eyeWide, .5f, 4, 2, .1, 1);
            now.eyeTall = r.slider("face.eyeTall", e.t("face.tall"), now.eyeTall, .5f, 5, 2, .1, 1);
            now.eyeY = r.slider("face.eyeY", e.t("face.down"), now.eyeY, -3, 3, 0, .1, 1);
            now.eyeGap = r.slider("face.eyeGap", e.t("face.gap"), now.eyeGap, -2, 3, 0, .1, 1);
            int wink = r.buttons(now.wink, e.t("face.wink.none"), e.t("face.wink.left"), e.t("face.wink.right"));
            if (wink >= 0) now.wink = wink;
        }
        if (now.eyes.equals(Face.OPEN)) {
            r.title(e.t("face.look"));
            now.watches = r.check(e.t("face.watches"), now.watches);
            if (!now.watches) {
                now.lookX = r.percent("face.lookX", e.t("face.lookX"), now.lookX, -1, 0);
                now.lookY = r.percent("face.lookY", e.t("face.lookY"), now.lookY, -1, 0);
            }
            now.iris = r.slider("face.iris", e.t("face.iris"), now.iris, .2f, 1.6f, 1, .05, 2);
            color(r, "eyeColor", now.eyeColor, own(f, FacePaint.Traits::iris), c -> change(f, now, face -> face.eyeColor = c));
            now.shine = r.check(e.t("face.shine"), now.shine);
            r.title(e.t("face.lids"));
            now.lid = r.percent("face.lid", e.t("face.lid"), now.lid, 0, 0);
            now.slant = r.percent("face.slant", e.t("face.slant"), now.slant, -1, 0);
            now.eyeRound = r.percent("face.eyeRound", e.t("face.eyeRound"), now.eyeRound, 0, .5f);
        }
        r.title(e.t("face.brows"));
        now.brows = r.check(e.t("face.brows.on"), now.brows);
        if (!now.brows) return;
        now.browSlant = r.percent("face.browSlant", e.t("face.slant"), now.browSlant, -1, 0);
        now.browLift = r.percent("face.browLift", e.t("face.browLift"), now.browLift, -1, 0);
        now.browUp = r.slider("face.browUp", e.t("face.browUp"), now.browUp, -2, 3, .5f, .1, 1);
        now.browWide = r.slider("face.browWide", e.t("face.wide"), now.browWide, .5f, 4, 2.4f, .1, 1);
        now.browThick = r.slider("face.browThick", e.t("face.thick"), now.browThick, .2f, 2, .6f, .1, 1);
        color(r, "browColor", now.browColor, own(f, FacePaint.Traits::brow), c -> change(f, now, face -> face.browColor = c));
    }

    private void mouth(Rows r, Figure f, Face now) {
        r.choice("face.lips", e.t("face.kind"), now.mouth, Face.MOUTHS, s -> e.t(s.isEmpty() ? "face.own" : "face.mouth." + s), null, s -> change(f, now, face -> face.mouth = s));
        if (now.mouth.isEmpty()) return;
        boolean thin = now.mouth.equals(Face.LINE) || now.mouth.equals(Face.WAVE), round = now.mouth.equals(Face.ROUND);
        if (!round) now.smile = r.percent("face.smile", e.t("face.smile"), now.smile, -1, 0);
        now.skew = r.percent("face.skew", e.t("face.skew"), now.skew, -1, 0);
        now.mouthWide = r.slider("face.mouthWide", e.t("face.wide"), now.mouthWide, .5f, 8, 3, .1, 1);
        if (!thin) now.mouthTall = r.slider("face.mouthTall", e.t("face.tall"), now.mouthTall, .3f, 5, 1.4f, .1, 1);
        now.mouthX = r.slider("face.mouthX", e.t("face.side"), now.mouthX, -3, 3, 0, .1, 1);
        now.mouthY = r.slider("face.mouthY", e.t("face.down"), now.mouthY, -3, 3, 0, .1, 1);
        if (now.mouth.equals(Face.TEETH)) return;
        if (!thin) now.teeth = r.check(e.t("face.teeth"), now.teeth);
        now.tongue = r.check(e.t("face.tongue"), now.tongue);
    }

    private void style(Rows r, Figure f, Face now) {
        int fine = r.buttons(now.fine == Face.BIG ? 0 : 1, e.t("face.big"), e.t("face.fine"));
        if (fine >= 0) now.fine = fine == 0 ? Face.BIG : Face.FINE;
        now.front = r.check(e.t("face.front"), now.front);
        now.clean = r.check(e.t("face.clean"), now.clean);
        if (now.clean) color(r, "skin", now.skin, own(f, FacePaint.Traits::tone), c -> change(f, now, face -> face.skin = c));
        if (r.button(Sign.MIRROR, e.t("mirror"))) now.follow(now, now.mirrored());
    }

    /** Une couleur prise sur le skin tant qu'on n'en a pas choisi une autre. */
    private void color(Rows r, String id, int value, int own, Consumer<Integer> set) {
        r.color("face." + id, e.t("face." + id), value == Face.OWN ? own : value, own, c -> set.accept(c == own ? Face.OWN : c));
    }

    private int own(Figure f, ToIntFunction<FacePaint.Traits> which) {
        FacePaint.Traits t = studio.game.features(f);
        return t == null ? 0 : which.applyAsInt(t) & 0xFFFFFF;
    }
}
