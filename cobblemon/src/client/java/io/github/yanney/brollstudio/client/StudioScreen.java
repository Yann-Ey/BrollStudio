package io.github.yanney.brollstudio.client;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.ui.Canvas;
import io.github.yanney.brollstudio.ui.Menu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** Branche le menu commun sur l'écran de Minecraft 1.21.1. */
final class StudioScreen extends Screen implements Canvas {
    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath("brollstudio", "textures/gui/fairground.png");
    private final Studio studio;
    private final Menu menu;
    private GuiGraphics g;

    StudioScreen(Studio studio) {
        super(Component.translatable("brollstudio.menu.title"));
        this.studio = studio;
        this.menu = new Menu(studio);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        g = graphics;
        menu.draw(this, mouseX, mouseY);
        if (menu.takeSound()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        // Aperçu, tournage ou prise : le menu laisse la place.
        if (studio.director.busy()) onClose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        menu.click(x, y, button);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        menu.scroll(dy);
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return menu.type(String.valueOf(c));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (menu.key(key == GLFW.GLFW_KEY_BACKSPACE, key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_ESCAPE)) return true;
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void removed() {
        menu.closed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        g.fill(x0, y0, x1, y1, argb);
    }

    @Override
    public void sheet(int x, int y, int u, int v, int w, int h) {
        g.blit(SHEET, x, y, u, v, w, h);
    }

    @Override
    public void text(String s, int x, int y, int argb) {
        g.drawString(font, s, x, y, argb, false);
    }

    @Override
    public int textWidth(String s) {
        return font.width(s);
    }
}
