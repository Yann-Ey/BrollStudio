package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import io.github.yanney.photostudio.model.BallState;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Scout;
import io.github.yanney.photostudio.model.Tape;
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
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Transforme ce qui se passe dans le monde, en jeu ou dans un replay, en personnages du studio. */
final class Moment {
    private static final double FAR = 32, BACK = 5;
    private static final int MOST = 40;
    /** En degrés : un joueur ne tourne pas la tête plus loin sans tourner les épaules. */
    private static final float SHOULDERS = 50;
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    /** Ce qui change l'allure d'un mob. Le reste de ses données ne se voit pas. */
    private static final List<String> LOOKS = List.of("Color", "Variant", "variant", "Type", "Size", "VillagerData", "CollarColor", "Sheared", "powered", "HasStung", "Tame", "Sitting", "DecorItem", "MainGene", "HiddenGene", "Pumpkin", "IsCharged");

    private Moment() {}

    /**
     * Remet chacun là où il était en filmant. Après un saut dans un replay, l'écran en montre certains là où ils sont apparus, d'autres
     * à mi-chemin ou tournés comme au moment d'avant.
     */
    static void settle(Map<Integer, Tape.Place> places) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || places.isEmpty()) return;
        List<Entity> all = new ArrayList<>();
        mc.level.entitiesForRendering().forEach(all::add);
        for (Entity e : all) {
            Tape.Place at = places.get(e.getId());
            if (at == null || e == mc.player || !(e instanceof LivingEntity || e instanceof Projectile || e instanceof ItemEntity)) continue;
            // Sur une monture, c'est elle qui le porte.
            Vec3 where = e.isPassenger() ? e.position() : new Vec3(at.x(), at.y(), at.z());
            e.moveTo(where.x, where.y, where.z, at.yaw(), at.pitch());
            if (!(e instanceof LivingEntity l)) continue;
            l.yHeadRot = l.yHeadRotO = at.head();
            l.yBodyRot = l.yBodyRotO = l instanceof Player ? Mth.rotateIfNecessary(l.yBodyRot, at.yaw(), SHOULDERS) : at.body();
            l.walkAnimation.setSpeed(at.stride());
        }
        for (Entity e : all) if (e.getVehicle() != null) e.getVehicle().positionRider(e);
    }

    /** Les êtres vivants qu'on voit autour de cet endroit, le plus proche d'abord. */
    private static List<LivingEntity> near(Stage stage, Vec3 eye) {
        List<LivingEntity> near = new ArrayList<>();
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e instanceof LivingEntity l && !(e instanceof ArmorStand) && !e.isSpectator() && !e.isInvisible() && stage.cast.figure(e) == null && e.distanceToSqr(eye) < FAR * FAR) near.add(l);
        }
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(eye)));
        return near.subList(0, Math.min(MOST, near.size()));
    }

    /** Les Poké Balls lancées autour de cet endroit. */
    private static List<Figure> balls(Stage stage, Vec3 eye) {
        List<Figure> all = new ArrayList<>();
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e instanceof EmptyPokeBallEntity ball && stage.cast.figure(e) == null && e.distanceToSqr(eye) < FAR * FAR && all.size() < MOST) all.add(figure(ball));
        }
        return all;
    }

    /** Ceux qu'on voit autour du joueur, et ce qu'ils font là. */
    static List<Scout.Seen> seen(Stage stage) {
        Minecraft mc = Minecraft.getInstance();
        int recorder = Projector.recorder();
        List<Scout.Seen> all = new ArrayList<>();
        for (LivingEntity e : near(stage, mc.player.getEyePosition())) all.add(new Scout.Seen(figure(e, mc.level), name(e), part(e, recorder)));
        for (Figure f : balls(stage, mc.player.getEyePosition())) all.add(new Scout.Seen(f, stage.roleName(f.role), Scout.Part.BALL));
        return all;
    }

    /** L'espèce d'un Pokémon plutôt que son surnom : c'est elle qu'on lit dans le nom d'un temps fort. */
    private static String name(LivingEntity e) {
        return e instanceof PokemonEntity p ? Lineage.title(ResourceLocation.parse(p.getEntityData().get(PokemonEntity.getSPECIES()))) : e.getName().getString();
    }

    private static Scout.Part part(LivingEntity e, int recorder) {
        if (e.getId() == recorder) return Scout.Part.SELF;
        if (e instanceof Player) return Scout.Part.PLAYER;
        if (e instanceof PokemonEntity p) return p.getOwnerUUID() != null ? Scout.Part.PARTNER : Scout.Part.OTHER;
        // Les dresseurs de Cobblemon, d'Easy NPC et de Radical Cobblemon Trainers.
        String kind = EntityType.getKey(e.getType()).toString();
        return kind.contains("npc") || kind.contains("trainer") ? Scout.Part.TRAINER : Scout.Part.OTHER;
    }

    static List<Figure> around(Stage stage) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        PhotoScene.Shot c = stage.studio.scene.camera;
        Vec3 eye = new Vec3(c.x, c.y, c.z);
        List<LivingEntity> near = near(stage, eye);
        List<Figure> all = new ArrayList<>();
        for (LivingEntity e : near) all.add(figure(e, level));
        all.addAll(balls(stage, eye));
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
        if (e instanceof EnderDragon) {
            // Il vole tourné à l'opposé des autres.
            f.yaw = Mth.wrapDegrees(e.getYRot() + 180);
            f.headYaw = 0;
        }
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
        // Ceux du jeu se décrivent en clair dans leur nom, comme dans /summon.
        if (f.isMob() && !EntityType.getKey(e.getType()).getNamespace().equals("minecraft")) f.guise = Guise.of(e);
        return f;
    }

    /** La même Ball, au même endroit. Ses animations durent peu : on montre leur instant le plus parlant. */
    private static Figure figure(EmptyPokeBallEntity e) {
        BallState now = switch (e.getCaptureState()) {
            case NOT -> BallState.FLYING;
            case HIT -> BallState.OPEN;
            case SHAKE -> BallState.ROCKING;
            case CRITICAL -> BallState.TREMBLING;
            case BROKEN_FREE -> BallState.BREAKING;
            case FALL, CAPTURED -> BallState.SHUT;
        };
        Figure f = new Figure();
        f.role = Figure.BALL + Lineage.name(e.getPokeBall().getName());
        f.x = e.getX();
        f.y = e.getY();
        f.z = e.getZ();
        // Ce qu'on lance se tourne à l'envers de ce qui marche.
        f.yaw = Mth.wrapDegrees(-e.getYRot());
        f.stance = now.id;
        f.moment = now.best;
        return f;
    }

    private static String role(LivingEntity e) {
        if (e instanceof Player p) return Figure.PLAYER + p.getGameProfile().getName();
        if (e instanceof PokemonEntity p) {
            ResourceLocation id = ResourceLocation.parse(p.getEntityData().get(PokemonEntity.getSPECIES()));
            StringBuilder role = new StringBuilder(Figure.POKEMON).append(Lineage.name(id));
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
