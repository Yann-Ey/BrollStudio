package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.api.scheduling.ClientTaskTracker;
import io.github.yanney.brollstudio.moment.Moments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Flashback ne connaît pas les entités de Cobblemon : il renvoie leurs paquets sans les comprendre, et trois choses se
 * perdent. On les répare pendant qu'un replay est ouvert.
 */
public final class ReplayRepair {
    private static List<Entity> before = new ArrayList<>();
    private static int tick = -1;

    private ReplayRepair() {}

    private static boolean cobblemon(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("cobblemon");
    }

    /**
     * La tête n'est jamais rejouée, et le corps finit par suivre cette tête immobile : un Pokémon tourne le dos à son
     * adversaire. On enregistre donc le corps comme direction, et le replay y remet la tête.
     */
    public static float direction(Entity entity) {
        return entity instanceof LivingEntity living && cobblemon(entity) ? living.yBodyRot : entity.lerpTargetYRot();
    }

    static void start(Moments moments, Iterable<Entity> entities) {
        int now = moments.replayTick();
        // Au retour en arrière, Flashback vide le monde puis le remplit, mais s'arrête parfois au milieu : ce qui était déjà là est de trop.
        if (now >= 0 && now < tick) before.forEach(Entity::discard);
        tick = now;
        if (now < 0) return;
        for (Entity e : entities) if (e instanceof LivingEntity && cobblemon(e)) e.setYHeadRot(e.getYRot());
    }

    static void end(Moments moments, Iterable<Entity> entities) {
        before = new ArrayList<>();
        if (tick < 0) return;
        for (Entity e : entities) if (cobblemon(e)) before.add(e);
        // Cobblemon fait grandir un Pokémon qui sort de sa Ball à la fin de chaque image, où un export ne passe jamais : il resterait invisible.
        if (moments.exporting()) ClientTaskTracker.INSTANCE.update(1 / 20f);
    }
}
