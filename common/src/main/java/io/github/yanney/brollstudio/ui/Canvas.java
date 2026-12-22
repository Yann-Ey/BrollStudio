package io.github.yanney.brollstudio.ui;

/** Le strict nécessaire pour dessiner : chaque version de Minecraft le branche sur son propre moteur. */
public interface Canvas {
    int width();

    int height();

    void fill(int x0, int y0, int x1, int y1, int argb);

    /** Un morceau de la planche {@code textures/gui/fairground.png} (256 x 256). */
    void sheet(int x, int y, int u, int v, int w, int h);

    void text(String s, int x, int y, int argb);

    int textWidth(String s);
}
