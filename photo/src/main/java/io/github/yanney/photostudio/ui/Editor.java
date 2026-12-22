package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.model.Crowd;
import io.github.yanney.photostudio.model.Dyes;
import io.github.yanney.photostudio.model.Elbow;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Framing;
import io.github.yanney.photostudio.model.Gizmo;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.ItemText;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Shortcut;
import io.github.yanney.photostudio.model.Stance;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Le menu du studio : la troupe à gauche, les réglages à droite, la photo au milieu. */
public final class Editor {
    private enum Tab { PLACE, POSE, OUTFIT, CROWD, CAMERA, WORLD, PHOTO, SCENES, HELP }

    private static final int HELP = 7;
    private static final int CRACKS = 10;
    /** Temps laissé pour lire un message, en millisecondes. */
    private static final long NOTICE = 7000;
    private static final int LEFT = 104, RIGHT = 158, ROW = 17;
    private static final String SHINE = "enchantment_glint_override";
    private static final String[] GEAR = {"main", "off", "feet", "legs", "chest", "head"};

    private final Studio studio;
    private final Ui ui = new Ui();
    private Tab tab = Tab.PLACE;
    private boolean panels = true;
    private final int[] scroll = new int[Tab.values().length];
    private int castScroll;
    private int y, top, bottom, content;
    /** Le curseur tenu à la souris. */
    private String held = "";
    private int heldX;
    private float heldValue;
    private boolean down, fine;
    private int frame;
    private String sceneName = "", poseName = "", castName = "", blockName = "", tint;
    private String told = "";
    private long toldAt;
    private final Crowd crowd = new Crowd();
    private final Picker picker;
    /** Le raccourci qui attend sa nouvelle touche. */
    private Shortcut listening;
    /** Le dossier ouvert dans les poses et dans les scènes, vide pour la racine. */
    private final Map<String, String> inside = new HashMap<>();
    /** Le lien collé pour prendre un skin, et les couleurs en train d'être tapées. */
    private String link = "";
    private final String[] colors = new String[3];

    public Editor(Studio studio) {
        this.studio = studio;
        this.picker = new Picker(studio, ui);
    }

    // Souris et clavier

    /** @return vrai si le clic est pour le menu, faux s'il est pour la photo */
    public boolean press(double x, double my, int button, int width) {
        down = true;
        if (tab != Tab.HELP) listening = null;
        if (picker.open || studio.asking() || panels && (x < LEFT + 6 || x >= width - RIGHT - 6)) {
            ui.click(x, my, button);
            return true;
        }
        ui.blur();
        return false;
    }

    public void release() {
        down = false;
        held = "";
        studio.commit();
    }

    public void fine(boolean shift) {
        fine = shift;
    }

    public boolean scroll(double x, double amount, int width) {
        if (picker.open) {
            picker.scroll(amount);
            return true;
        }
        if (!panels) return false;
        if (x < LEFT + 6) castScroll = Math.max(0, castScroll - (int) Math.signum(amount));
        else if (x >= width - RIGHT - 6) scroll[tab.ordinal()] = Math.max(0, scroll[tab.ordinal()] - (int) (amount * ROW));
        else return false;
        return true;
    }

    public boolean typing() {
        return ui.editing() || picker.open || studio.asking();
    }

    public boolean type(String s) {
        if (!ui.editing()) return false;
        ui.type(s);
        return true;
    }

    /** Ce qui vient du presse-papiers, sur une seule ligne. */
    public boolean paste(String s) {
        String line = s.lines().findFirst().orElse("").trim();
        return type(line.substring(0, Math.min(300, line.length())));
    }

    public boolean key(boolean backspace, boolean leave) {
        if (studio.asking()) {
            if (leave) studio.answered();
            return true;
        }
        if (picker.open && leave) {
            picker.close();
            return true;
        }
        if (!ui.editing()) return picker.open;
        if (backspace) ui.backspace();
        else if (leave) ui.blur();
        return true;
    }

    public void togglePanels() {
        panels = !panels;
        ui.blur();
    }

    public boolean takeSound() {
        return ui.takeSound();
    }

    /** La place laissée libre entre les deux panneaux : début et fin. */
    public int[] free(int width) {
        return panels ? new int[] {LEFT + 8, width - RIGHT - 8} : new int[] {0, width};
    }

    public boolean posing() {
        return tab == Tab.POSE && panels;
    }

    /** Vrai quand les poignées du personnage entier se montrent. */
    public boolean placing() {
        return tab == Tab.PLACE && panels;
    }

    /** Vrai quand on règle les vues : leurs caméras se déplacent à la souris. */
    public boolean filming() {
        return tab == Tab.CAMERA && panels;
    }

    /** Vrai quand on peut viser un bloc du monde. */
    public boolean aiming() {
        return tab == Tab.WORLD && panels;
    }

    public boolean listening() {
        return listening != null;
    }

    /** @param key la touche choisie, {@link Shortcut#NONE} pour n'en mettre aucune, 0 pour ne rien changer */
    public void bind(int key) {
        if (key != 0) studio.settings.bind(listening, key);
        listening = null;
    }

    public void run(Shortcut s) {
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
        }
        studio.commit();
    }

    /** Vrai si la souris est sur un panneau. */
    public boolean over(double x, int width) {
        return panels && (x < LEFT + 6 || x >= width - RIGHT - 6);
    }

    /** Déplacer, tourner, agrandir, puis de nouveau déplacer. */
    public void nextTool() {
        PhotoSettings o = studio.settings;
        Gizmo.Tool[] all = Gizmo.Tool.values();
        if (tab == Tab.POSE) o.limbTool = all[(o.limbTool.ordinal() + 1) % all.length];
        else o.tool = all[(o.tool.ordinal() + 1) % all.length];
    }

    /** Ouvre l'onglet des membres, par exemple après un double clic sur un personnage. */
    public void pose() {
        tab = Tab.POSE;
    }

    /** Vrai pendant que la fenêtre d'ajout cache la photo. */
    public boolean adding() {
        return picker.open;
    }

    /** Vrai quand la fenêtre d'ajout montre les objets : un fichier lâché devient alors un objet. */
    public boolean addingItems() {
        return picker.open && picker.kind().equals(Figure.ITEM);
    }

    /** Vrai quand on règle l'apparence d'un joueur : une image lâchée peut alors être son skin. */
    public boolean dressing() {
        return panels && tab == Tab.OUTFIT && !picker.open && studio.figure() != null && studio.figure().isPlayer();
    }

    public void wear(String skin) {
        Figure f = studio.figure();
        f.role = costume(f.subject().replaceFirst("skin=.*", "").trim(), skin);
        studio.commit();
    }

    public void add() {
        picker.show(Figure.POKEMON, 0);
    }

    // Dessin

    public void draw(Canvas c, int mx, int my) {
        ui.begin(c, mx, my);
        frame++;
        if (!down) held = "";
        int w = c.width(), h = c.height();
        Fair.CLOTH = 0xFF000000 | studio.settings.cloth;
        frame(c, w, h);
        if (studio.asking()) {
            ask(c, w, h);
            ui.end();
            return;
        }
        if (picker.open) {
            picker.draw(c);
            ui.end();
            return;
        }
        if (panels) {
            cast(c, h);
            Figure before = studio.also.isEmpty() || studio.figure() == null ? null : studio.figure().snapshot();
            settings(c, w, h);
            if (before != null) studio.follow(before);
        }
        if (!studio.notice.equals(told)) {
            told = studio.notice;
            toldAt = System.currentTimeMillis();
        } else if (!told.isEmpty() && System.currentTimeMillis() - toldAt > NOTICE) {
            studio.notice = "";
        }
        String hint = studio.notice.isEmpty() ? panels ? t("hint") : t("hint.hidden", studio.game.keyName(studio.settings.key(Shortcut.PANELS))) : studio.notice;
        int room = panels ? w - LEFT - RIGHT - 24 : w - 20, x0 = panels ? LEFT + 12 : 10;
        Fair.centered(c, Fair.fit(c, hint, room), x0 + room / 2, h - 12, Fair.CREAM);
        ui.end();
        if (!down && frame % 10 == 0) studio.commit();
    }

    /** La première fois dans un monde : faut-il y arrêter le temps et les apparitions ? */
    private void ask(Canvas c, int w, int h) {
        int bw = Math.min(270, w - 20), bh = 118, x = (w - bw) / 2, by = (h - bh) / 2;
        Fair.shadow(c, x, by, bw, bh);
        Fair.board(c, x, by, bw, bh, true);
        Fair.centered(c, Fair.fit(c, t("rules.ask"), bw - 12), x + bw / 2, by + 9, Fair.YELLOW);
        top = by;
        bottom = by + bh;
        y = by + 22;
        label(c, t("rules.ask.why"), x + 8, bw - 12);
        int half = (bw - 20) / 2;
        if (ui.button(t("rules.ask.yes"), x + 8, by + bh - 25, half, 17, Ui.Look.CLOTH, false, true)) {
            studio.prepareRules();
            studio.answered();
        }
        if (ui.button(t("rules.ask.no"), x + 12 + half, by + bh - 25, half, 17, Ui.Look.WOOD, false, true)) studio.answered();
    }

    /** Ce qui sort de la photo est assombri. */
    private void frame(Canvas c, int w, int h) {
        int[] f = Framing.frame(w, h, studio.settings.aspect());
        int shade = 0x99180F0A, line = 0x55FFF6E0;
        if (f[0] > 0) {
            c.fill(0, 0, f[0], h, shade);
            c.fill(f[0] + f[2], 0, w, h, shade);
        }
        if (f[1] > 0) {
            c.fill(0, 0, w, f[1], shade);
            c.fill(0, f[1] + f[3], w, h, shade);
        }
        if (!studio.settings.guide.isEmpty()) studio.game.guide(studio.settings.guide, f[0], f[1], f[2], f[3], studio.settings.guideStrength);
        if (!studio.settings.grid) return;
        for (int i = 1; i < 3; i++) {
            c.fill(f[0] + f[2] * i / 3, f[1], f[0] + f[2] * i / 3 + 1, f[1] + f[3], line);
            c.fill(f[0], f[1] + f[3] * i / 3, f[0] + f[2], f[1] + f[3] * i / 3 + 1, line);
        }
    }

    private void cast(Canvas c, int h) {
        Fair.shadow(c, 4, 4, LEFT, h - 8);
        Fair.board(c, 4, 4, LEFT, h - 8, true);
        Fair.centered(c, t("cast"), 4 + LEFT / 2, 10, Fair.YELLOW);
        int x = 9, w = LEFT - 10, buttons = h - 8 - 4 * 18;
        int visible = Math.max(1, (buttons - 24) / 18), count = studio.scene.figures.size();
        castScroll = Math.max(0, Math.min(castScroll, count - visible));
        for (int i = 0; i < visible && i + castScroll < count; i++) {
            Figure f = studio.scene.figures.get(i + castScroll);
            int ry = 22 + i * 18;
            if (ui.button(f.hidden ? "-" : "o", x, ry, 14, 16, Ui.Look.PAPER, !f.hidden, true)) f.hidden = !f.hidden;
            String name = studio.name(f);
            if (ui.button(name, x + 16, ry, w - 16, 16, Ui.Look.PAPER, studio.chosen(f.id), true)) {
                if (fine) studio.toggle(f.id);
                else studio.select(f.id == studio.selected && studio.also.isEmpty() ? 0 : f.id);
            }
        }
        int half = (w - 2) / 2;
        boolean any = studio.figure() != null;
        if (ui.button(t("add"), x, buttons, w, 17, Ui.Look.CLOTH, false, true)) add();
        if (ui.button(t("add.player"), x, buttons + 18, half, 16, Ui.Look.WOOD, false, true)) {
            studio.add(Figure.PLAYER);
            // La première chose à faire est de dire qui c'est.
            tab = Tab.OUTFIT;
        }
        if (ui.button(t("copy"), x + half + 2, buttons + 18, half, 16, Ui.Look.WOOD, false, any)) studio.duplicate();
        if (ui.button(t("undo"), x, buttons + 36, half, 16, Ui.Look.WOOD, false, studio.history.canUndo())) studio.undo(true);
        if (ui.button(t("redo"), x + half + 2, buttons + 36, half, 16, Ui.Look.WOOD, false, studio.history.canRedo())) studio.undo(false);
        if (ui.button(t("delete"), x, buttons + 54, w, 16, Ui.Look.WOOD, false, any)) studio.delete();
    }

    private void settings(Canvas c, int w, int h) {
        int x = w - RIGHT - 4;
        Fair.shadow(c, x, 4, RIGHT, h - 8);
        Fair.board(c, x, 4, RIGHT, h - 8, true);
        Tab[] tabs = Tab.values();
        int tw = (RIGHT - 10) / 3;
        for (int i = 0; i < tabs.length; i++) {
            if (ui.button(t("tab." + tabs[i].name().toLowerCase(Locale.ROOT)), x + 5 + i % 3 * tw, 8 + i / 3 * 17, tw - 1, 16, Ui.Look.TAB, tab == tabs[i], true)) tab = tabs[i];
        }
        top = 62;
        bottom = h - 7;
        int s = scroll[tab.ordinal()] = Math.max(0, Math.min(scroll[tab.ordinal()], content - (bottom - top)));
        y = top - s;
        int from = y, rx = x + 5, rw = RIGHT - 10;
        Figure f = studio.figure();
        if (f == null && (tab == Tab.PLACE || tab == Tab.POSE || tab == Tab.OUTFIT || tab == Tab.CROWD)) {
            label(c, t("choose"), rx, rw);
        } else switch (tab) {
            case PLACE -> place(c, f, rx, rw);
            case POSE -> pose(c, f, rx, rw);
            case OUTFIT -> outfit(c, f, rx, rw);
            case CROWD -> crowd(c, rx, rw);
            case CAMERA -> camera(c, rx, rw);
            case WORLD -> world(c, rx, rw);
            case PHOTO -> photo(c, rx, rw);
            case SCENES -> scenes(c, rx, rw);
            case HELP -> help(c, rx, rw);
        }
        content = y - from;
        if (content > bottom - top) {
            int track = bottom - top, bar = Math.max(12, track * track / content);
            int by = top + (track - bar) * s / Math.max(1, content - track);
            c.fill(x + RIGHT - 3, by, x + RIGHT - 1, by + bar, Fair.YELLOW);
        }
    }

    // Onglets

    private Gizmo.Tool tools(Gizmo.Tool now, int x, int w) {
        if (!room()) return now;
        Gizmo.Tool[] all = Gizmo.Tool.values();
        int third = (w - 4) / all.length;
        for (int i = 0; i < all.length; i++) {
            if (ui.button(t("tool." + all[i].name().toLowerCase(Locale.ROOT)), x + i * third, y - ROW, third - 1, 16, Ui.Look.TAB, now == all[i], true)) now = all[i];
        }
        return now;
    }

    private static final float[] MOVES = {.0625f, .125f, .25f, .5f, 1}, TURNS = {1, 5, 15, 22.5f, 45, 90};

    private static float next(float[] all, float now, int step) {
        int at = 0;
        for (int i = 0; i < all.length; i++) if (Math.abs(all[i] - now) < Math.abs(all[at] - now)) at = i;
        return all[Math.floorMod(at + step, all.length)];
    }

    private void snaps(Canvas c, int x, int w, boolean blocks) {
        PhotoSettings o = studio.settings;
        o.snap = toggle(c, t("snap"), x, w, o.snap);
        if (!o.snap) return;
        if (blocks) o.snapMove = next(MOVES, o.snapMove, step(c, t("snap.move"), t("readout.blocks", number(o.snapMove)), x, w));
        o.snapTurn = next(TURNS, o.snapTurn, step(c, t("snap.turn"), (o.snapTurn == (int) o.snapTurn ? String.valueOf((int) o.snapTurn) : String.valueOf(o.snapTurn)) + "°", x, w));
    }

    private void place(Canvas c, Figure f, int x, int w) {
        PhotoSettings o = studio.settings;
        o.tool = tools(o.tool, x, w);
        if (o.tool == Gizmo.Tool.MOVE) o.ownAxes = toggle(c, t("own.axes"), x, w, o.ownAxes);
        snaps(c, x, w, true);
        if (action(t("face"), x, w)) studio.game.lookAtCamera(f, false);
        if (f.isBody() && action(t("face.head"), x, w)) studio.game.lookAtCamera(f, true);
        if (action(t("ground"), x, w)) studio.game.toGround(f);
        // La taille se règle en doublant, pas en ajoutant : la moitié et le double sont à la même distance.
        double doubling = Math.log(f.scale) / Math.log(2);
        doubling = slider(c, "scale", t("scale"), x, w, (float) doubling, -3.3f, 4, 0, "x" + number(f.scale));
        f.scale = (float) Math.pow(2, doubling);
        f.yaw = slider(c, "yaw", t("yaw"), x, w, wrap(f.yaw), -180, 180, 0, null);
        if (f.isBody()) f.headYaw = slider(c, "headYaw", t("head.yaw"), x, w, f.headYaw, -90, 90, 0, null);
        if (f.isBody()) f.headPitch = slider(c, "headPitch", t("head.pitch"), x, w, f.headPitch, -90, 90, 0, null);
        f.leanForward = slider(c, "leanF", t("lean.forward"), x, w, f.leanForward, -180, 180, 0, null);
        f.leanSide = slider(c, "leanS", t("lean.side"), x, w, f.leanSide, -180, 180, 0, null);
        f.x = nudge(c, "x", x, w, f.x);
        f.y = nudge(c, "y", x, w, f.y);
        f.z = nudge(c, "z", x, w, f.z);
        if (f.kind().equals(Figure.IMAGE)) f.facing = toggle(c, t("facing"), x, w, f.facing);
        if (f.kind().equals(Figure.PARTICLE)) {
            f.count = Math.round(slider(c, "count", t("count"), x, w, f.count, 1, Figure.MOST, 1, null));
            f.spread = slider(c, "spread", t("spread"), x, w, f.spread, 0, 8, 1, number(f.spread));
        }
        if (studio.game.opens(f)) f.open = percent(c, "open", x, w, f.open, 0, 0);
    }

    private void look(Canvas c, Figure f, int x, int w) {
        title(c, t("look"), x, w);
        int at = Dyes.index(f.tint), step = step(c, t("tint"), at < 0 ? "#" + Dyes.hex(f.tint) : studio.game.text(Dyes.key(at)), x, w);
        if (step != 0) f.tint = Dyes.color(at + step);
        tint = field("tint", ui.focused("tint") && tint != null ? tint : Dyes.hex(f.tint), "FFFFFF", x, w);
        f.tint = Dyes.parse(tint, f.tint);
        f.opacity = percent(c, "opacity", x, w, f.opacity, 0, 1);
        f.bright = toggle(c, t("bright"), x, w, f.bright);
        int glow = step(c, t("glow"), f.glow == 0 ? t("glow.none") : studio.game.text(Dyes.key(f.glow - 1)), x, w);
        if (glow != 0) f.glow = Math.floorMod(f.glow + glow, Dyes.COUNT + 1);
        if (f.isBody()) {
            f.hurt = toggle(c, t("hurt"), x, w, f.hurt);
            // Le jeu ne montre pas les deux à la fois : le rouge passe devant.
            if (!f.hurt) f.flash = percent(c, "flash", x, w, f.flash, 0, 0);
        }
        if (!f.isProp()) {
            f.burning = toggle(c, t("burning"), x, w, f.burning);
            f.shadeless = !toggle(c, t("shadow"), x, w, !f.shadeless);
        }
        if (f.isBody()) f.named = toggle(c, t("named"), x, w, f.named);
        if (f.isMob()) f.baby = toggle(c, t("baby"), x, w, f.baby);
    }

    private void cape(Canvas c, Figure f, int x, int w) {
        title(c, t("cape"), x, w);
        List<String> capes = new java.util.ArrayList<>(List.of("", Figure.NO_CAPE));
        capes.addAll(studio.game.files("capes"));
        String shown = f.cape.isEmpty() ? t("cape.own") : f.cape.equals(Figure.NO_CAPE) ? t("cape.none") : f.cape.replaceFirst("\\.[^.]*$", "");
        int step = step(c, null, shown, x, w);
        if (step != 0) f.cape = capes.get(Math.floorMod(capes.indexOf(f.cape) + step, capes.size()));
        if (action(t("cape.folder"), x, w)) studio.game.openFolder(studio.folder.resolve("capes"));
        if (f.gear[4].contains("elytra")) {
            f.wings = percent(c, "wings", x, w, f.wings, 0, 0);
        } else if (!f.cape.equals(Figure.NO_CAPE)) {
            f.capeLift = percent(c, "cape.lift", x, w, f.capeLift, 0, 0);
            f.capeSway = percent(c, "cape.sway", x, w, f.capeSway, -1, 0);
        }
    }

    private float percent(Canvas c, String key, int x, int w, float value, float min, float start) {
        return slider(c, key, t(key), x, w, value, min, 1, start, Math.round(value * 100) + " %");
    }

    private double nudge(Canvas c, String axis, int x, int w, double value) {
        if (!room()) return value;
        int ry = y - ROW;
        Fair.paper(c, x, ry, w - 4, 15, Fair.PAPER);
        c.text(axis.toUpperCase(Locale.ROOT), x + 4, ry + 3, Fair.PAPER_INK);
        String v = String.format(Locale.ROOT, "%.2f", value);
        c.text(v, x + w - 8 - c.textWidth(v), ry + 3, Fair.PAPER_VALUE);
        c.text("< >", x + w / 2 - 10, ry + 3, Fair.PAPER_OFF);
        if (ui.hit(x, ry, w - 4, 15)) grab(axis, 0);
        if (!held.equals(axis)) return value;
        double moved = (ui.mouseX - heldX) * (fine ? .005 : .05);
        heldX = ui.mouseX;
        return value + moved;
    }

    private void pose(Canvas c, Figure f, int x, int w) {
        if (!f.bends()) {
            label(c, t("no.pose"), x, w);
            return;
        }
        if (!f.isModel()) moment(c, f, x, w);
        List<Game.Part> parts = studio.game.parts(f);
        if (!f.isPokemon() && parts.stream().anyMatch(p -> p.key().equals(Poses.UPPER))) {
            title(c, t("presets"), x, w);
            grid(Poses.ids(), id -> t("pose." + id), x, w, id -> Poses.apply(f, id), null);
        }
        if (parts.isEmpty()) return;
        limbs(c, f, parts, x, w);
    }

    /** L'attitude, l'attaque et l'instant où tout s'arrête. */
    private void moment(Canvas c, Figure f, int x, int w) {
        List<String> stances = studio.game.stances(f);
        if (!stances.isEmpty()) {
            int at = Math.max(0, stances.indexOf(f.stance));
            int step = step(c, t("stance"), stance(stances.get(at)), x, w);
            if (step != 0) f.stance = stances.get(Math.floorMod(at + step, stances.size()));
        }
        List<String> actions = studio.game.actions(f);
        if (!actions.isEmpty()) {
            int at = Math.max(0, actions.indexOf(f.action));
            int step = step(c, t("action"), action(actions.get(at)), x, w);
            if (step != 0) f.action = actions.get(Math.floorMod(at + step, actions.size()));
        }
        f.alive = toggle(c, t("alive"), x, w, f.alive);
        if (!f.alive) f.moment = slider(c, "moment", t("moment"), x, w, f.moment, 0, 10, 0, number(f.moment) + " s");
        if (!f.isPokemon()) f.stride = slider(c, "stride", t("stride"), x, w, f.stride, 0, 1, 0, Math.round(f.stride * 100) + " %");
    }

    private void limbs(Canvas c, Figure f, List<Game.Part> parts, int x, int w) {
        title(c, t("limbs"), x, w);
        int at = 0;
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).key().equals(studio.part)) at = i;
        studio.part = parts.get(at).key();
        int step = step(c, null, parts.get(at).name(), x, w);
        if (step != 0) studio.part = parts.get(Math.floorMod(at + step, parts.size())).key();
        studio.settings.limbTool = tools(studio.settings.limbTool, x, w);
        snaps(c, x, w, false);
        Limb limb = f.limb(studio.part);
        String id = "limb." + studio.part + ".";
        limb.rx = slider(c, id + "rx", t("limb.rx"), x, w, limb.rx, -180, 180, 0, null);
        limb.rz = slider(c, id + "rz", t("limb.rz"), x, w, limb.rz, -180, 180, 0, null);
        limb.ry = slider(c, id + "ry", t("limb.ry"), x, w, limb.ry, -180, 180, 0, null);
        if (parts.stream().anyMatch(p -> p.folds() && p.key().equals(studio.part))) {
            limb.bend = slider(c, id + "bend", t(Poses.isLeg(studio.part) ? "limb.knee" : "limb.elbow"), x, w, limb.bend, 0, Elbow.MOST, 0, null);
            if (limb.bend > 0) limb.bendTo = slider(c, id + "bendTo", t("limb.bend.to"), x, w, limb.bendTo, -180, 180, 0, null);
        }
        limb.scale = slider(c, id + "scale", t("scale"), x, w, limb.scale, .1f, 4, 1, "x" + number(limb.scale));
        limb.sx = slider(c, id + "sx", t("limb.sx"), x, w, limb.sx, .1f, 4, 1, "x" + number(limb.sx));
        limb.sy = slider(c, id + "sy", t("limb.sy"), x, w, limb.sy, .1f, 4, 1, "x" + number(limb.sy));
        limb.sz = slider(c, id + "sz", t("limb.sz"), x, w, limb.sz, .1f, 4, 1, "x" + number(limb.sz));
        limb.px = slider(c, id + "px", t("limb.px"), x, w, limb.px, -24, 24, 0, number(limb.px));
        limb.py = slider(c, id + "py", t("limb.py"), x, w, limb.py, -24, 24, 0, number(limb.py));
        limb.pz = slider(c, id + "pz", t("limb.pz"), x, w, limb.pz, -24, 24, 0, number(limb.pz));
        limb.hidden = toggle(c, t("limb.hidden"), x, w, limb.hidden);
        f.limb(studio.part, limb);
        if (action(t("limb.reset"), x, w)) f.limb(studio.part, new Limb());
        if (action(t("limb.reset.all"), x, w)) f.limbs.clear();
        if (action(t("mirror"), x, w)) f.mirror();
        title(c, t("poses.mine"), x, w);
        poseName = field("pose", poseName, t("name.folder"), x, w);
        if (action(t("pose.save"), x, w)) studio.savePose(into("poses", poseName));
        String in = folder(c, "poses", x, w);
        grid(studio.list(in), id2 -> id2, x, w, name -> studio.loadPose(into("poses", name)), name -> studio.trash("poses", into("poses", name)));
    }

    /** Le choix du dossier, s'il y en a. @return où lire les fichiers */
    private String folder(Canvas c, String kind, int x, int w) {
        List<String> all = new java.util.ArrayList<>(studio.folders(kind));
        all.addFirst("");
        int at = Math.max(0, all.indexOf(inside.getOrDefault(kind, "")));
        if (all.size() > 1) at = Math.floorMod(at + step(c, t("folder"), at == 0 ? t("folder.none") : all.get(at), x, w), all.size());
        inside.put(kind, all.get(at));
        return at == 0 ? kind : kind + "/" + all.get(at);
    }

    /** Un nom sans dossier va dans celui qui est ouvert. */
    private String into(String kind, String name) {
        String in = inside.getOrDefault(kind, "");
        return in.isEmpty() || name.isBlank() || name.matches(".*[/\\\\].*") ? name : in + "/" + name;
    }

    private String action(String id) {
        String known = studio.game.textOrNull("photostudio.action." + (id.isEmpty() ? "none" : id));
        return known != null ? known : id.replace('_', ' ');
    }

    private String stance(String id) {
        String pose = Stance.pose(id);
        if (pose != null) return studio.game.poseName(pose);
        return t("stance." + (id.isEmpty() ? "none" : id.toLowerCase(Locale.ROOT)));
    }

    private void outfit(Canvas c, Figure f, int x, int w) {
        if (!f.isPlayer() && !f.kind().equals(Figure.SCREEN) && action(t("replace"), x, w)) picker.show(f.kind(), f.id);
        if (f.isPlayer()) {
            String subject = f.subject();
            int cut = subject.indexOf("skin=");
            String pseudo = (cut < 0 ? subject : subject.substring(0, cut)).trim(), skin = cut < 0 ? "" : subject.substring(cut + 5).trim();
            title(c, t("pseudo"), x, w);
            pseudo = field("pseudo", pseudo, t("pseudo.hint"), x, w);
            List<String> skins = new java.util.ArrayList<>(Costume.available(studio.folder));
            skins.addFirst("");
            int at = Math.max(0, skins.indexOf(skin));
            int step = step(c, t("skin"), skins.get(at).isEmpty() ? t("skin.pseudo") : skins.get(at), x, w);
            if (step != 0) skin = skins.get(Math.floorMod(at + step, skins.size()));
            link = field("skin.link", link, t("skin.link"), x, w);
            if (action(t(studio.game.fetching() ? "skin.wait" : "skin.fetch"), x, w) && !studio.game.fetching() && !link.isBlank()) {
                String named = pseudo;
                studio.game.fetchSkin(link, file -> {
                    f.role = costume(named, file);
                    link = "";
                    studio.commit();
                });
            }
            if (action(t("skin.folder"), x, w)) studio.game.openFolder(Costume.folder(studio.folder));
            f.role = costume(pseudo, skin);
        } else if (f.kind().equals(Figure.SCREEN)) {
            title(c, t("kind.screen"), x, w);
            int shots = studio.scene.shots.size(), now = f.watches();
            label(c, t(shots == 0 ? "screen.none" : "screen.hint"), x, w);
            int step = shots == 0 ? 0 : step(c, null, now < 1 || now > shots ? "?" : studio.shotName(now - 1), x, w);
            if (step != 0) f.role = Figure.SCREEN + (Math.floorMod(now - 1 + step, shots) + 1);
        } else {
            String kind = f.kind();
            title(c, t("kind." + kind.substring(0, kind.length() - 1)), x, w);
            f.role = kind + field("role", f.subject(), t(f.isPokemon() ? "species.hint" : "mob.hint"), x, w);
            if (ui.focused("role")) suggestions(studio.game.suggestRole(f.role), x, w, s -> f.role = kind + s, s -> s);
            if (f.isPokemon()) {
                String[] words = f.subject().trim().split(" +");
                boolean shiny = List.of(words).contains("shiny"), wanted = toggle(c, t("shiny"), x, w, shiny);
                if (wanted && !shiny) f.role = f.role.trim() + " shiny";
                if (!wanted && shiny) f.role = kind + String.join(" ", java.util.Arrays.stream(words).filter(s -> !s.equals("shiny")).toList());
            }
        }
        if (f.kind().equals(Figure.ITEM) && action(t("items.folder"), x, w)) studio.game.openFolder(studio.folder.resolve("objets"));
        for (Game.Trait trait : studio.game.traits(f)) {
            int step = step(c, trait.name().replace('_', ' '), trait.value(), x, w);
            if (step != 0) f.role = studio.game.withTrait(f.role, trait.name(), trait.values().get(Math.floorMod(trait.values().indexOf(trait.value()) + step, trait.values().size())));
        }
        if (f.kind().equals(Figure.BLOCK) || f.kind().equals(Figure.STRUCTURE)) f.cracks = cracks(c, "cracks", t("cracks"), x, w, f.cracks);
        if (f.isBody()) gear(c, f, x, w);
        if (f.isPlayer()) cape(c, f, x, w);
        look(c, f, x, w);
        title(c, t("cast.mine"), x, w);
        castName = field("cast", castName, t("name"), x, w);
        if (action(t("cast.save"), x, w)) studio.saveCast(castName);
    }

    private static String costume(String pseudo, String skin) {
        // La liste des skins les montre sans leur extension.
        skin = skin.replaceFirst("(?i)\\.png$", "");
        return Figure.PLAYER + pseudo + (skin.isEmpty() ? "" : (pseudo.isEmpty() ? "" : " ") + "skin=" + skin);
    }

    private int cracks(Canvas c, String id, String title, int x, int w, int level) {
        return Math.round(slider(c, id, title, x, w, level, 0, CRACKS, 0, level == 0 ? t("cracks.none") : level + "/" + CRACKS));
    }

    private void gear(Canvas c, Figure f, int x, int w) {
        title(c, t("gear"), x, w);
        for (int i = 0; i < Figure.GEAR; i++) {
            int slot = i;
            if (f.isPokemon() && i > 0) break;
            f.gear[i] = field("gear" + i, f.gear[i], t("gear." + GEAR[i]), x, w);
            if (ui.focused("gear" + i)) suggestions(studio.game.suggestItem(f.gear[i]), x, w, s -> f.gear[slot] = s, s -> s);
            if (f.gear[i].isBlank() || f.isPokemon()) continue;
            ItemText item = new ItemText(f.gear[i]);
            boolean shine = item.get(SHINE).equals("true"), wanted = toggle(c, t("enchanted"), x + 8, w - 8, shine);
            if (wanted != shine) f.gear[i] = item.with(SHINE, wanted ? "true" : "").toString();
            for (Game.Trait trait : studio.game.gearTraits(f.gear[i])) {
                String shown = trait.value().isEmpty() ? t("gear.none") : studio.game.gearValue(trait.name(), trait.value());
                int step = step(c, null, t("gear." + trait.name()) + " : " + shown, x + 8, w - 8);
                if (step != 0) f.gear[i] = studio.game.withGear(f.gear[i], trait.name(), trait.values().get(Math.floorMod(trait.values().indexOf(trait.value()) + step, trait.values().size())));
            }
        }
        if (action(t("items.folder"), x, w)) studio.game.openFolder(studio.folder.resolve("objets"));
        if (f.isPokemon()) return;
        f.using = toggle(c, t(f.isPlayer() ? "using" : "attacking"), x, w, f.using);
        if (f.using && (f.gear[0].contains("bow") || f.gear[1].contains("bow"))) f.draw = percent(c, "draw", x, w, f.draw, 0, 1);
    }

    private void suggestions(List<String> found, int x, int w, Consumer<String> use, java.util.function.UnaryOperator<String> name) {
        for (String s : found) {
            if (room() && ui.button(name.apply(s), x + 8, y - ROW, w - 12, 15, Ui.Look.WOOD, false, true)) use.accept(s);
        }
    }

    private void crowd(Canvas c, int x, int w) {
        boolean live = studio.crowding();
        label(c, t(live ? "crowd.live" : "crowd.hint"), x, w);
        if (live) {
            if (action(t("crowd.new"), x, w)) studio.crowd(crowd);
            if (action(t("crowd.remove"), x, w)) studio.clearCrowd();
        } else if (action(t("crowd.make", crowd.count - 1), x, w)) {
            studio.crowd(crowd);
        }
        Crowd.Shape[] shapes = Crowd.Shape.values();
        int step = step(c, t("crowd.shape"), t("crowd." + crowd.shape.name().toLowerCase(Locale.ROOT)), x, w);
        if (step != 0) crowd.shape = shapes[Math.floorMod(crowd.shape.ordinal() + step, shapes.length)];
        crowd.count = Math.round(slider(c, "crowd.count", t("count"), x, w, crowd.count, 2, Crowd.MOST, 5, null));
        crowd.gap = slider(c, "crowd.gap", t("crowd.gap"), x, w, crowd.gap, .4f, 8, 1.5f, number(crowd.gap));
        if (crowd.shape == Crowd.Shape.SQUARE) crowd.wide = Math.round(slider(c, "crowd.wide", t("crowd.wide"), x, w, crowd.wide, 0, 50, 0, crowd.wide == 0 ? t("crowd.auto") : null));
        if (crowd.shape == Crowd.Shape.CIRCLE) {
            crowd.arc = slider(c, "crowd.arc", t("crowd.arc"), x, w, crowd.arc, 20, 360, 360, null);
            crowd.inward = toggle(c, t("crowd.inward"), x, w, crowd.inward);
        }
        crowd.mess = percent(c, "crowd.mess", x, w, crowd.mess, 0, 0);
        step = step(c, null, t("crowd.seed") + " " + crowd.seed, x, w);
        crowd.seed = Math.max(1, crowd.seed + step);
        title(c, t("crowd.each"), x, w);
        models(c, x, w);
        crowd.skins = toggle(c, t("crowd.skins"), x, w, crowd.skins);
        crowd.poses = toggle(c, t("crowd.poses"), x, w, crowd.poses);
        crowd.sizes = percent(c, "crowd.sizes", x, w, crowd.sizes, 0, 0);
        crowd.camera = toggle(c, t("crowd.camera"), x, w, crowd.camera);
        if (!crowd.camera) crowd.turn = slider(c, "crowd.turn", t("crowd.turn"), x, w, crowd.turn, 0, 180, 0, null);
        crowd.heads = slider(c, "crowd.heads", t("crowd.heads"), x, w, crowd.heads, 0, 90, 0, null);
        title(c, t("crowd.where"), x, w);
        crowd.ground = toggle(c, t("crowd.ground"), x, w, crowd.ground);
        crowd.walls = toggle(c, t("crowd.walls"), x, w, crowd.walls);
        crowd.only = blocks("only", crowd.only, x, w);
        crowd.never = blocks("never", crowd.never, x, w);
        if (live && studio.crowding()) studio.adjust(crowd);
    }

    /** Une part pour chaque modèle, quand on en mélange plusieurs. */
    private void models(Canvas c, int x, int w) {
        List<Figure> from = studio.crowdModels();
        if (from.size() < 2 || from.size() > 12) return;
        float sum = 0;
        for (Figure f : from) sum += crowd.share(f.id);
        for (Figure f : from) {
            float share = crowd.share(f.id);
            crowd.share(f.id, slider(c, "share" + f.id, f.title().isEmpty() ? t("me") : f.title(), x, w, share, 0, 4, 1, sum == 0 ? "-" : Math.round(100 * share / sum) + " %"));
        }
    }

    private String blocks(String id, String value, int x, int w) {
        String text = field("crowd." + id, value, t("crowd." + id), x, w);
        if (!ui.focused("crowd." + id)) return text;
        int cut = text.lastIndexOf(',') + 1;
        String[] chosen = {text};
        suggestions(studio.game.suggestRole(Figure.BLOCK + text.substring(cut).trim()), x, w, s -> chosen[0] = text.substring(0, cut) + s, s -> s);
        return chosen[0];
    }

    private void camera(Canvas c, int x, int w) {
        PhotoScene s = studio.scene;
        s.camera.fov = slider(c, "fov", t("fov"), x, w, s.camera.fov, 5, 110, 50, null);
        s.camera.roll = slider(c, "roll", t("roll"), x, w, s.camera.roll, -90, 90, 0, null);
        title(c, t("shots"), x, w);
        if (action(t("shot.save"), x, w)) studio.keepView();
        for (int i = 0; i < s.shots.size(); i++) {
            PhotoScene.Shot shot = s.shots.get(i);
            shot.name = field("shot" + i, shot.name, t("shot", i + 1), x, w);
            if (!room()) continue;
            int ry = y - ROW, third = (w - 4) / 3;
            if (ui.button(t("shot.go"), x, ry, third - 1, 15, Ui.Look.PAPER, false, true)) studio.view(i);
            if (ui.button(t("shot.update"), x + third, ry, third - 1, 15, Ui.Look.PAPER, false, true)) {
                PhotoScene.Shot now = s.camera.copy();
                now.name = shot.name;
                s.shots.set(i, now);
            }
            if (ui.button(t("shot.remove"), x + 2 * third, ry, third, 15, Ui.Look.WOOD, false, true)) studio.dropShot(i--);
        }
        PhotoSettings o = studio.settings;
        if (!s.shots.isEmpty()) {
            label(c, t("shots.hint"), x, w);
            o.monitor = Math.min(o.monitor, s.shots.size());
            o.monitor = Math.floorMod(o.monitor + step(c, t("monitor"), o.monitor == 0 ? t("monitor.none") : studio.shotName(o.monitor - 1), x, w), s.shots.size() + 1);
            o.cameras = toggle(c, t("cameras"), x, w, o.cameras);
            if (action(t("screen.add"), x, w)) {
                studio.addScreen(Math.max(1, o.monitor));
                tab = Tab.PLACE;
            }
        }
        title(c, t("guide"), x, w);
        o.grid = toggle(c, t("grid"), x, w, o.grid);
        o.thumb = toggle(c, t("thumb"), x, w, o.thumb);
        List<String> guides = new java.util.ArrayList<>(studio.game.files("guides"));
        guides.addFirst("");
        int at = Math.max(0, guides.indexOf(o.guide)), step = step(c, t("guide.image"), guides.get(at).isEmpty() ? t("guide.none") : guides.get(at), x, w);
        if (step != 0) o.guide = guides.get(Math.floorMod(at + step, guides.size()));
        if (!o.guide.isEmpty()) o.guideStrength = slider(c, "guide", t("guide.strength"), x, w, o.guideStrength, 0, 1, .5f, Math.round(o.guideStrength * 100) + " %");
        if (action(t("guide.folder"), x, w)) studio.game.openFolder(studio.folder.resolve("guides"));
    }

    private int color(Canvas c, int i, String key, int color, int usual, int x, int w) {
        int at = Dyes.index(color), step = step(c, t(key), color == usual ? t("color.usual") : at < 0 ? "#" + Dyes.hex(color) : studio.game.text(Dyes.key(at)), x, w);
        if (step != 0) color = Dyes.color(at + step);
        String id = "color" + i;
        colors[i] = field(id, ui.focused(id) && colors[i] != null ? colors[i] : Dyes.hex(color), "FFFFFF", x, w);
        return Dyes.parse(colors[i], color);
    }

    private void help(Canvas c, int x, int w) {
        PhotoSettings o = studio.settings;
        title(c, t("interface"), x, w);
        o.zoom = Math.floorMod(o.zoom + step(c, t("zoom"), o.zoom == 0 ? t("zoom.game") : "x" + o.zoom, x, w), PhotoSettings.MOST_ZOOM + 1);
        o.cloth = color(c, 0, "color.cloth", o.cloth, PhotoSettings.CLOTH, x, w);
        o.pick = color(c, 1, "color.pick", o.pick, PhotoSettings.PICK, x, w);
        o.others = color(c, 2, "color.others", o.others, PhotoSettings.OTHERS, x, w);
        if (action(t("interface.reset"), x, w)) {
            o.zoom = 0;
            o.cloth = PhotoSettings.CLOTH;
            o.pick = PhotoSettings.PICK;
            o.others = PhotoSettings.OTHERS;
        }
        title(c, t("keys"), x, w);
        label(c, t("keys.hint"), x, w);
        for (Shortcut s : Shortcut.values()) {
            int key = studio.settings.key(s);
            String shown = listening == s ? t("keys.press") : key == Shortcut.NONE ? t("keys.none") : studio.game.keyName(key);
            if (!room()) continue;
            int ry = y - ROW, wide = Math.min(60, c.textWidth(shown) + 12);
            c.text(Fair.fit(c, t("key." + s.name().toLowerCase(Locale.ROOT)), w - wide - 10), x + 2, ry + 4, Fair.CREAM);
            if (ui.button(shown, x + w - 4 - wide, ry, wide, 15, Ui.Look.PAPER, listening == s, true)) {
                if (ui.rightClick) studio.settings.bind(s, s.usual);
                listening = ui.rightClick || listening == s ? null : s;
            }
        }
        for (int i = 1; i <= HELP; i++) {
            title(c, t("help." + i + ".title"), x, w);
            label(c, t("help." + i), x, w);
        }
    }

    private void world(Canvas c, int x, int w) {
        PhotoScene s = studio.scene;
        title(c, t("sky"), x, w);
        boolean own = toggle(c, t("hour.own"), x, w, s.hour >= 0);
        if (own != s.hour >= 0) s.hour = own ? studio.game.worldHour() : -1;
        if (own) s.hour = Math.round(slider(c, "hour", t("hour"), x, w, s.hour, 0, 23999, 6000, String.format("%02d:%02d", (s.hour / 1000 + 6) % 24, s.hour % 1000 * 60 / 1000)));
        int step = step(c, t("weather"), t("weather." + s.weather), x, w);
        if (step != 0) s.weather = Math.floorMod(s.weather + 1 + step, 4) - 1;
        title(c, t("light"), x, w);
        s.sunTurn = slider(c, "sun.turn", t("sun.turn"), x, w, s.sunTurn, -180, 180, 0, null);
        if (toggle(c, t("light.own"), x, w, s.light >= 0) != s.light >= 0) s.light = s.light >= 0 ? -1 : .5f;
        if (s.light >= 0) s.light = percent(c, "light.level", x, w, s.light, 0, .5f);
        s.noSun = !toggle(c, t("sun"), x, w, !s.noSun);
        s.noMoon = !toggle(c, t("moon"), x, w, !s.noMoon);
        if (!s.noMoon) s.moon = Math.floorMod(s.moon + 1 + step(c, null, t("moon." + s.moon), x, w), 9) - 1;
        s.noStars = !toggle(c, t("stars"), x, w, !s.noStars);
        s.noFog = !toggle(c, t("fog"), x, w, !s.noFog);
        s.clouds = Math.floorMod(s.clouds + 1 + step(c, t("clouds"), t("clouds." + s.clouds), x, w), 4) - 1;
        if (s.clouds != 0) s.cloudHeight = Math.round(slider(c, "cloud.height", t("cloud.height"), x, w, s.cloudHeight, -150, 150, 0, null));
        if (!studio.game.shader().isEmpty()) label(c, t("light.shader"), x, w);
        title(c, t("look.world"), x, w);
        List<String> packs = studio.game.shaders();
        if (!packs.isEmpty()) {
            List<String> all = new java.util.ArrayList<>(packs);
            all.addFirst(PhotoSettings.PLAIN);
            int at = Math.max(0, all.indexOf(studio.game.shader()));
            step = step(c, t("shader"), look(all.get(at)), x, w);
            if (step != 0) studio.game.shader(all.get(Math.floorMod(at + step, all.size())));
        }
        title(c, t("view"), x, w);
        PhotoSettings o = studio.settings;
        o.freeze = toggle(c, t("freeze"), x, w, o.freeze);
        o.hideSelf = toggle(c, t("hide.self"), x, w, o.hideSelf);
        o.hideMobs = toggle(c, t("hide.mobs"), x, w, o.hideMobs);
        o.hideItems = toggle(c, t("hide.items"), x, w, o.hideItems);
        rules(c, x, w);
        title(c, t("dropped"), x, w);
        o.itemsStill = toggle(c, t("dropped.still"), x, w, o.itemsStill);
        o.itemsFixed = toggle(c, t("dropped.fixed"), x, w, o.itemsFixed);
        if (!studio.game.world().isEmpty()) {
            o.itemsKept = toggle(c, t("dropped.kept"), x, w, o.itemsKept);
            o.itemsFloat = toggle(c, t("dropped.float"), x, w, o.itemsFloat);
        }
        label(c, t("dropped.hint"), x, w);
        title(c, t("cracks.title"), x, w);
        int[] at = studio.game.aimed();
        if (at == null) {
            label(c, t("cracks.hint"), x, w);
        } else {
            int now = s.crack(at[0], at[1], at[2]), wanted = cracks(c, "crack", t("cracks.aimed"), x, w, now);
            if (wanted != now) s.crack(at[0], at[1], at[2], wanted);
        }
        if (!s.cracks.isEmpty() && action(t("cracks.clear", s.cracks.size()), x, w)) s.cracks.clear();
        title(c, t("blocks"), x, w);
        label(c, t("blocks.hint"), x, w);
        if (action(t("blocks.first", studio.game.corner(true)), x, w)) studio.game.aimCorner(true);
        if (action(t("blocks.second", studio.game.corner(false)), x, w)) studio.game.aimCorner(false);
        blockName = field("blocks", blockName, t("name"), x, w);
        if (action(t("blocks.save"), x, w)) studio.game.copyBlocks(blockName);
        if (action(t("blocks.folder"), x, w)) studio.game.openFolder(studio.folder.resolve("constructions"));
    }

    private void rules(Canvas c, int x, int w) {
        title(c, t("rules"), x, w);
        List<Game.Rule> rules = studio.game.rules();
        if (rules.isEmpty()) {
            label(c, t("rules.elsewhere"), x, w);
            return;
        }
        for (Game.Rule r : rules) {
            boolean wanted = toggle(c, t("rule." + r.id()), x, w, r.on());
            if (wanted != r.on()) studio.game.rule(r.id(), wanted);
        }
        if (action(t("rules.prepare"), x, w)) studio.prepareRules();
        if (studio.prepared() && action(t("rules.restore"), x, w)) studio.restoreRules();
        label(c, t("rules.hint"), x, w);
    }

    private String look(String pack) {
        return pack.equals(PhotoSettings.PLAIN) ? t("look.plain") : pack.replaceFirst("(?i)\\.zip$", "");
    }

    private void photo(Canvas c, int x, int w) {
        PhotoSettings o = studio.settings;
        int[] done = studio.game.shooting();
        int count = studio.plan().size();
        if (room() && ui.button(done != null ? t("shooting", done[0], done[1]) : t("shoot", count), x, y - ROW, w - 4, 16, Ui.Look.CLOTH, false, done == null && count > 0)) studio.shoot();
        if (action(t("photos.folder"), x, w)) studio.game.openFolder(studio.photos());
        int step = step(c, t("size"), o.width() + " x " + o.height(), x, w);
        if (step != 0) o.size = Math.floorMod(o.size + step, PhotoSettings.SIZES.length);
        title(c, t("images"), x, w);
        o.whole = toggle(c, t("image.whole"), x, w, o.whole);
        o.empty = toggle(c, t("image.empty"), x, w, o.empty);
        o.group = toggle(c, t("image.group"), x, w, o.group);
        o.each = toggle(c, t("image.each"), x, w, o.each);
        o.skyless = toggle(c, t("image.skyless"), x, w, o.skyless);
        o.depth = toggle(c, t("image.depth"), x, w, o.depth);
        title(c, t("clip"), x, w);
        o.clip = Math.round(slider(c, "clip", t("clip.length"), x, w, o.clip, .5f, 20, 3, number(o.clip) + " s") * 10) / 10f;
        o.clipRate = toggle(c, t("clip.smooth"), x, w, o.clipRate == 60) ? 60 : 30;
        o.clipTurn = toggle(c, t("clip.turn"), x, w, o.clipTurn);
        if (room() && ui.button(t("clip.film"), x, y - ROW, w - 4, 16, Ui.Look.CLOTH, false, done == null && !studio.scene.figures.isEmpty())) studio.film();
        if (action(t("clip.folder"), x, w)) studio.game.openFolder(studio.clips());
        title(c, t("bench"), x, w);
        o.benchRadius = Math.round(slider(c, "bench", t("bench.radius"), x, w, o.benchRadius, 0, 32, 10, null));
        if (room() && ui.button(t(studio.game.benching() ? "bench.wait" : "bench.send"), x, y - ROW, w - 4, 16, Ui.Look.CLOTH, false, done == null && !studio.game.benching() && !studio.scene.figures.isEmpty())) studio.bench();
        if (action(t("bench.folder"), x, w)) studio.game.openFolder(studio.benches());
        title(c, t("batch"), x, w);
        o.views = toggle(c, t("batch.views", studio.scene.shots.size()), x, w, o.views);
        o.hours = field("hours", o.hours, t("batch.hours"), x, w);
        o.fovs = field("fovs", o.fovs, t("batch.fovs"), x, w);
        title(c, t("looks"), x, w);
        look(c, PhotoSettings.PLAIN, x, w);
        for (String pack : studio.game.shaders()) look(c, pack, x, w);
        title(c, t("quality"), x, w);
        o.smooth = toggle(c, t("smooth"), x, w, o.smooth);
        o.settle = Math.round(slider(c, "settle", t("settle"), x, w, o.settle, 1, 200, 40, null));
    }

    private void look(Canvas c, String pack, int x, int w) {
        boolean on = studio.settings.looks.contains(pack), wanted = toggle(c, look(pack), x, w, on);
        if (wanted && !on) studio.settings.looks.add(pack);
        if (!wanted && on) studio.settings.looks.remove(pack);
    }

    private void scenes(Canvas c, int x, int w) {
        if (room() && ui.button(t("capture"), x, y - ROW, w - 4, 16, Ui.Look.CLOTH, false, true)) studio.capture();
        label(c, t("capture.hint"), x, w);
        sceneName = field("scene", sceneName, t("name.folder"), x, w);
        if (action(t("scene.save"), x, w)) studio.saveScene(into("scenes", sceneName));
        if (action(t("scene.new"), x, w)) {
            studio.scene.figures.clear();
            studio.select(0);
        }
        title(c, t("scene.list"), x, w);
        for (String name : studio.list(folder(c, "scenes", x, w))) {
            if (!room()) continue;
            int ry = y - ROW;
            if (ui.button(name, x, ry, w - 64, 15, Ui.Look.PAPER, false, true)) {
                sceneName = name;
                studio.loadScene(into("scenes", name), false);
            }
            if (ui.button(t("scene.here"), x + w - 62, ry, 38, 15, Ui.Look.WOOD, false, true)) {
                sceneName = name;
                studio.loadScene(into("scenes", name), true);
            }
            if (ui.button("x", x + w - 22, ry, 18, 15, Ui.Look.WOOD, false, true)) studio.trash("scenes", into("scenes", name));
        }
        label(c, t("scene.hint"), x, w);
    }

    // Lignes

    /** Réserve une ligne. @return faux si elle est hors du panneau */
    private boolean room() {
        y += ROW;
        return y - ROW >= top && y - 1 <= bottom;
    }

    private void title(Canvas c, String s, int x, int w) {
        if (room()) Fair.centered(c, Fair.fit(c, s, w), x + w / 2 - 2, y - ROW + 5, Fair.YELLOW);
    }

    private void label(Canvas c, String s, int x, int w) {
        StringBuilder line = new StringBuilder();
        for (String word : (s + " \n").split(" ")) {
            if (word.equals("\n") || c.textWidth(line + word) > w - 8) {
                if (room()) Fair.outlined(c, line.toString().trim(), x + 2, y - ROW + 4, Fair.CREAM);
                y -= 6;
                line.setLength(0);
            }
            line.append(word).append(' ');
        }
        y += 6;
    }

    private boolean action(String s, int x, int w) {
        return room() && ui.button(s, x, y - ROW, w - 4, 15, Ui.Look.WOOD, false, true);
    }

    private String field(String id, String value, String hint, int x, int w) {
        return room() ? ui.field(id, value, hint, x, y - ROW, w - 4, false) : value;
    }

    private boolean toggle(Canvas c, String s, int x, int w, boolean on) {
        if (!room()) return on;
        int ry = y - ROW;
        Fair.paper(c, x, ry, w - 4, 15, ui.over(x, ry, w - 4, 15) ? 0xFFF6EACB : Fair.PAPER);
        c.fill(x + 4, ry + 3, x + 12, ry + 11, Fair.INK);
        c.fill(x + 5, ry + 4, x + 11, ry + 10, on ? Fair.PAPER_DONE : Fair.PAPER_DARK);
        c.text(Fair.fit(c, s, w - 24), x + 16, ry + 3, on ? Fair.PAPER_INK : Fair.PAPER_OFF);
        return ui.hit(x, ry, w - 4, 15) != on;
    }

    private int step(Canvas c, String title, String value, int x, int w) {
        if (title == null) {
            if (!room()) return 0;
            int ry = y - ROW;
            Fair.paper(c, x, ry, w - 4, 15, 0xFFFFE9A8);
            String v = Fair.fit(c, value, w - 34);
            c.text(v, x + (w - 4 - c.textWidth(v)) / 2, ry + 3, Fair.PAPER_VALUE);
            c.text("<", x + 5, ry + 3, Fair.PAPER_INK);
            c.text(">", x + w - 13, ry + 3, Fair.PAPER_INK);
            if (ui.hit(x, ry, (w - 4) / 2, 15)) return -1;
            return ui.hit(x + (w - 4) / 2, ry, (w - 4) / 2, 15) ? 1 : 0;
        }
        y += 2 * ROW + 1;
        int ry = y - 2 * ROW;
        return ry >= top && y - 1 <= bottom ? ui.stepper(title, value, x, ry, w - 4) : 0;
    }

    private void grid(Iterable<String> ids, java.util.function.UnaryOperator<String> name, int x, int w, Consumer<String> use, Consumer<String> remove) {
        int i = 0, half = (w - 6) / 2;
        boolean shown = false;
        for (String id : toList(ids)) {
            if (i % 2 == 0) shown = room();
            if (shown && ui.button(name.apply(id), x + i % 2 * (half + 2), y - ROW, half, 15, Ui.Look.PAPER, false, true)) {
                if (ui.rightClick && remove != null) remove.accept(id);
                else use.accept(id);
            }
            i++;
        }
    }

    private static List<String> toList(Iterable<String> ids) {
        List<String> all = new java.util.ArrayList<>();
        ids.forEach(all::add);
        return all;
    }

    private void grab(String id, float value) {
        held = id;
        heldX = ui.mouseX;
        heldValue = value;
    }

    /** Glisser pour régler, clic droit pour revenir à la valeur de départ, Maj pour régler finement. */
    private float slider(Canvas c, String id, String title, int x, int w, float value, float min, float max, float start, String shown) {
        if (!room()) return value;
        int ry = y - ROW, sw = w - 4;
        boolean mine = held.equals(id);
        Fair.paper(c, x, ry, sw, 15, mine || ui.over(x, ry, sw, 15) ? 0xFFF6EACB : Fair.PAPER);
        float at = (value - min) / (max - min), zero = (start - min) / (max - min);
        int a = x + 1 + Math.round((sw - 2) * clamp(Math.min(at, zero))), b = x + 1 + Math.round((sw - 2) * clamp(Math.max(at, zero)));
        c.fill(a, ry + 1, Math.max(a + 1, b), ry + 12, 0xFFE3B968);
        int cursor = x + 1 + Math.round((sw - 3) * clamp(at));
        c.fill(cursor, ry + 1, cursor + 2, ry + 14, Fair.CLOTH);
        String v = shown != null ? shown : String.valueOf(Math.round(value));
        c.text(Fair.fit(c, title, sw - 14 - c.textWidth(v)), x + 4, ry + 3, Fair.PAPER_INK);
        c.text(v, x + sw - 4 - c.textWidth(v), ry + 3, Fair.PAPER_VALUE);
        if (ui.hit(x, ry, sw, 15)) {
            if (ui.rightClick) return start;
            grab(id, value);
        }
        if (!held.equals(id)) return value;
        // Le geste avance depuis la dernière position : appuyer sur Maj en route ne fait pas sauter la valeur.
        heldValue += (ui.mouseX - heldX) * (max - min) / sw * (fine ? .1f : 1);
        heldValue = Math.max(min, Math.min(max, heldValue));
        heldX = ui.mouseX;
        return heldValue;
    }

    private static float clamp(float t) {
        return Math.max(0, Math.min(1, t));
    }

    private static float wrap(float degrees) {
        return (float) io.github.yanney.photostudio.math.Ease.wrap(degrees);
    }

    private static String number(float v) {
        return String.format(Locale.ROOT, Math.abs(v) < 10 ? "%.2f" : "%.1f", v);
    }

    private String t(String key, Object... args) {
        return studio.game.text("photostudio." + key, args);
    }
}
