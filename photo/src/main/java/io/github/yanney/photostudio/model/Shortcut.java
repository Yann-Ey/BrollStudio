package io.github.yanney.photostudio.model;

/** Ce qui se fait d'une seule touche. Les numéros sont ceux de GLFW ; les lettres sont à la même place en AZERTY. */
public enum Shortcut {
    ADD(260), TOOL('G'), FACE('R'), GROUND('T'), HIDE('H'), DELETE(261), KEEP('V'), SHOOT('P'), PANELS(258), AXES('L'), GUIDE('B'), LEFT('Z'), RIGHT('X'), LEVEL('C'), VERSION('N'), FRAME('F'), BESIDE('U');

    /** Aucune touche. */
    public static final int NONE = -1;
    public final int usual;

    Shortcut(int usual) {
        this.usual = usual;
    }
}
