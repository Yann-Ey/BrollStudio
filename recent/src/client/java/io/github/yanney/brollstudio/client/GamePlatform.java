package io.github.yanney.brollstudio.client;

import net.minecraft.client.Screenshot;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.actor.Actor;
import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.actor.Costume;
import io.github.yanney.brollstudio.actor.Role;
import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.client.mixin.ClockAccessor;
import io.github.yanney.brollstudio.film.Encoder;
import io.github.yanney.brollstudio.film.Gate;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.Fight;
import io.github.yanney.brollstudio.scene.Scene;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.Locale;
import java.util.Set;

/** Minecraft 26.3. */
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
    private int oldWidth, oldHeight, oldLimit;
    /** Images demandées à la carte graphique et pas encore arrivées. */
    private int pending;
    private float swing = 9;
    private IOException captureError;
    private long time = -1;
    private int weather = -1;
    /** Ce qu'il faudra remettre après le tournage. */
    private boolean locked;
    private long realTime;
    private float realRain, realThunder;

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
        return false;
    }

    @Override
    public java.util.UUID player() {
        return mc.player.getUUID();
    }

    @Override
    public String dimension() {
        return mc.level.dimension().identifier().toString();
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

    /** Vrai seulement au tick où le coup part. */
    private boolean swings(LocalPlayer p) {
        float before = swing;
        swing = p.isSwinging() ? p.getSwingAnimation(1) : 9;
        return p.isSwinging() && swing < before;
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
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        for (Entity e : mc.level.entitiesForRendering()) if (e.getUUID().equals(id)) return GameActor.subject(e, partial);
        return null;
    }

    @Override
    public CameraPose view() {
        var camera = mc.gameRenderer.mainCamera();
        Vec3 at = camera.position();
        return new CameraPose(new Vec(at.x, at.y, at.z), camera.yRot(), camera.xRot(), mc.options.fov().get());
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
        return null;
    }

    @Override
    public boolean solid(int x, int z) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > mc.level.getMinY();
    }

    @Override
    public ActorFrame sample() {
        LocalPlayer p = mc.player;
        int flags = (p.isCrouching() ? ActorFrame.SNEAK : 0) | (p.isSprinting() ? ActorFrame.SPRINT : 0) | (swings(p) ? ActorFrame.SWING : 0)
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
            case Role.MOB -> {
                Identifier id = Identifier.tryParse(role.name().toLowerCase(Locale.ROOT));
                EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                Entity made = type == null ? null : type.create(mc.level, EntitySpawnReason.COMMAND);
                if (made instanceof Mob mob) mob.setNoAi(false);
                yield made;
            }
            case Role.ITEM -> {
                ItemEntity item = new ItemEntity(mc.level, at.x(), at.y(), at.z(), new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(role.name()))));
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

    boolean isHidden(Entity e) {
        if (e == mc.player) return BrollStudioClient.studio.director.hidesSelf();
        if (e.getId() >= 0) {
            boolean mine = e instanceof OwnableEntity o && o.getOwnerReference() != null;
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
                puff(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), at, 2, 0);
                puff(ParticleTypes.END_ROD, at, 40, .2);
                sound(SoundEvents.FIREWORK_ROCKET_BLAST, at, 1, 1);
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
            default -> {}
        }
    }

    private void puff(ParticleOptions type, Subject s, int count, double speed) {
        var r = mc.level.getRandom();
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
            realTime = mc.level.getOverworldClockTime();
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
        mc.level.registryAccess().get(WorldClocks.OVERWORLD).ifPresent(clock ->
                ((ClockAccessor) mc.level.clockManager().getInstance(clock)).brollstudio$setTicks(ticks));
    }

    /** L'heure du monde, pas celle de la scène en cours. */
    @Override
    public long time() {
        return locked ? realTime : mc.level.getOverworldClockTime();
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
        mc.gui.setScreen(null);
        oldCamera = mc.options.getCameraType();
        oldHide = mc.gui.hud.isHidden();
        oldPause = mc.options.pauseOnLostFocus;
        // En vue extérieure, le jeu dessine le joueur et pas sa main.
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if (!oldHide) mc.gui.hud.toggle();
        mc.options.pauseOnLostFocus = false;
        if (!record) return;
        oldVsync = mc.options.enableVsync().get();
        oldLimit = mc.options.framerateLimit().get();
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        oldWidth = mc.getWindow().getWidth();
        oldHeight = mc.getWindow().getHeight();
        size(width, height);
    }

    private void size(int width, int height) {
        mc.getWindow().setWidth(width);
        mc.getWindow().setHeight(height);
        mc.resizeGui();
    }

    @Override
    public void end() {
        mc.options.setCameraType(oldCamera);
        if (mc.gui.hud.isHidden() != oldHide) mc.gui.hud.toggle();
        mc.options.pauseOnLostFocus = oldPause;
        if (!record) return;
        record = false;
        mc.options.enableVsync().set(oldVsync);
        mc.options.framerateLimit().set(oldLimit);
        size(oldWidth, oldHeight);
    }

    @Override
    public void capture(Encoder encoder) throws IOException {
        var target = mc.gameRenderer.mainRenderTarget();
        GpuTexture texture = target.getColorTexture();
        long size = (long) target.width * target.height * 4;
        if (texture == null || texture.getFormat().blockSize() != 4) throw new IOException("Image illisible");
        await(3);
        GpuBuffer gpu = RenderSystem.getDevice().createBuffer(() -> "B-roll", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size);
        pending++;
        // Les images reviennent dans l'ordre où elles ont été demandées.
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, gpu, 0L, () -> {
            pending--;
            try (GpuBufferSlice.MappedView view = gpu.map(true, false)) {
                ByteBuffer frame = encoder.buffer();
                if (frame.capacity() != size) throw new IOException("La fenêtre a changé de taille pendant le tournage");
                frame.clear();
                frame.put(view.data().slice(0, (int) size));
                encoder.submit(frame);
            } catch (IOException e) {
                captureError = e;
            }
            gpu.close();
        }, 0);
    }

    private void await(int allowed) throws IOException {
        long end = System.nanoTime() + 10_000_000_000L;
        while (pending > allowed && captureError == null && System.nanoTime() < end) {
            RenderSystem.executePendingTasks();
            if (pending > allowed) LockSupport.parkNanos(200_000);
        }
        IOException e = captureError;
        captureError = null;
        if (e != null) throw e;
        if (pending > allowed) throw new IOException("La carte graphique ne rend plus les images");
    }

    @Override
    public void flush(Encoder encoder) throws IOException {
        await(0);
    }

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
        mc.gui.setScreen(null);
    }

    /** Les parties filmées et leur résumé. */
    void openGames() {
        io.github.yanney.brollstudio.ui.Menu.games();
        mc.gui.setScreen(new StudioScreen(BrollStudioClient.studio));
    }

    @Override
    public void openMenu() {
        io.github.yanney.brollstudio.ui.Menu.sorting();
        mc.gui.setScreen(new StudioScreen(BrollStudioClient.studio));
    }

    @Override
    public void toast(String key, Object... args) {
        if (mc.player != null) mc.gui.hud.setOverlayMessage(Component.translatable(key, args), false);
    }

    @Override
    public String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    @Override
    public void openFolder(Path path) {
        try {
            Files.createDirectories(path);
            Blaze3D.openPath(path);
        } catch (IOException ignored) {
            // Le dossier sera créé au premier tournage.
        }
    }

    @Override
    public List<String> suggest(String typed) {
        String t = typed.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return List.of("player", "player:", "mob:");
        if (t.startsWith("player:")) {
            String pseudo = Costume.parse(typed.trim().substring(7), folder()).pseudo();
            List<String> skins = new ArrayList<>();
            for (String skin : Costume.available(folder())) if (!t.endsWith("skin=" + skin.toLowerCase(Locale.ROOT))) skins.add("player:" + (pseudo.isEmpty() ? "" : pseudo + " ") + "skin=" + skin);
            return skins;
        }
        List<String> found = new ArrayList<>();
        String name = t.startsWith("mob:") ? t.substring(4) : t;
        for (Identifier id : BuiltInRegistries.ENTITY_TYPE.keySet()) if (id.getPath().startsWith(name) && found.size() < 6) found.add("mob:" + id);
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
        return mc.gui.overlay() != null;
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
        if (mc.level != null || mc.getSingleplayerServer() != null || mc.getConnection() != null || loading() || mc.gui.screen() == null) return null;
        return mc.mouseHandler.xpos() + " " + mc.mouseHandler.ypos() + " " + System.identityHashCode(mc.gui.screen());
    }

    @Override
    public boolean playing() {
        return mc.level != null;
    }

    @Override
    public void leave() {
        mc.disconnectFromWorld(Component.empty());
    }

    @Override
    public void picture(Consumer<BufferedImage> done) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
                copy.setRGB(0, 0, copy.getWidth(), copy.getHeight(), image.getPixels(), 0, copy.getWidth());
                done.accept(copy);
            }
        });
    }

    void heard(SoundInstance s, float range) {
        if (s.getSource() == SoundSource.MUSIC || s.isLooping()) return;
        Path ogg = ogg(s.getSound().getPath());
        if (ogg == null) return;
        boolean near = s.isRelative() || range == Float.POSITIVE_INFINITY;
        BrollStudioClient.studio.director.heard(ogg, Math.min(1, s.getVolume()), s.getPitch(), near ? null : new Vec(s.getX(), s.getY(), s.getZ()), range);
    }

    /** Copie le son hors des ressources du jeu, pour que ffmpeg puisse le lire. */
    private Path ogg(Identifier id) {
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
