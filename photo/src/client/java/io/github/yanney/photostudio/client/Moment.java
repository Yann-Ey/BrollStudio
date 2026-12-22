package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Transforme ce qui se passe dans le monde, en jeu ou dans un replay, en personnages du studio. */
final class Moment {
    private static final double FAR = 32, BACK = 5;
    private static final int MOST = 40;
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    /** Ce qui change l'allure d'un mob. Le reste de ses données ne se voit pas. */
    private static final List<String> LOOKS = List.of("Color", "Variant", "variant", "Type", "Size", "VillagerData", "CollarColor", "Sheared", "powered", "HasStung", "Tame", "Sitting", "DecorItem", "MainGene", "HiddenGene", "Pumpkin", "IsCharged");

    private Moment() {}

    static List<Figure> around(Stage stage) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        PhotoScene.Shot c = stage.studio.scene.camera;
        Vec3 eye = new Vec3(c.x, c.y, c.z);
        List<Entity> near = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof LivingEntity && !(e instanceof ArmorStand) && !e.isSpectator() && !e.isInvisible() && stage.cast.figure(e) == null && e.distanceToSqr(eye) < FAR * FAR) near.add(e);
        }
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(eye)));
        List<Figure> all = new ArrayList<>();
        for (Entity e : near.subList(0, Math.min(MOST, near.size()))) all.add(figure((LivingEntity) e, level));
        // En jeu comme au début d'un replay, la caméra est dans la tête du joueur : elle recule pour le montrer.
        if (near.stream().anyMatch(e -> e.getBoundingBox().inflate(0.4).contains(eye))) stepBack(c, eye, mc);
        return all;
    }

    private static void stepBack(PhotoScene.Shot c, Vec3 eye, Minecraft mc) {
        Vec3 behind = Vec3.directionFromRotation(c.pitch, c.yaw).scale(-BACK).add(0, 0.6, 0);
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(behind), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        // Un peu avant le mur, sinon on verrait à travers.
        Vec3 at = hit.getType() == HitResult.Type.MISS ? hit.getLocation() : eye.lerp(hit.getLocation(), 0.85);
        c.x = at.x;
        c.y = at.y;
        c.z = at.z;
    }

    private static Figure figure(LivingEntity e, ClientLevel level) {
        Figure f = new Figure();
        f.role = role(e);
        f.x = e.getX();
        f.y = e.getY();
        f.z = e.getZ();
        f.yaw = Mth.wrapDegrees(e.yBodyRot);
        f.headYaw = Math.clamp(Mth.wrapDegrees(e.yHeadRot - e.yBodyRot), -90, 90);
        f.headPitch = e.getXRot();
        f.scale = e.getScale() > 0 ? e.getScale() : 1;
        f.moment = e.tickCount % 200 / 20f;
        f.stride = Math.min(1, e.walkAnimation.speed());
        f.baby = e.isBaby() && !(e instanceof PokemonEntity);
        f.burning = e.isOnFire();
        f.using = e.isUsingItem();
        f.draw = e.isUsingItem() ? Math.min(1, e.getTicksUsingItem() / 20f) : 1;
        f.hurt = e.hurtTime > 0;
        if (e instanceof PokemonEntity p) {
            PoseType pose = p.getEntityData().get(PokemonEntity.getPOSE_TYPE());
            f.stance = pose == PoseType.STAND ? "" : pose.name();
            f.gear[0] = item(p.getEntityData().get(PokemonEntity.getSHOWN_HELD_ITEM()), level);
            // Un Pokémon plus grand ou plus petit que les autres de son espèce.
            float size = p.getEntityData().get(PokemonEntity.getSCALE_MODIFIER());
            if (size > 0) f.scale *= size;
            return f;
        }
        if (e.isCrouching()) f.stance = "CROUCHING";
        for (int i = 0; i < SLOTS.length; i++) f.gear[i] = item(e.getItemBySlot(SLOTS[i]), level);
        return f;
    }

    private static String role(LivingEntity e) {
        if (e instanceof Player p) return Figure.PLAYER + p.getGameProfile().getName();
        if (e instanceof PokemonEntity p) {
            ResourceLocation id = ResourceLocation.parse(p.getEntityData().get(PokemonEntity.getSPECIES()));
            StringBuilder role = new StringBuilder(Figure.POKEMON).append(id.getNamespace().equals("cobblemon") ? id.getPath() : id.toString());
            Set<String> aspects = new TreeSet<>(p.getEntityData().get(PokemonEntity.getASPECTS()));
            if (aspects.remove("shiny")) role.append(" shiny");
            for (String a : aspects) role.append(" aspect=").append(a);
            return role.toString();
        }
        ResourceLocation id = EntityType.getKey(e.getType());
        String name = id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
        CompoundTag data = e.saveWithoutId(new CompoundTag()), kept = new CompoundTag();
        for (String key : LOOKS) if (data.contains(key)) kept.put(key, data.get(key));
        return Figure.MOB + name + (kept.isEmpty() ? "" : kept);
    }

    /** L'objet comme on l'écrirait dans /give, avec ses enchantements et sa couleur. */
    private static String item(ItemStack stack, ClientLevel level) {
        if (stack.isEmpty()) return "";
        String text = new ItemInput(BuiltInRegistries.ITEM.wrapAsHolder(stack.getItem()), stack.getComponentsPatch()).serialize(level.registryAccess());
        return text.replaceFirst("^minecraft:", "");
    }
}
