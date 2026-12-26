package io.github.yanney.brollstudio.ui;

/**
 * Boutons, compteurs et champs de texte dessinés et testés d'un seul geste : chaque appel dessine l'élément et dit s'il
 * vient d'être cliqué. Le clic est gardé jusqu'au dessin suivant.
 */
final class Ui {
    /** Fond, survol, traits, texte, et une seule couleur vive : elle montre ce qui compte à l'écran. */
    static final int BACK = 0xF4141119, BAR = 0xFF0F0D13, LIFT = 0xFF241F2C, HOVER = 0xFF342D3E, WELL = 0xFF0C0A10, EDGE = 0xFF3D3549, HAIR = 0xFF241F2C;
    static final int TEXT = 0xFFEDE7F2, DIM = 0xFF9C92AA, OFF = 0xFF5E566B, BAD = 0xFFE4695A, GOOD = 0xFF7FB069, ACCENT = 0xFFF2B33D;

    enum Look {
        /** Ce qu'on fait le plus souvent sur cette page : un seul à la fois. */
        STRONG,
        PLAIN,
        /** Un bouton simple, écrit dans la couleur vive. */
        CALL,
        /** Du texte seul, sans fond. */
        LINK
    }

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

    void centered(String s, int x, int y, int color) {
        c.text(s, x - c.textWidth(s) / 2, y, color);
    }

    void right(String s, int x, int y, int color) {
        c.text(s, x - c.textWidth(s), y, color);
    }

    boolean button(String label, int x, int y, int w, int h, Look look, boolean selected, boolean enabled) {
        boolean hover = enabled && over(x, y, w, h);
        int back = switch (look) {
            case STRONG -> !enabled ? LIFT : hover ? 0xFFFFCB66 : ACCENT;
            case LINK -> hover ? LIFT : 0;
            default -> selected ? EDGE : hover ? HOVER : LIFT;
        };
        if (back != 0) c.fill(x, y, x + w, y + h, back);
        if (selected && look != Look.STRONG) c.fill(x, y + h - 1, x + w, y + h, ACCENT);
        int ink = !enabled ? OFF : look == Look.STRONG ? WELL : look == Look.CALL ? ACCENT : selected || hover ? TEXT : 0xFFCDC5D6;
        centered(Fair.fit(c, label, w - 6), x + w / 2, y + (h - 8) / 2, ink);
        return enabled && hit(x, y, w, h);
    }

    /** Un mot souligné quand c'est la page ouverte. */
    boolean tab(String label, int x, int y, int h, boolean selected) {
        int w = c.textWidth(label);
        c.text(label, x, y + (h - 8) / 2, selected || over(x - 6, y, w + 12, h) ? TEXT : DIM);
        if (selected) c.fill(x, y + h - 1, x + w, y + h, ACCENT);
        return hit(x - 6, y, w + 12, h);
    }

    /** Des choix côte à côte, un seul allumé. @return celui qui l'est après ce clic */
    int choice(String[] labels, int selected, int x, int y, int w, int h) {
        int n = labels.length;
        for (int i = 0; i < n; i++) {
            int from = x + w * i / n, to = x + w * (i + 1) / n - (i < n - 1 ? 1 : 0);
            if (button(labels[i], from, y, to - from, h, Look.PLAIN, i == selected, true)) selected = i;
        }
        return selected;
    }

    /** Une ligne avec son interrupteur au bout. */
    boolean toggle(String label, boolean on, int x, int y, int w, int h) {
        row(label, x, y, w, h, 24);
        int sx = x + w - 20, sy = y + (h - 9) / 2;
        c.fill(sx, sy, sx + 17, sy + 9, on ? ACCENT : EDGE);
        int knob = on ? sx + 9 : sx + 1;
        c.fill(knob, sy + 1, knob + 7, sy + 8, on ? WELL : DIM);
        return hit(x, y, w, h) != on;
    }

    /** Une ligne avec une valeur entre deux flèches. @return -1, 0 ou 1 */
    int stepper(String title, String value, int x, int y, int w, int h) {
        int room = Math.min(w * 55 / 100, 120);
        row(title, x, y, w, h, room);
        return value(value, x + w - room, y, room, h);
    }

    /** Une ligne avec deux valeurs, le début et la fin. @return ce que chacune avance */
    int[] steppers(String title, String first, String second, int x, int y, int w, int h) {
        int half = Math.min(w * 32 / 100, 74);
        row(title, x, y, w, h, 2 * half);
        return new int[] {value(first, x + w - 2 * half, y, half, h), value(second, x + w - half, y, half, h)};
    }

    /** Le nom d'un réglage, au-dessus d'un trait fin. */
    private void row(String label, int x, int y, int w, int h, int taken) {
        if (over(x, y, w, h)) c.fill(x, y, x + w, y + h, 0xFF1C1822);
        c.fill(x, y + h - 1, x + w, y + h, HAIR);
        c.text(Fair.fit(c, label, w - taken - 8), x + 4, y + (h - 8) / 2, TEXT);
    }

    private int value(String value, int x, int y, int w, int h) {
        int ty = y + (h - 8) / 2;
        boolean here = over(x, y, w, h), left = here && mouseX < x + w / 2;
        centered(Fair.fit(c, value, w - 24), x + w / 2, ty, here ? TEXT : DIM);
        c.text("<", x + 4, ty, left ? ACCENT : OFF);
        c.text(">", x + w - 9, ty, here && !left ? ACCENT : OFF);
        // Toute la moitié est cliquable : les flèches seules sont trop petites.
        if (hit(x, y, w / 2, h)) return -1;
        return hit(x + w / 2, y, w - w / 2, h) ? 1 : 0;
    }

    /** Où l'on en est dans une liste plus haute que la page. */
    void bar(int x, int y, int h, int from, int visible, int all) {
        if (all <= visible) return;
        c.fill(x, y, x + 2, y + h, LIFT);
        int size = Math.max(8, h * visible / all), at = (h - size) * from / (all - visible);
        c.fill(x, y + at, x + 2, y + at + size, EDGE);
    }

    String field(String id, String value, String hint, int x, int y, int w) {
        boolean mine = focus.equals(id);
        if (mine && typing) {
            value = typed;
            typing = false;
        }
        c.fill(x, y, x + w, y + 16, mine ? ACCENT : over(x, y, w, 16) ? EDGE : LIFT);
        c.fill(x + 1, y + 1, x + w - 1, y + 15, WELL);
        String shown = value;
        // En tapant, on suit la fin ; sinon, le début dit de quoi il s'agit.
        if (!mine) shown = Fair.fit(c, shown, w - 8);
        else while (c.textWidth(shown) > w - 12) shown = shown.substring(1);
        if (value.isEmpty() && !mine) c.text(Fair.fit(c, hint, w - 8), x + 4, y + 4, OFF);
        else c.text(shown, x + 4, y + 4, TEXT);
        if (mine && blink / 15 % 2 == 0) c.fill(x + 4 + c.textWidth(shown), y + 3, x + 5 + c.textWidth(shown), y + 12, ACCENT);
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
