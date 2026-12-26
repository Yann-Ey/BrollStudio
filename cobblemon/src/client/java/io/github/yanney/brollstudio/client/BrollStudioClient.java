package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.events.pokeball.ThrownPokeballHitEvent;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Gate;
import io.github.yanney.brollstudio.moment.Kind;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.resources.sounds.SoundInstance;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class BrollStudioClient implements ClientModInitializer {
    public static Studio studio;
    static GamePlatform game;

    private static final KeyMapping MENU = key("menu", InputConstants.KEY_B), MOMENT = key("moment", InputConstants.KEY_F8), KEEP = key("keep", InputConstants.KEY_F9),
            CUT = key("cut", InputConstants.KEY_F10);
    /** Objets déjà fabriqués depuis l'arrivée dans ce monde. */
    private static final Set<Item> crafted = new HashSet<>();
    private final Balls balls = new Balls();
    private final Rares rares = new Rares();
    private final Evolutions evolutions = new Evolutions();
    private boolean dead;
    /** La partie ou le replay en cours, ou {@code null}. */
    private ClientPacketListener connection;

    private static KeyMapping key(String id, int code) {
        return new KeyMapping("key.brollstudio." + id, InputConstants.Type.KEYSYM, code, "key.categories.brollstudio");
    }

    @Override
    public void onInitializeClient() {
        for (KeyMapping k : new KeyMapping[]{MENU, MOMENT, KEEP, CUT}) KeyBindingHelper.registerKeyBinding(k);
        game = new GamePlatform();
        studio = new Studio(game);
        // Les autres mods annoncent leurs moments ici, sans dépendre de celui-ci : voir « Pour les autres mods » dans le README.
        FabricLoader.getInstance().getObjectShare().put("brollstudio:moment", (BiConsumer<String, Boolean>) (name, big) ->
                Minecraft.getInstance().execute(() -> {
                    if (Minecraft.getInstance().level != null) studio.moments.told(name, big);
                }));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            // En solo, Fabric n'annonce pas toujours la fin d'une partie : on la voit à la connexion qui change.
            ClientPacketListener now = mc.level == null ? null : mc.getConnection();
            if (now != connection) {
                if (connection != null) left();
                connection = now;
            }
            if (mc.level == null || mc.player == null) return;
            studio.moments.starting();
            if (studio.director.filming()) Gate.clientTick();
            ReplayRepair.start(studio.moments, mc.level.entitiesForRendering());
            studio.director.tick();
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::endTick);
        // Le tri se fait aussi au menu principal, avec la même touche.
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof TitleScreen)) return;
            ScreenKeyboardEvents.afterKeyPress(screen).register((s, key, scan, modifiers) -> {
                if (MENU.matches(key, scan)) game.openMenu();
            });
            // Rien à proposer avant la première partie filmée. Aucun titre de moment ici : l'écran d'accueil passe parfois en direct.
            if (!studio.moments.any()) return;
            int n = studio.deck.waiting(null);
            Component label = n == 0 ? Component.translatable("brollstudio.tri.button") : Component.translatable("brollstudio.tri.button.count", n);
            Screens.getButtons(screen).add(Button.builder(label, b -> game.openGames()).bounds(width - 126, 6, 120, 20).build());
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null) ReplayRepair.end(studio.moments, mc.level.entitiesForRendering());
        });
        // Le jeu ne connaît les objets déjà fabriqués que si on les demande.
        ClientPlayConnectionEvents.JOIN.register((h, sender, mc) -> h.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS)));
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            // Décoché, on laisse à Flashback les réglages choisis par le joueur.
            if (studio.settings.autoRecord) studio.moments.autoRecord();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> left());
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> mc.getSoundManager().addListener((sound, set, range) -> {
            if (studio.director.wantsSounds()) game.heard(sound, range);
        }));
        // Part du serveur : marche en solo et quand on héberge la partie.
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.LOWEST, (Consumer<PokemonCapturedEvent>) e -> {
            var who = e.getPlayer().getUUID();
            String name = name(e.getPokemon());
            var target = e.getPokeBallEntity().getCapturingPokemon();
            var star = target == null ? null : target.getUUID();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null && mc.player.getUUID().equals(who)) studio.moments.starring(Kind.CAPTURE, star, name);
            });
        });
        // Le nom du Pokémon visé ne vient que du serveur, donc seulement en solo ou chez l'hôte.
        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.LOWEST, (Consumer<ThrownPokeballHitEvent>) e -> {
            var ball = e.getPokeBall().getUUID();
            String name = name(e.getPokemon().getPokemon());
            var target = e.getPokemon().getUUID();
            Minecraft.getInstance().execute(() -> {
                if (!balls.named(ball, name)) return;
                studio.moments.hit(target);
                game.star(target);
            });
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof EmptyPokeBallEntity ball) balls.thrown(ball);
            if (entity instanceof PokemonEntity p && p.getId() > 0) rares.loaded(p);
        });
    }

    private void left() {
        Gate.lock(false);
        studio.director.reset();
        studio.moments.left();
        crafted.clear();
        game.forget();
        ReplayRepair.forget();
        balls.clear();
        rares.clear();
        evolutions.clear();
    }

    static String name(Pokemon pokemon) {
        return pokemon.getSpecies().getTranslatedName().getString();
    }

    /** Marque le premier objet fabriqué, puis chaque premier outil, arme, armure ou objet d'un mod : le reste ferait trop de repères. */
    public static void crafted(ItemStack stack) {
        var stats = Minecraft.getInstance().player.getStats();
        boolean first = crafted.isEmpty() && BuiltInRegistries.ITEM.stream().allMatch(i -> stats.getValue(Stats.ITEM_CRAFTED, i) == 0);
        Item item = stack.getItem();
        if (!crafted.add(item) || stats.getValue(Stats.ITEM_CRAFTED, item) > 0) return;
        if (first || stack.isDamageableItem() || !BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft")) {
            studio.moments.happened(Kind.CRAFT, stack.getHoverName().getString());
        }
    }

    private void endTick(Minecraft mc) {
        studio.link.always();
        if (mc.level == null || mc.player == null) return;
        while (MENU.consumeClick()) {
            if (studio.director.busy()) studio.director.stop();
            else {
                game.aim();
                mc.setScreen(new StudioScreen(studio));
            }
        }
        while (MOMENT.consumeClick()) studio.moments.pressed(Kind.MOMENT);
        while (KEEP.consumeClick()) studio.moments.pressed(Kind.KEEP);
        while (CUT.consumeClick()) studio.moments.pressed(Kind.CUT);
        // Une interface ouverte (Échap) pendant un plan se verrait à l'image : elle arrête le tournage.
        if (studio.director.filming() && mc.screen != null) studio.director.stop();
        rares.tick(mc, game);
        if (mc.player.tickCount % 5 == 0) evolutions.tick();
        balls.tick();
        boolean now = mc.player.isDeadOrDying();
        if (now && !dead) studio.moments.happened(Kind.DEATH);
        dead = now;
        if (!mc.isPaused()) studio.tick();
    }
}
