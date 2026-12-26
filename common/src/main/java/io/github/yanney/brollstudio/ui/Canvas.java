package io.github.yanney.brollstudio.ui;

/** Le strict nécessaire pour dessiner : chaque version de Minecraft le branche sur son propre moteur. */
public interface Canvas {
    int width();

    int height();

    void fill(int x0, int y0, int x1, int y1, int argb);

    void text(String s, int x, int y, int argb);

    int textWidth(String s);
}
