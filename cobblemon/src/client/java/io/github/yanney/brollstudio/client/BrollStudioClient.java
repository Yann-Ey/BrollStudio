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
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.resources.sounds.SoundInstance;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class BrollStudioClient implements ClientModInitializer {
    public static Studio studio;
    static GamePlatform game;

    private static final KeyMapping MENU = key("menu", InputConstants.KEY_B), MOMENT = key("moment", InputConstants.KEY_F8), KEEP = key("keep", InputConstants.KEY_F9),
            CUT = key("cut", InputConstants.KEY_F10);
    /** Objets déjà fabriqués depuis l'arrivée dans ce monde. */
    private static final Set<Item> crafted = new HashSet<>();
    /** Pokémon qui viennent d'apparaître : leurs données arrivent un peu après eux. */
    private final List<PokemonEntity> arrivals = new ArrayList<>();
    private final Balls balls = new Balls();
    /** Shiny et légendaires chargés autour du joueur, pas encore vus. */
    private final List<PokemonEntity> rares = new ArrayList<>();
    private final Set<UUID> seen = new HashSet<>();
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
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null && mc.player.getUUID().equals(who)) studio.moments.happened(Kind.CAPTURE, name);
            });
        });
        // Le nom du Pokémon visé ne vient que du serveur, donc seulement en solo ou chez l'hôte.
        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.LOWEST, (Consumer<ThrownPokeballHitEvent>) e -> {
            var ball = e.getPokeBall().getUUID();
            String name = name(e.getPokemon().getPokemon());
            Minecraft.getInstance().execute(() -> balls.named(ball, name));
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof EmptyPokeBallEntity ball) balls.thrown(ball);
            if (entity instanceof PokemonEntity p && p.getId() > 0) arrivals.add(p);
        });
    }

    private void left() {
        Gate.lock(false);
        studio.director.reset();
        studio.moments.left();
        crafted.clear();
        game.forget();
        ReplayRepair.forget();
        arrivals.clear();
        balls.clear();
        rares.clear();
        seen.clear();
    }

    private static String name(Pokemon pokemon) {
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
        for (Iterator<PokemonEntity> it = arrivals.iterator(); it.hasNext(); ) {
            PokemonEntity p = it.next();
            if (p.isRemoved()) it.remove();
            else if (p.tickCount > 5) {
                it.remove();
                if (p.getOwnerUUID() != null) continue;
                var pokemon = p.getPokemon();
                if (pokemon.getShiny() || pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast()) rares.add(p);
            }
        }
        // Un shiny dans une grotte ne vaut rien tant que le joueur ne l'a pas vu.
        if (mc.player.tickCount % 5 == 0) for (Iterator<PokemonEntity> it = rares.iterator(); it.hasNext(); ) {
            PokemonEntity p = it.next();
            if (p.isRemoved()) it.remove();
            else if (game.sees(p)) {
                it.remove();
                game.star = p;
                // Un Pokémon qui s'éloigne puis revient est rechargé par le jeu.
                if (seen.add(p.getUUID())) studio.moments.happened(p.getPokemon().getShiny() ? Kind.SHINY : Kind.LEGENDARY, name(p.getPokemon()));
            }
        }
        balls.tick();
        boolean now = mc.player.isDeadOrDying();
        if (now && !dead) studio.moments.happened(Kind.DEATH);
        dead = now;
        if (!mc.isPaused()) studio.tick();
    }
}
