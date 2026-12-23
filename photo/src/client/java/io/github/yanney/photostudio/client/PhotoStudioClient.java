package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.TitleScreen;

public final class PhotoStudioClient implements ClientModInitializer {
    static Stage stage;
    // Les lettres sont prises par Cobblemon, Iris et les autres mods : une touche F ne gêne personne.
    private static final KeyMapping OPEN = new KeyMapping("key.photostudio.open", InputConstants.Type.KEYSYM, InputConstants.KEY_F6, "key.categories.photostudio");

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(OPEN);
        stage = new Stage();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (OPEN.consumeClick()) if (mc.level != null && mc.player != null && mc.screen == null) stage.enter();
            if (stage.trip() != null) stage.trip().tick();
        });
        // Sans monde ouvert, la même touche montre les temps forts des parties filmées.
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof TitleScreen && stage.replays()) ScreenKeyboardEvents.afterKeyPress(screen).register((on, key, scan, modifiers) -> {
                if (OPEN.matches(key, scan)) mc.setScreen(new LobbyScreen(stage, on));
            });
            if (Trip.loading(screen)) ScreenEvents.afterRender(screen).register((on, graphics, mouseX, mouseY, partial) -> {
                if (stage.trip() != null) stage.trip().cover(graphics);
            });
        });
    }
}
