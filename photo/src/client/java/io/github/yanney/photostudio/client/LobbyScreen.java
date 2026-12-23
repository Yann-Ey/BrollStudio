package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Pane;
import io.github.yanney.photostudio.ui.Editor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** Les temps forts, depuis l'écran titre : sans ouvrir de monde, on va droit dans la partie filmée. */
final class LobbyScreen extends BoardScreen {
    private final Stage stage;
    private final Screen before;
    private final Editor editor;

    LobbyScreen(Stage stage, Screen before) {
        super(Component.translatable("photostudio.title"));
        this.stage = stage;
        this.before = before;
        // La scène de la dernière fois : elle sera mise de côté avant d'en monter une autre.
        stage.studio.wake();
        editor = Editor.lobby(stage.studio);
    }

    @Override
    protected void init() {
        stage.show(this);
    }

    @Override
    public void removed() {
        stage.show(null);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderPanorama(graphics, partial);
        g = graphics;
        editor.fine(hasShiftDown());
        editor.draw(this, Pane.whole(width, height, width / (double) height), mouseX, mouseY);
        if (editor.takeSound()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        if (!editor.covered()) onClose();
    }

    @Override
    public void onClose() {
        // Un clic vient peut-être de lancer le voyage : son écran est déjà là.
        if (minecraft.screen == this) minecraft.setScreen(before);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        editor.press(x, y, button, width, height);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        editor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return editor.scroll(x, y, dy, width, height);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return editor.type(String.valueOf(c));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (hasControlDown() && "v".equalsIgnoreCase(GLFW.glfwGetKeyName(key, scan))) return editor.paste(minecraft.keyboardHandler.getClipboard());
        if (!editor.key(key == GLFW.GLFW_KEY_BACKSPACE, key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER, key == GLFW.GLFW_KEY_ESCAPE) && key == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }
}
