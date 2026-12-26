package io.github.yanney.brollstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Gate;
import io.github.yanney.brollstudio.moment.Kind;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.Set;

public final class BrollStudioClient implements ClientModInitializer {
    public static Studio studio;
    static GamePlatform game;

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("brollstudio", "main"));
    private static final KeyMapping MENU = key("menu", InputConstants.KEY_B), MOMENT = key("moment", InputConstants.KEY_F8), KEEP = key("keep", InputConstants.KEY_F9),
            CUT = key("cut", InputConstants.KEY_F10);
    /** Objets déjà fabriqués depuis l'arrivée dans ce monde. */
    private static final Set<Item> crafted = new HashSet<>();
    private boolean dead;
    /** La partie ou le replay en cours, ou {@code null}. */
    private ClientPacketListener connection;

    private static KeyMapping key(String id, int code) {
        return new KeyMapping("key.brollstudio." + id, InputConstants.Type.KEYBOARD, code, CATEGORY);
    }

    @Override
    public void onInitializeClient() {
        for (KeyMapping k : new KeyMapping[]{MENU, MOMENT, KEEP, CUT}) KeyMappingHelper.registerKeyMapping(k);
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
            studio.director.tick();
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::endTick);
        // Le tri se fait aussi au menu principal, avec la même touche.
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof TitleScreen)) return;
            ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
                if (MENU.matches(event)) game.openMenu();
            });
            // Rien à proposer avant la première partie filmée. Aucun titre de moment ici : l'écran d'accueil passe parfois en direct.
            if (!studio.moments.any()) return;
            int n = studio.deck.waiting(null);
            Component label = n == 0 ? Component.translatable("brollstudio.tri.button") : Component.translatable("brollstudio.tri.button.count", n);
            Screens.getWidgets(screen).add(Button.builder(label, b -> game.openGames()).bounds(width - 126, 6, 120, 20).build());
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
    }

    private void left() {
        Gate.lock(false);
        studio.director.reset();
        studio.moments.left();
        crafted.clear();
        game.forget();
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
                mc.gui.setScreen(new StudioScreen(studio));
            }
        }
        while (MOMENT.consumeClick()) studio.moments.pressed(Kind.MOMENT);
        while (KEEP.consumeClick()) studio.moments.pressed(Kind.KEEP);
        while (CUT.consumeClick()) studio.moments.pressed(Kind.CUT);
        // Une interface ouverte (Échap) pendant un plan se verrait à l'image : elle arrête le tournage.
        if (studio.director.filming() && mc.gui.screen() != null) studio.director.stop();
        boolean now = mc.player.isDeadOrDying();
        if (now && !dead) studio.moments.happened(Kind.DEATH);
        dead = now;
        if (!mc.isPaused()) studio.tick();
    }
}
