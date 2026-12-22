package io.github.yanney.photostudio.model;

/** La fenêtre n'a presque jamais la forme de la photo : on montre exactement ce qui sera pris. */
public final class Framing {
    private Framing() {}

    /** L'angle vertical à donner au jeu pour que toute la photo tienne dans la fenêtre. */
    public static double windowFov(double photoFov, double photoAspect, double windowAspect) {
        if (windowAspect >= photoAspect) return photoFov;
        double half = Math.tan(Math.toRadians(photoFov) / 2) * photoAspect / windowAspect;
        return Math.toDegrees(Math.atan(half)) * 2;
    }

    /** Le cadre de la photo dans une fenêtre : x, y, largeur, hauteur. */
    public static int[] frame(int width, int height, double photoAspect) {
        if (width >= height * photoAspect) {
            int w = (int) Math.round(height * photoAspect);
            return new int[] {(width - w) / 2, 0, w, height};
        }
        int h = (int) Math.round(width / photoAspect);
        return new int[] {0, (height - h) / 2, width, h};
    }
}
