package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.ui.Board;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;

/** Un écran du jeu où le menu du studio sait se dessiner. */
abstract class BoardScreen extends Screen implements Board {
    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath("photostudio", "textures/gui/fairground.png");
    private static final int RAISED = 250;

    /** À prendre au début de chaque image. */
    protected GuiGraphics g;

    BoardScreen(Component title) {
        super(title);
    }

    void icon(ItemStack stack, int x, int y, int size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    /** @param drawn l'expression à poser sur ce visage, ou {@code null} @param front devant la deuxième couche du skin */
    void face(ResourceLocation skin, ResourceLocation drawn, boolean front, int x, int y, int size) {
        g.blit(skin, x, y, size, size, 8, 8, 8, 8, 64, 64);
        if (drawn != null && !front) g.blit(drawn, x, y, size, size, 0, 0, 1, 1, 1, 1);
        RenderSystem.enableBlend();
        g.blit(skin, x, y, size, size, 40, 8, 8, 8, 64, 64);
        RenderSystem.disableBlend();
        if (drawn != null && front) g.blit(drawn, x, y, size, size, 0, 0, 1, 1, 1, 1);
    }

    Game.Shown card(Gallery gallery, Path image, String title, boolean light, int x, int y, int w, int h) {
        return Thumb.card(g, font, gallery, image, title, light, x, y, w, h);
    }

    void picture(ResourceLocation id, int x, int y, int w, int h, float strength) {
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, strength);
        g.blit(id, x, y, w, h, 0, 0, 1, 1, 1, 1);
        g.setColor(1, 1, 1, 1);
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
    public void clip(int x0, int y0, int x1, int y1) {
        g.enableScissor(x0, y0, x1, y1);
    }

    @Override
    public void unclip() {
        g.disableScissor();
    }

    @Override
    public void raise() {
        // Les petites images d'objets sont dessinées loin devant le reste.
        g.pose().pushPose();
        g.pose().translate(0, 0, RAISED);
    }

    @Override
    public void lower() {
        g.pose().popPose();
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
