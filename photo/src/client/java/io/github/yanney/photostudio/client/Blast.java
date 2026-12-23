package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.molang.MoLangFunctions;
import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.ClientMoLangFunctions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.bedrockk.molang.runtime.MoLangRuntime;
import io.github.yanney.photostudio.model.Strike;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Une attaque rejouée pas à pas, un vingtième de seconde à la fois, exactement comme le jeu le fait en combat. */
final class Blast {
    /** Un effet abîmé pourrait en faire naître sans fin. */
    private static final int MOST = 8000;
    /** Ce qui a déjà été écrit dans le journal du jeu. */
    private static final Set<String> BROKEN = new HashSet<>();

    private final Strike strike;
    private final Fighter launcher, target;
    private final boolean impact, launcherMoves, targetMoves;
    private final int last, count;
    final long seed;
    final List<Particle> living = new ArrayList<>();
    /** Celles qui viennent d'apparaître : le jeu ne les fait vivre qu'au pas suivant. */
    private final List<Particle> newborn = new ArrayList<>();
    final Random dice;
    /** Le dernier pas joué. Le pas 0 est le tout début de l'attaque. */
    int tick = -1;

    /** @param impact montre aussi ce qui part de la cible @param count combien de fois partent les mêmes particules, chacune à son hasard */
    Blast(Strike strike, Fighter launcher, Fighter target, boolean impact, int count, long seed) {
        this.strike = strike;
        this.launcher = launcher;
        this.target = target;
        this.impact = impact;
        this.count = count;
        this.seed = seed;
        dice = new Random(seed);
        List<Strike.Burst> all = bursts();
        last = all.stream().mapToInt(Blast::tick).max().orElse(0);
        launcherMoves = all.stream().anyMatch(b -> launcher.moves(b.onTarget() ? b.to() : b.from()));
        targetMoves = all.stream().anyMatch(b -> target.moves(b.onTarget() ? b.from() : b.to()));
    }

    private List<Strike.Burst> bursts() {
        return strike.bursts.stream().filter(b -> impact || !b.onTarget()).toList();
    }

    private static int tick(Strike.Burst b) {
        return Math.round(b.at() * 20);
    }

    /** Vrai quand plus rien ne se passera. */
    boolean over() {
        return tick >= last && living.isEmpty();
    }

    void born(Particle p) {
        if (living.size() + newborn.size() < MOST) newborn.add(p);
    }

    void step() {
        tick++;
        if (tick <= last || !living.isEmpty()) {
            launcher.look(tick / 20f, launcherMoves);
            target.look(tick / 20f, targetMoves);
        }
        for (Strike.Burst b : bursts()) for (int i = 0; i < count && tick(b) == tick; i++) safely(null, () -> start(b));
        for (Particle p : List.copyOf(living)) safely(p, p::tick);
        living.removeIf(p -> !p.isAlive());
        living.addAll(newborn);
        newborn.clear();
    }

    /** Un effet mal écrit s'arrête là, et le jeu continue. Cobblemon en a un, un autre mod peut en ajouter. @param p celle qui s'en va alors */
    static void safely(Particle p, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            if (p != null) p.remove();
            if (BROKEN.add(String.valueOf(e.getMessage()))) System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Effet impossible à jouer", e);
        }
    }

    /** @return {@code null} si ce Cobblemon n'a pas ces particules */
    static BedrockParticleOptions effect(Strike.Burst b) {
        ResourceLocation id = ResourceLocation.tryParse(b.effect());
        return id == null ? null : BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
    }

    private void start(Strike.Burst b) {
        BedrockParticleOptions effect = effect(b);
        if (effect == null) return;
        int end = b.lasts() > 0 ? tick(b) + Math.round(b.lasts() * 20) : Integer.MAX_VALUE;
        Fighter from = b.onTarget() ? target : launcher, to = b.onTarget() ? launcher : target;
        MatrixWrapper aim = b.to().isEmpty() ? null : to.first(b.to()).getFirst();
        Function0<Vec3> goal = aim == null ? null : aim::getOrigin;
        for (MatrixWrapper place : from.first(b.from())) {
            MoLangRuntime words = ClientMoLangFunctions.INSTANCE.setupClient(MoLangFunctions.INSTANCE.setup(new MoLangRuntime()));
            boolean posable = from.body instanceof PosableEntity;
            if (posable && ((PosableEntity) from.body).getDelegate() instanceof PosableState state) words.getEnvironment().query.addFunction("entity", p -> state.getRuntime().getEnvironment().query);
            ParticleStorm storm = new ParticleStorm(effect, effect.getEmitter().getSpace().initializeEmitterMatrix(from.root(), place), place, Minecraft.getInstance().level,
                    () -> Vec3.ZERO, () -> tick < end, () -> true, goal, () -> Unit.INSTANCE, () -> null, words, from.body);
            // Cobblemon ne le fait que pour ses propres créatures : un joueur aussi doit savoir à quelle distance il vise.
            if (!posable && goal != null) storm.addAttackingFunctions(goal);
            storm.spawn();
        }
    }
}
