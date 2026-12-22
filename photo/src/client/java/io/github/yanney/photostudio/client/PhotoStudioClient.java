package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;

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
        });
    }
}
