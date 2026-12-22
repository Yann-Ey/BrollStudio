package io.github.yanney.brollstudio.ui;

/**
 * Boutons, compteurs et champs de texte dessinés et testés d'un seul geste : chaque appel dessine l'élément et dit s'il
 * vient d'être cliqué. Le clic est gardé jusqu'au dessin suivant.
 */
final class Ui {
    enum Look { CLOTH, WOOD, TAB, PAPER }

    Canvas c;
    int mouseX, mouseY;
    private boolean clicked;
    /** Le dernier clic était un clic droit. */
    boolean rightClick;
    private int clickX, clickY;
    private String focus = "";
    private String typed = "";
    private boolean typing;
    private boolean soundDue;
    private int blink;

    void begin(Canvas canvas, int mx, int my) {
        c = canvas;
        mouseX = mx;
        mouseY = my;
        blink++;
    }

    /** Un clic qui n'a rien touché enlève le curseur du champ de texte. */
    void end() {
        if (clicked) focus = "";
        clicked = false;
    }

    void click(double x, double y, int button) {
        clicked = true;
        rightClick = button == 1;
        clickX = (int) x;
        clickY = (int) y;
    }

    boolean takeSound() {
        boolean s = soundDue;
        soundDue = false;
        return s;
    }

    boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    boolean hit(int x, int y, int w, int h) {
        if (!clicked || clickX < x || clickX >= x + w || clickY < y || clickY >= y + h) return false;
        clicked = false;
        focus = "";
        soundDue = true;
        return true;
    }

    boolean button(String label, int x, int y, int w, int h, Look look, boolean selected, boolean enabled) {
        boolean hover = enabled && over(x, y, w, h);
        String s = Fair.fit(c, label, w - 6);
        int cx = x + w / 2, ty = y + (h - 8) / 2;
        switch (look) {
            case CLOTH -> {
                int color = enabled ? Fair.shade(Fair.CLOTH, hover ? 1.2f : 1) : 0xFF6B3B2C;
                c.fill(x, y + 1, x + w, y + h - 1, Fair.INK);
                c.fill(x + 1, y, x + w - 1, y + h, Fair.INK);
                c.fill(x + 2, y + 2, x + w - 2, y + h - 2, color);
                c.fill(x + 2, y + 2, x + w - 2, y + 4, Fair.shade(color, 1.25f));
                c.fill(x + 2, y + h - 5, x + w - 2, y + h - 2, Fair.shade(color, .68f));
                Fair.centered(c, s, cx, ty - 1, enabled ? Fair.CREAM : Fair.PAPER_OFF);
            }
            case WOOD -> {
                Fair.board(c, x, y, w, h, false);
                Fair.centered(c, s, cx, ty, !enabled ? Fair.PAPER_OFF : hover ? Fair.YELLOW : Fair.CREAM);
            }
            case TAB, PAPER -> {
                if (selected || look == Look.PAPER) {
                    Fair.paper(c, x, y, w, h, selected ? 0xFFFFE9A8 : hover ? 0xFFF6EACB : Fair.PAPER);
                    c.text(s, cx - c.textWidth(s) / 2, ty, selected ? Fair.PAPER_VALUE : enabled ? Fair.PAPER_INK : Fair.PAPER_OFF);
                } else {
                    Fair.board(c, x, y, w, h, true);
                    Fair.centered(c, s, cx, ty, hover ? Fair.YELLOW : Fair.CREAM);
                }
            }
        }
        return enabled && hit(x, y, w, h);
    }

    /** Fiche avec un titre et une valeur entre deux flèches. @return -1, 0 ou 1 */
    int stepper(String title, String value, int x, int y, int w) {
        Fair.paper(c, x, y, w, 32, Fair.PAPER);
        Fair.pin(c, x + w / 2 - 2, y - 1, 0xFFD8443A);
        String t = Fair.fit(c, title, w - 6);
        c.text(t, x + (w - c.textWidth(t)) / 2, y + 6, Fair.PAPER_INK);
        String v = Fair.fit(c, value, w - 26);
        c.text(v, x + (w - c.textWidth(v)) / 2, y + 18, Fair.PAPER_VALUE);
        boolean left = over(x, y + 14, 14, 16), right = over(x + w - 14, y + 14, 14, 16);
        c.text("<", x + 5, y + 18, left ? Fair.PAPER_VALUE : Fair.PAPER_INK);
        c.text(">", x + w - 9, y + 18, right ? Fair.PAPER_VALUE : Fair.PAPER_INK);
        // Toute la moitié de la fiche est cliquable : les flèches seules sont trop petites.
        if (hit(x, y, w / 2, 32)) return -1;
        return hit(x + w / 2, y, w - w / 2, 32) ? 1 : 0;
    }

    String field(String id, String value, String hint, int x, int y, int w, boolean secret) {
        boolean mine = focus.equals(id);
        if (mine && typing) {
            value = typed;
            typing = false;
        }
        Fair.paper(c, x, y, w, 16, mine ? 0xFFFFF3D0 : Fair.PAPER);
        String shown = secret ? "*".repeat(value.length()) : value;
        // En tapant, on suit la fin ; sinon, le début dit de quoi il s'agit.
        if (!mine) shown = Fair.fit(c, shown, w - 8);
        else while (c.textWidth(shown) > w - 12) shown = shown.substring(1);
        if (value.isEmpty() && !mine) c.text(Fair.fit(c, hint, w - 8), x + 4, y + 4, Fair.PAPER_OFF);
        else c.text(shown, x + 4, y + 4, Fair.PAPER_INK);
        if (mine && blink / 15 % 2 == 0) c.fill(x + 4 + c.textWidth(shown), y + 3, x + 5 + c.textWidth(shown), y + 12, Fair.PAPER_VALUE);
        if (hit(x, y, w, 16)) {
            focus = id;
            typed = rightClick ? "" : value;
            if (rightClick) return "";
        }
        return value;
    }

    boolean focused(String id) {
        return focus.equals(id);
    }

    /** Met le curseur dans un champ sans attendre un clic. */
    void focus(String id, String value) {
        focus = id;
        typed = value;
    }

    void set(String value) {
        typed = value;
        typing = true;
    }

    boolean editing() {
        return !focus.isEmpty();
    }

    void type(String s) {
        if (typed.length() < 80) set(typed + s);
    }

    void backspace() {
        if (!typed.isEmpty()) set(typed.substring(0, typed.length() - 1));
    }

    void blur() {
        focus = "";
    }
}
