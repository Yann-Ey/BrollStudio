package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Gate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

public final class BrollStudioClient implements ClientModInitializer {
    public static Studio studio;
    static GamePlatform game;

    private static final KeyMapping MENU = key("menu", InputConstants.KEY_B), MARK = key("mark", InputConstants.UNKNOWN.getValue());
    /** Pokémon qui viennent d'apparaître : leurs données arrivent un peu après eux. */
    private final List<PokemonEntity> arrivals = new ArrayList<>();
    private boolean dead;

    private static KeyMapping key(String id, int code) {
        return new KeyMapping("key.brollstudio." + id, InputConstants.Type.KEYSYM, code, "key.categories.brollstudio");
    }

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(MENU);
        KeyBindingHelper.registerKeyBinding(MARK);
        game = new GamePlatform();
        studio = new Studio(game);
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            if (studio.director.filming()) Gate.clientTick();
            studio.director.tick();
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::endTick);
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(this::left));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> studio.director.reset());
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> mc.getSoundManager().addListener((sound, set, range) -> {
            if (studio.director.wantsSounds()) game.heard(sound, range);
        }));
        // Part du serveur : marche en solo et quand on héberge la partie.
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.LOWEST, (Consumer<PokemonCapturedEvent>) e -> {
            var who = e.getPlayer().getUUID();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null && mc.player.getUUID().equals(who)) studio.autoMark(studio.settings.markCapture);
            });
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof PokemonEntity p && p.getId() > 0) arrivals.add(p);
        });
    }

    private void left() {
        Gate.lock(false);
        studio.director.reset();
        arrivals.clear();
    }

    private void endTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        while (MENU.consumeClick()) {
            if (studio.director.busy()) studio.director.stop();
            else {
                game.aim();
                mc.setScreen(new StudioScreen(studio));
            }
        }
        while (MARK.consumeClick()) studio.mark(key -> game.toast(key));
        // Une interface ouverte (Échap) pendant un plan se verrait à l'image : elle arrête le tournage.
        if (studio.director.filming() && mc.screen != null) studio.director.stop();
        for (Iterator<PokemonEntity> it = arrivals.iterator(); it.hasNext(); ) {
            PokemonEntity p = it.next();
            if (p.isRemoved()) it.remove();
            else if (p.tickCount > 5) {
                it.remove();
                if (p.getOwnerUUID() != null) continue;
                var pokemon = p.getPokemon();
                boolean rare = pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast();
                studio.autoMark(studio.settings.markShiny && pokemon.getShiny() || studio.settings.markLegendary && rare);
            }
        }
        boolean now = mc.player.isDeadOrDying();
        if (now && !dead) studio.autoMark(studio.settings.markDeath);
        dead = now;
    }
}
