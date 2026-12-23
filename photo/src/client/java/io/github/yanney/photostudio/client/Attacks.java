package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Strike;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Les attaques de la scène : qui joue quoi, et leurs particules à l'instant choisi. */
final class Attacks {
    /** Le temps qu'une image de l'écran leur laisse, en nanosecondes : le menu doit rester fluide. */
    private static final long BUDGET = 8_000_000;
    /** Une attaque dure quelques secondes : au-delà, elle ne finit jamais. */
    private static final int LONGEST = 20 * 30;

    /** L'attaque qu'on rejoue en ce moment : toutes les particules qui naissent sont à elle. */
    private static Blast running;
    /** Le hasard à utiliser à la place de celui du jeu, ou {@code null}. */
    static Random dice;

    /** Où en est une attaque. */
    private static final class Run {
        List<Object> key = List.of();
        /** Celle qu'on montre, et celle qui la remplacera une fois arrivée au bon instant. */
        Blast shown, next;
        List<Sparks.Quad> quads = List.of();
        /** Ce qui a été relevé dans {@link #quads}. */
        Blast seen;
        int seenTick;
        float seenPartial;
        Sparks.Eye eye;
        List<Object> look = List.of();
    }

    private final Stage stage;
    final Arsenal arsenal = new Arsenal();
    private final Map<Integer, Run> runs = new HashMap<>();
    private final Map<Integer, Cast.Act> acts = new HashMap<>();
    /** Combien de temps dure vraiment chacune, dès qu'on l'a jouée jusqu'au bout. */
    private final Map<String, Float> ends = new HashMap<>();

    Attacks(Stage stage) {
        this.stage = stage;
    }

    void clear() {
        runs.clear();
        acts.clear();
        ends.clear();
        arsenal.clear();
    }

    // Ce que les mixins demandent

    /** @return vrai si cette particule appartient à une attaque du studio : le jeu ne doit pas la voir */
    static boolean caught(Particle p) {
        if (running == null) return false;
        running.born(p);
        return true;
    }

    /** Vrai pendant qu'on rejoue une attaque, bien plus vite qu'en vrai : ni bruit, ni limite de distance. */
    static boolean replaying() {
        return running != null;
    }

    // Le déroulé

    Strike strike(Figure a) {
        Figure from = a.from > 0 ? stage.studio.scene.find(a.from) : null;
        return arsenal.strike(a.subject(), from != null && stage.cast.entity(from) instanceof PokemonEntity p ? p.getPokemon().getSpecies().getResourceIdentifier().getPath() : "");
    }

    float length(Figure a) {
        Strike s = strike(a);
        return s == null ? 0 : ends.getOrDefault(a.role, s.length);
    }

    /** L'instant montré, en secondes. Une attaque « en boucle » avance toute seule, sauf sur une photo. */
    private float now(Figure a) {
        float length = a.alive && stage.shooting() == null ? length(a) : 0;
        return length <= 0 ? a.moment : System.currentTimeMillis() % (long) (length * 1000) / 1000f;
    }

    /** Avant d'habiller les personnages : l'animation de ceux qui lancent une attaque ou la reçoivent. */
    void choose(PhotoScene s) {
        acts.clear();
        for (boolean onTarget : new boolean[] {true, false}) for (Figure a : s.figures) {
            if (!a.isAttack() || a.hidden || !a.acted || onTarget && !a.impact) continue;
            Strike strike = strike(a);
            Cast.Act act = strike == null ? null : Cast.Act.of(strike, onTarget, now(a));
            if (act != null) acts.put(onTarget ? a.to : a.from, act);
        }
    }

    /** Ce qu'un personnage joue à cause d'une attaque, ou {@code null}. */
    Cast.Act act(Figure f) {
        return acts.get(f.id);
    }

    /** Une fois les personnages habillés : amène chaque attaque à son instant. */
    void play(PhotoScene s) {
        runs.keySet().removeIf(id -> s.find(id) == null);
        boolean photo = stage.shooting() != null;
        long until = System.nanoTime() + BUDGET;
        for (Figure a : s.figures) {
            if (!a.isAttack() || a.hidden && !photo) continue;
            Strike strike = strike(a);
            if (strike == null) {
                runs.remove(a.id);
                continue;
            }
            Run r = runs.computeIfAbsent(a.id, k -> new Run());
            List<Object> key = key(a, s);
            int wanted = (int) (now(a) * 20);
            if (r.next == null || !key.equals(r.key) || r.next.tick > wanted) {
                // Le passé ne se rejoue pas à l'envers : on recommence, en gardant l'ancienne image en attendant.
                r.key = key;
                r.next = blast(a, strike, s);
            }
            while (r.next.tick < wanted && !r.next.over() && (photo || System.nanoTime() < until)) advance(r.next);
            settle(a, s);
            if (r.next.tick >= wanted || r.next.over() || r.shown == null) r.shown = r.next;
            if (r.next.over() && r.next.tick > 0) ends.putIfAbsent(a.role, r.next.tick / 20f);
        }
    }

    /** Un pas de plus. Tout ce qui naît pendant ce temps est à elle. */
    private static void advance(Blast b) {
        running = b;
        dice = b.dice;
        try {
            b.step();
        } finally {
            running = null;
            dice = null;
        }
    }

    /** Chacun reprend la pose de l'instant montré : on vient de le faire bouger pour suivre ses membres. */
    private void settle(Figure a, PhotoScene s) {
        for (int id : new int[] {a.from, a.to}) {
            Figure f = id > 0 ? s.find(id) : null;
            if (f != null) stage.cast.play(f, act(f));
        }
    }

    private Blast blast(Figure a, Strike strike, PhotoScene s) {
        Figure from = a.from > 0 ? s.find(a.from) : null, to = a.to > 0 ? s.find(a.to) : null, held = s.anchor(a);
        Vec3 here = new Vec3(a.x, a.y, a.z), source = from == null || from == held ? here : place(from), goal;
        if (to != null) goal = to == held ? here : place(to);
        else if (a.to == Figure.SPOT) goal = new Vec3(a.aimX, a.aimY - .99, a.aimZ);
        else if (a.isImpact()) goal = here;
        else goal = source.add(Vec3.directionFromRotation(a.leanForward, a.yaw).scale(a.reach));
        // Seule, elle grandira tout entière au moment du dessin, mais sa cible ne doit pas s'éloigner.
        if (held == null) goal = source.add(goal.subtract(source).scale(1 / a.scale));
        boolean apart = source.subtract(goal).horizontalDistanceSqr() > 1e-4;
        float heading = apart ? heading(source, goal) : a.yaw;
        // Un coup reçu sans personne en face vient de devant.
        Fighter launcher = new Fighter(stage, from, source, heading, a.acted ? strike : null, false);
        Fighter target = new Fighter(stage, to, goal, apart ? heading(goal, source) : a.isImpact() ? a.yaw : a.yaw + 180, a.acted && a.impact ? strike : null, true);
        return new Blast(strike, launcher, target, a.impact, a.density(), a.seed);
    }

    private static Vec3 place(Figure f) {
        return new Vec3(f.x, f.y, f.z);
    }

    private static float heading(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
    }

    /** Tout ce qui change les particules : tant que rien ne bouge, on ne les recalcule pas. */
    private List<Object> key(Figure a, PhotoScene s) {
        List<Object> key = new ArrayList<>(Arrays.asList(a.role, a.seed, a.from, a.to, a.x, a.y, a.z, a.yaw, a.leanForward, a.reach, a.aimX, a.aimY, a.aimZ, a.acted, a.impact, a.density(), s.anchor(a) == null ? a.scale : 0));
        for (int id : new int[] {a.from, a.to}) {
            Figure f = id > 0 ? s.find(id) : null;
            Entity e = f == null ? null : stage.cast.entity(f);
            if (e == null) continue;
            key.addAll(Arrays.asList(System.identityHashCode(e), f.x, f.y, f.z, f.yaw, f.headYaw, f.headPitch, f.leanForward, f.leanSide, f.scale, f.wide, f.tall, f.deep, f.stance, f.baby, f.limbs.hashCode()));
            if (acts.get(id) == null) key.addAll(Arrays.asList(f.action, f.alive ? 0 : f.moment));
        }
        return key;
    }

    /** La joue en entier d'un coup. @return l'instant où elle remplit le plus l'image, ou le plus parlant d'un effet du studio */
    float strongest(Figure a) {
        Strike strike = strike(a);
        if (strike == null) return 0;
        Blast b = blast(a, strike, stage.studio.scene);
        Sparks.Eye eye = new Sparks.Eye(stage.view);
        List<Double> weights = new ArrayList<>();
        while (!b.over() && b.tick < LONGEST) {
            advance(b);
            weights.add(Sparks.weight(Sparks.of(b, eye, 0)));
        }
        settle(a, stage.studio.scene);
        ends.put(a.role, b.tick / 20f);
        float known = Effects.best(a.subject());
        if (known > 0) return known;
        int best = 0;
        double most = -1;
        for (int i = 0; i < weights.size(); i++) {
            // Un éclair d'un seul pas ne doit pas l'emporter sur une grande flamme qui dure.
            double around = weights.get(i) * 2 + (i > 0 ? weights.get(i - 1) : 0) + (i + 1 < weights.size() ? weights.get(i + 1) : 0);
            if (around <= most) continue;
            most = around;
            best = i;
        }
        return best / 20f;
    }

    // Le dessin

    /** Celles qu'on voit en ce moment, dans la vue de {@link Stage#view}. */
    private List<Sparks.Quad> quads(Figure a, Sparks.Eye eye) {
        Run r = runs.get(a.id);
        if (r == null || r.shown == null) return List.of();
        float partial = Math.clamp(now(a) * 20 - r.shown.tick, 0, 1);
        List<Object> look = Arrays.asList(a.scale, a.tint, a.opacity, a.x, a.y, a.z);
        if (r.seen == r.shown && r.seenTick == r.shown.tick && r.seenPartial == partial && eye.same(r.eye) && look.equals(r.look)) return r.quads;
        r.seen = r.shown;
        r.seenTick = r.shown.tick;
        r.seenPartial = partial;
        r.eye = eye;
        r.look = look;
        r.quads = Sparks.of(r.shown, eye, partial);
        Vector3f base = new Vector3f((float) (a.x - eye.getPosition().x), (float) (a.y - eye.getPosition().y), (float) (a.z - eye.getPosition().z));
        // Entre deux personnages, elle garde sa longueur : seules ses particules grossissent.
        Sparks.grow(r.quads, stage.studio.scene.anchor(a) == null ? base : null, a.scale);
        Sparks.dye(r.quads, a.tint, a.opacity);
        return r.quads;
    }

    /** @param alone sur du vide, pour un détourage */
    void draw(List<Figure> who, boolean alone) {
        Sparks.Eye eye = new Sparks.Eye(stage.view);
        List<Sparks.Quad> all = new ArrayList<>();
        for (Figure a : who) if (a.isAttack()) all.addAll(quads(a, eye));
        if (all.isEmpty()) return;
        var light = Minecraft.getInstance().gameRenderer.lightTexture();
        light.turnOnLightLayer();
        RenderSystem.enableDepthTest();
        Sparks.draw(all, alone);
        RenderSystem.disableBlend();
        light.turnOffLightLayer();
    }

    /** La place que prennent ses particules dans le monde, ou {@code null} si on n'en voit aucune. */
    AABB box(Figure a) {
        Sparks.Eye eye = new Sparks.Eye(stage.view);
        AABB box = Sparks.bounds(quads(a, eye));
        return box == null ? null : box.move(eye.getPosition());
    }
}
