package io.github.yanney.brollstudio.client;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.ui.Canvas;
import io.github.yanney.brollstudio.ui.Menu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import com.mojang.blaze3d.platform.InputConstants;

/** Branche le menu commun sur l'écran de Minecraft 1.21.1. */
final class StudioScreen extends Screen implements Canvas {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath("brollstudio", "textures/gui/fairground.png");
    private final Studio studio;
    private final Menu menu;
    private GuiGraphicsExtractor g;

    StudioScreen(Studio studio) {
        super(Component.translatable("brollstudio.menu.title"));
        this.studio = studio;
        this.menu = new Menu(studio);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        g = graphics;
        menu.draw(this, mouseX, mouseY);
        if (menu.takeSound()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        // Aperçu, tournage ou prise : le menu laisse la place.
        if (studio.director.busy()) onClose();
    }

    /** Pas de flou : on veut voir le décor qu'on va filmer. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {}

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        menu.click(event.x(), event.y(), event.button());
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        menu.scroll(dy);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return menu.type(event.codepointAsString());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (menu.key(key == InputConstants.KEY_BACKSPACE, key == InputConstants.KEY_RETURN || key == InputConstants.KEY_ESCAPE)) return true;
        return super.keyPressed(event);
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
        g.blit(RenderPipelines.GUI_TEXTURED, SHEET, x, y, u, v, w, h, 256, 256);
    }

    @Override
    public void text(String s, int x, int y, int argb) {
        g.text(font, s, x, y, argb, false);
    }

    @Override
    public int textWidth(String s) {
        return font.width(s);
    }
}
