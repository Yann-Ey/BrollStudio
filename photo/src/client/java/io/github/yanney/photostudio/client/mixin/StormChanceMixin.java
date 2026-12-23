package io.github.yanney.photostudio.client.mixin;

import com.cobblemon.mod.common.api.snowstorm.BoxParticleEmitterShape;
import com.cobblemon.mod.common.api.snowstorm.DiscParticleEmitterShape;
import com.cobblemon.mod.common.api.snowstorm.EntityBoundingBoxParticleEmitterShape;
import com.cobblemon.mod.common.api.snowstorm.SphereParticleEmitterShape;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yanney.photostudio.client.Hooks;
import kotlin.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Une attaque arrêtée doit toujours retomber sur les mêmes flammes : son hasard est alors celui du studio. */
@Mixin(value = {ParticleStorm.class, SnowstormParticle.class, BoxParticleEmitterShape.class, DiscParticleEmitterShape.class, SphereParticleEmitterShape.class, EntityBoundingBoxParticleEmitterShape.class}, remap = false)
abstract class StormChanceMixin {
    // « tick » s'appelle « method_3070 » une fois le jeu installé. Chaque classe n'a qu'une partie de ces méthodes.

    @WrapOperation(method = {"tick", "method_3070", "getNextParticleSpawnPosition", "applyRandoms", "getNewParticlePosition"}, at = @At(value = "INVOKE", target = "Lkotlin/random/Random$Default;nextDouble()D"), require = 0)
    private double photostudio$one(Random.Default chance, Operation<Double> usual) {
        var dice = Hooks.dice();
        return dice == null ? usual.call(chance) : dice.nextDouble();
    }

    @WrapOperation(method = {"tick", "method_3070", "getNextParticleSpawnPosition", "applyRandoms", "getNewParticlePosition"}, at = @At(value = "INVOKE", target = "Lkotlin/random/Random$Default;nextDouble(D)D"), require = 0)
    private double photostudio$upTo(Random.Default chance, double most, Operation<Double> usual) {
        var dice = Hooks.dice();
        return dice == null ? usual.call(chance, most) : dice.nextDouble() * most;
    }

    @WrapOperation(method = {"tick", "method_3070", "getNextParticleSpawnPosition", "applyRandoms", "getNewParticlePosition"}, at = @At(value = "INVOKE", target = "Lkotlin/random/Random$Default;nextInt(I)I"), require = 0)
    private int photostudio$whole(Random.Default chance, int most, Operation<Integer> usual) {
        var dice = Hooks.dice();
        return dice == null ? usual.call(chance, most) : dice.nextInt(most);
    }
}
