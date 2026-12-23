package io.github.yanney.photostudio.ui;

/** Une surface de dessin où l'on peut aussi découper : une liste qui défile ne déborde pas de son cadre. */
public interface Board extends Canvas {
    void clip(int x0, int y0, int x1, int y1);

    void unclip();

    /** Ce qui suit passe devant tout ce qui est déjà dessiné dans la partie découpée, même devant les petites images. */
    void over();

    /** Ce qui suit passe devant tout le reste, même devant les petites images. À annuler avec {@link #lower}. */
    void raise();

    void lower();
}
