package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Gizmo;
import io.github.yanney.photostudio.model.Pane;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Shortcut;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Le menu du studio : les réglages à gauche, les outils en bas, la troupe à droite, la photo au milieu. */
public final class Editor implements Rows.Host {
    enum Tab {
        ACTOR(Sign.PERSON), POSE(Sign.BONES), SAVED(Sign.DISK), WORLD(Sign.SUN), CAMERA(Sign.CAMERA);

        final Sign sign;

        Tab(Sign sign) {
            this.sign = sign;
        }
    }

    enum Window { NONE, ASK, FOUND, LEAVE, SETTINGS, VERSIONS, SERIES, PHOTO, COMPARE, REELS }

    /** Temps laissé pour lire un message, en millisecondes. */
    private static final long NOTICE = 7000;
    private static final int BAR = 24, STRIP = 30, FACE = 24, TABS = 22;
    private static final float[] MOVES = {.0625f, .125f, .25f, .5f, 1}, TURNS = {1, 5, 15, 22.5f, 45, 90}, SIZES = {.05f, .1f, .25f, .5f, 1};

    final Studio studio;
    final Kit kit = new Kit();
    final Picker picker;
    final SavedTab saved;
    final PoseTab poses;
    final Windows windows;
    private final ActorTab actor;
    private final WorldTab world;
    private final CameraTab camera;
    private Tab tab = Tab.ACTOR;
    private Window window = Window.NONE;
    private boolean panels = true;
    /** Vrai sur l'écran titre : sans monde, il n'y a que la liste des temps forts. */
    private boolean lobby;
    private final int[] scroll = new int[Tab.values().length];
    private int castScroll, content, frame;
    private String told = "";
    private long toldAt;
    /** Le dossier ouvert dans les poses et dans les scènes, vide pour la racine. */
    private final Map<String, String> inside = new HashMap<>();

    public Editor(Studio studio) {
        this.studio = studio;
        picker = new Picker(this);
        saved = new SavedTab(this);
        poses = new PoseTab(this);
        windows = new Windows(this);
        actor = new ActorTab(this);
        world = new WorldTab(this);
        camera = new CameraTab(this);
    }

    /** Le studio sans monde : la liste des temps forts, seule. */
    public static Editor lobby(Studio studio) {
        Editor e = new Editor(studio);
        e.lobby = true;
        e.panels = false;
        e.window = Window.REELS;
        return e;
    }

    private static int left(int width) {
        return Math.min(300, Math.max(210, width * 42 / 100));
    }

    // Souris et clavier

    /** @return vrai si le clic est pour le menu, faux s'il est pour la photo */
    public boolean press(double x, double y, int button, int width, int height) {
        kit.down = true;
        if (window() != Window.SETTINGS) windows.listening = null;
        if (kit.popped() || over(x, y, width, height)) {
            kit.click(x, y, button);
            return true;
        }
        kit.blur();
        return false;
    }

    public void release() {
        kit.release();
        if (!lobby) studio.commit();
    }

    public void fine(boolean shift) {
        kit.fine = shift;
    }

    public boolean scroll(double x, double y, double amount, int width, int height) {
        if (kit.scroll(x, y, amount)) return true;
        if (window() != Window.NONE) {
            windows.scroll(amount);
            return true;
        }
        if (!over(x, y, width, height)) return false;
        if (x >= width - STRIP) castScroll = Math.max(0, castScroll - (int) Math.signum(amount));
        else if (x < left(width) && y < height - BAR) {
            if (picker.open) picker.scroll(amount);
            else if (tab != Tab.POSE || !poses.scroll(y, amount)) scroll[tab.ordinal()] = Math.max(0, scroll[tab.ordinal()] - (int) (amount * Rows.STEP * 1.5));
        }
        return true;
    }

    /** Vrai quand les touches sont pour le menu, et pas pour déplacer la caméra. */
    public boolean typing() {
        return kit.editing() || window() != Window.NONE;
    }

    public boolean type(String s) {
        if (!kit.editing()) return false;
        kit.type(s);
        return true;
    }

    /** Ce qui vient du presse-papiers, sur une seule ligne. */
    public boolean paste(String s) {
        String line = s.lines().findFirst().orElse("").trim();
        return type(line.substring(0, Math.min(300, line.length())));
    }

    /** Ctrl et une lettre, dans un champ. @param letter ce qui est écrit sur la touche, {@code null} si rien */
    public boolean edit(String letter, java.util.function.Supplier<String> clipboard) {
        if ("a".equalsIgnoreCase(letter)) return kit.whole();
        return "v".equalsIgnoreCase(letter) && paste(clipboard.get());
    }

    /** @param enter la touche Entrée, qui valide mais ne ferme rien */
    public boolean key(boolean backspace, boolean enter, boolean escape) {
        boolean editing = kit.editing();
        if (backspace && editing) kit.backspace();
        else if (enter && editing) kit.blur();
        else if (escape) {
            if (kit.popped()) kit.shut();
            else if (studio.asking()) studio.answered();
            else if (studio.lost()) studio.answerFound(false);
            else if (window != Window.NONE) window(Window.NONE);
            else if (picker.open) picker.close();
            else if (editing) kit.blur();
            else return false;
            return true;
        }
        return editing || window() != Window.NONE;
    }

    /** Feuillette la photo ouverte en grand. @return faux s'il n'y en a pas */
    public boolean turnPage(int way) {
        if (window() != Window.PHOTO) return false;
        windows.turn(way);
        return true;
    }

    public void togglePanels() {
        panels = !panels;
        kit.shut();
    }

    public boolean takeSound() {
        return kit.takeSound();
    }

    /** La place laissée libre entre les deux panneaux : début et fin. */
    public int[] free(int width) {
        return panels ? new int[] {left(width) + 4, width - STRIP - 4} : new int[] {0, width};
    }

    /** Le bas de cette place. */
    public int floor(int height) {
        return panels ? height - BAR - 4 : height - 18;
    }

    /** Vrai quand la photo se montre entière, réduite, à côté du menu. */
    public boolean beside() {
        return panels && studio.settings.beside;
    }

    /** Où se montre ce que voit la caméra. @param side la place gardée à droite pour les aperçus @param low la même, en bas */
    public Pane pane(int width, int height, int side, int low) {
        double aspect = studio.settings.aspect();
        int[] free = free(width);
        return beside() ? Pane.within(width, height, aspect, free[0], 4, free[1] - side, floor(height) - low) : Pane.whole(width, height, aspect);
    }

    public boolean posing() {
        return tab == Tab.POSE && panels;
    }

    /** Vrai quand les poignées du personnage entier se montrent. */
    public boolean placing() {
        return panels && studio.settings.gizmo && tab != Tab.POSE && tab != Tab.CAMERA;
    }

    /** Vrai quand on règle les vues : leurs caméras se déplacent à la souris. */
    public boolean filming() {
        return tab == Tab.CAMERA && panels;
    }

    /** Vrai quand on peut viser un bloc du monde. */
    public boolean aiming() {
        return tab == Tab.WORLD && panels && unfolded("blocks.world", false);
    }

    public boolean listening() {
        return windows.listening != null;
    }

    /** @param key la touche choisie, {@link Shortcut#NONE} pour n'en mettre aucune, 0 pour ne rien changer */
    public void bind(int key) {
        if (key != 0) studio.settings.bind(windows.listening, key);
        windows.listening = null;
    }

    public void run(Shortcut s) {
        PhotoSettings o = studio.settings;
        switch (s) {
            case ADD -> add();
            case TOOL -> nextTool();
            case FACE -> studio.chosen().forEach(f -> studio.game.lookAtCamera(f, false));
            case GROUND -> studio.chosen().forEach(studio.game::toGround);
            case HIDE -> studio.chosen().forEach(f -> f.hidden = !f.hidden);
            case DELETE -> studio.delete();
            case KEEP -> studio.keepView();
            case SHOOT -> studio.shoot();
            case PANELS -> togglePanels();
            case AXES -> o.ownAxes = !o.ownAxes;
            case GUIDE -> o.grid = !o.grid;
            case LEFT -> roll(-1);
            case RIGHT -> roll(1);
            case LEVEL -> studio.scene.camera.roll = 0;
            case VERSION -> studio.version((studio.scene.variant + 1) % studio.scene.versions());
            case FRAME -> studio.frame(null, null);
            case BESIDE -> o.beside = !o.beside;
        }
        studio.commit();
    }

    private void roll(int way) {
        studio.scene.camera.roll = Math.clamp(studio.scene.camera.roll + way * (kit.fine ? .5f : 2), -180, 180);
    }

    /** Vrai si la souris est sur un panneau. */
    public boolean over(double x, double y, int width, int height) {
        return window() != Window.NONE || panels && (x < left(width) || x >= width - STRIP || y >= height - BAR);
    }

    /** Déplacer, tourner, agrandir, puis de nouveau déplacer. */
    public void nextTool() {
        Gizmo.Tool[] all = Gizmo.Tool.values();
        tool(all[(tool().ordinal() + 1) % all.length]);
    }

    private Gizmo.Tool tool() {
        return tab == Tab.POSE ? studio.settings.limbTool : studio.settings.tool;
    }

    private void tool(Gizmo.Tool to) {
        if (tab == Tab.POSE) studio.settings.limbTool = to;
        else studio.settings.tool = to;
    }

    /** Ouvre l'onglet des membres, par exemple après un double clic sur un personnage. */
    public void pose() {
        show(Tab.POSE);
    }

    void show(Tab to) {
        tab = to;
        picker.open = false;
        kit.shut();
    }

    /** Vrai pendant qu'une fenêtre cache la photo. */
    public boolean covered() {
        return window() != Window.NONE;
    }

    /** Vrai quand la liste d'ajout montre les objets : un fichier lâché devient alors un objet. */
    public boolean addingItems() {
        return panels && picker.open && picker.kind().equals(Figure.ITEM);
    }

    /** Vrai quand on règle l'apparence d'un joueur : une image lâchée peut alors être son skin. */
    public boolean dressing() {
        return panels && tab == Tab.ACTOR && (!picker.open || picker.kind().equals(Picker.SKIN)) && studio.figure() != null && studio.figure().isPlayer();
    }

    public void wear(String skin) {
        Figure f = studio.figure();
        f.role = costume(f.subject().replaceFirst("skin=.*", "").trim(), skin);
        picker.fresh();
        studio.commit();
    }

    public void add() {
        panels = true;
        picker.show(Figure.POKEMON, 0);
    }

    Window window() {
        return lobby ? window : studio.asking() ? Window.ASK : studio.lost() ? Window.FOUND : window;
    }

    void window(Window to) {
        if (window == Window.COMPARE) studio.compare.forgetVersions();
        window = to;
        kit.shut();
        windows.opened();
    }

    // Aide aux onglets

    @Override
    public String t(String key, Object... args) {
        return studio.game.text("photostudio." + key, args);
    }

    /** Une valeur du jeu, traduite quand on la connaît. */
    String named(String kind, String id) {
        String known = studio.game.textOrNull("photostudio." + kind + "." + (id.isEmpty() ? "none" : id));
        return known != null ? known : id.replace('_', ' ').replace('-', ' ');
    }

    String look(String pack) {
        return pack.equals(PhotoSettings.SCREEN) ? t("look.screen") : pack.equals(PhotoSettings.PLAIN) ? t("look.plain") : pack.replaceFirst("(?i)\\.zip$", "");
    }

    /** Le jour et l'heure d'une photo. */
    String when(Album.Photo p) {
        return p.when().format(java.time.format.DateTimeFormatter.ofPattern(t("album.date")));
    }

    @Override
    public boolean unfolded(String key, boolean usual) {
        return studio.settings.sections.getOrDefault(key, usual);
    }

    @Override
    public void unfold(String key, boolean open) {
        studio.settings.sections.put(key, open);
    }

    @Override
    public boolean liked(String key) {
        return studio.settings.favorites.contains(key);
    }

    @Override
    public void like(String key, boolean on) {
        if (on) studio.settings.favorites.add(key);
        else studio.settings.favorites.remove(key);
    }

    Rows rows(int x, int y, int w) {
        return new Rows(kit, this, x, y, w);
    }

    String opened(String kind) {
        String in = inside.getOrDefault(kind, "");
        return studio.folders(kind).contains(in) ? in : "";
    }

    void open(String kind, String folder) {
        inside.put(kind, folder);
    }

    /** Où lire les fichiers de ce type. */
    String inside(String kind) {
        String in = opened(kind);
        return in.isEmpty() ? kind : kind + "/" + in;
    }

    /** Un nom sans dossier va dans celui qui est ouvert. */
    String into(String kind, String name) {
        String in = opened(kind);
        return in.isEmpty() || name.isBlank() || name.matches(".*[/\\\\].*") ? name : in + "/" + name;
    }

    /** Un personnage en devient un autre, à la même place. */
    void turn(Figure f, String role) {
        // Les membres d'une autre créature portent d'autres noms.
        if (!f.isPlayer() || !role.startsWith(Figure.PLAYER)) {
            f.limbs.clear();
            f.hooks = new Figure().hooks;
            // Une Ball reste ouverte ou fermée quand elle en devient une autre.
            if (!f.isBall() || !role.startsWith(Figure.BALL)) f.stance = "";
            f.action = f.coat = f.guise = "";
        }
        if (f.isAttack() && role.startsWith(Figure.ATTACK)) studio.become(f, role);
        else f.role = role;
        studio.part = "";
        studio.refill(f);
    }

    static String costume(String pseudo, String skin) {
        // La liste des skins les montre sans leur extension.
        skin = skin.replaceFirst("(?i)\\.png$", "");
        return Figure.PLAYER + pseudo + (skin.isEmpty() ? "" : (pseudo.isEmpty() ? "" : " ") + "skin=" + skin);
    }

    static float wrap(float degrees) {
        return (float) io.github.yanney.photostudio.math.Ease.wrap(degrees);
    }

    // Dessin

    public void draw(Board c, Pane pane, int mx, int my) {
        kit.accent = 0xFF000000 | studio.settings.accent;
        kit.begin(c, mx, my);
        if (lobby) {
            windows.draw(window);
            kit.popups();
            kit.end();
            return;
        }
        frame++;
        if (studio.compared) window(Window.COMPARE);
        studio.compared = false;
        if (studio.reels.landed) {
            show(Tab.SAVED);
            saved.reels();
        }
        studio.reels.landed = false;
        int w = c.width(), h = c.height();
        frame(c, pane, w, h);
        Window over = window();
        kit.asleep = over != Window.NONE;
        Figure before = studio.also.isEmpty() || studio.figure() == null ? null : studio.figure().snapshot();
        if (panels) {
            panel(left(w), h - BAR);
            strip(w - STRIP, h - BAR);
            bar(w, h - BAR);
        }
        kit.asleep = false;
        if (over != Window.NONE) {
            c.raise();
            windows.draw(over);
            c.lower();
        }
        kit.popups();
        if (before != null) studio.follow(before);
        String said = said();
        if (!panels) Fair.centered(c, kit.fit(said, w - 20), w / 2, h - 12, Kit.TEXT);
        kit.end();
        if (!kit.down && frame % 10 == 0) studio.commit();
        studio.spare();
    }

    private String said() {
        if (!studio.notice.equals(told)) {
            told = studio.notice;
            toldAt = System.currentTimeMillis();
        } else if (!told.isEmpty() && System.currentTimeMillis() - toldAt > NOTICE) {
            studio.notice = told = "";
        }
        return !studio.notice.isEmpty() ? studio.notice : panels ? t("hint") : t("hint.hidden", studio.game.keyName(studio.settings.key(Shortcut.PANELS)));
    }

    /** Ce qui sort de la photo est assombri. */
    private void frame(Canvas c, Pane p, int w, int h) {
        PhotoSettings o = studio.settings;
        int shade = 0x99100D15, line = 0x66FFFFFF, wide = p.right - p.left, tall = p.bottom - p.top;
        // Réduite, la photo se montre déjà seule.
        if (!beside() && p.left > 0) {
            c.fill(0, 0, p.left, h, shade);
            c.fill(p.right, 0, w, h, shade);
        }
        if (!beside() && p.top > 0) {
            c.fill(0, 0, w, p.top, shade);
            c.fill(0, p.bottom, w, h, shade);
        }
        if (!o.guide.isEmpty()) studio.game.guide(o.guide, p.left, p.top, wide, tall, o.guideStrength);
        for (int i = 1; o.grid && i < 3; i++) {
            c.fill(p.left + wide * i / 3, p.top, p.left + wide * i / 3 + 1, p.bottom, line);
            c.fill(p.left, p.top + tall * i / 3, p.right, p.top + tall * i / 3 + 1, line);
        }
        if (!o.cross) return;
        c.fill(p.left + wide / 2, p.top, p.left + wide / 2 + 1, p.bottom, line);
        c.fill(p.left, p.top + tall / 2, p.right, p.top + tall / 2 + 1, line);
    }

    /** Le panneau de gauche : ses onglets, puis leurs rubriques. */
    private void panel(int w, int h) {
        kit.panel(0, 0, w, h);
        kit.c.fill(w - 1, 0, w, h, Kit.EDGE);
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            int x = (w - 1) * i / tabs.length, tw = (w - 1) * (i + 1) / tabs.length - x;
            boolean on = tab == tabs[i], hover = kit.over(x, 0, tw, TABS);
            kit.c.fill(x, 0, x + tw, TABS, on ? 0xFF332C3E : hover ? Kit.HOVER : 0xFF1B1722);
            kit.c.fill(x, TABS - 1, x + tw, TABS, on ? kit.accent : Kit.EDGE);
            String name = t("tab." + tabs[i].name().toLowerCase(Locale.ROOT));
            int room = tw - 6, text = kit.c.textWidth(name);
            Sign sign = tabs[i].sign;
            boolean both = text + sign.width + 4 <= room;
            int tx = x + (tw - text - (both ? sign.width + 4 : 0)) / 2;
            if (both) {
                sign.draw(kit.c, tx, (TABS - sign.height) / 2, on ? kit.accent : Kit.DIM);
                tx += sign.width + 4;
            }
            if (text <= room) kit.c.text(name, tx, 7, on ? 0xFFFFFFFF : Kit.TEXT);
            else sign.in(kit.c, x, 0, tw, TABS, on ? kit.accent : Kit.DIM);
            if (hover && text > room) kit.tip(name);
            if (kit.hit(x, 0, tw, TABS)) show(tabs[i]);
        }
        if (picker.open) {
            picker.draw(6, TABS + 5, w - 13, h - 2);
            return;
        }
        int top = TABS + 1;
        int s = scroll[tab.ordinal()] = Math.max(0, Math.min(scroll[tab.ordinal()], content - (h - top)));
        kit.clip(0, top, w - 1, h);
        Rows r = rows(6, top + 2 - s, w - 16);
        switch (tab) {
            case ACTOR -> actor.draw(r);
            case POSE -> poses.draw(r);
            case SAVED -> saved.draw(r);
            case WORLD -> world.draw(r);
            case CAMERA -> camera.draw(r);
        }
        content = r.y + s - top + 8;
        kit.unclip();
        Rows.bar(kit, w - 5, top, h - top, content, h - top, s);
    }

    /** À droite : la version de la scène, puis un visage par personnage. */
    private void strip(int x, int h) {
        kit.panel(x, 0, STRIP, h);
        kit.c.fill(x, 0, x + 1, h, Kit.EDGE);
        String letter = Windows.letter(studio.scene.variant);
        if (kit.over(x, 0, STRIP, 20)) kit.tip(t("versions.tip"));
        if (kit.button(letter, x + 3, 3, FACE, 17, studio.scene.versions() > 1, true)) {
            if (kit.rightClick || studio.scene.versions() < 2) window(Window.VERSIONS);
            else studio.version((studio.scene.variant + 1) % studio.scene.versions());
        }
        if (kit.over(x, 22, STRIP, 20)) kit.tip(t("add"));
        if (kit.button(Sign.PLUS, "", x + 3, 23, FACE, 17, picker.open, true)) {
            if (picker.open) picker.close();
            else add();
        }
        int top = 45, bottom = h - 26, shown = Math.max(1, (bottom - top) / (FACE + 2)), count = studio.scene.figures.size();
        castScroll = Math.max(0, Math.min(castScroll, count - shown));
        for (int i = 0; i < shown && i + castScroll < studio.scene.figures.size(); i++) {
            Figure f = studio.scene.figures.get(i + castScroll);
            int y = top + i * (FACE + 2), bx = x + 3;
            boolean on = studio.chosen(f.id), main = f.id == studio.selected, hover = kit.over(bx, y, FACE, FACE);
            kit.c.fill(bx, y, bx + FACE, y + FACE, main ? kit.accent : on ? 0xFF000000 | studio.settings.others : hover ? Kit.DIM : Kit.EDGE);
            kit.c.fill(bx + 1, y + 1, bx + FACE - 1, y + FACE - 1, on ? Kit.mix(Kit.WELL, kit.accent, .22f) : Kit.WELL);
            if (f.isPlayer()) studio.game.face(f, f.face, bx + 4, y + 4, 16);
            else studio.game.icon(f.role, bx + 4, y + 4, 16);
            if (f.hidden) {
                kit.c.raise();
                kit.c.fill(bx + 1, y + 1, bx + FACE - 1, y + FACE - 1, 0xA0141119);
                Sign.SHUT.in(kit.c, bx, y, FACE, FACE, Kit.TEXT);
                kit.c.lower();
            }
            if (hover) kit.tip(studio.name(f) + "  " + t("strip.hint"));
            if (!kit.hit(bx, y, FACE, FACE)) continue;
            if (kit.rightClick) f.hidden = !f.hidden;
            else if (kit.fine) studio.toggle(f.id);
            else studio.select(f.id == studio.selected && studio.also.isEmpty() ? 0 : f.id);
        }
        Rows.bar(kit, x + STRIP - 2, top, bottom - top, count, shown, castScroll);
        int shots = studio.scene.shots.size();
        if (kit.icon(Sign.CAMERA, t("shots"), x + 3, h - 24, FACE, 20, tab == Tab.CAMERA, true)) show(Tab.CAMERA);
        if (shots > 0) kit.c.text(String.valueOf(shots), x + STRIP - 3 - kit.c.textWidth(String.valueOf(shots)), h - 11, kit.accent);
    }

    private int at;

    private boolean tool(Sign sign, String tip, boolean on, boolean enabled) {
        at += 20;
        return kit.icon(sign, tip, at - 20, kit.c.height() - BAR + 4, 19, 17, on, enabled);
    }

    private void split(int y) {
        kit.c.fill(at + 2, y + 6, at + 3, y + BAR - 4, Kit.EDGE);
        at += 6;
    }

    /** En bas : les outils, ce que dit le studio, et ce qui vaut pour toute la scène. */
    private void bar(int w, int y) {
        PhotoSettings o = studio.settings;
        kit.c.fill(0, y, w, y + BAR, 0xF6141119);
        kit.c.fill(0, y, w, y + 1, Kit.EDGE);
        at = 4;
        if (tool(Sign.AXES, t("gizmo"), o.gizmo, true)) o.gizmo = !o.gizmo;
        if (tool(Sign.CAMERA, t("cameras"), o.cameras, true)) o.cameras = !o.cameras;
        if (tool(Sign.FRAME, t("key.frame"), false, !studio.subject().isEmpty())) studio.frame(null, null);
        if (tool(Sign.BESIDE, t("key.beside"), o.beside, true)) o.beside = !o.beside;
        split(y);
        Sign[] signs = {Sign.MOVE, Sign.TURN, Sign.SIZE};
        for (Gizmo.Tool t : Gizmo.Tool.values()) if (tool(signs[t.ordinal()], t("tool." + t.name().toLowerCase(Locale.ROOT)), tool() == t, true)) tool(t);
        String axes = t(o.ownAxes ? "axes.own" : "axes.world");
        int aw = Math.max(kit.c.textWidth(t("axes.own")), kit.c.textWidth(t("axes.world"))) + 10;
        if (kit.over(at + 2, y + 4, aw, 17)) kit.tip(t("own.axes"));
        if (kit.button(axes, at + 2, y + 4, aw, 17, o.ownAxes, true)) o.ownAxes = !o.ownAxes;
        at += aw + 4;
        split(y);
        if (tool(Sign.MAGNET, t("snap"), o.snap, true)) o.snap = !o.snap;
        kit.renew("snap", this::snaps);
        if (tool(Sign.WHEEL, t("snap.sizes"), false, true)) kit.open("snap", at - 20, y - 88, 190, 84, y, this::snaps);
        int from = at + 8;
        // À droite, de la droite vers la gauche.
        int photo = 74, right = w - photo - 4;
        int[] done = studio.game.shooting();
        if (kit.strong(done != null ? done[0] + "/" + done[1] : t("take"), right, y + 4, photo, 17, done == null && !studio.plan().isEmpty())) studio.shoot();
        at = right - 6 * 20 - 10;
        int until = at - 4;
        boolean any = studio.figure() != null;
        if (tool(Sign.UNDO, t("undo"), false, studio.history.canUndo())) studio.undo(true);
        if (tool(Sign.REDO, t("redo"), false, studio.history.canRedo())) studio.undo(false);
        split(y);
        if (tool(Sign.TWO, t("copy"), false, any)) studio.duplicate();
        if (tool(Sign.BIN, t("delete"), false, any)) studio.delete();
        if (tool(Sign.DISK, t("tab.saved"), tab == Tab.SAVED, true)) show(Tab.SAVED);
        if (tool(Sign.WHEEL, t("tab.help"), window == Window.SETTINGS, true)) window(Window.SETTINGS);
        String said = said();
        int room = until - from;
        if (room > 40) kit.c.text(kit.fit(said, room), from, y + 9, studio.notice.isEmpty() ? Kit.DIM : kit.accent);
    }

    private void snaps(Kit.Popup p) {
        PhotoSettings o = studio.settings;
        Rows r = rows(p.x + 5, p.y + 3, p.w - 10);
        o.snap = r.check(t("snap"), o.snap);
        o.snapMove = notch(r, t("snap.move"), MOVES, o.snapMove, "");
        o.snapTurn = notch(r, t("snap.turn"), TURNS, o.snapTurn, "°");
        o.snapSize = notch(r, t("snap.size"), SIZES, o.snapSize, "");
    }

    private static float notch(Rows r, String name, float[] all, float now, String unit) {
        int at = 0;
        for (int i = 0; i < all.length; i++) if (Math.abs(all[i] - now) < Math.abs(all[at] - now)) at = i;
        String shown = Rows.number(now, 4).replaceFirst("\\.?0+$", "") + unit;
        int step = r.step(name, shown);
        return step == 0 ? now : all[Math.floorMod(at + step, all.length)];
    }

    // Pour le pilote d'essai
    List<String> tabs() {
        return java.util.Arrays.stream(Tab.values()).map(Enum::name).toList();
    }
}
