package io.github.yanney.photostudio.model;

import java.util.Arrays;

/** Dessine un {@link Face} point par point, comme on le ferait à la main sur un skin. */
public final class FacePaint {
    private static final int SIDE = Face.SIDE;
    private static final int INK = 0xFF1A1014, WHITE = 0xFFFFFFFF, INSIDE = 0xFF4B0E1B, TONGUE = 0xFFE0607A, TOOTH = 0xFFF7F3EC, GAP = 0xFFB9ABA2;
    private static final int WATER = 0xFF8FD6FF, PINK = 0xFFFF5A64, DREAD = 0xFF2B3A78, GOLD = 0xFFFFD23C, RED = 0xFFF03A56, BROWN = 0xFF4A3024;
    /** Deux couleurs plus proches que ça sont la même, un peu plus à l'ombre. */
    private static final int NEAR = 52;

    /**
     * Ce qu'on a reconnu sur le skin.
     * @param clean  le visage sans ses yeux ni sa bouche
     * @param eyes   vrai où il y avait un œil, {@code mouth} où il y avait la bouche
     * @param eyeY   la hauteur du milieu des yeux depuis le haut de la tête, puis l'écart entre eux et la hauteur de la bouche
     */
    public record Traits(int tone, int hair, int iris, int[] clean, boolean[] eyes, boolean[] mouth, double eyeY, double eyeGap, double mouthY) {
        /** Des sourcils un peu plus foncés que les cheveux. */
        public int brow() {
            return mix(hair, INK, .25);
        }
    }

    private final Face f;
    private final Traits t;
    private final int[] skin;
    /** Points par pixel de skin, et par côté. */
    private final int d, n;
    private final int[] out;
    private final double eyeY, eyeGap, mouthY;

    private FacePaint(int[] skin, Face f) {
        this.skin = skin;
        this.f = f;
        d = Math.clamp(f.fine, Face.BIG, 8);
        n = SIDE * d;
        t = traits(skin, f.skin);
        out = new int[n * n];
        eyeY = t.eyeY + f.eyeY;
        eyeGap = t.eyeGap + f.eyeGap;
        mouthY = t.mouthY + f.mouthY;
    }

    /**
     * @param skin les 64 couleurs du visage, ligne par ligne
     * @return les couleurs à poser dessus, {@code fine} fois plus fines, transparentes là où le skin reste visible
     */
    public static int[] paint(int[] skin, Face f) {
        FacePaint p = new FacePaint(skin, f);
        p.wipe();
        p.dread();
        p.blush();
        p.mouth();
        for (int side = 0; side < 2; side++) p.eye(side == 0);
        if (f.brows) for (int side = 0; side < 2; side++) p.brow(side == 0);
        p.water();
        return p.out;
    }

    // Reconnaître

    private static int part(int c, int shift) {
        return c >> shift & 255;
    }

    private static double apart(int a, int b) {
        double r = part(a, 16) - part(b, 16), g = part(a, 8) - part(b, 8), l = part(a, 0) - part(b, 0);
        return Math.sqrt(r * r + g * g + l * l);
    }

    private static int mix(int a, int b, double much) {
        int c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= (int) Math.round(part(a, s) + (part(b, s) - part(a, s)) * Math.clamp(much, 0, 1)) << s;
        return c;
    }

    /** La peau est la couleur la plus répandue au milieu ; ce qui touche le bord est des cheveux ou une barbe ; le reste est un œil ou la bouche. */
    public static Traits traits(int[] skin, int wanted) {
        double most = -1;
        int best = -1;
        for (int i = 0; i < skin.length; i++) {
            if (!middle(i)) continue;
            double like = 0;
            for (int k = 0; k < skin.length; k++) if (middle(k) && apart(skin[i], skin[k]) < NEAR) like++;
            // Une barbe noire ou un masque blanc peuvent couvrir plus de place que la peau.
            if (apart(skin[i], 0) < 90 || apart(skin[i], 0xFFFFFF) < 40) like *= .4;
            if (like > most) {
                most = like;
                best = i;
            }
        }
        int tone = average(skin, same(skin, skin[best]), skin[best]);
        boolean[] flesh = same(skin, tone), edge = new boolean[skin.length];
        // Du bord vers le milieu, de proche en proche.
        for (int i = 0; i < skin.length; i++) edge[i] = !flesh[i] && (i < SIDE || i >= skin.length - SIDE || i % SIDE == 0 || i % SIDE == SIDE - 1);
        for (boolean more = true; more; ) {
            more = false;
            for (int i = 0; i < skin.length; i++) {
                if (edge[i] || flesh[i]) continue;
                for (int k : around(i)) if (edge[k] && apart(skin[i], skin[k]) < NEAR) edge[i] = more = true;
            }
        }
        boolean[] eyes = new boolean[skin.length], mouth = new boolean[skin.length], seen = new boolean[skin.length];
        for (int i = 0; i < skin.length; i++) {
            if (flesh[i] || edge[i] || seen[i]) continue;
            int[] group = new int[skin.length];
            int size = 1, sum = 0, west = SIDE, east = 0;
            group[0] = i;
            seen[i] = true;
            for (int at = 0; at < size; at++) {
                sum += group[at] / SIDE;
                west = Math.min(west, group[at] % SIDE);
                east = Math.max(east, group[at] % SIDE);
                for (int k : around(group[at])) if (!flesh[k] && !edge[k] && !seen[k]) {
                    seen[k] = true;
                    group[size++] = k;
                }
            }
            // À la même hauteur, ce qui passe d'un côté à l'autre est une bouche.
            boolean high = sum / (double) size < (west < SIDE / 2 && east >= SIDE / 2 ? 4.9 : 5.4);
            for (int at = 0; at < size; at++) (high ? eyes : mouth)[group[at]] = true;
        }
        int[] clean = skin.clone();
        for (int i = 0; i < skin.length; i++) if (eyes[i] || mouth[i]) clean[i] = near(skin, flesh, edge, i, tone, wanted);
        int hair = average(skin, edge, mix(tone, INK, .62)), iris = BROWN;
        if (apart(hair, tone) < 70) hair = mix(tone, INK, .62);
        double strong = 0;
        for (int i = 0; i < skin.length; i++) {
            if (!eyes[i]) continue;
            int c = skin[i], high = Math.max(part(c, 16), Math.max(part(c, 8), part(c, 0))), low = Math.min(part(c, 16), Math.min(part(c, 8), part(c, 0)));
            double much = (high - low) * (high < 40 ? .3 : 1) + (high - low < 20 ? 0 : 120 * hue(c, tone));
            if (much > strong && apart(c, tone) > NEAR) {
                strong = much;
                iris = c | 0xFF000000;
            }
        }
        double[] left = box(eyes, 0, SIDE / 2), right = box(eyes, SIDE / 2, SIDE), lips = box(mouth, 0, SIDE);
        boolean pair = left != null && right != null;
        double eyeY = pair ? Math.clamp((left[1] + right[1]) / 2, 3.5, 5.5) : 4.5, eyeGap = pair ? Math.clamp(right[0] - left[0], 3, 5) : 4;
        double mouthY = lips == null ? 6.4 : Math.clamp(lips[1] + .1, Math.min(eyeY + 1.5, 6.6), 6.6);
        return new Traits(tone, hair, strong < 24 ? BROWN : iris, clean, eyes, mouth, eyeY, eyeGap, mouthY);
    }

    /** Le milieu de ce qui est vrai entre deux colonnes, ou {@code null}. */
    private static double[] box(boolean[] which, int from, int to) {
        int x0 = SIDE, x1 = -1, y0 = SIDE, y1 = -1;
        for (int i = 0; i < which.length; i++) {
            int x = i % SIDE, y = i / SIDE;
            if (!which[i] || x < from || x >= to) continue;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        return x1 < 0 ? null : new double[] {(x0 + x1 + 1) / 2., (y0 + y1 + 1) / 2.};
    }

    private static boolean middle(int i) {
        int x = i % SIDE, y = i / SIDE;
        return x > 0 && x < SIDE - 1 && y > 2;
    }

    private static boolean[] same(int[] skin, int as) {
        boolean[] all = new boolean[skin.length];
        for (int i = 0; i < skin.length; i++) {
            // La même couleur, mais plus éclairée ou un peu plus à l'ombre, est encore de la peau.
            double light = bright(skin[i]) / Math.max(1, bright(as));
            all[i] = apart(skin[i], as) < NEAR || light > .8 && light < 1.6 && hue(skin[i], as) < .08;
        }
        return all;
    }

    private static double bright(int c) {
        return Math.sqrt(part(c, 16) * part(c, 16) + part(c, 8) * part(c, 8) + part(c, 0) * part(c, 0));
    }

    /** L'écart entre deux couleurs sans tenir compte de leur lumière, de 0 à 1,4. */
    private static double hue(int a, int b) {
        double la = Math.max(1, bright(a)), lb = Math.max(1, bright(b)), all = 0;
        for (int c = 0; c <= 16; c += 8) all += Math.pow(part(a, c) / la - part(b, c) / lb, 2);
        return Math.sqrt(all);
    }

    private static int average(int[] skin, boolean[] which, int none) {
        double r = 0, g = 0, b = 0;
        int many = 0;
        for (int i = 0; i < skin.length; i++) {
            if (!which[i]) continue;
            r += part(skin[i], 16);
            g += part(skin[i], 8);
            b += part(skin[i], 0);
            many++;
        }
        return many == 0 ? none : 0xFF000000 | (int) (r / many) << 16 | (int) (g / many) << 8 | (int) (b / many);
    }

    private static int[] around(int i) {
        int x = i % SIDE, y = i / SIDE;
        int[] all = new int[4];
        int many = 0;
        if (x > 0) all[many++] = i - 1;
        if (x < SIDE - 1) all[many++] = i + 1;
        if (y > 0) all[many++] = i - SIDE;
        if (y < SIDE - 1) all[many++] = i + SIDE;
        return Arrays.copyOf(all, many);
    }

    /** La couleur de la peau à cet endroit, d'après celle qui l'entoure. Au milieu d'une barbe, c'est celle de la barbe. */
    private static int near(int[] skin, boolean[] flesh, boolean[] edge, int i, int none, int wanted) {
        double[] bare = blend(skin, flesh, i), hair = blend(skin, edge, i);
        if (hair[3] > bare[3] * 1.5) return color(hair);
        return wanted != Face.OWN ? 0xFF000000 | wanted : bare[3] == 0 ? none : color(bare);
    }

    /** Le mélange de ces couleurs-là, les plus proches d'abord, et leur poids. */
    private static double[] blend(int[] skin, boolean[] which, int i) {
        double[] all = new double[4];
        for (int k = 0; k < skin.length; k++) {
            if (!which[k]) continue;
            double dx = k % SIDE - i % SIDE, dy = k / SIDE - i / SIDE, w = 1 / Math.pow(dx * dx + dy * dy, 2);
            for (int c = 0; c < 3; c++) all[c] += part(skin[k], 16 - 8 * c) * w;
            all[3] += w;
        }
        return all;
    }

    private static int color(double[] blend) {
        int c = 0xFF;
        for (int k = 0; k < 3; k++) c = c << 8 | (int) Math.round(blend[k] / blend[3]);
        return c;
    }

    // Dessiner

    private void dot(int x, int y, int color) {
        if (x >= 0 && y >= 0 && x < n && y < n) out[y * n + x] = color;
    }

    /** Ce qu'on voit à cet endroit pour l'instant. */
    private int under(int x, int y) {
        int c = out[y * n + x];
        return c != 0 ? c : skin[y / d * SIDE + x / d] | 0xFF000000;
    }

    private void tint(int x, int y, int color, double much) {
        if (x >= 0 && y >= 0 && x < n && y < n && much > 0) out[y * n + x] = mix(under(x, y), color, much);
    }

    /** Vrai dans un rectangle aux coins arrondis. */
    private static boolean round(int x, int y, int w, int h, double radius) {
        double r = Math.min(radius, Math.min(w, h) / 2.), px = x + .5, py = y + .5;
        double qx = Math.max(0, Math.max(r - px, px - (w - r))), qy = Math.max(0, Math.max(r - py, py - (h - r)));
        return x >= 0 && y >= 0 && x < w && y < h && qx * qx + qy * qy <= r * r + .01;
    }

    private int thick(double pixels) {
        return Math.max(1, (int) Math.round(pixels * d));
    }

    private void wipe() {
        if (!f.clean) return;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            int i = y / d * SIDE + x / d;
            if (gone(x, y)) dot(x, y, t.clean[i]);
            // Vu de côté, l'ancien trait dépasserait d'un cheveu : son contour est recouvert lui aussi, avec la couleur qu'il a déjà.
            else if (gone(x - 1, y) || gone(x + 1, y) || gone(x, y - 1) || gone(x, y + 1)) dot(x, y, skin[i] | 0xFF000000);
        }
    }

    /** Vrai là où un trait du skin est remplacé. */
    private boolean gone(int x, int y) {
        if (x < 0 || y < 0 || x >= n || y >= n) return false;
        int i = y / d * SIDE + x / d;
        return t.eyes[i] && !f.eyes.isEmpty() || t.mouth[i] && !f.mouth.isEmpty();
    }

    /** L'ombre bleue de la peur, comme dans les mangas. */
    private void dread() {
        if (f.dread <= 0) return;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double down = (y + .5) / d;
            tint(x, y, DREAD, f.dread * .8 * Math.clamp(1 - down / 5.5, 0, 1) * (x / (d / 2) % 2 == 0 ? 1 : .78));
        }
    }

    private void blush() {
        if (f.blush <= 0) return;
        int w = thick(2), h = thick(1), y0 = (int) Math.round((eyeY + f.eyeTall / 2 + .35) * d);
        for (int side = 0; side < 2; side++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int left = (int) Math.round((SIDE / 2. - eyeGap / 2 - .4) * d - w / 2.);
            if (round(x, y, w, h, d)) tint(side == 0 ? left + x : n - 1 - left - x, y0 + y, PINK, .62 * f.blush);
        }
    }

    /** Un œil et ses mesures, en points. {@code in} va de -1 côté tempe à 1 côté nez. */
    private void eye(boolean left) {
        if (f.eyes.isEmpty()) return;
        int w = beside(f.eyeWide), h = thick(f.eyeTall), x0 = left(w), y0 = (int) Math.round((eyeY - f.eyeTall / 2) * d);
        if (!left) x0 = n - x0 - w;
        String kind = f.wink == (left ? 1 : 2) ? Face.JOY : f.eyes;
        if (!kind.equals(Face.OPEN)) {
            sign(kind, left, x0, y0, w, h);
            return;
        }
        int color = f.eyeColor == Face.OWN ? t.iris : 0xFF000000 | f.eyeColor, lash = thick(.4);
        int size = Math.max(1, (int) Math.round(Math.min(w, h) * .62 * f.iris)), hole = size < 3 ? 0 : Math.max(1, (int) Math.round(size * .5)), glint = Math.max(1, (int) Math.round(size * .3));
        double mx = (w - size) / 2., my = (h - size) / 2.;
        // Entre deux points, les pupilles vont toutes les deux vers le nez.
        int ix = (int) (left ? Math.floor(mx + f.lookX * mx + .5) : Math.ceil(mx + f.lookX * mx - .5)), iy = (int) Math.floor(my + f.lookY * my + .5);
        // Sous une paupière baissée, la pupille reste visible.
        iy = Math.max(iy, (int) Math.round(Math.min(h * f.lid + lash - size * .35, h - size * .5)));
        int shade = mix(t.tone, INK, .16);
        for (int x = 0; x < w; x++) {
            double in = ((x + .5) / w * 2 - 1) * (left ? 1 : -1);
            double lid = h * f.lid + h * .38 * Math.abs(f.slant) * (1 + Math.signum(f.slant) * in);
            int drawn = 0;
            for (int y = 0; y < h; y++) {
                if (!round(x, y, w, h, f.eyeRound * Math.min(w, h) / 2)) continue;
                if (y + .5 < lid) {
                    dot(x0 + x, y0 + y, shade);
                    continue;
                }
                int c = mix(WHITE, t.tone, y < lash + thick(.3) ? .22 : 0), px = x - ix, py = y - iy;
                if (size == 1 ? px == 0 && py == 0 : round(px, py, size, size, size / 2.)) {
                    c = size < 2 ? INK : mix(color, py < size / 2. ? INK : WHITE, py < size / 2. ? .3 : .12);
                    if (hole > 0 && round(px - (size - hole) / 2, py - (size - hole) / 2, hole, hole, hole / 2.)) c = INK;
                    if (f.shine && size > 1 && round(px - (size > 4 ? 1 : 0), py - (size > 4 ? 1 : 0), glint, glint, 0)) c = WHITE;
                }
                dot(x0 + x, y0 + y, drawn++ < lash ? INK : c);
            }
            // Un œil tout à fait fermé garde le trait de ses cils.
            if (drawn == 0 && f.lid > .5) for (int k = 0; k < thick(.4); k++) dot(x0 + x, y0 + h - 1 - k, INK);
        }
    }

    /** Une largeur qui laisse un peu de place entre les deux yeux. */
    private int beside(double pixels) {
        return Math.clamp((int) Math.round(eyeGap * d) - d / 2, 1, thick(pixels));
    }

    private int left(int w) {
        return (int) Math.ceil((SIDE / 2. - eyeGap / 2) * d - w / 2. - .5);
    }

    private void sign(String kind, boolean left, int x0, int y0, int w, int h) {
        int line = thick(.5);
        for (int y = -line; y < h + line; y++) for (int x = 0; x < w; x++) {
            double e = (x + .5) / w * 2 - 1, v = (y + .5) / h * 2 - 1, in = left ? e : -e, half = line / (double) h;
            boolean on = switch (kind) {
                // Vers le haut, comme quand on rit ; vers le bas, comme quand on dort.
                case Face.JOY -> Math.abs(v - (-.35 + .9 * e * e)) <= half + .05;
                case Face.SHUT -> Math.abs(v - (.45 - .5 * e * e)) <= half + .05;
                case Face.CROSS -> Math.abs(Math.abs(v) - (1 - in) / 2) <= half * 1.25 && Math.abs(v) <= 1;
                case Face.STAR -> star(e, v);
                case Face.HEART -> heart(e, v);
                default -> false;
            };
            if (!on) continue;
            int c = switch (kind) {
                case Face.STAR -> mix(GOLD, v < -.1 ? WHITE : 0xFFE08A1E, v < -.1 ? .45 : .25);
                case Face.HEART -> e < -.2 && e > -.7 && v < -.2 && v > -.65 ? mix(RED, WHITE, .75) : RED;
                default -> INK;
            };
            dot(x0 + x, y0 + y, c);
        }
    }

    private static boolean star(double x, double y) {
        double a = Math.atan2(x, -y - .06), r = Math.hypot(x, y + .06), part = Math.PI / 5;
        double near = Math.abs(Math.IEEEremainder(a, 2 * part));
        // Entre une pointe et un creux, le bord est droit.
        double tip = 1.08, dip = .5, bx = dip * Math.cos(part), by = dip * Math.sin(part), px = r * Math.cos(near), py = r * Math.sin(near);
        return (bx - tip) * py - by * (px - tip) >= 0;
    }

    private static boolean heart(double x, double y) {
        double u = x * 1.15, v = -y * 1.1 + .1, q = u * u + v * v - 1;
        return q * q * q - u * u * v * v * v <= 0;
    }

    private void brow(boolean left) {
        int w = beside(f.browWide), h = thick(f.browThick), x0 = left(w);
        int color = f.browColor == Face.OWN ? t.brow() : 0xFF000000 | f.browColor;
        double base = eyeY - f.eyeTall / 2 - f.browUp - f.browThick / 2 + f.browLift * (left ? .7 : -.7);
        for (int x = 0; x < w; x++) {
            // La gauche est dessinée, la droite est son reflet.
            double in = (x + .5) / w * 2 - 1, y = base + f.browSlant * .75 * in;
            int top = (int) Math.round(y * d - h / 2.);
            for (int k = 0; k < h; k++) dot(left ? x0 + x : n - 1 - x0 - x, top + k, color);
        }
    }

    private void mouth() {
        if (f.mouth.isEmpty()) return;
        int w = 2 * Math.max(1, (int) Math.round(f.mouthWide * d / 2)), h = thick(f.mouthTall), x0 = (int) Math.round((SIDE / 2. + f.mouthX) * d) - w / 2, line = thick(.4);
        double middle = mouthY * d;
        int behind = under(Math.clamp((int) ((SIDE / 2. + f.mouthX) * d), 0, n - 1), Math.clamp((int) middle, 0, n - 1));
        // Un trait sombre ne se verrait pas sur une barbe.
        int lips = bright(behind) < 130 ? mix(behind, 0xFFF0B8AC, .5) : mix(t.tone, INK, .82);
        for (int x = 0; x < w; x++) {
            double e = (x + .5) / w * 2 - 1, curve = (-f.smile * (e * e - .33) - f.skew * .6 * e) * d * Math.min(1, f.mouthWide / 3), arch = Math.sqrt(1 - e * e);
            double top, bottom;
            switch (f.mouth) {
                case Face.LINE, Face.WAVE -> {
                    // Une bouche qui tremble monte et descend d'un bout à l'autre.
                    double wave = Math.abs(x + .5 - w / 2.) / (d * 1.5) % 1;
                    double at = middle + curve + (f.mouth.equals(Face.WAVE) ? (4 * Math.abs(wave - .5) - 1) * .36 * d : 0);
                    int from = (int) Math.round(at - line / 2.);
                    for (int k = 0; k < line; k++) dot(x0 + x, from + k, lips);
                    // La langue tirée.
                    if (f.tongue && e > .05 && e < .75) for (int k = 0; k < thick(1.1); k++) {
                        if (k < thick(1.1) - 1 || e > .15 && e < .6) dot(x0 + x, from + line + k, k == 0 ? mix(TONGUE, INK, .35) : TONGUE);
                    }
                    continue;
                }
                case Face.ROUND -> {
                    top = middle - h / 2. * arch - f.skew * e * d * .3;
                    bottom = middle + h / 2. * arch - f.skew * e * d * .3;
                }
                case Face.TEETH -> {
                    top = middle - h / 2. + curve * .6;
                    bottom = middle + h / 2. + curve * .6;
                }
                default -> {
                    // Un rire est plat en haut et rond en bas ; un cri de tristesse, le contraire.
                    double flat = middle + curve * .7, deep = h * Math.pow(arch, .7);
                    top = f.smile < 0 ? flat + h / 2. - deep : flat - h / 2.;
                    bottom = f.smile < 0 ? flat + h / 2. : flat - h / 2. + deep;
                }
            }
            int from = (int) Math.round(top), to = Math.max(from + 1, (int) Math.round(bottom));
            for (int y = from; y < to; y++) dot(x0 + x, y, inside(x, y, w, from, to, e));
        }
    }

    private int inside(int x, int y, int w, int from, int to, double e) {
        int tall = to - from;
        if (f.mouth.equals(Face.TEETH)) {
            boolean rim = tall > 4 && (x == 0 || x == w - 1 || y == from || y == to - 1);
            int tooth = Math.max(2, thick(.75));
            return rim ? INK : tall > 2 && y == from + tall / 2 ? mix(INK, INSIDE, .4) : Math.floorMod(x - w / 2, tooth) == 0 ? GAP : TOOTH;
        }
        int teeth = f.teeth && tall > 2 ? Math.max(1, (int) Math.round(tall * .28)) : 0, tongue = f.tongue && tall > 2 ? Math.max(1, (int) Math.round(tall * .36)) : 0;
        if (y - from < teeth && Math.abs(e) < .88) return TOOTH;
        if (to - y <= tongue && Math.abs(e) < .62) return to - y == tongue && tongue > 1 ? mix(TONGUE, WHITE, .22) : TONGUE;
        return INSIDE;
    }

    private void water() {
        int light = mix(WATER, WHITE, .75), dark = mix(WATER, 0xFF2E7FD0, .35);
        if (f.tears > 0) {
            int w = thick(.75), top = (int) Math.round((eyeY + f.eyeTall / 2 - .25) * d), tall = Math.max(thick(1), (int) Math.round((n - top) * f.tears));
            for (int side = 0; side < 2; side++) for (int y = 0; y < tall; y++) for (int x = 0; x < w; x++) {
                int out = (int) Math.round((SIDE / 2. - eyeGap / 2 - f.eyeWide * .3) * d - w / 2.), at = side == 0 ? out + x : n - 1 - out - x;
                if (y == tall - 1 && w > 2 && (x == 0 || x == w - 1)) continue;
                dot(at, top + y, x == 0 ? light : x == w - 1 ? dark : WATER);
            }
        }
        if (f.sweat > 0) {
            int w = thick(.6 + .8 * f.sweat), h = thick(1 + 1.4 * f.sweat), x0 = n - w - thick(.35), y0 = thick(.6);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                double v = (y + .5) / h, e = Math.abs((x + .5) / w * 2 - 1);
                // Pointue en haut, ronde en bas.
                if (e <= (v < .55 ? v / .55 * .9 + .12 : Math.sqrt(1 - Math.pow((v - .55) / .45, 2)) + .1)) dot(x0 + x, y0 + y, v > .5 && x < w / 3. ? light : e > .6 ? dark : WATER);
            }
        }
    }
}
