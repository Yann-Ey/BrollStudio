package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.client.mixin.WalkAnimationAccessor;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Stance;
import io.github.yanney.photostudio.model.Strike;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Fait exister dans le monde les personnages de la scène, sur cet ordinateur seulement. */
final class Cast {
    static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    /** Laisse finir de taper un pseudo ou une espèce avant de changer de personnage. */
    private static final long PATIENCE = 400;
    /** Les états « utilise un objet » et « de la main gauche », tels que le jeu les range. */
    private static final int USING = 1, OFF_HAND = 2;
    /** Loin des numéros du mod B-roll, qui commencent plus haut. */
    private static int nextId = -7_000_000;

    /** Ce qu'une attaque fait jouer. @param names la première animation que son modèle connaît @param since depuis quand @param now l'instant à montrer */
    record Act(List<String> names, float since, float now) {
        /** @return {@code null} tant que rien n'a commencé */
        static Act of(Strike strike, boolean onTarget, float time) {
            Strike.Move m = strike.playing(time, onTarget);
            return m == null ? null : new Act(m.names(), m.at(), time);
        }
    }

    private record Look(String role, String guise) {}

    private static final class Puppet {
        /** Celui qu'il joue. Dans une autre scène, le même numéro est quelqu'un d'autre. */
        Figure figure;
        /** Ce qu'il est, et ce qu'on lui demande d'être. */
        Look look, wanted;
        long since;
        Entity entity;
        /** Animation de Cobblemon en cours, avec son instant. */
        String played = "";
        final String[] gear = new String[Figure.GEAR];
        /** Les pièces que le jeu ne montre pas de lui-même : {@link Outfit} les pose sur les membres. */
        final ItemStack[] ours = new ItemStack[Figure.GEAR];
    }

    private final Stage stage;
    private final Map<Integer, Puppet> puppets = new HashMap<>();
    private final Map<Entity, Integer> owners = new HashMap<>();
    private ClientLevel level;

    Cast(Stage stage) {
        this.stage = stage;
    }

    Figure figure(Entity e) {
        Integer id = owners.get(e);
        return id == null ? null : stage.studio.scene.find(id);
    }

    Entity entity(Figure f) {
        Puppet p = puppets.get(f.id);
        return p == null ? null : p.entity;
    }

    void clear() {
        puppets.values().forEach(this::remove);
        puppets.clear();
        owners.clear();
    }

    private void remove(Puppet p) {
        if (p.entity == null) return;
        owners.remove(p.entity);
        if (level != null) level.removeEntity(p.entity.getId(), Entity.RemovalReason.DISCARDED);
    }

    /** @param now sans attendre la fin d'un nom qu'on écrit : on va mesurer ce personnage */
    void sync(PhotoScene scene, boolean now) {
        ClientLevel here = Minecraft.getInstance().level;
        if (here != level) {
            clear();
            level = here;
        }
        puppets.entrySet().removeIf(e -> {
            if (scene.find(e.getKey()) != null) return false;
            remove(e.getValue());
            return true;
        });
        stage.props.keep(puppets.keySet());
        for (Figure f : scene.figures) {
            Puppet p = puppets.computeIfAbsent(f.id, k -> new Puppet());
            Look look = new Look(f.role, f.guise);
            if (!look.equals(p.wanted)) {
                p.wanted = look;
                // Seul un nom qu'on est en train d'écrire se fait attendre.
                p.since = p.look == null || p.figure != f ? 0 : System.currentTimeMillis();
            }
            p.figure = f;
            if (!p.wanted.equals(p.look) && (now || stage.shooting() != null || System.currentTimeMillis() - p.since > PATIENCE)) {
                p.look = p.wanted;
                Entity made = create(f);
                // Un nom pas encore complet ne fait pas disparaître le personnage précédent.
                if (made != null) replace(p, made, f.id);
            }
            if (p.entity != null) dress(p, f, stage.attacks.act(f));
        }
    }

    /** Le met dans la pose d'un autre instant, le temps de voir où sont ses membres. @param act {@code null} : sa propre pose */
    void play(Figure f, Act act) {
        Puppet p = puppets.get(f.id);
        if (p != null && p.entity != null) dress(p, f, act);
    }

    private void replace(Puppet p, Entity made, int id) {
        remove(p);
        stage.forget(id);
        p.entity = made;
        java.util.Arrays.fill(p.gear, null);
        made.setId(nextId--);
        made.noCulling = true;
        made.setSilent(true);
        owners.put(made, id);
        level.addEntity(made);
    }

    private Entity create(Figure f) {
        try {
            if (f.isPlayer()) return new FigurePlayer(level, Costume.parse(f.subject(), stage.studio.folder));
            if (f.isPokemon()) return pokemon(f.subject());
            if (f.isBall()) return Balls.make(f.subject(), level);
            if (f.isProp()) return stage.props.make(f, level) ? new Marker(EntityType.MARKER, level) : null;
            Entity made = summon(f.subject());
            if (made != null && !f.guise.isEmpty()) Guise.wear(made, f.guise);
            // Une créature a des membres et un équipement, une flèche ou un bateau n'en ont pas.
            return made instanceof LivingEntity == f.isMob() ? made : null;
        } catch (RuntimeException e) {
            // Un autre mod peut refuser de créer une créature hors du serveur.
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Personnage impossible : " + f.role, e);
            return null;
        }
    }

    /** {@code creeper}, ou {@code sheep{Color:5}} avec des données comme dans /summon. */
    private Entity summon(String text) {
        int cut = text.indexOf('{');
        ResourceLocation id = ResourceLocation.tryParse((cut < 0 ? text : text.substring(0, cut)).trim().toLowerCase(Locale.ROOT));
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || type == EntityType.PLAYER ) return null;
        Entity made = type.create(level);
        if (made == null) return null;
        if (cut >= 0) {
            try {
                CompoundTag data = made.saveWithoutId(new CompoundTag());
                made.load(data.merge(TagParser.parseTag(text.substring(cut))));
            } catch (CommandSyntaxException e) {
                return null;
            }
        }
        return made;
    }

    private Entity pokemon(String properties) {
        PokemonProperties wanted = PokemonProperties.Companion.parse(properties);
        Species species = wanted.getSpecies() == null ? null : Lineage.species(wanted.getSpecies());
        if (species == null) return null;
        Lineage.settle(wanted, species);
        var pokemon = wanted.create();
        Lineage.settle(pokemon, wanted);
        PokemonEntity entity = new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON);
        // Le serveur donne d'habitude ces mots au jeu : sans eux, un shiny garde ses couleurs normales.
        Set<String> aspects = new HashSet<>(pokemon.getAspects());
        aspects.addAll(wanted.getAspects());
        entity.getEntityData().set(PokemonEntity.getSPECIES(), pokemon.getSpecies().getResourceIdentifier().toString());
        entity.getEntityData().set(PokemonEntity.getASPECTS(), aspects);
        // À son apparition, Cobblemon tourne un Pokémon dans une direction au hasard pendant une seconde.
        entity.setTicksLived(20);
        return entity;
    }

    /** Accessoires, bateaux, flèches… : pas de tête ni de membres. */
    private void still(Entity e, Figure f) {
        e.setPos(f.x, f.y, f.z);
        e.xo = e.xOld = f.x;
        e.yo = e.yOld = f.y;
        e.zo = e.zOld = f.z;
        e.setDeltaMovement(Vec3.ZERO);
        e.setYRot(f.yaw);
        e.yRotO = f.yaw;
        if (!f.alive) e.tickCount = (int) (f.moment * 20);
        if (f.isProp()) e.setBoundingBox(stage.props.box(f));
        // Hors de nos accessoires, le jeu ne connaît que la taille d'origine.
        else if (f.scale != 1) e.setBoundingBox(grown(e.getBoundingBox(), new Vec3(f.x, f.y, f.z), f.scale));
    }

    private static AABB grown(AABB box, Vec3 around, float scale) {
        return new AABB(box.getMinPosition().subtract(around).scale(scale).add(around), box.getMaxPosition().subtract(around).scale(scale).add(around));
    }

    /** Lance un cri ou une attaque et l'arrête à l'instant voulu. */
    private static void play(Puppet p, PokemonEntity pokemon, Figure f, Act act) {
        if (!(pokemon.getDelegate() instanceof PokemonClientDelegate state) || state.getCurrentModel() == null) return;
        boolean alive = f.alive && act == null;
        String wanted = act != null ? act.toString() : f.action.isEmpty() ? "" : alive ? f.action : f.action + "@" + f.moment;
        boolean over = alive && !wanted.isEmpty() && state.getPrimaryAnimation() == null && state.getActiveAnimations().isEmpty();
        if (wanted.equals(p.played) && !over) return;
        p.played = wanted;
        state.setPrimaryAnimation(null);
        state.getActiveAnimations().clear();
        if (wanted.isEmpty()) return;
        if (!alive) {
            // Cobblemon compte depuis zéro un Pokémon arrêté : l'animation doit partir de là.
            state.updateAge(0);
            state.updatePartialTicks(act == null ? 0 : act.since * 20);
        }
        if (act == null) {
            state.addFirstAnimation(Set.of(f.action));
            return;
        }
        state.addFirstAnimation(new LinkedHashSet<>(act.names));
        // En combat, une animation finie laisse la place à la pose d'attente.
        var main = state.getPrimaryAnimation();
        if (main != null && main.getDuration() >= 0 && act.since + main.getDuration() <= act.now) state.setPrimaryAnimation(null);
        state.getActiveAnimations().removeIf(a -> a.getDuration() > 0 && act.since + a.getDuration() <= act.now);
    }

    /** La pose du modèle choisie par son nom, ou {@code null} si l'attitude est générale ou si ce Pokémon n'a pas cette pose. */
    static com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose pose(Entity e, Figure f) {
        String wanted = Stance.pose(f.stance);
        if (wanted == null || !(e instanceof PokemonEntity p) || !(p.getDelegate() instanceof PokemonClientDelegate state) || state.getCurrentModel() == null) return null;
        return state.getCurrentModel().getPoses().get(wanted);
    }

    /** Recopie la scène sur l'entité, à chaque image : rien de ce que le jeu change de lui-même ne reste. */
    private void dress(Puppet p, Figure f, Act act) {
        if (!(p.entity instanceof LivingEntity e)) {
            still(p.entity, f);
            if (f.isBall()) Balls.pose(p.entity, f, Balls.now(stage, f));
            return;
        }
        e.setPos(f.x, f.y, f.z);
        e.xo = e.xOld = f.x;
        e.yo = e.yOld = f.y;
        e.zo = e.zOld = f.z;
        e.setDeltaMovement(Vec3.ZERO);
        e.setYRot(f.yaw);
        e.yRotO = e.yBodyRot = e.yBodyRotO = f.yaw;
        e.yHeadRot = e.yHeadRotO = f.yaw + f.headYaw;
        e.setXRot(f.headPitch);
        e.xRotO = f.headPitch;
        e.setOnGround(true);
        var scale = e.getAttribute(Attributes.SCALE);
        if (scale != null && scale.getBaseValue() != f.scale) {
            scale.setBaseValue(f.scale);
            // Le jeu ne revoit la place que prend une créature qu'en la faisant vivre.
            e.refreshDimensions();
        }
        float frozen = act != null ? act.now : f.alive ? -1 : f.moment;
        if (frozen >= 0) e.tickCount = (int) (frozen * 20);
        WalkAnimationAccessor walk = (WalkAnimationAccessor) e.walkAnimation;
        walk.photostudio$speed(f.stride);
        walk.photostudio$speedOld(f.stride);
        float ticks = f.moment * 20;
        // Le jeu recule la marche selon l'avancée dans le tick : sans le compenser, elle tremblerait dans un clip.
        walk.photostudio$position(f.alive ? e.tickCount * f.stride : stage.filming() ? (ticks + 1 - (ticks - (int) ticks)) * f.stride : ticks);
        if (e instanceof Mob m && m.isBaby() != f.baby) m.setBaby(f.baby);
        if (e instanceof EnderDragon dragon) fly(dragon, f.yaw, frozen);
        e.hurtTime = f.hurt ? 5 : 0;
        for (int i = 0; i < SLOTS.length; i++) equip(p, f, i);
        if (e instanceof PokemonEntity pokemon) {
            PoseType pose = PoseType.STAND;
            for (PoseType t : PoseType.values()) if (t.name().equals(f.stance)) pose = t;
            var named = pose(pokemon, f);
            if (named != null && !named.getPoseTypes().isEmpty()) pose = named.getPoseTypes().iterator().next();
            pokemon.getEntityData().set(PokemonEntity.getPOSE_TYPE(), pose);
            pokemon.getEntityData().set(PokemonEntity.getFREEZE_FRAME(), frozen);
            play(p, pokemon, f, act);
            pokemon.getEntityData().set(PokemonEntity.getHIDE_LABEL(), true);
            use(e, f);
            return;
        }
        e.setPose("CROUCHING".equals(f.stance) ? Pose.CROUCHING : Pose.STANDING);
        use(e, f);
        if (e instanceof Mob m) m.setAggressive(f.using);
        if (e instanceof FigurePlayer player) {
            boolean none = f.cape.equals(Figure.NO_CAPE);
            var cape = f.cape.isEmpty() || none ? null : stage.props.picture(Props.CAPES, f.cape);
            // Une image illisible ne fait pas perdre la cape du compte.
            player.cape(cape == null && !none, cape == null ? null : cape.id());
            player.wind(f.capeLift, f.capeSway);
        }
    }

    /** Le dragon de l'End suit la trace de son vol, la tête à l'opposé des autres. @param now l'instant qui place ses ailes, négatif s'il bouge tout seul */
    private static void fly(EnderDragon e, float yaw, float now) {
        for (double[] past : e.positions) {
            past[0] = yaw + 180;
            past[1] = 0;
        }
        // Un battement d'ailes toutes les deux secondes.
        if (now >= 0) e.oFlapTime = e.flapTime = now / 2;
    }

    /** Arc bandé, bouclier levé : le jeu lit cet état pour placer les bras et choisir l'image de l'arc. */
    private static void use(LivingEntity e, Figure f) {
        boolean left = e.getMainHandItem().isEmpty();
        ItemStack held = left ? e.getOffhandItem() : e.getMainHandItem();
        boolean on = f.using && held.getUseDuration(e) > 0;
        // Le jeu retient l'objet au moment où l'état change : un nouvel objet demande de recommencer.
        if (e.isUsingItem() && (!on || e.getUseItem() != held)) e.setLivingEntityFlag(USING, false);
        if (!on) return;
        if (!e.isUsingItem()) {
            e.setLivingEntityFlag(OFF_HAND, left);
            e.setLivingEntityFlag(USING, true);
        }
        int full = held.getItem() instanceof CrossbowItem ? CrossbowItem.getChargeDuration(held, e) : 20;
        e.useItemRemaining = held.getUseDuration(e) - Math.round(f.draw * full);
    }

    private void equip(Puppet p, Figure f, int slot) {
        if (!(p.entity instanceof LivingEntity e)) return;
        boolean shown = f.hooks[slot].isEmpty() && !(e instanceof PokemonEntity) && Outfit.shows(e, slot);
        String now = shown + f.gear[slot];
        if (now.equals(p.gear[slot])) return;
        p.gear[slot] = now;
        ItemStack stack = stage.props.item(f.gear[slot]);
        p.ours[slot] = shown ? ItemStack.EMPTY : stack;
        if (e instanceof PokemonEntity pokemon) {
            if (slot == 0) pokemon.getEntityData().set(PokemonEntity.getSHOWN_HELD_ITEM(), shown ? stack : ItemStack.EMPTY);
            // Le jeu n'en dessine rien, mais il en a besoin pour savoir qu'un arc est tendu.
            e.setItemSlot(SLOTS[slot], stack);
        } else {
            e.setItemSlot(SLOTS[slot], shown || slot < 2 && !Outfit.shows(e, slot) ? stack : ItemStack.EMPTY);
        }
    }

    /** L'objet que {@link Outfit} doit dessiner dans cette case. */
    ItemStack worn(Figure f, int slot) {
        Puppet p = puppets.get(f.id);
        return p == null || p.ours[slot] == null ? ItemStack.EMPTY : p.ours[slot];
    }
}
