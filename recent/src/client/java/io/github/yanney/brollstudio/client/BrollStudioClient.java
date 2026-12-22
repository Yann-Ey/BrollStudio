package io.github.yanney.brollstudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.film.Gate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class BrollStudioClient implements ClientModInitializer {
    public static Studio studio;
    static GamePlatform game;

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("brollstudio", "main"));
    private static final KeyMapping MENU = key("menu", InputConstants.KEY_B), MARK = key("mark", InputConstants.UNKNOWN.getValue());
    private boolean dead;

    private static KeyMapping key(String id, int code) {
        return new KeyMapping("key.brollstudio." + id, InputConstants.Type.KEYBOARD, code, CATEGORY);
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(MENU);
        KeyMappingHelper.registerKeyMapping(MARK);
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
    }

    private void left() {
        Gate.lock(false);
        studio.director.reset();
    }

    private void endTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        while (MENU.consumeClick()) {
            if (studio.director.busy()) studio.director.stop();
            else {
                game.aim();
                mc.gui.setScreen(new StudioScreen(studio));
            }
        }
        while (MARK.consumeClick()) studio.mark(key -> game.toast(key));
        // Une interface ouverte (Échap) pendant un plan se verrait à l'image : elle arrête le tournage.
        if (studio.director.filming() && mc.gui.screen() != null) studio.director.stop();
        boolean now = mc.player.isDeadOrDying();
        if (now && !dead) studio.autoMark(studio.settings.markDeath);
        dead = now;
    }
}
