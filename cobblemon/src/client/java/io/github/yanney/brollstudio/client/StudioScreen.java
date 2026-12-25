package io.github.yanney.brollstudio.client;

import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.ui.PictureCanvas;
import io.github.yanney.brollstudio.ui.Menu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import java.awt.image.BufferedImage;
import org.lwjgl.glfw.GLFW;

/** Branche le menu commun sur l'écran de Minecraft 1.21.1. */
final class StudioScreen extends Screen implements PictureCanvas {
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
        // Au menu principal, il n'y a pas de décor à voir derrière.
        if (minecraft.level == null) renderBackground(graphics, mouseX, mouseY, partial);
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
        if (menu.key(switch (key) {
            case GLFW.GLFW_KEY_LEFT -> Menu.Key.LEFT;
            case GLFW.GLFW_KEY_RIGHT -> Menu.Key.RIGHT;
            case GLFW.GLFW_KEY_DOWN -> Menu.Key.DOWN;
            case GLFW.GLFW_KEY_BACKSPACE -> Menu.Key.BACKSPACE;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_ESCAPE -> Menu.Key.VALIDATE;
            default -> Menu.Key.OTHER;
        })) return true;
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

    private static ResourceLocation slot(int slot) {
        return ResourceLocation.fromNamespaceAndPath("brollstudio", "tri/" + slot);
    }

    @Override
    public Object decode(BufferedImage image) {
        NativeImage pixels = new NativeImage(image.getWidth(), image.getHeight(), false);
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int x = 0; x < row.length; x++) pixels.setPixelRGBA(x, y, 0xFF000000 | (row[x] & 0xFF) << 16 | row[x] & 0xFF00 | row[x] >> 16 & 0xFF);
        }
        return pixels;
    }

    @Override
    public void discard(Object decoded) {
        ((NativeImage) decoded).close();
    }

    @Override
    public void upload(int slot, Object decoded) {
        DynamicTexture texture = new DynamicTexture((NativeImage) decoded);
        // Agrandie, l'image reste douce au lieu de montrer ses carrés.
        texture.setFilter(true, false);
        minecraft.getTextureManager().register(slot(slot), texture);
    }

    @Override
    public void picture(int slot, int x, int y, int w, int h, int u, int v, int uw, int vh, int tw, int th) {
        g.blit(slot(slot), x, y, w, h, u, v, uw, vh, tw, th);
    }

    @Override
    public void free(int slot) {
        minecraft.getTextureManager().release(slot(slot));
    }
}
