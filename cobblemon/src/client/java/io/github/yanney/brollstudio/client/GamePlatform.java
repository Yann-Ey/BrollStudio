package io.github.yanney.brollstudio.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.TitleScreen;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.aspect.AspectProvider;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.actor.Actor;
import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.actor.Costume;
import io.github.yanney.brollstudio.actor.Role;
import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Encoder;
import io.github.yanney.brollstudio.film.Gate;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.Fight;
import io.github.yanney.brollstudio.scene.Scene;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Minecraft 1.21.1 avec Cobblemon. */
final class GamePlatform implements Platform {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private final Minecraft mc = Minecraft.getInstance();
    private final Path folder = FabricLoader.getInstance().getGameDir().resolve("brollstudio");
    private final Set<Entity> hidden = new HashSet<>();
    private final List<GameActor> actors = new ArrayList<>();
    private int aimed;
    /** Ce que le joueur regarde pendant le jeu, et le dernier Pokémon rare qu'il a vu. */
    private Entity watched;
    Entity star;
    private long watchedAt;
    private boolean record;
    private CameraType oldCamera;
    private boolean oldHide, oldPause, oldVsync;
    private int oldWidth, oldHeight;
    private long time = -1;
    private int weather = -1;
    /** Ce qu'il faudra remettre après le tournage. */
    private boolean locked;
    private long realTime;
    private float realRain, realThunder;

    /** La caméra s'intéresse à ce Pokémon, s'il est affiché. */
    void star(java.util.UUID id) {
        for (Entity e : mc.level.entitiesForRendering()) if (e.getUUID().equals(id)) star = e;
    }

    /** Le monde est fermé : ces entités le garderaient en mémoire. */
    void forget() {
        star = watched = null;
        actors.clear();
        hidden.clear();
    }

    @Override
    public Path folder() {
        return folder;
    }

    @Override
    public boolean cobblemon() {
        return true;
    }

    @Override
    public java.util.UUID player() {
        return mc.player.getUUID();
    }

    @Override
    public String dimension() {
        return mc.level.dimension().location().toString();
    }

    @Override
    public Subject self(float partial) {
        return GameActor.subject(mc.player, partial);
    }

    /** Retient l'entité visée, jusqu'à 48 blocs, au moment d'ouvrir le menu. */
    void aim() {
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1).scale(48);
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(mc.player, eye, eye.add(look),
                mc.player.getBoundingBox().expandTowards(look).inflate(1), e -> !e.isSpectator() && e.isPickable(), 48 * 48);
        aimed = hit == null ? 0 : hit.getEntity().getId();
    }

    @Override
    public Subject target(float partial) {
        Entity e = aimed == 0 ? null : mc.level.getEntity(aimed);
        return e == null ? null : GameActor.subject(e, partial);
    }

    @Override
    public Subject watched() {
        LocalPlayer p = mc.player;
        long now = mc.level.getGameTime();
        if (watched != null && (watched.isRemoved() || !watched.isAlive() || watched.level() != mc.level || watched.distanceTo(p) > 20 || now - watchedAt > 100)) watched = null;
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1);
        double best = .8;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof LivingEntity && !(e instanceof ArmorStand) && e.isAlive() && !e.isSpectator() && e != p.getVehicle())) {
            // Le shiny d'abord, puis celui qu'on suivait déjà : l'image ne passe pas sans arrêt de l'un à l'autre.
            double facing = e == star ? 9 : e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) + (e == watched ? .15 : 0);
            if (facing <= best || !p.hasLineOfSight(e)) continue;
            best = facing;
            watched = e;
            watchedAt = now;
        }
        return watched == null ? null : GameActor.subject(watched, 1);
    }

    @Override
    public java.util.UUID watchedId() {
        return watched instanceof Mob ? watched.getUUID() : null;
    }

    @Override
    public Subject star() {
        if (star == null) return null;
        if (star.isRemoved() || !star.isAlive() || star.level() != mc.level || star.distanceTo(mc.player) > 64) return null;
        return GameActor.subject(star, 1);
    }

    @Override
    public java.util.UUID starId() {
        return star == null ? null : star.getUUID();
    }

    @Override
    public Subject entity(java.util.UUID id) {
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        for (Entity e : mc.level.entitiesForRendering()) if (e.getUUID().equals(id)) return GameActor.subject(e, partial);
        return null;
    }

    @Override
    public CameraPose view() {
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 at = camera.getPosition();
        return new CameraPose(new Vec(at.x, at.y, at.z), camera.getYRot(), camera.getXRot(), mc.options.fov().get());
    }

    @Override
    public List<Subject> crowd() {
        LocalPlayer p = mc.player;
        return mc.level.getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof LivingEntity && !e.isInvisible() && !e.isSpectator() && e != p.getVehicle()
                && e.getBbWidth() * e.getBbHeight() >= 1).stream().map(e -> GameActor.subject(e, 1)).toList();
    }

    /** Le joueur a-t-il ce Pokémon sous les yeux ? */
    boolean sees(Entity e) {
        LocalPlayer p = mc.player;
        return e.distanceTo(p) < 48 && e.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize().dot(p.getViewVector(1)) > .6 && p.hasLineOfSight(e);
    }

    @Override
    public Fight fight() {
        ClientBattle b = CobblemonClient.INSTANCE.getBattle();
        if (b == null) return null;
        ClientBattleSide ours = null;
        for (ClientBattleSide s : b.getSides()) for (ClientBattleActor a : s.getActors()) if (a.getUuid().equals(mc.player.getUUID())) ours = s;
        // Un combat que le joueur regarde seulement n'est pas le sien.
        if (ours == null) return null;
        Set<UUID> team = new HashSet<>();
        for (ClientBattleActor a : ours.getActors()) team.add(a.getUuid());
        List<PokemonEntity> out = mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(48),
                p -> p.getEntityData().get(PokemonEntity.getBATTLE_ID()).equals(Optional.of(b.getBattleId())));
        String foe = "";
        boolean matters = false;
        List<Fight.Fighter> fighters = new ArrayList<>();
        for (ClientBattleSide s : b.getSides()) {
            boolean ally = s == ours;
            if (!ally) for (ClientBattleActor a : s.getActors()) {
                if (foe.isEmpty()) foe = a.getDisplayName().getString();
                matters |= a.getType() != ActorType.WILD;
            }
            for (ActiveClientBattlePokemon active : s.getActiveClientBattlePokemon()) {
                ClientBattlePokemon p = active.getBattlePokemon();
                if (p == null) continue;
                // Le jeu ne dit pas quelle entité est quel combattant : on la reconnaît à son camp et à son espèce.
                PokemonEntity body = null;
                for (PokemonEntity e : out) if (e.getPokemon().getSpecies() == p.getSpecies() && ally == (e.getOwnerUUID() != null && team.contains(e.getOwnerUUID()))) body = e;
                if (body != null) {
                    out.remove(body);
                    var pokemon = body.getPokemon();
                    if (!ally) matters |= pokemon.getShiny() || pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast();
                }
                double health = p.isHpFlat() ? p.getHpValue() / Math.max(1, p.getMaxHp()) : p.getHpValue();
                fighters.add(new Fight.Fighter(p.getUuid(), p.getDisplayName().getString(), ally, health, body == null ? null : GameActor.subject(body, 1)));
            }
        }
        return new Fight(b.getBattleId(), foe, matters, b.getMustChoose(), fighters);
    }

    @Override
    public boolean solid(int x, int z) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > mc.level.getMinBuildHeight();
    }

    @Override
    public ActorFrame sample() {
        LocalPlayer p = mc.player;
        int flags = (p.isCrouching() ? ActorFrame.SNEAK : 0) | (p.isSprinting() ? ActorFrame.SPRINT : 0) | (p.swinging && p.swingTime <= 0 ? ActorFrame.SWING : 0)
                | (p.isUsingItem() ? ActorFrame.USE : 0) | (p.onGround() ? ActorFrame.GROUND : 0) | (p.isVisuallySwimming() ? ActorFrame.SWIM : 0) | (p.isFallFlying() ? ActorFrame.GLIDE : 0);
        return new ActorFrame(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot(), p.yBodyRot, flags);
    }

    @Override
    public String equipment(int slot) {
        return BuiltInRegistries.ITEM.getKey(mc.player.getItemBySlot(SLOTS[slot]).getItem()).toString();
    }

    @Override
    public Actor spawn(Role role, ActorFrame at) {
        Entity e = switch (role.kind()) {
            case Role.PLAYER -> new ActorPlayer(mc.level, Costume.parse(role.name(), folder()));
            case Role.POKEMON -> pokemon(role.name());
            case Role.MOB -> {
                ResourceLocation id = ResourceLocation.tryParse(role.name().toLowerCase(Locale.ROOT));
                EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                Entity made = type == null ? null : type.create(mc.level);
                if (made instanceof Mob mob) mob.setNoAi(false);
                yield made;
            }
            case Role.ITEM -> {
                ItemEntity item = new ItemEntity(mc.level, at.x(), at.y(), at.z(), new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(role.name()))));
                item.setNoGravity(true);
                yield item;
            }
            default -> null;
        };
        if (e == null) return null;
        GameActor actor = new GameActor(mc.level, e, at);
        actors.removeIf(a -> a.entity.isRemoved());
        actors.add(actor);
        return actor;
    }

    private Entity pokemon(String properties) {
        PokemonProperties wanted = PokemonProperties.Companion.parse(properties);
        if (wanted.getSpecies() == null || PokemonSpecies.getByIdentifier(species(wanted.getSpecies())) == null) return null;
        var pokemon = wanted.create();
        PokemonEntity entity = new PokemonEntity(mc.level, pokemon, CobblemonEntities.POKEMON);
        // Le serveur calcule d'habitude ces données : sans elles, un shiny garde ses couleurs normales.
        Set<String> aspects = new HashSet<>(wanted.getAspects());
        for (AspectProvider provider : AspectProvider.Companion.getProviders()) aspects.addAll(provider.provide(pokemon));
        if (pokemon.getShiny()) aspects.add("shiny");
        entity.getEntityData().set(PokemonEntity.getSPECIES(), pokemon.getSpecies().getResourceIdentifier().toString());
        entity.getEntityData().set(PokemonEntity.getASPECTS(), aspects);
        entity.getEntityData().set(PokemonEntity.getHIDE_LABEL(), true);
        // À son apparition, Cobblemon tourne un Pokémon dans une direction au hasard pendant une seconde.
        entity.setTicksLived(20);
        return entity;
    }

    private static ResourceLocation species(String name) {
        return name.contains(":") ? ResourceLocation.parse(name) : ResourceLocation.fromNamespaceAndPath("cobblemon", name);
    }

    boolean isHidden(Entity e) {
        if (e == mc.player) return BrollStudioClient.studio.director.hidesSelf();
        if (e.getId() >= 0) {
            boolean mine = e instanceof OwnableEntity o && o.getOwnerUUID() != null;
            return e instanceof Mob && !mine && e.getId() != aimed && BrollStudioClient.studio.director.hidesWild();
        }
        for (GameActor a : actors) if (a.entity == e) return a.hidden();
        return false;
    }

    @Override
    public double ground(double x, double y, double z) {
        // À flanc de colline, le point de départ peut être sous terre : on remonte jusqu'à l'air libre.
        double top = y + 3;
        while (top < y + 15 && mc.level.getBlockState(net.minecraft.core.BlockPos.containing(x, top, z)).isSuffocating(mc.level, net.minecraft.core.BlockPos.containing(x, top, z))) top++;
        var hit = mc.level.clip(new ClipContext(new Vec3(x, top, z), new Vec3(x, y - 8, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? y : hit.getLocation().y;
    }

    @Override
    public double clear(Vec a, Vec b) {
        Vec3 from = new Vec3(a.x(), a.y(), a.z()), to = new Vec3(b.x(), b.y(), b.z());
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        double length = from.distanceTo(to);
        return hit.getType() == HitResult.Type.MISS || length < .01 ? 1 : hit.getLocation().distanceTo(from) / length;
    }

    @Override
    public void effect(Scene.Effect effect, Subject at) {
        switch (effect) {
            case SMOKE -> {
                puff(ParticleTypes.LARGE_SMOKE, at, 90, .12);
                puff(ParticleTypes.POOF, at, 40, .15);
                sound(SoundEvents.GENERIC_EXPLODE.value(), at, .7f, .7f);
            }
            case DUST -> {
                puff(ParticleTypes.CAMPFIRE_COSY_SMOKE, new Subject(at.feet(), at.width() * 1.3, .3, at.yaw()), 14, .03);
                sound(SoundEvents.RAVAGER_STEP, at, 1.5f, .6f);
            }
            case FLASH -> {
                puff(ParticleTypes.FLASH, at, 2, 0);
                puff(ParticleTypes.END_ROD, at, 40, .2);
                sound(CobblemonSounds.POKE_BALL_HIT, at, 1, 1);
            }
            case SPARKLES -> {
                puff(ParticleTypes.END_ROD, at, 25, .06);
                puff(ParticleTypes.WAX_OFF, at, 25, 3);
                sound(SoundEvents.AMETHYST_BLOCK_CHIME, at, 1.5f, 1.2f);
            }
            case THUNDER -> {
                mc.level.setSkyFlashTime(3);
                sound(SoundEvents.LIGHTNING_BOLT_THUNDER, at, 4, .9f);
            }
            case BALL_THROW -> sound(CobblemonSounds.POKE_BALL_THROW, at, 1, 1);
            case BALL_SHAKE -> {
                puff(ParticleTypes.POOF, at, 3, .02);
                sound(SoundEvent.createVariableRangeEvent(species("poke_ball.shake")), at, 1, 1);
            }
            case BALL_CLICK -> sound(SoundEvent.createVariableRangeEvent(species("poke_ball.capture_succeeded")), at, 1, 1);
            default -> {}
        }
    }

    private void puff(ParticleOptions type, Subject s, int count, double speed) {
        var r = mc.level.random;
        for (int i = 0; i < count; i++) {
            mc.level.addAlwaysVisibleParticle(type, true, s.feet().x() + (r.nextDouble() - .5) * s.width() * 1.2, s.feet().y() + r.nextDouble() * s.height(),
                    s.feet().z() + (r.nextDouble() - .5) * s.width() * 1.2, r.nextGaussian() * speed, r.nextGaussian() * speed + speed * .3, r.nextGaussian() * speed);
        }
    }

    private void sound(SoundEvent event, Subject at, float volume, float pitch) {
        mc.level.playLocalSound(at.feet().x(), at.feet().y(), at.feet().z(), event, SoundSource.NEUTRAL, volume, pitch, false);
    }

    @Override
    public void ambience(long time, int weather) {
        if (!locked) {
            locked = true;
            realTime = mc.level.getDayTime();
            realRain = mc.level.getRainLevel(1);
            realThunder = mc.level.getThunderLevel(1) / Math.max(.01f, realRain);
        }
        this.time = time;
        this.weather = weather;
    }

    /** Le serveur renvoie l'heure et la météo chaque seconde : on les remet à chaque image. */
    void applyAmbience() {
        if (!locked) return;
        setTime(time >= 0 ? time : realTime);
        mc.level.setRainLevel(weather < 0 ? realRain : weather > 0 ? 1 : 0);
        mc.level.setThunderLevel(weather < 0 ? realThunder : weather > 1 ? 1 : 0);
    }

    private void setTime(long ticks) {
        mc.level.setDayTime(ticks);
    }

    /** L'heure du monde, pas celle de la scène en cours. */
    @Override
    public long time() {
        return locked ? realTime : mc.level.getDayTime();
    }

    @Override
    public int weather() {
        if (locked) return realRain < .2 ? 0 : realThunder > .9 ? 2 : 1;
        return mc.level.isThundering() ? 2 : mc.level.isRaining() ? 1 : 0;
    }

    @Override
    public void clearAmbience() {
        if (locked && mc.level != null) {
            time = -1;
            weather = -1;
            applyAmbience();
        }
        locked = false;
    }

    @Override
    public void begin(boolean record, int width, int height) {
        this.record = record;
        mc.setScreen(null);
        oldCamera = mc.options.getCameraType();
        oldHide = mc.options.hideGui;
        oldPause = mc.options.pauseOnLostFocus;
        // En vue extérieure, le jeu dessine le joueur et pas sa main.
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
        mc.options.pauseOnLostFocus = false;
        if (!record) return;
        oldVsync = mc.options.enableVsync().get();
        mc.getWindow().updateVsync(false);
        mc.getWindow().setFramerateLimit(260);
        oldWidth = mc.getWindow().getWidth();
        oldHeight = mc.getWindow().getHeight();
        size(width, height);
    }

    private void size(int width, int height) {
        mc.getWindow().setWidth(width);
        mc.getWindow().setHeight(height);
        mc.resizeDisplay();
    }

    @Override
    public void end() {
        mc.options.setCameraType(oldCamera);
        mc.options.hideGui = oldHide;
        mc.options.pauseOnLostFocus = oldPause;
        if (!record) return;
        record = false;
        mc.getWindow().updateVsync(oldVsync);
        mc.getWindow().setFramerateLimit(mc.options.framerateLimit().get());
        size(oldWidth, oldHeight);
    }

    @Override
    public void capture(Encoder encoder) throws IOException {
        var target = mc.getMainRenderTarget();
        ByteBuffer buffer = encoder.buffer();
        if (target.width * target.height * 4 != buffer.capacity()) throw new IOException("La fenêtre a changé de taille pendant le tournage");
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glPixelStorei(GL12C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glReadPixels(0, 0, target.width, target.height, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, buffer);
        encoder.submit(buffer);
    }

    @Override
    public void flush(Encoder encoder) {}

    @Override
    public void lockServer(boolean locked) {
        var server = mc.getSingleplayerServer();
        Gate.lock(locked && server != null && !server.isPublished());
    }

    @Override
    public boolean ready() {
        for (GameActor a : actors) if (a.entity instanceof ActorPlayer p && !p.dressed) return false;
        return mc.levelRenderer.hasRenderedAllSections();
    }

    @Override
    public double aspect() {
        return mc.getWindow().getWidth() / (double) mc.getWindow().getHeight();
    }

    @Override
    public void closeMenu() {
        mc.setScreen(null);
    }

    /** Les parties filmées et leur résumé. */
    void openGames() {
        io.github.yanney.brollstudio.ui.Menu.games();
        mc.setScreen(new StudioScreen(BrollStudioClient.studio));
    }

    @Override
    public void openMenu() {
        io.github.yanney.brollstudio.ui.Menu.sorting();
        mc.setScreen(new StudioScreen(BrollStudioClient.studio));
    }

    @Override
    public void toast(String key, Object... args) {
        if (mc.player != null) mc.gui.setOverlayMessage(Component.translatable(key, args), false);
    }

    @Override
    public String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    @Override
    public void openFolder(Path path) {
        try {
            Files.createDirectories(path);
            Util.getPlatform().openPath(path);
        } catch (IOException ignored) {
            // Le dossier sera créé au premier tournage.
        }
    }

    @Override
    public List<String> suggest(String typed) {
        String t = typed.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return List.of("player", "player:", "pokemon:", "mob:");
        if (t.startsWith("player:")) {
            String pseudo = Costume.parse(typed.trim().substring(7), folder()).pseudo();
            List<String> skins = new ArrayList<>();
            for (String skin : Costume.available(folder())) if (!t.endsWith("skin=" + skin.toLowerCase(Locale.ROOT))) skins.add("player:" + (pseudo.isEmpty() ? "" : pseudo + " ") + "skin=" + skin);
            return skins;
        }
        String name = t.startsWith("pokemon:") ? t.substring(8) : t;
        List<String> found = new ArrayList<>();
        for (var s : PokemonSpecies.getSpecies()) {
            String id = s.getResourceIdentifier().getPath();
            // Le modèle manque pour une partie du Pokédex : ne proposer que ceux qui existent.
            if (s.getImplemented() && id.startsWith(name) && !id.equals(name)) found.add("pokemon:" + id);
            if (found.size() >= 6) break;
        }
        if (t.startsWith("mob:")) {
            for (ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet()) if (id.getPath().startsWith(t.substring(4)) && found.size() < 6) found.add("mob:" + id);
        }
        return found;
    }

    @Override
    public void onGameThread(Runnable task) {
        mc.execute(task);
    }

    @Override
    public String version() {
        return FabricLoader.getInstance().getModContainer("brollstudio").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    @Override
    public boolean loading() {
        return mc.getOverlay() != null;
    }

    @Override
    public String worldName() {
        if (mc.getSingleplayerServer() != null) return mc.getSingleplayerServer().getWorldData().getLevelName();
        return mc.getCurrentServer() == null ? "" : mc.getCurrentServer().name;
    }

    @Override
    public long worldAge() {
        return mc.level.getGameTime();
    }

    @Override
    public String stillness() {
        if (mc.level != null || mc.getSingleplayerServer() != null || mc.getConnection() != null || loading() || mc.screen == null) return null;
        return mc.mouseHandler.xpos() + " " + mc.mouseHandler.ypos() + " " + System.identityHashCode(mc.screen);
    }

    @Override
    public boolean playing() {
        return mc.level != null;
    }

    @Override
    public void leave() {
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.setScreen(new TitleScreen());
    }

    @Override
    public void picture(Consumer<BufferedImage> done) {
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int w = image.getWidth(), h = image.getHeight();
            BufferedImage copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    copy.setRGB(x, y, (abgr & 0xFF) << 16 | abgr & 0xFF00 | abgr >> 16 & 0xFF);
                }
            }
            done.accept(copy);
        }
    }

    void heard(SoundInstance s, float range) {
        if (s.getSource() == SoundSource.MUSIC || s.isLooping()) return;
        Path ogg = ogg(s.getSound().getPath());
        if (ogg == null) return;
        boolean near = s.isRelative() || range == Float.POSITIVE_INFINITY;
        BrollStudioClient.studio.director.heard(ogg, Math.min(1, s.getVolume()), s.getPitch(), near ? null : new Vec(s.getX(), s.getY(), s.getZ()), range);
    }

    /** Copie le son hors des ressources du jeu, pour que ffmpeg puisse le lire. */
    private Path ogg(ResourceLocation id) {
        Path file = folder.resolve("cache").resolve(id.toString().replaceAll("[^a-z0-9._-]", "_"));
        if (Files.exists(file)) return file;
        try (InputStream in = mc.getResourceManager().open(id)) {
            Files.createDirectories(file.getParent());
            Files.copy(in, file);
            return file;
        } catch (IOException e) {
            return null;
        }
    }
}
