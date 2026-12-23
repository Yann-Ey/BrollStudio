package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.film.Shaders;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.model.Bones;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.FacePaint;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Framing;
import io.github.yanney.photostudio.model.Pixels;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Scout;
import io.github.yanney.photostudio.model.Sunlight;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Profiles;
import io.github.yanney.photostudio.model.Shoot;
import io.github.yanney.photostudio.model.Stance;
import io.github.yanney.photostudio.model.Strike;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Branche le studio sur Minecraft 1.21.1 et Cobblemon. */
final class Stage implements Game {
    private static final long MOST_COPIED = 128 * 128 * 128;
    /** Une case du damier sous une image transparente. */
    private static final int TILE = 8;
    /** Les animations de Cobblemon les plus utiles d'abord. */
    private static final List<String> ACTIONS = List.of("cry", "battle_cry", "physical", "special", "status", "recoil", "faint");
    /** Le jeu n'en dessine rien. */
    private static final Set<EntityType<?>> INVISIBLE = Set.of(EntityType.MARKER, EntityType.INTERACTION, EntityType.AREA_EFFECT_CLOUD, EntityType.BLOCK_DISPLAY, EntityType.ITEM_DISPLAY, EntityType.TEXT_DISPLAY, EntityType.ITEM, EntityType.FALLING_BLOCK, EntityType.FISHING_BOBBER);
    /** Ces poses de Cobblemon servent à ses menus. */
    private static final Set<String> MENU_POSES = Set.of("NONE", "OPEN", "PROFILE", "PORTRAIT");

    private final Minecraft mc = Minecraft.getInstance();
    final Studio studio;
    final Cast cast;
    final Props props;
    final Outfit outfit;
    final Faces faces = new Faces();
    final Attacks attacks;
    final View view = new View();
    private final Map<Integer, List<Limbs.Spot>> spots = new HashMap<>();
    private boolean open;
    /** L'écran où dessiner, et le même quand c'est celui du studio. */
    private BoardScreen board;
    private StudioScreen screen;
    /** Le voyage en cours vers un temps fort, ou {@code null}. */
    private Trip trip;
    /** Les coins de la zone à recopier. */
    private final BlockPos[] corners = new BlockPos[2];
    private final Map<String, List<String>> known = new HashMap<>();
    private final Map<String, ItemStack> icons = new HashMap<>();
    /** Des joueurs qui ne sont pas dans la scène, seulement pour leur visage dans les menus. */
    private final Map<String, FigurePlayer> heads = new HashMap<>();
    /** Où étaient les personnages posés au sol à l'image d'avant. */
    private final Map<Integer, Vec3> stood = new HashMap<>();
    private Shooting shooting;
    private boolean benching;
    /** Vrai pendant qu'on dessine un personnage à part : ses membres ne sont pas relevés. */
    boolean aside;

    private CameraType oldCamera;
    private boolean oldHide, oldBob, oldPause;
    private double oldLight;
    final Monitor monitor;
    private final Wardrobe wardrobe = new Wardrobe(this);
    private final Gallery gallery = new Gallery();
    /** Où garder ce que la caméra voit, avant le prochain dessin du menu, ou {@code null}. */
    private Path snapshot;
    private long snapshotAsked;
    private int snapshotFrames;
    /** La vue gardée qu'on dessine pour le moniteur, ou {@code null}. */
    private PhotoScene.Shot watched;
    /** Combien de blocs du monde le jeu montre fissurés pour nous. */
    private int cracked;
    private long realTime;
    /** De combien le shader penche la course du soleil. */
    private float sunTilt;
    private float realRain, realThunder;

    Stage() {
        studio = new Studio(this, FabricLoader.getInstance().getGameDir().resolve("photostudio"));
        cast = new Cast(this);
        props = new Props(this);
        outfit = new Outfit(this);
        attacks = new Attacks(this);
        monitor = new Monitor(studio);
    }

    boolean open() {
        return open;
    }

    void enter() {
        studio.wake();
        PhotoScene last = studio.scene;
        PhotoScene.Shot eye = viewer();
        // Ailleurs que dans sa partie filmée, un temps fort est une scène comme une autre : ce qu'on y change ne le touche plus.
        if (last.take != null && !last.take.reel.equals(replay())) last.take = null;
        if (last.blank() || last.versions() == 1 && last.figures.isEmpty()) {
            // Un ciel et des vues gardées, sans personnage : ils restent où ils sont, et on part de ses yeux.
            last.camera = eye;
        } else if (last.take == null && mc.player.getEyePosition().distanceTo(new Vec3(last.camera.x, last.camera.y, last.camera.z)) > Studio.FAR) {
            eye.pitch = last.camera.pitch;
            eye.fov = last.camera.fov;
            last.moveTo(eye);
            last.camera = eye;
        }
        // Des fichiers ont pu être ajoutés entre-temps.
        known.clear();
        attacks.clear();
        studio.history.reset("");
        studio.commit();
        studio.opened();
        studio.notice = "";

        oldCamera = mc.options.getCameraType();
        oldHide = mc.options.hideGui;
        oldBob = mc.options.bobView().get();
        oldPause = mc.options.pauseOnLostFocus;
        oldLight = mc.options.gamma().get();
        realTime = mc.level.getDayTime();
        realRain = mc.level.getRainLevel(1);
        realThunder = mc.level.getThunderLevel(1) / Math.max(.01f, realRain);
        // En vue extérieure, le jeu dessine le joueur et pas sa main.
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
        mc.options.bobView().set(false);
        mc.options.pauseOnLostFocus = false;
        // Avant de dessiner la main, le jeu efface la profondeur : le détourage et le ciel en ont besoin.
        mc.gameRenderer.setRenderHand(false);
        open = true;
        board = screen = new StudioScreen(this);
        mc.setScreen(screen);
    }

    void leave() {
        if (!open) return;
        if (shooting != null) shooting.stop();
        shooting = null;
        open = false;
        mc.options.setCameraType(oldCamera);
        mc.options.hideGui = oldHide;
        mc.options.bobView().set(oldBob);
        mc.options.pauseOnLostFocus = oldPause;
        mc.options.gamma().set(oldLight);
        mc.gameRenderer.setRenderHand(true);
        if (mc.level != null) sky(realTime, realRain, realThunder);
        cracks(List.of());
        FarClouds.hide(false);
        monitor.close();
        zoom();
        cast.clear();
        attacks.clear();
        props.clear();
        gallery.clear();
        board = screen = null;
        spots.clear();
        heads.clear();
        stood.clear();
        studio.commit();
        studio.saveLast();
        // Garder la scène demande son image : elle montrerait la prochaine scène, pas celle-ci.
        snapshot = null;
    }

    boolean paused() {
        return shooting != null || studio.settings.freeze && studio.scene.figures.stream().noneMatch(f -> f.alive && !f.isAttack());
    }

    /** Avant chaque image. */
    void frame() {
        if (mc.level == null || mc.player == null) return;
        zoom();
        PhotoScene s = studio.scene;
        if (shooting == null) land(s);
        s.tether();
        attacks.choose(s);
        cast.sync(s, false);
        attacks.play(s);
        mc.options.gamma().set(s.light < 0 ? oldLight : (double) s.light);
        sky(s.time(realTime), s.weather < 0 ? realRain * s.rain : s.weather > 0 ? s.rain : 0, s.weather < 0 ? realThunder : s.weather > 1 ? 1 : 0);
        // Arrêté, le jeu ne referait pas la lumière du sol : elle resterait à l'heure de la version d'avant.
        mc.gameRenderer.lightTexture().updateLightTexture = true;
        cracks(s.cracks);
        FarClouds.hide(s.ownClouds());
        sunTilt = Shaders.sunTilt();
        if (shooting != null) Shaders.freeze();
    }

    /** Ceux qui doivent rester au sol y retournent dès qu'on les déplace. */
    private void land(PhotoScene s) {
        for (Figure f : s.figures) {
            Vec3 now = new Vec3(f.x, f.y, f.z);
            if (!f.falls || now.equals(stood.get(f.id))) continue;
            toGround(f);
            stood.put(f.id, new Vec3(f.x, f.y, f.z));
        }
    }

    /** La hauteur, en pixels du menu, où tout l'écran du studio tient à l'aise. */
    private static final int ROOM = 480;

    /** La taille du menu, le temps du studio. */
    private void zoom() {
        // Pendant une photo, la fenêtre a une autre taille : le jeu s'en occupe.
        if (shooting != null) return;
        var w = mc.getWindow();
        int wanted = !open ? mc.options.guiScale().get() : studio.settings.zoom > 0 ? studio.settings.zoom : Math.max(1, w.getHeight() / ROOM);
        int scale = w.calculateScale(wanted, mc.isEnforceUnicode());
        if (w.getGuiScale() == scale) return;
        w.setGuiScale(scale);
        if (open && mc.screen != null) mc.screen.resize(mc, w.getGuiScaledWidth(), w.getGuiScaledHeight());
    }

    PhotoScene.Shot eyes() {
        return watched != null ? watched : studio.scene.camera;
    }

    @Override
    public float sunHeading() {
        return Sunlight.heading(studio.scene.time(realTime), sunTilt);
    }

    /** De combien tourner ce qui se trouve dans ce sens-là, pour la caméra qui regarde en ce moment. */
    float skyTurn(float heading) {
        PhotoScene s = studio.scene;
        return s.sunTied ? Sunlight.turn(heading, eyes().yaw, s.sunAt) : s.sunTurn;
    }

    void before(DeltaTracker delta) {
        if (watched != null || shooting != null || !monitor.due()) return;
        watched = monitor.shot();
        aside = true;
        try {
            monitor.draw(delta);
        } finally {
            watched = null;
            aside = false;
        }
    }

    /** Le jeu sait déjà montrer un bloc que quelqu'un casse. Il l'oublie au bout de vingt secondes : on le lui redit. */
    private void cracks(List<PhotoScene.Crack> list) {
        for (int i = 0; i < Math.max(cracked, list.size()); i++) {
            // Nos numéros sont négatifs : ce ne sont ceux d'aucun joueur.
            if (i < list.size()) mc.levelRenderer.destroyBlockProgress(-7000 - i, new BlockPos(list.get(i).x(), list.get(i).y(), list.get(i).z()), Math.min(9, list.get(i).level() - 1));
            else mc.levelRenderer.destroyBlockProgress(-7000 - i, BlockPos.ZERO, -1);
        }
        cracked = list.size();
    }

    private void sky(long time, float rain, float thunder) {
        mc.level.setDayTime(time);
        mc.level.setRainLevel(rain);
        mc.level.setThunderLevel(thunder);
    }

    double fov() {
        double photo = eyes().fov;
        return shooting != null ? photo : Framing.windowFov(photo, studio.settings.aspect(), mc.getWindow().getWidth() / (double) mc.getWindow().getHeight());
    }

    boolean fogless() {
        return shooting != null && shooting.fogless() || open && studio.scene.noFog;
    }

    void worldDrawn() {
        if (shooting != null) shooting.worldDrawn();
    }

    /** Les attaques, avec les particules du monde. */
    void sparks() {
        // Une image de l'ombre, ou du décor seul, n'en a pas.
        if (shooting == null || shooting.sparks()) attacks.draw(studio.scene.figures.stream().filter(f -> shown(null, f)).toList(), false);
    }

    boolean ghosts() {
        return shooting != null && shooting.ghosts();
    }

    boolean still() {
        return shooting != null && !shooting.filming();
    }

    /** @return {@code null} pour laisser le jeu décider */
    Boolean shown(Entity e, Figure f) {
        if (f != null) return shooting != null ? shooting.shows(f) : !f.hidden;
        if (e == mc.player) return studio.settings.hideSelf ? false : null;
        boolean hide = e instanceof ItemEntity ? studio.settings.hideItems : e instanceof ExperienceOrb ? studio.settings.hideOrbs : studio.settings.hideMobs && (e instanceof LivingEntity && !(e instanceof ArmorStand) || e instanceof EmptyPokeBallEntity);
        return hide ? false : null;
    }

    // Membres

    void remember(Figure f, Limbs limbs, PoseStack pose) {
        if (!aside) spots.put(f.id, limbs.spots(f, pose));
    }

    /** @return une liste à remplir, ou {@code null} si ce dessin n'est pas celui de l'écran */
    List<Limbs.Spot> remember(Figure f) {
        if (aside || !open) return null;
        List<Limbs.Spot> found = new ArrayList<>();
        spots.put(f.id, found);
        return found;
    }

    /** Un nouveau corps n'a pas les membres du précédent : certains n'en ont aucun. */
    void forget(int id) {
        spots.remove(id);
    }

    List<Limbs.Spot> spots(Figure f) {
        return spots.getOrDefault(f.id, List.of());
    }

    @Override
    public List<Part> parts(Figure f) {
        List<Part> all = new ArrayList<>();
        // Seuls les modèles à forme humaine de Minecraft ont besoin d'un coude ajouté : ceux de Cobblemon ont déjà le leur.
        boolean human = spots(f).stream().anyMatch(s -> s.key().equals(Poses.UPPER));
        for (Limbs.Spot s : spots(f)) {
            if (s.key().endsWith(Poses.LOW)) continue;
            all.add(new Part(s.key(), name(s.key()), human && Poses.folds(s.key())));
        }
        if (!f.isBody()) return all;
        // Sur un corps humain, l'armure suit les membres : seuls les objets en main se règlent à part.
        for (int slot = 0; slot < (human ? 2 : Figure.GEAR); slot++) if (!f.gear[slot].isBlank()) all.add(new Part(Bones.key(slot), name(Bones.key(slot)), false));
        if (!human && !f.isPlayer() && !f.cape.isEmpty() && !f.cape.equals(Figure.NO_CAPE)) all.add(new Part(Bones.CAPE, name(Bones.CAPE), false));
        return all;
    }

    /** Les membres d'un Pokémon ont des noms anglais comme {@code arm_left2} : on traduit mot par mot. */
    String name(String key) {
        String known = textOrNull("photostudio.limb." + key);
        if (known != null) return known;
        StringBuilder out = new StringBuilder();
        for (String word : key.substring(key.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT).split("[_ -]+|(?<=[a-z])(?=[0-9])")) {
            String translated = textOrNull("photostudio.word." + word);
            out.append(out.isEmpty() ? "" : " ").append(translated == null ? word : translated);
        }
        return out.isEmpty() ? key : Character.toUpperCase(out.charAt(0)) + out.substring(1);
    }

    @Override
    public String poseName(String pose) {
        return name(pose);
    }

    @Override
    public List<String> stances(Figure f) {
        if (f.isPlayer()) return List.of("", "CROUCHING");
        if (!f.isPokemon()) return List.of();
        List<String> all = new ArrayList<>(List.of(""));
        for (PoseType t : PoseType.values()) if (t != PoseType.STAND && !MENU_POSES.contains(t.name())) all.add(t.name());
        // Chaque modèle a aussi ses propres poses : en combat, dans l'eau, posé sur du sable…
        if (cast.entity(f) instanceof PokemonEntity p && p.getDelegate() instanceof PokemonClientDelegate state && state.getCurrentModel() != null)
            state.getCurrentModel().getPoses().keySet().stream().filter(Stance::useful).sorted().map(Stance::named).forEach(all::add);
        // Le modèle n'est chargé qu'à sa première image.
        if (!all.contains(f.stance)) all.add(f.stance);
        return all;
    }

    // Textes et propositions

    @Override
    public String text(String key, Object... args) {
        return I18n.get(key, args);
    }

    @Override
    public String textOrNull(String key) {
        return I18n.exists(key) ? I18n.get(key) : null;
    }

    @Override
    public List<String> actions(Figure f) {
        if (!f.isPokemon()) return List.of();
        List<String> all = new ArrayList<>(List.of(""));
        if (cast.entity(f) instanceof PokemonEntity p && p.getDelegate() instanceof PokemonClientDelegate state && state.getCurrentModel() != null) {
            Set<String> known = state.getCurrentModel().getAnimations().keySet();
            for (String a : ACTIONS) if (known.contains(a)) all.add(a);
            known.stream().filter(a -> !all.contains(a)).sorted().forEach(all::add);
        }
        // Le modèle n'est chargé qu'à sa première image.
        if (!all.contains(f.action)) all.add(f.action);
        return all;
    }

    private static String shortId(ResourceLocation id) {
        return id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
    }

    @Override
    public List<String> catalog(String kind) {
        List<String> all = new ArrayList<>();
        switch (kind) {
            case Figure.POKEMON -> {
                List<Species> species = new ArrayList<>(PokemonSpecies.getSpecies());
                species.sort(java.util.Comparator.comparingInt(Species::getNationalPokedexNumber));
                // Le modèle manque pour une partie du Pokédex : ne proposer que ceux qui existent.
                for (Species s : species) if (s.getImplemented()) all.add(Lineage.name(s.getResourceIdentifier()));
            }
            case Figure.MOB, Figure.ENTITY -> {
                boolean living = kind.equals(Figure.MOB);
                for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                    // Seuls les êtres vivants ont ces caractéristiques : ni flèches, ni bateaux.
                    if (type != EntityType.PLAYER && DefaultAttributes.hasSupplier(type) == living && (living || !INVISIBLE.contains(type))) all.add(shortId(BuiltInRegistries.ENTITY_TYPE.getKey(type)));
                }
                java.util.Collections.sort(all);
            }
            case Figure.BLOCK -> {
                for (Block b : BuiltInRegistries.BLOCK) if (!b.defaultBlockState().isAir() && (b.asItem() != Items.AIR || !b.defaultBlockState().getFluidState().isEmpty() || b instanceof BaseFireBlock)) all.add(shortId(BuiltInRegistries.BLOCK.getKey(b)));
            }
            case Figure.ITEM -> {
                files(Trinkets.FOLDER).forEach(f -> all.add(Figure.TRINKETS + f));
                for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR) all.add(shortId(BuiltInRegistries.ITEM.getKey(i)));
            }
            case Figure.PARTICLE -> {
                Set<String> names = new java.util.TreeSet<>();
                // flame_0, flame_1… sont les étapes d'une même particule.
                for (ResourceLocation id : mc.getResourceManager().listResources("textures/particle", r -> r.getPath().endsWith(".png")).keySet()) {
                    names.add(shortId(id.withPath(p -> p.substring("textures/particle/".length(), p.length() - 4).replaceFirst("_[0-9]+$", ""))));
                }
                all.addAll(names);
            }
            case Figure.STRUCTURE -> {
                all.addAll(files(Blueprint.FOLDER));
                all.addAll(Blueprint.known());
            }
            case Figure.IMAGE -> all.addAll(files(Props.IMAGES));
            case Figure.ATTACK -> all.addAll(attacks.arsenal.names());
            case Effects.KIND -> {
                return attacks.arsenal.effects().stream().map(Figure.ATTACK::concat).toList();
            }
            case Figure.BALL -> all.addAll(Balls.names());
            case Figure.MODEL -> all.addAll(files(Statue.FOLDER));
            default -> {}
        }
        return all.stream().map(kind::concat).toList();
    }

    @Override
    public String roleName(String role) {
        String what = role.substring(role.indexOf(':') + 1);
        if (role.startsWith(Figure.ATTACK)) return attacks.arsenal.title(what);
        if (role.startsWith(Figure.BALL)) return stack(role).getHoverName().getString();
        if (role.startsWith(Figure.ITEM + Figure.TRINKETS)) return what.substring(Figure.TRINKETS.length()).replaceFirst("(?i)\\.(png|bbmodel|geo\\.json)$", "").replace('_', ' ');
        ResourceLocation id = ResourceLocation.tryParse(what);
        if (id == null) return what;
        if (role.startsWith(Figure.POKEMON)) {
            Species s = Lineage.species(what);
            return s == null ? what : s.getTranslatedName().getString();
        }
        if (role.startsWith(Figure.MOB) || role.startsWith(Figure.ENTITY)) return BuiltInRegistries.ENTITY_TYPE.get(id).getDescription().getString();
        if (role.startsWith(Figure.BLOCK)) return BuiltInRegistries.BLOCK.get(id).getName().getString();
        if (role.startsWith(Figure.ITEM)) return BuiltInRegistries.ITEM.get(id).getDescription().getString();
        if (role.startsWith(Figure.PARTICLE)) {
            String known = textOrNull("photostudio.particle." + what);
            return known != null ? known : what.replace('_', ' ');
        }
        // « minecraft:village/plains/houses/plains_small_house_1 » : la fin suffit à la reconnaître.
        return role.startsWith(Figure.STRUCTURE) && what.indexOf(':') > 0 ? what.substring(what.lastIndexOf('/') + 1).replace('_', ' ') + " (" + what.replaceFirst("^minecraft:", "") + ")" : what;
    }

    @Override
    public void icon(String role, int x, int y, int size) {
        if (board == null) return;
        if (role.startsWith(Figure.PLAYER)) board.face(player(role).getSkin().texture(), null, false, x, y, size);
        else board.icon(icons.computeIfAbsent(role, this::stack), x, y, size);
    }

    @Override
    public void body(String role, boolean back, int x, int y, int tall) {
        if (board != null) board.body(player(role).getSkin(), back, x, y, tall);
    }

    @Override
    public void face(Figure f, Face face, int x, int y, int size) {
        if (screen == null) return;
        ResourceLocation skin = player(f.role).getSkin().texture();
        screen.face(skin, face == null || face.neutral() ? null : faces.image(skin, face), face != null && face.front, x, y, size);
    }

    @Override
    public FacePaint.Traits features(Figure f) {
        return faces.traits(player(f.role).getSkin().texture());
    }

    private FigurePlayer player(String role) {
        for (Figure f : studio.scene.figures) if (f.role.equals(role) && cast.entity(f) instanceof FigurePlayer p) return p;
        return heads.computeIfAbsent(role, r -> new FigurePlayer(mc.level, Costume.parse(r.substring(Figure.PLAYER.length()), studio.folder)));
    }

    @Override
    public boolean suits(String role, int slot) {
        ItemStack stack = props.item(role.substring(role.indexOf(':') + 1));
        Equipable worn = Equipable.get(stack);
        if (slot < 2) return stack.isDamageableItem() && (worn == null || worn.getEquipmentSlot() == EquipmentSlot.OFFHAND);
        return worn != null && worn.getEquipmentSlot() == Cast.SLOTS[slot];
    }

    @Override
    public boolean human(Figure f) {
        return cast.entity(f) instanceof LivingEntity e && Outfit.human(e);
    }

    @Override
    public void copyTexture(Figure f) {
        Entity e = cast.entity(f);
        if (e == null) return;
        ResourceLocation from = mc.getEntityRenderDispatcher().getRenderer(e).getTextureLocation(e);
        Path to = studio.folder.resolve(Props.TEXTURES);
        String name = Studio.clean(f.title());
        try (InputStream in = mc.getResourceManager().open(from)) {
            Files.createDirectories(to);
            Path file = to.resolve(name + ".png");
            // Une image déjà repeinte n'est jamais remplacée.
            for (int i = 2; Files.exists(file); i++) file = to.resolve(name + "-" + i + ".png");
            Files.copy(in, file);
            f.coat = file.getFileName().toString();
            studio.notice = text("photostudio.saved", f.coat);
            openFolder(to);
        } catch (IOException wrong) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Image introuvable : " + from, wrong);
            studio.notice = text("photostudio.error.write", name);
        }
    }

    private ItemStack stack(String role) {
        String what = role.substring(role.indexOf(':') + 1);
        if (role.startsWith(Figure.POKEMON)) {
            Species s = Lineage.species(what);
            return s == null ? ItemStack.EMPTY : PokemonItem.from(s, Lineage.aspects(what), 1, null);
        }
        if (role.startsWith(Figure.ATTACK)) return attacks.arsenal.icon(what);
        // Chaque Ball a un objet du même nom.
        if (role.startsWith(Figure.BALL)) return new ItemStack(BuiltInRegistries.ITEM.get(Lineage.id(what)));
        if (what.startsWith(Figure.TRINKETS)) return props.item(what);
        ResourceLocation id = ResourceLocation.tryParse(what);
        if (id == null) return ItemStack.EMPTY;
        if (role.startsWith(Figure.ITEM)) return new ItemStack(BuiltInRegistries.ITEM.get(id));
        if (role.startsWith(Figure.BLOCK)) {
            Block b = BuiltInRegistries.BLOCK.get(id);
            return new ItemStack(b == Blocks.WATER ? Items.WATER_BUCKET : b == Blocks.LAVA ? Items.LAVA_BUCKET : b instanceof BaseFireBlock ? Items.FLINT_AND_STEEL : b.asItem());
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
        SpawnEggItem egg = SpawnEggItem.byId(type);
        // Une flèche, un bateau ou un cadre ont un objet du même nom.
        Item same = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.NAME_TAG);
        return new ItemStack(egg != null ? egg : same == Items.AIR ? Items.NAME_TAG : same);
    }

    @Override
    public void guide(String name, int x, int y, int w, int h, float strength) {
        Props.Picture p = props.picture(Props.GUIDES, name);
        if (p != null && screen != null) screen.picture(p.id(), x, y, w, h, strength);
    }

    @Override
    public List<String> files(String folder) {
        Path root = studio.folder.resolve(folder);
        String ends = folder.equals(Blueprint.FOLDER) ? ".*\\.(nbt|schem|litematic)" : folder.equals(Statue.FOLDER) ? Statue.FILES : folder.equals(Trinkets.FOLDER) ? Trinkets.FILES : ".*\\.(png|jpe?g)";
        try (var files = Files.list(root)) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.toLowerCase(Locale.ROOT).matches(ends)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    void bring(Path file) {
        String name = file.getFileName().toString(), low = name.toLowerCase(Locale.ROOT);
        // Sur les réglages d'un joueur, une image de la taille d'un skin l'habille ; une autre devient un panneau.
        String skin = screen != null && screen.dressing() && low.endsWith(".png") ? wardrobe.dropped(file) : null;
        if (skin != null) {
            screen.wear(skin);
            return;
        }
        boolean trinket = screen != null && screen.addingItems() && low.matches(Trinkets.FILES);
        String folder = trinket ? Trinkets.FOLDER : low.matches(Statue.FILES) ? Statue.FOLDER : low.matches(".*\\.(nbt|schem|litematic)") ? Blueprint.FOLDER : low.matches(".*\\.(png|jpe?g)") ? Props.IMAGES : null;
        if (folder == null) {
            studio.notice = text("photostudio.error.kind", name);
            return;
        }
        try {
            Path to = studio.folder.resolve(folder);
            Files.createDirectories(to);
            // Un fichier du même nom est remplacé : c'est la nouvelle version qu'on vient de lâcher.
            if (!file.toAbsolutePath().normalize().equals(to.resolve(name).toAbsolutePath().normalize())) Files.copy(file, to.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            studio.notice = text("photostudio.error.write", name);
            return;
        }
        props.forget(folder + "/" + name);
        known.clear();
        studio.add((trinket ? Figure.ITEM + Figure.TRINKETS : folder.equals(Statue.FOLDER) ? Figure.MODEL : folder.equals(Blueprint.FOLDER) ? Figure.STRUCTURE : Figure.IMAGE) + name);
    }

    // Blocs

    @Override
    public List<Trait> traits(Figure f) {
        if (f.isPokemon()) return Lineage.traits(f.subject());
        if (!f.role.startsWith(Figure.BLOCK)) return List.of();
        BlockState s = Props.block(f.subject().trim());
        if (s == null) return List.of();
        List<Trait> all = new ArrayList<>();
        for (Property<?> p : s.getProperties()) all.add(trait(s, p));
        return all;
    }

    private static <T extends Comparable<T>> Trait trait(BlockState s, Property<T> p) {
        return new Trait(p.getName(), p.getName(s.getValue(p)), p.getPossibleValues().stream().map(p::getName).toList());
    }

    @Override
    public String withTrait(String role, String name, String value) {
        if (role.startsWith(Figure.POKEMON)) return Figure.POKEMON + Lineage.with(role.substring(Figure.POKEMON.length()), name, value);
        BlockState s = Props.block(role.substring(Figure.BLOCK.length()).trim());
        Property<?> p = s == null ? null : s.getBlock().getStateDefinition().getProperty(name);
        return p == null ? role : Figure.BLOCK + BlockStateParser.serialize(with(s, p, value)).replaceFirst("^minecraft:", "");
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }

    @Override
    public List<Trait> gearTraits(String item) {
        ItemStack stack = props.item(item);
        return stack.isEmpty() ? List.of() : Gear.traits(stack, item);
    }

    @Override
    public String withGear(String item, String name, String value) {
        return Gear.with(item, name, value);
    }

    @Override
    public String gearValue(String name, String value) {
        String known = Gear.name(name, value);
        return known == null ? value : known;
    }

    // Attaques

    @Override
    public Attack attack(Figure f) {
        Strike s = attacks.strike(f);
        return s == null ? null : new Attack(attacks.length(f), s.aims(), s.bursts.stream().anyMatch(Strike.Burst::onTarget) || s.moves.stream().anyMatch(Strike.Move::onTarget), !s.moves.isEmpty(), Arsenal.effect(f.subject()));
    }

    @Override
    public float strongest(Figure attack) {
        return attacks.strongest(attack);
    }

    @Override
    public boolean opens(Figure f) {
        return f.role.startsWith(Figure.BLOCK) && Props.opens(Props.block(f.subject().trim()));
    }

    private BlockPos aim() {
        PhotoScene.Shot c = studio.scene.camera;
        Vec3 eye = eye();
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(Vec3.directionFromRotation(c.pitch, c.yaw).scale(128)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
    }

    @Override
    public void aimCorner(boolean first) {
        BlockPos p = aim();
        if (p != null) corners[first ? 0 : 1] = p;
    }

    @Override
    public int[] aimed() {
        BlockPos p = aim();
        return p == null ? null : new int[] {p.getX(), p.getY(), p.getZ()};
    }

    @Override
    public String keyName(int key) {
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    @Override
    public String keywords(String role) {
        if (role.startsWith(Figure.ATTACK)) return attacks.arsenal.keywords(role.substring(Figure.ATTACK.length()));
        ResourceLocation id = ResourceLocation.tryParse(role.substring(role.indexOf(':') + 1));
        if (id == null) return "";
        StringBuilder words = new StringBuilder();
        if (role.startsWith(Figure.POKEMON)) {
            Species s = Lineage.species(id.toString().replaceFirst("^minecraft:", ""));
            if (s == null) return "";
            s.getTypes().forEach(t -> words.append(t.getDisplayName().getString()).append(' '));
            for (String label : s.getLabels()) words.append(I18n.exists("photostudio.tag." + label) ? I18n.get("photostudio.tag." + label) : label).append(' ');
        } else if (role.startsWith(Figure.MOB)) {
            MobCategory c = BuiltInRegistries.ENTITY_TYPE.get(id).getCategory();
            words.append(text("photostudio.tag." + (c == MobCategory.MONSTER ? "hostile" : c == MobCategory.CREATURE || c == MobCategory.AMBIENT || c == MobCategory.MISC ? "friendly" : "aquatic")));
        }
        return words.toString();
    }

    @Override
    public String corner(boolean first) {
        BlockPos p = corners[first ? 0 : 1];
        return p == null ? "-" : p.getX() + " " + p.getY() + " " + p.getZ();
    }

    @Override
    public void copyBlocks(String name) {
        String clean = Studio.clean(name);
        if (clean.isEmpty() || corners[0] == null || corners[1] == null) {
            studio.notice = text("photostudio.blocks.missing");
            return;
        }
        BoundingBox box = BoundingBox.fromCorners(corners[0], corners[1]);
        if ((long) box.getXSpan() * box.getYSpan() * box.getZSpan() > MOST_COPIED) {
            studio.notice = text("photostudio.blocks.big");
            return;
        }
        try {
            Blueprint.copy(mc.level, corners[0], corners[1], studio.folder.resolve(Blueprint.FOLDER).resolve(clean + ".nbt"));
            studio.notice = text("photostudio.saved", clean);
        } catch (IOException e) {
            studio.notice = text("photostudio.error.write", clean);
        }
    }

    @Override
    public List<String> suggestRole(String typed) {
        int colon = typed.indexOf(':');
        String kind = typed.substring(0, colon + 1), t = typed.substring(colon + 1).trim().toLowerCase(Locale.ROOT);
        List<String> first = new ArrayList<>(), then = new ArrayList<>();
        for (String role : known.computeIfAbsent(kind, this::catalog)) {
            String id = role.substring(kind.length());
            if (id.equals(t)) return List.of();
            if (id.startsWith(t)) first.add(id);
            else if (id.contains(t)) then.add(id);
        }
        first.addAll(then);
        return first.subList(0, Math.min(6, first.size()));
    }

    @Override
    public List<String> suggestItem(String typed) {
        String t = typed.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return List.of();
        List<String> first = new ArrayList<>(), then = new ArrayList<>();
        for (String file : files(Trinkets.FOLDER)) {
            String name = Figure.TRINKETS + file, low = name.toLowerCase(Locale.ROOT);
            if (low.equals(t)) return List.of();
            if (low.contains(t)) first.add(name);
        }
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            String name = id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
            if (name.equals(t)) return List.of();
            if (id.getPath().startsWith(t)) first.add(name);
            else if (name.contains(t)) then.add(name);
        }
        first.addAll(then);
        return first.subList(0, Math.min(6, first.size()));
    }

    @Override
    public List<String> shaders() {
        return Shaders.list();
    }

    @Override
    public String shader() {
        return Shaders.current();
    }

    @Override
    public void shader(String pack) {
        // Pas au milieu d'une image : Iris refait toutes ses surfaces.
        mc.tell(() -> {
            if (!Shaders.use(pack)) studio.notice = text("photostudio.error.shader");
        });
    }

    // Placer

    private Vec3 eye() {
        PhotoScene.Shot c = studio.scene.camera;
        return new Vec3(c.x, c.y, c.z);
    }

    @Override
    public void bringInFront(Figure f) {
        PhotoScene.Shot c = studio.scene.camera;
        Vec3 eye = eye(), ahead = Vec3.directionFromRotation(c.pitch, c.yaw);
        HitResult hit = mc.level.clip(new ClipContext(eye, eye.add(ahead.scale(12)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        double far = hit.getType() == HitResult.Type.MISS ? 5 : Math.max(1.5, Math.min(8, hit.getLocation().distanceTo(eye) - .3));
        Vec3 at = eye.add(ahead.scale(far)), side = Vec3.directionFromRotation(0, c.yaw + 90);
        // Le suivant se met à côté, pas dans le premier.
        for (int i = 1; i < 12; i++) {
            Vec3 here = at;
            if (studio.scene.figures.stream().noneMatch(o -> Math.hypot(o.x - here.x, o.z - here.z) < 1)) break;
            at = at.add(side.scale(i % 2 == 0 ? -1.4 * i : 1.4 * i));
        }
        f.x = at.x;
        f.y = at.y;
        f.z = at.z;
        toGround(f);
        lookAtCamera(f, false);
    }

    @Override
    public List<Figure> around() {
        Moment.settle(Projector.places());
        return Moment.around(this);
    }

    @Override
    public void toGround(Figure f) {
        // À flanc de colline, le point de départ peut être sous terre : on remonte jusqu'à l'air libre.
        double top = f.y + .5;
        while (top < f.y + 12 && mc.level.getBlockState(BlockPos.containing(f.x, top, f.z)).isSuffocating(mc.level, BlockPos.containing(f.x, top, f.z))) top++;
        HitResult hit = mc.level.clip(new ClipContext(new Vec3(f.x, top, f.z), new Vec3(f.x, f.y - 24, f.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.MISS) f.y = hit.getLocation().y;
    }

    @Override
    public boolean fits(Figure f, Figure like) {
        Entity e = cast.entity(like);
        // Un accessoire peut entrer dans un mur, c'est même souvent voulu.
        if (!(e instanceof LivingEntity)) return true;
        double w = e.getBbWidth() / like.scale * f.scale / 2, h = e.getBbHeight() / like.scale * f.scale;
        return mc.level.noBlockCollision(null, new AABB(f.x - w, f.y, f.z - w, f.x + w, f.y + h, f.z + w).deflate(.01));
    }

    @Override
    public String below(Figure f) {
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(BlockPos.containing(f.x, f.y - .05, f.z)).getBlock()).toString();
    }

    @Override
    public void lookAtCamera(Figure f, boolean headOnly) {
        PhotoScene.Shot c = studio.scene.camera;
        look(f, new Vec3(c.x, c.y, c.z), !headOnly, headOnly);
    }

    @Override
    public void lookAt(Figure f, List<Figure> others, boolean headOnly) {
        Vec3 at = Vec3.ZERO;
        for (Figure o : others) at = at.add(gaze(o).scale(1.0 / others.size()));
        look(f, at, !headOnly, f.isBody());
    }

    /** Le point que les autres regardent : ses yeux, ou le milieu d'un objet. */
    private Vec3 gaze(Figure f) {
        Entity e = cast.entity(f);
        if (e == null) return new Vec3(f.x, f.y + 1.6 * f.scale, f.z);
        return f.isBody() ? new Vec3(f.x, f.y + e.getEyeHeight(), f.z) : e.getBoundingBox().getCenter();
    }

    /** @param body tourner tout le corps @param head lever ou tourner la tête pour finir */
    private void look(Figure f, Vec3 at, boolean body, boolean head) {
        double dx = at.x - f.x, dz = at.z - f.z, dy = at.y - gaze(f).y;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (body) {
            f.yaw = yaw;
            f.headYaw = f.headPitch = 0;
        }
        if (!head) return;
        f.headYaw = Math.clamp((float) Ease.wrap(yaw - f.yaw), -90, 90);
        f.headPitch = Math.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), -90, 90);
    }

    @Override
    public void between(Runnable what) {
        mc.tell(() -> {
            if (open && shooting == null) what.run();
        });
    }

    @Override
    public Fit.Eye sight(List<Figure> who) {
        // Ceux qu'on vient d'ajouter ou de remplacer n'ont pas encore leur corps.
        cast.sync(studio.scene, true);
        return new Sight(this, who);
    }

    // Parties filmées

    /** L'écran titre dessine lui aussi des petites images. @param on {@code null} quand il se ferme */
    void show(BoardScreen on) {
        if (open) return;
        board = on;
        if (on == null) gallery.clear();
    }

    Trip trip() {
        return trip;
    }

    /** Vrai pendant un voyage, et tant que le studio est ouvert dans une partie filmée. */
    boolean filmed() {
        return trip != null || open && !replay().isEmpty();
    }

    /** Le voyage est fini, ou abandonné. */
    void arrived() {
        if (trip != null) trip.end();
        trip = null;
    }

    @Override
    public boolean replays() {
        return Projector.installed();
    }

    @Override
    public List<Path> profiles() {
        return Profiles.all(FabricLoader.getInstance().getGameDir());
    }

    @Override
    public Reel.Installed installed() {
        return Order.installed();
    }

    @Override
    public String replay() {
        return Projector.id();
    }

    @Override
    public boolean playing() {
        return mc.level != null && Projector.id().isEmpty();
    }

    @Override
    public void travel(Reel reel, int tick, String name, Runnable then) {
        // Demandé depuis un menu en train de se dessiner : on attend la fin de l'image pour le fermer.
        mc.tell(() -> trip = new Trip(this, reel, tick, name, then));
    }

    @Override
    public PhotoScene.Shot viewer() {
        PhotoScene.Shot eye = new PhotoScene.Shot();
        Vec3 at = mc.player.getEyePosition();
        eye.x = at.x;
        eye.y = at.y;
        eye.z = at.z;
        eye.yaw = mc.player.getYRot();
        eye.pitch = mc.player.getXRot();
        return eye;
    }

    @Override
    public List<Scout.Seen> seen() {
        return Moment.seen(this);
    }

    /** Le personnage sous la souris, ou {@code null}. @param x et y de 0 à 1 */
    Figure pick(double x, double y) {
        Vector3f ray = view.ray(x, y);
        Vec3 from = view.eye, to = from.add(new Vec3(ray).scale(256));
        Figure best = null;
        double near = Double.MAX_VALUE;
        // Une attaque enveloppe souvent son lanceur : elle ne se prend que là où il n'y a personne.
        for (boolean attack : new boolean[] {false, true}) for (Figure f : studio.scene.figures) {
            Entity e = cast.entity(f);
            if (f.hidden || e == null || f.isAttack() != attack || attack && best != null && !best.isAttack()) continue;
            AABB box = e.getBoundingBox().inflate(.08);
            var hit = box.contains(from) ? java.util.Optional.<Vec3>empty() : box.clip(from, to);
            if (hit.isPresent() && hit.get().distanceToSqr(from) < near) {
                near = hit.get().distanceToSqr(from);
                best = f;
            }
        }
        return best;
    }

    @Override
    public int worldHour() {
        return (int) Math.floorMod(realTime, 24000L);
    }

    // Photo

    @Override
    public void bench(Path file, String name) {
        benching = true;
        mc.tell(() -> Crate.pack(this, file, name, wrong -> {
            benching = false;
            if (wrong != null) {
                System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Envoi vers Blockbench impossible", wrong);
                studio.notice = text("photostudio.error.write", file.getFileName().toString());
                return;
            }
            studio.notice = text("photostudio.bench.done", file.getFileName().toString());
            Util.getPlatform().openPath(file);
        }));
    }

    @Override
    public boolean benching() {
        return benching;
    }

    @Override
    public void shoot(List<Shoot> list, Path folder, PhotoSettings how) {
        shooting = new Shooting(this, list, folder, how);
    }

    @Override
    public int[] shooting() {
        return shooting == null ? null : new int[] {shooting.done(), shooting.total()};
    }

    /** Un clip est en cours : les personnages avancent d'une image à l'autre. */
    boolean filming() {
        return shooting != null && shooting.filming();
    }

    void cancel() {
        if (shooting != null) shooting.stop();
    }

    /** @param draft des photos d'essai, à montrer côte à côte @param fine tout s'est bien passé */
    void finished(String notice, boolean draft, boolean fine) {
        shooting = null;
        studio.notice = notice;
        if (!draft) {
            studio.freshAlbum();
            return;
        }
        // Les mêmes noms que la fois d'avant, avec d'autres images dedans.
        gallery.clear();
        studio.compared(fine);
    }

    @Override
    public void openFolder(Path folder) {
        try {
            Files.createDirectories(folder);
            Util.getPlatform().openPath(folder);
        } catch (IOException e) {
            studio.notice = text("photostudio.error.write", folder.getFileName().toString());
        }
    }

    @Override
    public void openFile(Path file) {
        Util.getPlatform().openPath(file);
    }

    // Album

    @Override
    public void snapshot(Path to) {
        snapshot = to;
        snapshotAsked = System.currentTimeMillis();
        snapshotFrames = 0;
    }

    /** Juste avant de dessiner le menu : l'image du jeu ne montre encore que le monde. */
    void bare() {
        if (snapshot == null) return;
        long waited = System.currentTimeMillis() - snapshotAsked;
        // Quand la caméra vient d'arriver quelque part, le décor se dessine par vagues : une image sans rien à ajouter ne suffit pas.
        snapshotFrames = mc.levelRenderer.hasRenderedAllSections() ? snapshotFrames + 1 : 0;
        if (waited < 300 || waited < 8000 && snapshotFrames < 10) return;
        Path to = snapshot;
        snapshot = null;
        var main = mc.getMainRenderTarget();
        int w = main.width, h = main.height;
        int[] f = Framing.frame(w, h, studio.settings.aspect());
        ByteBuffer raw = Apart.read(main);
        CompletableFuture.runAsync(() -> {
            try {
                int[] all = Pixels.convert(raw, w, h, 1, false), photo = new int[f[2] * f[3]];
                for (int y = 0; y < f[3]; y++) System.arraycopy(all, (f[1] + y) * w + f[0], photo, y * f[2], f[2]);
                Album.keep(Album.shrink(photo, f[2], f[3], Album.WIDE, Album.TALL), to);
            } catch (IOException | RuntimeException e) {
                System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Petite image non gardée : " + to, e);
            } finally {
                MemoryUtil.memFree(raw);
            }
        }).thenRunAsync(() -> gallery.forget(to), mc);
    }

    @Override
    public Shown picture(Path small, Path from, int x, int y, int w, int h) {
        double scale = mc.getWindow().getGuiScale();
        Gallery.Seen s = gallery.get(small, from, (int) (w * scale), (int) (h * scale));
        if (s == null || board == null) return Shown.SOON;
        if (s.id() == null) return Shown.NEVER;
        double by = Math.min((double) w / s.width(), (double) h / s.height());
        int pw = (int) Math.round(s.width() * by), ph = (int) Math.round(s.height() * by), px = x + (w - pw) / 2, py = y + (h - ph) / 2;
        if (s.clear()) for (int cy = 0; cy < ph; cy += TILE) for (int cx = 0; cx < pw; cx += TILE) {
            board.fill(px + cx, py + cy, px + Math.min(pw, cx + TILE), py + Math.min(ph, cy + TILE), (cx + cy) / TILE % 2 == 0 ? 0xFFB9B9B9 : 0xFF8E8E8E);
        }
        board.picture(s.id(), px, py, pw, ph, 1);
        return Shown.YES;
    }

    @Override
    public Shown card(Path image, String title, boolean light, int x, int y, int w, int h) {
        return board == null ? Shown.SOON : board.card(gallery, image, title, light, x, y, w, h);
    }

    // Skins et règles du monde

    @Override
    public void fetchSkin(String typed, java.util.function.Consumer<String> done) {
        wardrobe.fetch(typed, done);
    }

    @Override
    public boolean fetching() {
        return wardrobe.busy();
    }

    @Override
    public List<Rule> rules() {
        return Rules.list();
    }

    @Override
    public void rule(String id, boolean on) {
        Rules.set(id, on);
    }

    @Override
    public String world() {
        return Rules.world();
    }
}
