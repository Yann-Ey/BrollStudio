package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import io.github.yanney.brollstudio.actor.Actor;
import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.client.mixin.MobInvoker;
import io.github.yanney.brollstudio.math.Vec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

/** Un acteur : une entité qui n'existe que sur cet écran, avec un numéro négatif que le serveur n'utilise jamais. */
final class GameActor implements Actor {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private static int nextId = -2_000_000;

    final Entity entity;
    private final ClientLevel level;

    GameActor(ClientLevel level, Entity entity, ActorFrame at) {
        this.level = level;
        this.entity = entity;
        entity.setId(nextId--);
        place(at);
        level.addEntity(entity);
    }

    @Override
    public void place(ActorFrame f) {
        entity.moveTo(f.x(), f.y(), f.z(), f.yaw(), f.pitch());
        entity.setYHeadRot(f.yaw());
        if (entity instanceof LivingEntity living) {
            living.setYBodyRot(f.bodyYaw());
            living.yBodyRotO = f.bodyYaw();
            living.yHeadRotO = f.yaw();
            living.lerpTo(f.x(), f.y(), f.z(), f.yaw(), f.pitch(), 1);
            living.lerpHeadTo(f.yaw(), 1);
        }
    }

    @Override
    public void moveTo(ActorFrame f) {
        if (!(entity instanceof LivingEntity living)) {
            entity.setDeltaMovement(f.x() - entity.getX(), f.y() - entity.getY(), f.z() - entity.getZ());
            return;
        }
        // Le jeu fait lui-même le déplacement pendant le tick : c'est ce qui anime les jambes.
        living.lerpTo(f.x(), f.y(), f.z(), f.yaw(), f.pitch(), 1);
        living.lerpHeadTo(f.yaw(), 1);
        living.setOnGround(f.has(ActorFrame.GROUND));
        living.setSprinting(f.has(ActorFrame.SPRINT));
        living.setShiftKeyDown(f.has(ActorFrame.SNEAK));
        living.setPose(f.has(ActorFrame.GLIDE) ? Pose.FALL_FLYING : f.has(ActorFrame.SWIM) ? Pose.SWIMMING : f.has(ActorFrame.SNEAK) ? Pose.CROUCHING : Pose.STANDING);
        if (f.has(ActorFrame.SWING)) living.swing(InteractionHand.MAIN_HAND);
    }

    @Override
    public void equip(int slot, String item) {
        ResourceLocation id = ResourceLocation.tryParse(item);
        if (id != null && entity instanceof LivingEntity living) living.setItemSlot(SLOTS[slot], new ItemStack(BuiltInRegistries.ITEM.get(id)));
    }

    @Override
    public void visible(boolean visible) {
        hidden = !visible;
    }

    private boolean hidden;

    boolean hidden() {
        return hidden;
    }

    @Override
    public void cry() {
        if (entity instanceof PokemonEntity p && p.getDelegate() instanceof PokemonClientDelegate d) d.cry();
        else if (entity instanceof Mob m) {
            var sound = ((MobInvoker) m).brollstudio$ambientSound();
            if (sound != null) level.playLocalSound(m.getX(), m.getY(), m.getZ(), sound, m.getSoundSource(), 1, 1, false);
        }
    }

    @Override
    public Subject subject(float partial) {
        return subject(entity, partial);
    }

    static Subject subject(Entity e, float partial) {
        var p = e.getPosition(partial);
        return new Subject(new Vec(p.x, p.y, p.z), Math.max(.4, e.getBbWidth()), Math.max(.4, e instanceof PokemonEntity ? ModelHeight.of(e, partial) : e.getBbHeight()),
                e instanceof LivingEntity l ? net.minecraft.util.Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getViewYRot(partial));
    }

    @Override
    public void remove() {
        level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
    }
}
