package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.Studio;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Le menu du studio : une page par étape, du contrôle avant de tourner jusqu'au tri. Dessiné pareil dans les deux versions de Minecraft. */
public final class Menu {
    /** Une page, et l'onglet du haut qui y mène. */
    enum Tab {
        READY, FILM, SCENES(FILM), TAKES(FILM), QUEUE(FILM), GAMES, SORT, SETTINGS, MOMENTS(SETTINGS), PLANS(SETTINGS);

        final Tab parent;

        Tab() {
            parent = this;
        }

        Tab(Tab parent) {
            this.parent = parent;
        }
    }

    public enum Key { LEFT, RIGHT, UP, DOWN, BACKSPACE, VALIDATE, OTHER }

    /** Une flèche gardée enfoncée se répète toute seule : elle ne doit pas trier dix plans d'un coup. */
    private static final long REPEAT = 200;
    private static final int BAR = 22, MARGIN = 14;

    /** Gardé d'une ouverture à l'autre. */
    private static Tab tab = Tab.FILM;
    /** La partie dont on lit le résumé, ou {@code null} pour la liste. */
    private static UUID game;

    final Studio studio;
    final Ui ui = new Ui();
    int scroll;
    String note = "";
    private final SortPage sort;
    private final GamesPage games;
    private final FilmPage film;
    private final SettingsPage settings;
    private long pressed;

    public Menu(Studio studio) {
        this.studio = studio;
        sort = new SortPage(this);
        games = new GamesPage(this);
        film = new FilmPage(this);
        settings = new SettingsPage(this);
        studio.deck.open(System.currentTimeMillis());
        studio.deck.refresh();
        studio.link.recaps.refresh();
        studio.link.recaps.close();
    }

    /** Ouvre le menu sur le tri. */
    public static void sorting() {
        tab = Tab.SORT;
    }

    /** Ouvre le menu sur la liste des parties. */
    public static void games() {
        tab = Tab.GAMES;
        game = null;
    }

    String tr(String key, Object... args) {
        return studio.game.text("brollstudio.menu." + key, args);
    }

    // ---------------------------------------------------------------- entrées

    public void click(double x, double y, int button) {
        studio.link.awake();
        ui.click(x, y, button);
    }

    public void scroll(double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
    }

    /** Combien de lignes sautées en haut, pour que la dernière reste atteignable. */
    int scroll(int all, int visible) {
        return scroll = Math.min(scroll, Math.max(0, all - visible));
    }

    public boolean type(String s) {
        if (ui.editing()) ui.type(s);
        return ui.editing();
    }

    /** @return vrai si la touche a servi */
    public boolean key(Key k) {
        studio.link.awake();
        if (ui.editing()) {
            if (k == Key.BACKSPACE) ui.backspace();
            if (k == Key.VALIDATE) ui.blur();
            return true;
        }
        if (k == Key.BACKSPACE && tab == Tab.GAMES && game != null) {
            read(null);
            return true;
        }
        if (tab != Tab.SORT || k == Key.VALIDATE || k == Key.OTHER) return false;
        long now = System.currentTimeMillis();
        boolean held = now - pressed < REPEAT;
        pressed = now;
        if (!held) sort.key(k, now);
        return true;
    }

    public boolean takeSound() {
        return ui.takeSound();
    }

    public void closed() {
        sort.close();
        studio.saveSettings();
        studio.library.saveQueue();
    }

    // ---------------------------------------------------------------- aller d'une page à l'autre

    void go(Tab t) {
        tab = t;
        scroll = 0;
        note = "";
    }

    /** Le résumé de cette partie, ou la liste. */
    void read(UUID id) {
        game = id;
        studio.link.recaps.close();
        go(Tab.GAMES);
    }

    UUID reading() {
        return game;
    }

    /** Le travail commence tout de suite dans un replay ou au menu, plus tard dans une partie. */
    void leave() {
        if (studio.moments.replaying()) studio.game.closeMenu();
        else if (studio.game.playing()) note = tr("sort.waiting");
    }

    // ---------------------------------------------------------------- dessin

    public void draw(PictureCanvas c, int mx, int my) {
        ui.begin(c, mx, my);
        // Au menu principal, il n'y a rien à filmer.
        if (tab.parent == Tab.FILM && !studio.game.playing()) tab = Tab.SORT;
        c.fill(0, 0, c.width(), c.height(), Ui.BACK);
        c.fill(0, 0, c.width(), BAR, Ui.BAR);
        c.fill(0, BAR, c.width(), BAR + 1, Ui.LIFT);
        int end = tabs(List.of(Tab.values()).stream().filter(t -> t == t.parent && (t != Tab.FILM || studio.game.playing())).toList(), MARGIN, 0, BAR);
        String title = tr("title");
        if (end + c.textWidth(title) + MARGIN < c.width()) ui.right(title, c.width() - MARGIN, 7, Ui.OFF);
        int y = BAR + 10, bottom = c.height() - 10;
        List<Tab> under = List.of(Tab.values()).stream().filter(t -> t.parent == tab.parent).toList();
        boolean narrow = tab.parent == Tab.FILM || tab.parent == Tab.SETTINGS;
        int w = Math.min(c.width() - 2 * MARGIN, tab == Tab.SORT ? 900 : tab == Tab.READY ? 380 : tab.parent == Tab.FILM ? 460 : 560), x = (c.width() - w) / 2;
        if (narrow && under.size() > 1) {
            tabs(under, x, BAR + 4, 15);
            y = BAR + 26;
        }
        switch (tab) {
            case READY -> games.ready(x, y, w, bottom);
            case GAMES -> games.draw(x, y, w, bottom);
            case SORT -> sort.draw(c, x, y, w, bottom);
            case FILM -> film.film(x, y, w, bottom);
            case SCENES -> film.scenes(x, y, w, bottom);
            case TAKES -> film.takes(x, y, w, bottom);
            case QUEUE -> film.queue(x, y, w, bottom);
            case SETTINGS -> settings.general(x, y, w, bottom);
            case MOMENTS -> settings.moments(x, y, w, bottom);
            case PLANS -> settings.plans(x, y, w, bottom);
        }
        ui.end();
    }

    /** @return où finit le dernier */
    private int tabs(List<Tab> all, int x, int y, int h) {
        for (Tab t : all) {
            boolean top = h == BAR;
            String label = label(t, top);
            if (ui.tab(label, x, y, h, top ? tab.parent == t : tab == t)) {
                // Cliquer sur l'onglet ouvert revient à sa première page.
                if (t == Tab.SORT) studio.deck.sort(null);
                if (t == Tab.GAMES) read(null);
                go(t);
            }
            x += ui.c.textWidth(label) + 16;
        }
        return x;
    }

    private String label(Tab t, boolean top) {
        String label = tr("tab." + t.name().toLowerCase(Locale.ROOT) + (top || t != t.parent ? "" : ".first"));
        int n = t == Tab.QUEUE ? studio.library.queue.size() : t == Tab.SORT ? studio.deck.waiting(null) : 0;
        return n == 0 ? label : label + " " + n;
    }

    /** Un texte sur plusieurs lignes. @return où finit la dernière */
    int text(String s, int x, int y, int w, int color, boolean centered) {
        StringBuilder line = new StringBuilder();
        for (String word : (s + " \n").split(" ")) {
            if (word.equals("\n") || ui.c.textWidth(line + word) > w) {
                String done = line.toString().strip();
                if (centered) ui.centered(done, x + w / 2, y, color);
                else ui.c.text(done, x, y, color);
                y += 11;
                line.setLength(0);
            }
            line.append(word).append(' ');
        }
        return y;
    }

    // ---------------------------------------------------------------- valeurs

    static String one(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    String speed(double v) {
        return v < 1 ? tr("slow", one(1 / v)) : v == 1 ? tr("normal") : tr("fast", one(v));
    }

    static int step(int[] values, int now, int dir) {
        if (dir == 0) return now;
        int at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] <= now) at = i;
        return values[Math.clamp(at + dir, 0, values.length - 1)];
    }

    static double step(double[] values, double now, int dir) {
        if (dir == 0) return now;
        int at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] <= now + 1e-9) at = i;
        return values[Math.clamp(at + dir, 0, values.length - 1)];
    }
}
