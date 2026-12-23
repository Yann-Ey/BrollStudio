package io.github.yanney.photostudio.model;

/** Où se montre ce que voit la caméra, en pixels de l'interface : dans toute la fenêtre, ou réduit à côté du menu. */
public final class Pane {
    /** Le cadre de la photo à l'écran. */
    public final int left, top, right, bottom;
    private final int width, height;
    /** Le même cadre quand le jeu remplit la fenêtre : x, y, largeur, hauteur. */
    private final int[] frame;

    private Pane(int width, int height, int[] frame, int left, int top, int right, int bottom) {
        this.width = width;
        this.height = height;
        this.frame = frame;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public static Pane whole(int width, int height, double aspect) {
        int[] f = Framing.frame(width, height, aspect);
        return new Pane(width, height, f, f[0], f[1], f[0] + f[2], f[1] + f[3]);
    }

    /** La photo entière, aussi grande que possible au milieu de cette place. */
    public static Pane within(int width, int height, double aspect, int left, int top, int right, int bottom) {
        int[] f = Framing.frame(width, height, aspect);
        int w = Math.max(16, right - left), h = Math.max(16, bottom - top);
        double scale = Math.min((double) w / f[2], (double) h / f[3]);
        int wide = (int) Math.round(f[2] * scale), tall = (int) Math.round(f[3] * scale), x = left + (w - wide) / 2, y = top + (h - tall) / 2;
        return new Pane(width, height, f, x, y, x + wide, y + tall);
    }

    /** @param u de 0 à 1 dans l'image du jeu */
    public float x(double u) {
        return (float) (left + (u * width - frame[0]) * (right - left) / frame[2]);
    }

    public float y(double v) {
        return (float) (top + (v * height - frame[1]) * (bottom - top) / frame[3]);
    }

    /** @return de 0 à 1 dans l'image du jeu, au-delà si ce point est en dehors */
    public double u(double x) {
        return (frame[0] + (x - left) * frame[2] / (right - left)) / width;
    }

    public double v(double y) {
        return (frame[1] + (y - top) * frame[3] / (bottom - top)) / height;
    }

    /** La hauteur de l'image du jeu entière, telle qu'elle est montrée. */
    public double tall() {
        return (double) height * (bottom - top) / frame[3];
    }

    public boolean holds(double x, double y) {
        return x >= left && x < right && y >= top && y < bottom;
    }
}
