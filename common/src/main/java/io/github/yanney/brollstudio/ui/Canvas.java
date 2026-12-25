package io.github.yanney.brollstudio.ui;

import java.awt.image.BufferedImage;

/** Le strict nécessaire pour dessiner : chaque version de Minecraft le branche sur son propre moteur. */
public interface Canvas {
    int width();

    int height();

    void fill(int x0, int y0, int x1, int y1, int argb);

    /** Un morceau de la planche {@code textures/gui/fairground.png} (256 x 256). */
    void sheet(int x, int y, int u, int v, int w, int h);

    void text(String s, int x, int y, int argb);

    int textWidth(String s);

    /** Prépare une image pour la carte graphique. Peut être appelé hors du fil du jeu. */
    Object decode(BufferedImage image);

    /** Rend une image préparée qui ne servira pas. */
    void discard(Object decoded);

    /** Met une image préparée à cette place, à la fin de laquelle il faut appeler {@link #free}. */
    void upload(int slot, Object decoded);

    /** Dessine un morceau de l'image à cette place, de taille {@code uw} x {@code vh} dans une image de {@code tw} x {@code th}. */
    void picture(int slot, int x, int y, int w, int h, int u, int v, int uw, int vh, int tw, int th);

    void free(int slot);
}
