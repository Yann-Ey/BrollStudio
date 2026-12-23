package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.model.BallState;
import io.github.yanney.photostudio.model.Crowd;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Layouts;
import io.github.yanney.photostudio.model.ItemText;
import io.github.yanney.photostudio.model.Stance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Tout ce qui se règle sur un personnage. Un Pokémon a les mêmes rubriques qu'un joueur ou qu'un mob. */
final class ActorTab {
    private static final String SHINE = "enchantment_glint_override";
    private static final String[] GEAR = {"main", "off", "feet", "legs", "chest", "head"};
    /** L'ordre où l'on s'habille, de la tête aux pieds, puis les mains. */
    private static final int[] SLOTS = {5, 4, 3, 2, 0, 1};
    private static final int CRACKS = 10, SLOT = 24;
    private static final float SMALLEST = .1f, BIGGEST = 16;

    private final Editor e;
    private final Studio studio;
    private final Kit k;
    private final FacePanel face;
    private final Crowd crowd = new Crowd();
    private String castName = "";
    /** Tirer sur la largeur change aussi la hauteur et l'épaisseur. */
    private boolean together = true;

    ActorTab(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.k = e.kit;
        face = new FacePanel(e);
    }

    void draw(Rows r) {
        Figure f = studio.figure();
        if (f == null) {
            r.text(e.t("choose"));
            int add = r.buttons(-1, new Sign[] {Sign.PERSON, Sign.PAW}, e.t("add.player"), e.t("kind.pokemon"));
            if (add == 0) studio.add(Figure.PLAYER);
            if (add == 1) e.picker.show(Figure.POKEMON, 0);
            add = r.buttons(-1, new Sign[] {Sign.CHICK, Sign.BOX}, e.t("kind.mob"), e.t("kind.entity"));
            if (add == 0) e.picker.show(Figure.MOB, 0);
            if (add == 1) e.picker.show(Figure.BLOCK, 0);
            if (r.button(Sign.COMPARE, e.t("layout.pick"))) e.picker.show(Layouts.KIND, 0);
            if (r.button(Sign.CAMERA, e.t("capture"))) studio.capture();
            r.text(e.t("capture.hint"));
            return;
        }
        int many = studio.chosen().size();
        r.title(many > 1 ? e.t("chosen", many) : studio.name(f));
        if (f.isAttack()) {
            attack(r, f);
            return;
        }
        if (r.section(Sign.PERSON, "part.who", true, null)) who(r, f);
        if (f.isPlayer()) face.draw(r, f);
        if (f.isBody() && r.section(Sign.BAG, "gear", true, worn(f))) gear(r, f);
        if (r.section(Sign.AXES, "part.place", true, null)) place(r, f);
        if (r.section(Sign.WHEEL, "part.effects", false, null)) effects(r, f);
        if (r.section(Sign.TWO, "part.copies", false, null)) copies(r);
        keep(r, "part.keep");
    }

    private void keep(Rows r, String title) {
        if (r.section(Sign.DISK, title, false, null)) {
            castName = r.field("cast", null, castName, e.t("name"));
            if (r.button(Sign.DISK, e.t("cast.save"), !castName.isBlank())) studio.saveCast(castName);
        }
        r.done();
    }

    // Une attaque

    private void attack(Rows r, Figure f) {
        Game.Attack what = studio.game.attack(f);
        boolean effect = what != null && what.effect();
        if (r.section(effect ? Sign.STAR : Sign.SWORD, effect ? "part.effect" : "part.attack", true, null)) {
            if (chosen(r, e.t(effect ? "effect" : "attack"), f.role, studio.name(f), false) == 1) e.picker.show(effect ? Effects.KIND : Figure.ATTACK, f.id);
            if (effect) {
                fighter(r, "effect.on", f.from, List.of(0), id -> studio.link(f, id, 0));
                if (Effects.balls(f.subject())) colors(r, f);
            } else if (f.isImpact()) {
                // Un impact se voit surtout sur celui qui le reçoit : on le demande d'abord.
                fighter(r, "attack.on", f.to, List.of(0), id -> studio.link(f, f.from, id));
                fighter(r, "attack.by", f.from, List.of(0), id -> studio.link(f, id, f.to));
            } else {
                fighter(r, "attack.from", f.from, List.of(0), id -> studio.link(f, id, f.to));
                fighter(r, "attack.to", f.to, List.of(0, Figure.SPOT), id -> {
                    if (id == Figure.SPOT) studio.aimAtCamera(f);
                    else studio.link(f, f.from, id);
                });
            }
            if (f.to == Figure.SPOT) {
                if (r.button(Sign.CAMERA, e.t("attack.aim"))) studio.aimAtCamera(f);
                f.aimX = r.number("aimX", e.t("attack.spot") + " X", f.aimX, .1, 2);
                f.aimY = r.number("aimY", "Y", f.aimY, .1, 2);
                f.aimZ = r.number("aimZ", "Z", f.aimZ, .1, 2);
            } else if (f.to == 0 && !f.isImpact() && !effect) {
                f.reach = Math.max(.1f, r.slider("reach", e.t("attack.reach"), f.reach, .5f, 30, 6, .5, 1));
            }
            r.title(e.t("moment"));
            f.alive = r.check(e.t("attack.loop"), f.alive);
            if (!f.alive) {
                f.moment = Math.max(0, r.slider("moment", e.t("attack.moment"), f.moment, 0, what == null ? 5 : what.length(), 0, .05, 2));
                if (r.button(Sign.WHEEL, e.t("attack.strongest"), what != null)) studio.strongest(f);
            }
            f.seed += r.step(e.t("attack.seed"), String.valueOf(f.seed));
            f.count = Math.clamp(Math.round(r.slider("count", e.t("attack.amount"), f.density(), 1, Figure.DENSE, 1, 1, 0)), 1, Figure.DENSE);
            if (what != null && what.acts()) f.acted = r.check(e.t("attack.acted"), f.acted);
            if (what != null && what.hits() && !f.isImpact()) f.impact = r.check(e.t("attack.hits"), f.impact);
        }
        if (r.section(Sign.AXES, "part.place", true, null)) {
            if (studio.away(f) && r.button(Sign.BACK, e.t(effect ? "effect.home" : f.isImpact() ? "attack.home.target" : "attack.home"))) studio.home(f);
            r.title(e.t("position"));
            f.x = r.number("x", "X", f.x, .1, 2);
            f.y = r.number("y", "Y", f.y, .1, 2);
            f.z = r.number("z", "Z", f.z, .1, 2);
            // Avec une cible, sa direction est déjà donnée.
            if (f.to == 0 || f.isImpact() && f.from == 0) {
                f.yaw = r.slider("yaw", e.t("yaw"), Editor.wrap(f.yaw), -180, 180, 0, 5, 0);
                if (!f.isImpact() && !effect) f.leanForward = r.slider("leanF", e.t("attack.pitch"), f.leanForward, -90, 90, 0, 5, 0);
            }
            f.scale = size(r, "scale", e.t("scale"), f.scale);
        }
        if (r.section(Sign.WHEEL, "part.effects", false, null)) {
            f.opacity = r.percent("opacity", e.t("opacity"), f.opacity, 0, 1);
            r.color("tint", e.t("tint"), f.tint, 0xFFFFFF, c -> f.tint = c);
            f.hidden = r.check(e.t("hidden"), f.hidden);
            if (r.button(Sign.TWO, e.t("copy.one"))) studio.duplicate();
        }
        keep(r, effect ? "part.keep.effect" : "part.keep.attack");
    }

    /** Une sortie de Ball a les couleurs de cette Ball. En combat, elle lance aussi des étincelles. */
    private void colors(Rows r, Figure f) {
        ItemText text = new ItemText(f.subject());
        String ball = Figure.BALL + Effects.ball(text);
        if (chosen(r, e.t("effect.ball"), ball, studio.game.roleName(ball), false) == 1) e.picker.choose(Figure.BALL, b -> f.role = Figure.ATTACK + text.with(Effects.BALL, b));
        r.choice("style", e.t("effect.style"), Effects.style(text), Effects.STYLES, s -> e.t("effect.style." + s), null, s -> f.role = Figure.ATTACK + text.with(Effects.STYLE, s));
    }

    /** Le choix d'un personnage de la scène. @param others ce qu'on peut choisir d'autre : 0 pour personne, {@link Figure#SPOT} pour la caméra */
    private void fighter(Rows r, String key, int now, List<Integer> others, IntConsumer use) {
        List<String> all = new ArrayList<>(others.stream().map(String::valueOf).toList());
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (int id : others) names.put(String.valueOf(id), e.t(id == Figure.SPOT ? "attack.camera" : key + ".none"));
        for (Figure g : studio.scene.figures) {
            if (g.isAttack()) continue;
            String name = studio.name(g), one = name;
            for (int i = 2; names.containsValue(one); i++) one = name + " " + i;
            names.put(String.valueOf(g.id), one);
            all.add(String.valueOf(g.id));
        }
        r.choice(key, e.t(key), String.valueOf(now), all, id -> names.getOrDefault(id, names.get("0")), null, id -> use.accept(Integer.parseInt(id)));
    }

    /** Les attaques qu'un personnage lance, ou qu'il reçoit s'il n'y a pas de lanceur, et les effets autour de lui. */
    private void attacks(Rows r, Figure f) {
        for (Figure a : List.copyOf(studio.scene.figures)) {
            if (!a.isAttack() || studio.scene.anchor(a) != f) continue;
            Game.Attack what = studio.game.attack(a);
            int hit = r.item(what != null && what.effect() ? Sign.STAR : Sign.SWORD, studio.name(a), Sign.BIN, e.t("clear"));
            if (hit == 1) studio.select(a.id);
            if (hit == 2) studio.remove(a);
        }
        if (f.isBody() && r.button(Sign.SWORD, e.t("attack.throw"))) e.picker.show(Figure.ATTACK, 0);
        if (r.button(Sign.STAR, e.t("effect.add"))) e.picker.show(Effects.KIND, 0);
    }

    // Qui

    private void who(Rows r, Figure f) {
        int kind = f.isPlayer() ? 0 : f.isPokemon() ? 1 : f.isMob() ? 2 : 3;
        int to = r.buttons(kind, new Sign[] {Sign.PERSON, Sign.PAW, Sign.CHICK, Sign.BOX}, e.t("add.player"), e.t("kind.pokemon"), e.t("kind.mob"), e.t("kind.entity"));
        if (to == 0 && kind != 0) e.turn(f, Figure.PLAYER);
        if (to == 1) e.picker.show(Figure.POKEMON, f.id);
        if (to == 2) e.picker.show(Figure.MOB, f.id);
        if (to == 3) e.picker.show(Figure.BLOCK, f.id);
        if (f.isPlayer()) player(r, f);
        else if (f.kind().equals(Figure.SCREEN)) screen(r, f);
        else if (f.isBall()) ball(r, f);
        else other(r, f);
        for (Game.Trait trait : studio.game.traits(f)) {
            String key = "trait." + trait.name();
            r.choice(key, e.named("trait", trait.name()), trait.value(), trait.values(), v -> v.isEmpty() && studio.game.textOrNull("photostudio." + key + ".none") == null ? e.t("trait.none") : v.equals("true") ? e.t("trait.true") : e.named(key, v), null, v -> f.role = studio.game.withTrait(f.role, trait.name(), v));
        }
        if (f.isPokemon() || f.isMob()) coat(r, f);
        if (f.isMob()) f.baby = r.check(e.t("baby"), f.baby);
        if (f.kind().equals(Figure.BLOCK) || f.kind().equals(Figure.STRUCTURE)) f.cracks = Math.round(r.slider("cracks", e.t("cracks"), f.cracks, 0, CRACKS, 0, 1, 0));
        if (f.kind().equals(Figure.IMAGE)) f.facing = r.check(e.t("facing"), f.facing);
        if (f.kind().equals(Figure.PARTICLE)) {
            f.count = Math.clamp(Math.round(r.slider("count", e.t("count"), f.count, 1, Figure.MOST, 1, 1, 0)), 1, Figure.MOST);
            f.spread = Math.max(0, r.slider("spread", e.t("spread"), f.spread, 0, 8, 1, .1, 1));
        }
        if (studio.game.opens(f)) f.open = r.percent("open", e.t("open"), f.open, 0, 0);
        if (f.isBody()) {
            name(r, f);
            moment(r, f);
        }
        attacks(r, f);
    }

    /** Laquelle, ce qu'elle fait, et à quel instant. */
    private void ball(Rows r, Figure f) {
        if (chosen(r, e.t("effect.ball"), f.role, studio.name(f), false) == 1) e.picker.show(Figure.BALL, f.id);
        BallState now = BallState.of(f.stance);
        r.choice("stance", e.t("ball.state"), now.id, BallState.IDS, id -> e.named("ball", id), null, id -> {
            f.stance = id;
            f.moment = BallState.of(id).best;
        });
        if (now.length == 0) return;
        f.alive = r.check(e.t("attack.loop"), f.alive);
        if (!f.alive) f.moment = Math.max(0, r.slider("moment", e.t("attack.moment"), f.moment, 0, now.length, now.best, .05, 2));
    }

    private void player(Rows r, Figure f) {
        String subject = f.subject();
        int cut = subject.indexOf("skin=");
        String pseudo = (cut < 0 ? subject : subject.substring(0, cut)).trim(), skin = cut < 0 ? "" : subject.substring(cut + 5).trim();
        String typed = r.field("pseudo", e.t("pseudo"), pseudo, e.t("pseudo.hint"));
        if (!typed.equals(pseudo)) f.role = Editor.costume(typed, skin);
        int hit = chosen(r, e.t("skin"), f.role, skin.isEmpty() ? e.t("skin.pseudo") : skin, !skin.isEmpty());
        if (hit == 1) e.picker.choose(Picker.SKIN, s -> f.role = Editor.costume(typed, s));
        if (hit == 2) f.role = Editor.costume(typed, "");
    }

    /** La cape et les ailes : un joueur, un Pokémon ou un mob les portent de la même façon. */
    private void back(Rows r, Figure f) {
        // Seul le compte d'un joueur peut avoir sa propre cape.
        List<String> capes = new ArrayList<>(f.isPlayer() ? List.of("", Figure.NO_CAPE) : List.of(""));
        capes.addAll(studio.game.files("capes"));
        r.choice("cape", e.t("cape"), f.cape, capes, c -> c.isEmpty() ? e.t(f.isPlayer() ? "cape.own" : "cape.none") : c.equals(Figure.NO_CAPE) ? e.t("cape.none") : c.replaceFirst("\\.[^.]*$", ""), null, c -> f.cape = c);
        if (r.button(Sign.FOLDER, e.t("cape.folder"))) studio.game.openFolder(studio.folder.resolve("capes"));
        if (f.gear[4].contains("elytra")) {
            f.wings = r.percent("wings", e.t("wings"), f.wings, 0, 0);
        } else if (!f.cape.equals(Figure.NO_CAPE) && (f.isPlayer() || !f.cape.isEmpty())) {
            f.capeLift = r.percent("cape.lift", e.t("cape.lift"), f.capeLift, 0, 0);
            f.capeSway = r.percent("cape.sway", e.t("cape.sway"), f.capeSway, -1, 0);
        }
    }

    /** Une image, un nom et une corbeille. @return 1 pour changer, 2 pour enlever */
    private int chosen(Rows r, String label, String role, String name, boolean removable) {
        int ry = r.line(20, label);
        if (ry == Integer.MIN_VALUE) return 0;
        int x = r.x + r.names, w = r.w - r.names - (removable ? 18 : 0);
        boolean hover = k.over(x, ry, w, 18);
        k.c.fill(x, ry, x + w, ry + 18, hover ? Kit.HOVER : Kit.LIFT);
        studio.game.icon(role, x + 1, ry + 1, 16);
        k.c.text(k.fit(name, w - 24), x + 21, ry + 5, Kit.TEXT);
        if (removable && k.icon(Sign.BIN, e.t("clear"), x + w + 1, ry, 17, 18, false, true)) return 2;
        return k.hit(x, ry, w, 18) ? 1 : 0;
    }

    private void screen(Rows r, Figure f) {
        int shots = studio.scene.shots.size(), now = f.watches();
        r.text(e.t(shots == 0 ? "screen.none" : "screen.hint"));
        if (shots == 0) return;
        int step = r.step(null, now < 1 || now > shots ? "?" : studio.shotName(now - 1));
        if (step != 0) f.role = Figure.SCREEN + (Math.floorMod(now - 1 + step, shots) + 1);
    }

    private void other(Rows r, Figure f) {
        String kind = f.kind();
        if (chosen(r, e.t("kind." + kind.substring(0, kind.length() - 1)), f.role, studio.name(f), false) == 1) e.picker.show(kind, f.id);
        String before = first(f);
        f.role = kind + r.field("role", e.t("role"), f.subject(), e.t(f.isPokemon() ? "species.hint" : "mob.hint"));
        if (k.focused("role")) suggest(r, studio.game.suggestRole(f.role), s -> f.role = kind + s);
        // Une forme ou une couleur ne change pas de personnage, un autre nom si.
        if (!first(f).equals(before)) studio.refill(f);
        if (!f.isPokemon()) return;
        String[] words = f.subject().trim().split(" +");
        boolean shiny = List.of(words).contains("shiny"), wanted = r.check(e.t("shiny"), shiny);
        if (wanted && !shiny) f.role = f.role.trim() + " shiny";
        if (!wanted && shiny) f.role = kind + String.join(" ", java.util.Arrays.stream(words).filter(s -> !s.equals("shiny")).toList());
    }

    private static String first(Figure f) {
        return f.subject().trim().split(" +", 2)[0];
    }

    /** Une image du joueur à la place de celle du jeu, comme le skin d'un joueur. */
    private void coat(Rows r, Figure f) {
        List<String> all = new ArrayList<>(studio.game.files("textures"));
        all.addFirst("");
        r.choice("coat", e.t("skin"), f.coat, all, c -> c.isEmpty() ? e.t("coat.own") : c.replaceFirst("\\.[^.]*$", ""), null, c -> f.coat = c);
        int hit = r.buttons(-1, new Sign[] {Sign.DISK, Sign.FOLDER}, e.t("coat.copy"), e.t("folder.open"));
        if (hit == 0) studio.game.copyTexture(f);
        if (hit == 1) studio.game.openFolder(studio.folder.resolve("textures"));
    }

    private void suggest(Rows r, List<String> found, Consumer<String> use) {
        for (String s : found) if (r.button(null, s)) use.accept(s);
    }

    /** Le nom au-dessus de la tête : son texte, l'œil qui le montre, sa couleur. */
    private void name(Rows r, Figure f) {
        int ry = r.line(Rows.STEP, e.t("tag"));
        if (ry == Integer.MIN_VALUE) return;
        int x = r.x + r.names, w = r.w - r.names - 40;
        String was = f.tag;
        f.tag = k.field("tag", f.tag, studio.name(f), x, ry, w, Rows.TALL);
        // Écrire un nom, c'est vouloir le voir.
        if (!f.tag.equals(was) && !f.tag.isEmpty()) f.named = true;
        if (k.icon(f.named ? Sign.EYE : Sign.SHUT, e.t("named"), x + w + 2, ry, 18, Rows.TALL, f.named, true)) f.named = !f.named;
        r.swatch("tag.color", f.tagColor, x + w + 22, ry, 18, c -> f.tagColor = c);
    }

    /** L'attitude, l'attaque et l'instant où tout s'arrête. */
    private void moment(Rows r, Figure f) {
        List<String> stances = studio.game.stances(f);
        if (stances.size() > 1) r.choice("stance", e.t("stance"), stances.contains(f.stance) ? f.stance : stances.getFirst(), stances, this::stance, "stance:", s -> f.stance = s);
        List<String> actions = studio.game.actions(f);
        if (!actions.isEmpty()) r.choice("action", e.t("action"), actions.contains(f.action) ? f.action : actions.getFirst(), actions, this::action, "action:", s -> f.action = s);
        f.alive = r.check(e.t("alive"), f.alive);
        if (!f.alive) f.moment = Math.max(0, r.slider("moment", e.t("moment"), f.moment, 0, 10, 0, .05, 2));
        f.stride = r.percent("stride", e.t("stride"), f.stride, 0, 0);
    }

    private String action(String id) {
        String known = studio.game.textOrNull("photostudio.action." + (id.isEmpty() ? "none" : id));
        return known != null ? known : id.replace('_', ' ');
    }

    private String stance(String id) {
        String pose = Stance.pose(id);
        if (pose != null) return studio.game.poseName(pose);
        return e.named("stance", id.toLowerCase(Locale.ROOT));
    }

    // Équipement

    private static String worn(Figure f) {
        long n = java.util.Arrays.stream(f.gear).filter(g -> !g.isBlank()).count();
        return n == 0 ? null : n + "/" + Figure.GEAR;
    }

    private void gear(Rows r, Figure f) {
        int ry = r.line(SLOT + 12, null), n = SLOTS.length;
        if (ry != Integer.MIN_VALUE) for (int i = 0; i < n; i++) {
            int slot = SLOTS[i], x = r.x + r.w * i / n + (r.w / n - SLOT) / 2;
            String id = "gear" + slot;
            boolean hover = k.over(x, ry, SLOT, SLOT), open = k.renew(id, p -> item(p, f, slot));
            k.c.fill(x, ry, x + SLOT, ry + SLOT, open ? k.accent : hover ? Kit.DIM : Kit.EDGE);
            k.c.fill(x + 1, ry + 1, x + SLOT - 1, ry + SLOT - 1, Kit.WELL);
            if (f.gear[slot].isBlank()) (slot == 0 ? Sign.SWORD : Sign.PLUS).in(k.c, x, ry, SLOT, SLOT, Kit.EDGE);
            else studio.game.icon(Figure.ITEM + f.gear[slot], x + 4, ry + 4, 16);
            String label = e.t("gear." + GEAR[slot]);
            k.centered(k.fit(e.t("slot." + slot), r.w / n), x + SLOT / 2, ry + SLOT + 2, Kit.DIM);
            if (hover) k.tip(f.gear[slot].isBlank() ? label : label + " : " + studio.game.roleName(Figure.ITEM + f.gear[slot].replaceFirst("\\[.*", "")));
            if (!k.hit(x, ry, SLOT, SLOT)) continue;
            if (k.rightClick && !f.gear[slot].isBlank()) k.open(id, x, ry + SLOT + 2, 190, 24 + Rows.STEP * (3 + studio.game.gearTraits(f.gear[slot]).size()), ry, p -> item(p, f, slot));
            else e.picker.choose(Figure.ITEM, s -> studio.game.suits(s, slot), s -> f.gear[slot] = s);
        }
        r.text(e.t("gear.hint"));
        // Sans corps humain, c'est au joueur de dire quel membre porte quoi.
        if (!studio.game.human(f)) {
            List<String> bones = new ArrayList<>(studio.game.parts(f).stream().map(Game.Part::key).toList());
            bones.addFirst("");
            for (int slot : SLOTS) {
                if (f.gear[slot].isBlank()) continue;
                r.choice("hook" + slot, e.t("gear." + GEAR[slot]), f.hooks[slot], bones, b -> b.isEmpty() ? e.t("hook.own") : e.poses.bone(f, b), null, b -> f.hooks[slot] = b);
            }
        }
        if (r.button(Sign.FOLDER, e.t("items.folder"))) studio.game.openFolder(studio.folder.resolve("objets"));
        back(r, f);
        f.using = r.check(e.t(f.isMob() ? "attacking" : "using"), f.using);
        if (f.using && (f.gear[0].contains("bow") || f.gear[1].contains("bow"))) f.draw = r.percent("draw", e.t("draw"), f.draw, 0, 1);
    }

    /** Le clic droit sur un objet porté. */
    private void item(Kit.Popup p, Figure f, int slot) {
        Rows r = e.rows(p.x + 5, p.y + 4, p.w - 10);
        f.gear[slot] = r.field("gear.text" + slot, null, f.gear[slot], e.t("gear." + GEAR[slot]));
        if (f.gear[slot].isBlank()) return;
        ItemText item = new ItemText(f.gear[slot]);
        boolean shine = item.get(SHINE).equals("true"), wanted = r.check(e.t("enchanted"), shine);
        if (wanted != shine) f.gear[slot] = item.with(SHINE, wanted ? "true" : "").toString();
        for (Game.Trait trait : studio.game.gearTraits(f.gear[slot])) {
            int step = r.step(e.t("gear." + trait.name()), trait.value().isEmpty() ? e.t("gear.none") : studio.game.gearValue(trait.name(), trait.value()));
            if (step != 0) f.gear[slot] = studio.game.withGear(f.gear[slot], trait.name(), trait.values().get(Math.floorMod(trait.values().indexOf(trait.value()) + step, trait.values().size())));
        }
        if (r.button(Sign.BIN, e.t("clear"))) {
            f.gear[slot] = "";
            k.shut();
        }
    }

    // Transformation

    private void place(Rows r, Figure f) {
        r.title(e.t("position"));
        f.x = r.number("x", "X", f.x, .1, 2);
        f.y = r.number("y", "Y", f.y, .1, 2);
        f.z = r.number("z", "Z", f.z, .1, 2);
        if (r.button(Sign.DOWN, e.t("ground"))) studio.chosen().forEach(studio.game::toGround);
        r.title(e.t("rotation"));
        f.yaw = r.slider("yaw", e.t("yaw"), Editor.wrap(f.yaw), -180, 180, 0, 5, 0);
        f.leanForward = r.slider("leanF", e.t("lean.forward"), f.leanForward, -180, 180, 0, 5, 0);
        f.leanSide = r.slider("leanS", e.t("lean.side"), f.leanSide, -180, 180, 0, 5, 0);
        if (f.isBody()) {
            f.headYaw = r.slider("headYaw", e.t("head.yaw"), f.headYaw, -90, 90, 0, 5, 0);
            f.headPitch = r.slider("headPitch", e.t("head.pitch"), f.headPitch, -90, 90, 0, 5, 0);
        }
        int look = f.isBody() ? r.buttons(-1, e.t("face"), e.t("face.head")) : r.buttons(-1, e.t("face"));
        if (look >= 0) studio.game.lookAtCamera(f, look == 1);
        if (studio.chosen().size() > 1) {
            int each = r.buttons(-1, e.t("face.each"), e.t("face.each.head"));
            if (each >= 0) studio.face(each == 1);
        }
        if (r.button(Sign.TURN, e.t("flip"))) f.yaw += 180;
        r.title(e.t("scale"));
        f.scale = size(r, "scale", e.t("scale"), f.scale);
        boolean keep = r.check(e.t("room"), f.room != null);
        if (keep != (f.room != null)) studio.keepRoom(f, keep);
        together = r.check(e.t("together"), together);
        float wide = size(r, "wide", e.t("limb.sx"), f.wide), tall = size(r, "tall", e.t("height"), f.tall), deep = size(r, "deep", e.t("limb.sz"), f.deep);
        if (together) {
            // Une proportion changée entraîne les deux autres.
            float by = wide != f.wide ? wide / f.wide : tall != f.tall ? tall / f.tall : deep / f.deep;
            if (by != 1) {
                f.wide *= by;
                f.tall *= by;
                f.deep *= by;
            }
        } else {
            f.wide = wide;
            f.tall = tall;
            f.deep = deep;
        }
    }

    private static float size(Rows r, String id, String name, float value) {
        return Math.clamp(r.slider(id, name, value, SMALLEST, BIGGEST, 1, .1, 2, true), .01f, 100f);
    }

    // Effets

    private void effects(Rows r, Figure f) {
        f.opacity = r.percent("opacity", e.t("opacity"), f.opacity, 0, 1);
        r.color("tint", e.t("tint"), f.tint, 0xFFFFFF, c -> f.tint = c);
        boolean glows = r.check(e.t("glow"), f.glow != 0);
        if (glows != (f.glow != 0)) f.glow = glows ? Figure.LIT | 0xFFFFFF : 0;
        if (glows) r.color("glow", e.t("glow.color"), f.glow & 0xFFFFFF, 0xFFFFFF, c -> f.glow = Figure.LIT | c);
        f.bright = r.check(e.t("bright"), f.bright);
        if (f.isBody()) {
            f.hurt = r.check(e.t("hurt"), f.hurt);
            // Le jeu ne montre pas les deux à la fois : le rouge passe devant.
            if (!f.hurt) f.flash = r.percent("flash", e.t("flash"), f.flash, 0, 0);
        }
        if (!f.isProp()) {
            f.burning = r.check(e.t("burning"), f.burning);
            if (f.burning && !f.alive) f.fire = Math.floorMod(Math.round(r.slider("fire", e.t("fire"), f.fire, 0, 31, 0, 1, 0)), 32);
            f.shadeless = !r.check(e.t("shadow"), !f.shadeless);
        }
        f.falls = r.check(e.t("falls"), f.falls);
        f.hidden = r.check(e.t("hidden"), f.hidden);
    }

    // Copies

    private void copies(Rows r) {
        if (r.button(Sign.TWO, e.t("copy.one"))) studio.duplicate();
        boolean live = studio.crowding();
        r.text(e.t(live ? "crowd.live" : "crowd.hint"));
        Crowd.Shape[] shapes = Crowd.Shape.values();
        String[] names = java.util.Arrays.stream(shapes).map(s -> e.t("crowd." + s.name().toLowerCase(Locale.ROOT))).toArray(String[]::new);
        int shape = r.buttons(crowd.shape.ordinal(), names);
        if (shape >= 0) crowd.shape = shapes[shape];
        crowd.count = Math.clamp(Math.round(r.slider("crowd.count", e.t("count"), crowd.count, 2, Crowd.MOST, 5, 1, 0)), 2, Crowd.MOST);
        crowd.gap = Math.clamp(r.slider("crowd.gap", e.t("crowd.gap"), crowd.gap, .4f, 8, 1.5f, .1, 1), .1f, 64f);
        if (crowd.shape == Crowd.Shape.SQUARE) crowd.wide = Math.clamp(Math.round(r.slider("crowd.wide", e.t("crowd.wide"), crowd.wide, 0, 50, 0, 1, 0)), 0, Crowd.MOST);
        if (crowd.shape == Crowd.Shape.CIRCLE) {
            crowd.arc = Math.clamp(r.slider("crowd.arc", e.t("crowd.arc"), crowd.arc, 20, 360, 360, 5, 0), 1f, 360f);
            crowd.inward = r.check(e.t("crowd.inward"), crowd.inward);
        }
        r.title(e.t("crowd.each"));
        models(r);
        crowd.mess = r.percent("crowd.mess", e.t("crowd.mess"), crowd.mess, 0, 0);
        crowd.sizes = r.percent("crowd.sizes", e.t("crowd.sizes"), crowd.sizes, 0, 0);
        crowd.camera = r.check(e.t("crowd.camera"), crowd.camera);
        if (!crowd.camera) crowd.turn = r.slider("crowd.turn", e.t("crowd.turn"), crowd.turn, 0, 180, 0, 5, 0);
        crowd.heads = r.slider("crowd.heads", e.t("crowd.heads"), crowd.heads, 0, 90, 0, 5, 0);
        crowd.skins = r.check(e.t("crowd.skins"), crowd.skins);
        crowd.poses = r.check(e.t("crowd.poses"), crowd.poses);
        crowd.seed = Math.max(1, crowd.seed + r.step(e.t("crowd.seed"), String.valueOf(crowd.seed)));
        r.title(e.t("crowd.where"));
        crowd.ground = r.check(e.t("crowd.ground"), crowd.ground);
        crowd.walls = r.check(e.t("crowd.walls"), crowd.walls);
        crowd.only = blocks(r, "only", crowd.only);
        crowd.never = blocks(r, "never", crowd.never);
        if (live && studio.crowding()) {
            studio.adjust(crowd);
            int hit = r.buttons(-1, e.t("crowd.new"), e.t("crowd.remove"));
            if (hit == 0) studio.crowd(crowd);
            if (hit == 1) studio.clearCrowd();
        } else if (r.strong(e.t("crowd.make", crowd.count - 1), true)) {
            studio.crowd(crowd);
        }
    }

    /** Une part pour chaque modèle, quand on en mélange plusieurs. */
    private void models(Rows r) {
        List<Figure> from = studio.crowdModels();
        if (from.size() < 2 || from.size() > 12) return;
        for (Figure f : from) crowd.share(f.id, Math.max(0, r.slider("share" + f.id, studio.name(f), crowd.share(f.id), 0, 4, 1, .1, 1)));
    }

    private String blocks(Rows r, String id, String value) {
        String text = r.field("crowd." + id, e.t("crowd." + id), value, "grass_block");
        if (!k.focused("crowd." + id)) return text;
        int cut = text.lastIndexOf(',') + 1;
        String[] chosen = {text};
        suggest(r, studio.game.suggestRole(Figure.BLOCK + text.substring(cut).trim()), s -> chosen[0] = text.substring(0, cut) + s);
        return chosen[0];
    }
}
