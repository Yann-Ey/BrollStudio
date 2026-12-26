package io.github.yanney.brollstudio.ui;

import java.awt.image.BufferedImage;

/** Un écran qui sait aussi montrer des images lues sur le disque : les aperçus du tri. */
public interface PictureCanvas extends Canvas {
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
