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
import java.util.List;
import java.util.Random;

/** Une attaque rejouée pas à pas, un vingtième de seconde à la fois, exactement comme le jeu le fait en combat. */
final class Blast {
    /** Un effet abîmé pourrait en faire naître sans fin. */
    private static final int MOST = 8000;

    private final Strike strike;
    private final Fighter launcher, target;
    private final boolean impact, launcherMoves, targetMoves;
    private final int last;
    final long seed;
    final List<Particle> living = new ArrayList<>();
    /** Celles qui viennent d'apparaître : le jeu ne les fait vivre qu'au pas suivant. */
    private final List<Particle> newborn = new ArrayList<>();
    final Random dice;
    /** Le dernier pas joué. Le pas 0 est le tout début de l'attaque. */
    int tick = -1;

    /** @param impact montre aussi ce qui part de la cible */
    Blast(Strike strike, Fighter launcher, Fighter target, boolean impact, long seed) {
        this.strike = strike;
        this.launcher = launcher;
        this.target = target;
        this.impact = impact;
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
        for (Strike.Burst b : bursts()) if (tick(b) == tick) start(b);
        for (Particle p : List.copyOf(living)) p.tick();
        living.removeIf(p -> !p.isAlive());
        living.addAll(newborn);
        newborn.clear();
    }

    private void start(Strike.Burst b) {
        ResourceLocation id = ResourceLocation.tryParse(b.effect());
        BedrockParticleOptions effect = id == null ? null : BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
        if (effect == null) return;
        Fighter from = b.onTarget() ? target : launcher, to = b.onTarget() ? launcher : target;
        MatrixWrapper aim = b.to().isEmpty() ? null : to.first(b.to()).getFirst();
        Function0<Vec3> goal = aim == null ? null : aim::getOrigin;
        for (MatrixWrapper place : from.first(b.from())) {
            MoLangRuntime words = ClientMoLangFunctions.INSTANCE.setupClient(MoLangFunctions.INSTANCE.setup(new MoLangRuntime()));
            boolean posable = from.body instanceof PosableEntity;
            if (posable && ((PosableEntity) from.body).getDelegate() instanceof PosableState state) words.getEnvironment().query.addFunction("entity", p -> state.getRuntime().getEnvironment().query);
            ParticleStorm storm = new ParticleStorm(effect, effect.getEmitter().getSpace().initializeEmitterMatrix(from.root(), place), place, Minecraft.getInstance().level,
                    () -> Vec3.ZERO, () -> true, () -> true, goal, () -> Unit.INSTANCE, () -> null, words, from.body);
            // Cobblemon ne le fait que pour ses propres créatures : un joueur aussi doit savoir à quelle distance il vise.
            if (!posable && goal != null) storm.addAttackingFunctions(goal);
            storm.spawn();
        }
    }
}
