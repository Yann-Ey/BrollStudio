package io.github.yanney.photostudio.model;

import java.nio.ByteBuffer;

/** Passe de l'image lue sur la carte graphique (RGBA, bas en premier) à celle du fichier PNG (haut en premier). */
public final class Pixels {
    /** Un bloc de compression ProRes. */
    private static final int BLEED = 8;
    /** Une opacité qu'on ne voit pas. */
    private static final int FAINT = 8;
    /** Un écart de couleur qui n'est que du bruit, sur 255. */
    private static final int GRAIN = 3;

    private Pixels() {}

    /**
     * @param factor nombre de pixels lus par pixel du fichier, dans chaque sens : 2 lisse les bords
     * @param keyed  faux : image pleine ; vrai : fond transparent, couleurs lues multipliées par leur opacité
     * @return les pixels en ARGB
     */
    public static int[] convert(ByteBuffer in, int width, int height, int factor, boolean keyed) {
        int w = width / factor, h = height / factor, n = factor * factor;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            int row = (h - 1 - y) * factor;
            for (int x = 0; x < w; x++) {
                int r = 0, g = 0, b = 0, a = 0;
                for (int sy = 0; sy < factor; sy++) for (int sx = 0; sx < factor; sx++) {
                    int i = ((row + sy) * width + x * factor + sx) * 4;
                    r += in.get(i) & 255;
                    g += in.get(i + 1) & 255;
                    b += in.get(i + 2) & 255;
                    // Une lueur s'ajoute à ce qu'elle a derrière elle : sur du vide, c'est sa force qui dit combien on la voit.
                    a += keyed ? Math.max(in.get(i + 3) & 255, Math.max(in.get(i) & 255, Math.max(in.get(i + 1) & 255, in.get(i + 2) & 255))) : 255;
                }
                if (a == 0) continue;
                // Sans cette division, un bord à moitié transparent serait trop sombre dans Photoshop.
                out[y * w + x] = Math.round((float) a / n) << 24 | back(r, a) << 16 | back(g, a) << 8 | back(b, a);
            }
        }
        return out;
    }

    /** Le rectangle où il y a quelque chose : gauche, haut, droite et bas, de 0 à 1 ; {@code null} pour une image vide. */
    public static float[] bounds(ByteBuffer rgba, int w, int h) {
        int left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((rgba.get((y * w + x) * 4 + 3) & 255) <= FAINT) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, h - 1 - y);
            bottom = Math.max(bottom, h - 1 - y);
        }
        return right < 0 ? null : new float[] {(float) left / w, (float) top / h, (right + 1f) / w, (bottom + 1f) / h};
    }

    /** Vide les pixels où la carte graphique n'a rien dessiné devant le ciel. @return le même tampon, couleurs multipliées par l'opacité */
    public static ByteBuffer skyless(ByteBuffer rgba, java.nio.FloatBuffer depth) {
        for (int i = 0, n = depth.capacity(); i < n; i++) {
            if (depth.get(i) >= 1) rgba.putInt(i * 4, 0);
            else rgba.put(i * 4 + 3, (byte) 255);
        }
        return rgba;
    }

    /**
     * Découpe une image pleine avec l'opacité d'une autre. Au bord, la couleur vient de l'intérieur du sujet :
     * sinon un liseré de décor resterait autour.
     */
    public static int[] cut(int[] full, int[] mask, int w, int h) {
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, a = mask[i] >>> 24;
            if (a == 0) continue;
            int color = full[i];
            if (edge(mask, x, y, w, h)) {
                int r = 0, g = 0, b = 0, n = 0;
                for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h || mask[ny * w + nx] >>> 24 < 255 || edge(mask, nx, ny, w, h)) continue;
                    int c = full[ny * w + nx];
                    r += c >> 16 & 255;
                    g += c >> 8 & 255;
                    b += c & 255;
                    n++;
                }
                if (n > 0) color = r / n << 16 | g / n << 8 | b / n;
            }
            out[i] = a << 24 | color & 0xFFFFFF;
        }
        return out;
    }

    /**
     * Détache quelque chose d'à moitié transparent de ce qu'on voit au travers.
     * @param with l'image avec @param without la même image sans @param mask son opacité à chaque endroit
     */
    public static int[] lift(int[] with, int[] without, int[] mask, int w, int h) {
        int[] out = cut(with, mask, w, h);
        for (int i = 0; i < out.length; i++) {
            int a = mask[i] >>> 24;
            if (a == 0 || a == 255) continue;
            int color = 0;
            for (int c = 16; c >= 0; c -= 8) color |= Math.clamp(Math.round(((with[i] >> c & 255) * 255f - (without[i] >> c & 255) * (255 - a)) / a), 0, 255) << c;
            out[i] = a << 24 | color;
        }
        return out;
    }

    /**
     * Le masque d'une image dont une partie passe derrière autre chose.
     * @param part l'opacité de ce qu'on en voit @param whole son opacité quand rien ne la cache
     * @return la part visible de chaque pixel, à la place de son opacité ; {@code null} si rien n'est caché
     */
    public static int[] veil(int[] part, int[] whole) {
        int[] out = new int[whole.length];
        boolean hidden = false;
        for (int i = 0; i < out.length; i++) {
            int a = whole[i] >>> 24, seen = part[i] >>> 24;
            hidden |= seen < a;
            out[i] = (seen >= a ? 255 : (seen * 255 + a / 2) / a) << 24;
        }
        return hidden ? out : null;
    }

    /** Vrai si le pixel touche le vide : le lissage du shader y a déjà mélangé le décor. */
    private static boolean edge(int[] mask, int x, int y, int w, int h) {
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int nx = x + dx, ny = y + dy;
            if (nx >= 0 && ny >= 0 && nx < w && ny < h && mask[ny * w + nx] >>> 24 < 255) return true;
        }
        return false;
    }

    /**
     * Prolonge les couleurs du sujet de quelques pixels dans le vide, sans toucher à l'opacité. La compression d'une vidéo
     * mélange les pixels voisins : avec du noir autour, elle laisserait un liseré sombre.
     *
     * @return les octets RGBA de l'image, ligne du haut en premier
     */
    public static byte[] video(int[] argb, int w, int h) {
        int[] c = argb.clone();
        for (int y = 0; y < h; y++) {
            spread(c, y * w, 1, w);
            spread(c, y * w + w - 1, -1, w);
        }
        for (int x = 0; x < w; x++) {
            spread(c, x, w, h);
            spread(c, x + (h - 1) * w, -w, h);
        }
        byte[] out = new byte[w * h * 4];
        for (int i = 0; i < c.length; i++) {
            out[i * 4] = (byte) (c[i] >> 16);
            out[i * 4 + 1] = (byte) (c[i] >> 8);
            out[i * 4 + 2] = (byte) c[i];
            out[i * 4 + 3] = (byte) (argb[i] >>> 24);
        }
        return out;
    }

    /** Un pixel déjà rempli par une autre direction a une opacité de 0 et une couleur : il ne compte pas comme vide. */
    private static void spread(int[] c, int start, int step, int count) {
        int color = 0, left = 0;
        for (int i = 0, at = start; i < count; i++, at += step) {
            if (c[at] != 0) {
                if (c[at] >>> 24 == 0) continue;
                color = c[at] & 0xFFFFFF;
                left = BLEED;
            } else if (left > 0) {
                left--;
                c[at] = color;
            }
        }
    }

    /**
     * Ce qui assombrit une image par rapport à une autre, sur fond transparent : posé sur la première, on retrouve la seconde.
     * @param clear l'image sans l'ombre @param dark la même avec l'ombre
     */
    public static int[] shade(int[] clear, int[] dark) {
        int[] out = new int[clear.length];
        for (int i = 0; i < out.length; i++) {
            int e = clear[i], w = dark[i], drop = 0;
            if (e >>> 24 < 255) continue;
            float a = 0;
            for (int c = 16; c >= 0; c -= 8) {
                int from = e >> c & 255, to = w >> c & 255;
                drop = Math.max(drop, from - to);
                if (from > to) a = Math.max(a, 1 - (float) to / from);
            }
            // D'une image à l'autre, un shader ne retombe pas tout à fait sur les mêmes couleurs.
            float sure = Math.clamp((drop - GRAIN) / (float) GRAIN, 0, 1);
            int alpha = Math.round(a * sure * 255);
            if (alpha == 0) continue;
            int color = 0;
            for (int c = 16; c >= 0; c -= 8) color |= Math.clamp(Math.round(((w >> c & 255) - (e >> c & 255) * (1 - a)) / a), 0, 255) << c;
            out[i] = alpha << 24 | color;
        }
        return out;
    }

    /**
     * La lumière qu'une image a en plus d'une autre, sur fond transparent : ajoutée à la seconde, on retrouve la première.
     * @param lit l'image avec cette lumière @param dull la même sans elle
     */
    public static int[] glow(int[] lit, int[] dull) {
        int[] out = new int[lit.length];
        for (int i = 0; i < out.length; i++) {
            int most = 0;
            float a = 0;
            for (int c = 16; c >= 0; c -= 8) {
                int to = lit[i] >> c & 255, from = dull[i] >> c & 255;
                if (to <= from) continue;
                most = Math.max(most, to - from);
                // Juste assez opaque pour que l'ajout ne dépasse pas le blanc : au-delà, une partie serait perdue.
                a = Math.max(a, (float) (to - from) / (255 - from));
            }
            int alpha = Math.round(a * Math.clamp((most - GRAIN) / (float) GRAIN, 0, 1) * 255);
            if (alpha == 0) continue;
            int color = 0;
            for (int c = 16; c >= 0; c -= 8) color |= Math.clamp(Math.round(((lit[i] >> c & 255) - (dull[i] >> c & 255)) / a), 0, 255) << c;
            out[i] = alpha << 24 | color;
        }
        return out;
    }

    /** Retire les points isolés : un pixel reste si la majorité de ceux qui l'entourent sont visibles aussi. */
    public static int[] tidy(int[] argb, int w, int h) {
        return tidy(argb, argb, w, h);
    }

    /** @param beside une image posée contre celle-ci : ses pixels visibles comptent aussi, sinon le bord commun serait rogné */
    public static int[] tidy(int[] argb, int[] beside, int w, int h) {
        // Combien de pixels visibles entre le coin de l'image et chaque pixel : n'importe quel carré se compte en trois opérations.
        int row = w + 1;
        int[] seen = new int[row * (h + 1)], out = argb.clone();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            seen[(y + 1) * row + x + 1] = ((argb[y * w + x] | beside[y * w + x]) >>> 24 == 0 ? 0 : 1) + seen[y * row + x + 1] + seen[(y + 1) * row + x] - seen[y * row + x];
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int left = Math.max(0, x - 2), right = Math.min(w, x + 3), top = Math.max(0, y - 2) * row, bottom = Math.min(h, y + 3) * row;
            int around = seen[bottom + right] - seen[top + right] - seen[bottom + left] + seen[top + left];
            if (around * 2 <= (right - left) * ((bottom - top) / row)) out[y * w + x] = 0;
        }
        return out;
    }

    /** Une image en 65536 gris, ramenée aux 256 d'un calque. */
    public static int[] opaque(short[] gray) {
        int[] out = new int[gray.length];
        for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | (gray[i] >> 8 & 255) * 0x010101;
        return out;
    }

    /** La plus grande taille qui tient dans ce cadre sans déformer l'image ni l'agrandir. @return largeur et hauteur */
    public static int[] within(int w, int h, int most, int tallest) {
        double by = Math.min(1, Math.min((double) most / w, (double) tallest / h));
        return new int[] {Math.max(1, (int) Math.round(w * by)), Math.max(1, (int) Math.round(h * by))};
    }

    /** Réduit une image : chaque pixel est la moyenne de ceux qu'il remplace, et un pixel transparent n'y met pas sa couleur. */
    public static int[] shrink(int[] argb, int w, int h, int tw, int th) {
        if (tw == w && th == h) return argb;
        int[] out = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int top = (int) ((long) y * h / th), bottom = Math.max(top + 1, (int) ((long) (y + 1) * h / th));
            for (int x = 0; x < tw; x++) {
                int left = (int) ((long) x * w / tw), right = Math.max(left + 1, (int) ((long) (x + 1) * w / tw));
                long r = 0, g = 0, b = 0, a = 0;
                for (int sy = top; sy < bottom; sy++) for (int sx = left; sx < right; sx++) {
                    int c = argb[sy * w + sx], alpha = c >>> 24;
                    a += alpha;
                    r += (long) (c >> 16 & 255) * alpha;
                    g += (long) (c >> 8 & 255) * alpha;
                    b += (long) (c & 255) * alpha;
                }
                if (a == 0) continue;
                long n = (long) (bottom - top) * (right - left);
                out[y * tw + x] = (int) ((a + n / 2) / n) << 24 | (int) ((r + a / 2) / a) << 16 | (int) ((g + a / 2) / a) << 8 | (int) ((b + a / 2) / a);
            }
        }
        return out;
    }

    /** Pose une image transparente sur une autre. */
    public static int[] over(int[] top, int[] bottom) {
        int[] out = bottom.clone();
        for (int i = 0; i < out.length; i++) {
            int a = top[i] >>> 24, left = (bottom[i] >>> 24) * (255 - a), whole = a * 255 + left;
            if (a == 0) continue;
            out[i] = (whole + 127) / 255 << 24;
            for (int c = 0; c <= 16; c += 8) out[i] |= ((top[i] >> c & 255) * a * 255 + (bottom[i] >> c & 255) * left + whole / 2) / whole << c;
        }
        return out;
    }

    /** Pose une image transparente sur une couleur unie. */
    public static int[] over(int[] argb, int back) {
        int[] out = new int[argb.length];
        for (int i = 0; i < out.length; i++) {
            int c = argb[i], a = c >>> 24;
            out[i] = 0xFF000000;
            for (int s = 0; s <= 16; s += 8) out[i] |= ((c >> s & 255) * a + (back >> s & 255) * (255 - a) + 127) / 255 << s;
        }
        return out;
    }

    /** Rien de visible dans cette image. */
    public static boolean empty(int[] argb) {
        for (int c : argb) if (c >>> 24 != 0) return false;
        return true;
    }

    private static int back(int color, int alpha) {
        return Math.min(255, Math.round(color * 255f / alpha));
    }

    /** Carte de profondeur : blanc devant la caméra, noir à {@code far} blocs. @param depth valeurs brutes de la carte graphique */
    public static short[] depth(java.nio.FloatBuffer depth, int width, int height, int factor, float zNear, float zFar, float near, float far) {
        int w = width / factor, h = height / factor;
        short[] out = new short[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float z = depth.get((h - 1 - y) * factor * width + x * factor) * 2 - 1;
            float blocks = 2 * zNear * zFar / (zFar + zNear - z * (zFar - zNear));
            float t = Math.max(0, Math.min(1, (blocks - near) / Math.max(.01f, far - near)));
            out[y * w + x] = (short) Math.round((1 - t) * 65535);
        }
        return out;
    }
}
