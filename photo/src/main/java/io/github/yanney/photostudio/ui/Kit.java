package io.github.yanney.photostudio.ui;

import java.util.function.Consumer;

/**
 * Le menu sombre du studio, dessiné et testé d'un seul geste : chaque appel dessine un élément et dit s'il vient d'être
 * cliqué. Une petite fenêtre ouverte par-dessus passe avant tout ce qu'elle cache.
 */
final class Kit {
    static final int BACK = 0xF0141119, LIFT = 0xFF241F2C, HOVER = 0xFF342D3E, WELL = 0xFF0C0A10, EDGE = 0xFF3D3549, TEXT = 0xFFEDE7F2, DIM = 0xFF9C92AA, OFF = 0xFF5E566B, BAD = 0xFFE4695A;
    private static final int LONGEST = 200;

    /** Une petite fenêtre : une liste, une palette, les réglages d'un objet. */
    static final class Popup {
        final String id;
        final int x, y, w, h;
        int scroll;
        String search = "";
        private boolean seen = true;
        private Consumer<Popup> draw;

        private Popup(String id, int x, int y, int w, int h, Consumer<Popup> draw) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.draw = draw;
        }

        boolean has(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    Board c;
    int mouseX, mouseY;
    /** La couleur choisie par le joueur. */
    int accent = 0xFFF2B33D;
    /** Le dernier clic était un clic droit. */
    boolean rightClick;
    boolean down, fine;
    /** Vrai pour ce qui est derrière une fenêtre : dessiné, mais sourd aux clics. */
    boolean asleep;
    private boolean clicked, soundDue, above;
    private int clickX, clickY, blink;
    private String focus = "", typed = "";
    /** Vrai quand tout le texte du champ est choisi : la prochaine lettre le remplace. */
    private boolean whole;
    private boolean typing;
    private String held = "";
    private int heldX;
    private double heldValue;
    private Popup popup;
    private String tip;
    private int[] clip;

    void begin(Board board, int mx, int my) {
        c = board;
        mouseX = mx;
        mouseY = my;
        blink++;
        tip = null;
        clip = null;
        asleep = false;
        if (!down) held = "";
        if (popup != null) popup.seen = false;
    }

    /** Dessine la petite fenêtre ouverte. Ce qu'elle change doit arriver avant la fin de l'image. */
    void popups() {
        if (popup == null) return;
        // Ce qui l'avait ouverte n'est plus à l'écran.
        if (!popup.seen) {
            shut();
            return;
        }
        above = true;
        Popup p = popup;
        c.raise();
        c.fill(p.x - 1, p.y - 1, p.x + p.w + 1, p.y + p.h + 1, accent);
        c.fill(p.x, p.y, p.x + p.w, p.y + p.h, BACK | 0xFF000000);
        clip(p.x, p.y, p.x + p.w, p.y + p.h);
        p.draw.accept(p);
        unclip();
        c.lower();
        above = false;
    }

    /** Un clic qui n'a rien touché enlève le curseur du champ de texte. */
    void end() {
        if (clicked) focus = "";
        clicked = false;
        if (tip == null || down) return;
        int w = c.textWidth(tip) + 8, x = Math.max(2, Math.min(mouseX + 8, c.width() - w - 2)), y = mouseY + 24 > c.height() ? mouseY - 16 : mouseY + 10;
        c.raise();
        c.raise();
        c.fill(x - 1, y - 1, x + w + 1, y + 14, EDGE);
        c.fill(x, y, x + w, y + 13, WELL);
        c.text(tip, x + 4, y + 3, TEXT);
        c.lower();
        c.lower();
    }

    void click(double x, double y, int button) {
        // Cliquer à côté d'une petite fenêtre la ferme, et ne fait rien d'autre.
        if (popup != null && !popup.has(x, y)) {
            shut();
            return;
        }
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

    // Petite fenêtre

    /** Ouvre une petite fenêtre sous un point, ou au-dessus si la place manque. */
    void open(String id, int x, int y, int w, int h, int over, Consumer<Popup> draw) {
        int px = Math.max(3, Math.min(x, c.width() - w - 3)), py = y + h > c.height() - 4 ? Math.max(3, over - h - 2) : y;
        popup = new Popup(id, px, py, w, h, draw);
    }

    /** À redire à chaque image par ce qui l'a ouverte. @return vrai si elle est ouverte */
    boolean renew(String id, Consumer<Popup> draw) {
        if (popup == null || !popup.id.equals(id)) return false;
        popup.seen = true;
        popup.draw = draw;
        return true;
    }

    boolean popped() {
        return popup != null;
    }

    void shut() {
        popup = null;
        focus = "";
    }

    /** @return vrai si la molette était pour la petite fenêtre */
    boolean scroll(double x, double y, double amount) {
        if (popup == null) return false;
        if (popup.has(x, y)) popup.scroll = Math.max(0, popup.scroll - (int) Math.signum(amount));
        return true;
    }

    // Zones

    void clip(int x0, int y0, int x1, int y1) {
        clip = new int[] {x0, y0, x1, y1};
        c.clip(x0, y0, x1, y1);
    }

    void unclip() {
        clip = null;
        c.unclip();
    }

    boolean shows(int y, int h) {
        return clip == null || y + h > clip[1] && y < clip[3];
    }

    private boolean reaches(int x, int y) {
        if (asleep || !above && popup != null && popup.has(x, y)) return false;
        return clip == null || x >= clip[0] && x < clip[2] && y >= clip[1] && y < clip[3];
    }

    boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h && reaches(mouseX, mouseY);
    }

    boolean hit(int x, int y, int w, int h) {
        if (!clicked || clickX < x || clickX >= x + w || clickY < y || clickY >= y + h || !reaches(clickX, clickY)) return false;
        clicked = false;
        focus = "";
        soundDue = true;
        return true;
    }

    void tip(String s) {
        tip = s;
    }

    // Éléments

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int i = 0; i < 32; i += 8) {
            int x = a >>> i & 255, y = b >>> i & 255;
            out |= Math.round(x + (y - x) * t) << i;
        }
        return out;
    }

    String fit(String s, int w) {
        return Fair.fit(c, s, w);
    }

    void centered(String s, int x, int y, int color) {
        c.text(s, x - c.textWidth(s) / 2, y, color);
    }

    /** Le fond d'un panneau, un peu plus clair en haut. */
    void panel(int x, int y, int w, int h) {
        for (int i = 0; i < 12; i++) {
            int from = y + h * i / 12, to = y + h * (i + 1) / 12;
            c.fill(x, from, x + w, to, mix(0xF0282133, 0xF2100D15, i / 11f));
        }
    }

    boolean button(String label, int x, int y, int w, int h, boolean on, boolean enabled) {
        return button(null, label, x, y, w, h, on, enabled);
    }

    boolean button(Sign sign, String label, int x, int y, int w, int h, boolean on, boolean enabled) {
        boolean hover = enabled && over(x, y, w, h);
        c.fill(x, y, x + w, y + h, on ? mix(LIFT, accent, .32f) : hover ? HOVER : LIFT);
        if (on) c.fill(x, y + h - 1, x + w, y + h, accent);
        int ink = !enabled ? OFF : on ? 0xFFFFFFFF : hover ? TEXT : mix(DIM, TEXT, .6f), room = w - 6 - (sign == null ? 0 : sign.width + 4);
        String s = fit(label, room);
        int total = c.textWidth(s) + (sign == null ? 0 : sign.width + 4), tx = x + (w - total) / 2;
        if (sign != null) {
            sign.draw(c, tx, y + (h - sign.height) / 2, enabled ? accent : OFF);
            tx += sign.width + 4;
        }
        c.text(s, tx, y + (h - 8) / 2, ink);
        if (hover && !s.equals(label)) tip(label);
        return enabled && hit(x, y, w, h);
    }

    /** Le bouton le plus important d'une rubrique. */
    boolean strong(String label, int x, int y, int w, int h, boolean enabled) {
        boolean hover = enabled && over(x, y, w, h);
        c.fill(x, y, x + w, y + h, !enabled ? LIFT : hover ? mix(accent, 0xFFFFFFFF, .25f) : accent);
        centered(fit(label, w - 6), x + w / 2, y + (h - 8) / 2, enabled ? WELL : OFF);
        return enabled && hit(x, y, w, h);
    }

    boolean icon(Sign sign, String tip, int x, int y, int w, int h, boolean on, boolean enabled) {
        boolean hover = over(x, y, w, h);
        if (on || hover && enabled) c.fill(x, y, x + w, y + h, on ? mix(LIFT, accent, .32f) : HOVER);
        sign.in(c, x, y, w, h, !enabled ? OFF : on ? accent : hover ? TEXT : DIM);
        if (hover && tip != null) tip(tip);
        return enabled && hit(x, y, w, h);
    }

    String field(String id, String value, String hint, int x, int y, int w, int h) {
        boolean mine = focus.equals(id);
        if (mine && typing) {
            value = typed;
            typing = false;
        }
        c.fill(x, y, x + w, y + h, mine ? accent : over(x, y, w, h) ? EDGE : LIFT);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, WELL);
        String shown = mine ? typed : value;
        // En tapant, on suit la fin ; sinon, le début dit de quoi il s'agit.
        if (!mine) shown = fit(shown, w - 7);
        else while (c.textWidth(shown) > w - 9) shown = shown.substring(1);
        int ty = y + (h - 8) / 2;
        if (mine && whole) c.fill(x + 3, ty - 2, x + 5 + c.textWidth(shown), ty + 10, mix(WELL, accent, .45f));
        if (shown.isEmpty()) c.text(fit(hint, w - 7), x + 4, ty, OFF);
        else c.text(shown, x + 4, ty, TEXT);
        if (mine && !whole && blink / 15 % 2 == 0) c.fill(x + 4 + c.textWidth(shown), ty - 1, x + 5 + c.textWidth(shown), ty + 9, accent);
        if (hit(x, y, w, h)) {
            // Un second clic choisit tout, un troisième rend le curseur.
            boolean all = mine && !whole;
            focus(id, rightClick ? "" : value);
            if (rightClick) return "";
            if (all) whole();
        }
        return value;
    }

    // Texte tapé

    boolean focused(String id) {
        return focus.equals(id);
    }

    /** Met le curseur dans un champ sans attendre un clic. */
    void focus(String id, String value) {
        focus = id;
        typed = value;
        typing = whole = false;
    }

    /** Ce qui vient d'être tapé dans ce champ, ou {@code null} si rien n'a changé. */
    String typed(String id) {
        if (!focus.equals(id) || !typing) return null;
        typing = false;
        return typed;
    }

    boolean editing() {
        return !focus.isEmpty();
    }

    void type(String s) {
        if (!whole && typed.length() >= LONGEST && s.length() < 2) return;
        typed = whole ? s : typed + s;
        whole = false;
        typing = true;
    }

    void backspace() {
        if (typed.isEmpty()) return;
        typed = whole ? "" : typed.substring(0, typed.length() - 1);
        whole = false;
        typing = true;
    }

    /** Choisit tout le texte du champ. @return faux si on n'en écrit aucun */
    boolean whole() {
        whole = editing() && !typed.isEmpty();
        return editing();
    }

    void blur() {
        focus = "";
        whole = false;
    }

    // Glisser

    void grab(String id, double value) {
        held = id;
        heldX = mouseX;
        heldValue = value;
    }

    boolean holds(String id) {
        return held.equals(id);
    }

    void release() {
        down = false;
        held = "";
    }

    /** La valeur tenue, avancée de ce que la souris vient de bouger. Appuyer sur Maj en route ne la fait pas sauter. */
    double pull(double perPixel, double min, double max) {
        heldValue = Math.max(min, Math.min(max, heldValue + (mouseX - heldX) * perPixel * (fine ? .1 : 1)));
        heldX = mouseX;
        return heldValue;
    }
}
