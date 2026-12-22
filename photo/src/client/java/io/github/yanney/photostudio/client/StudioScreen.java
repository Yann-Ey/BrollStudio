package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Grip;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.ui.Canvas;
import io.github.yanney.photostudio.ui.Editor;
import io.github.yanney.photostudio.ui.Fair;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** L'écran du studio : le monde au milieu se règle à la souris, le menu commun s'occupe des bords. */
final class StudioScreen extends Screen implements Canvas {
    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath("photostudio", "textures/gui/fairground.png");
    /** Distance de la souris à un point de membre, en pixels de l'interface. */
    private static final double REACH = 7;

    private enum Drag { NONE, FIGURE, LIMB, LOOK, PAN }

    private final Stage stage;
    private final Studio studio;
    private final Editor editor;
    private final Thumb thumb = new Thumb();
    private GuiGraphics g;
    private Drag drag = Drag.NONE;
    /** Où le personnage a été attrapé, par rapport à ses pieds. */
    private Vec3 hold = Vec3.ZERO;
    private long lastFrame = System.nanoTime(), lastClick;

    StudioScreen(Stage stage) {
        super(Component.translatable("photostudio.title"));
        this.stage = stage;
        this.studio = stage.studio;
        this.editor = new Editor(studio);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        g = graphics;
        int[] count = stage.shooting();
        if (count != null) {
            // La fenêtre n'affiche que le coin en bas à gauche de la grande image.
            Fair.outlined(this, stage.text("photostudio.shooting", count[0], count[1]), 12, height - 20, Fair.CREAM);
            lastFrame = System.nanoTime();
            return;
        }
        boolean thumb = studio.settings.thumb && !editor.adding();
        // Avant tout dessin de l'interface : la miniature ne doit montrer que le monde.
        if (thumb) this.thumb.take(studio.settings.aspect());
        fly();
        editor.fine(hasShiftDown());
        Figure f = studio.figure();
        if (f != null && !f.hidden && !editor.adding()) mark(f, mouseX, mouseY);
        if (!editor.adding()) for (Figure o : studio.chosen()) if (o != f && !o.hidden) arrow(o, Fair.CREAM);
        editor.draw(this, mouseX, mouseY);
        if (thumb) {
            int[] free = editor.free(width);
            this.thumb.draw(g, font, free[0], free[1], height - 18);
        }
        if (editor.takeSound()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    /** Montre le personnage choisi, et ses membres dans l'onglet des poses. */
    private void mark(Figure f, int mouseX, int mouseY) {
        Entity e = stage.cast.entity(f);
        if (e == null) return;
        if (!editor.posing()) {
            arrow(f, Fair.YELLOW);
            return;
        }
        Limbs.Spot near = drag == Drag.LIMB ? null : spot(f, mouseX, mouseY);
        for (Limbs.Spot s : stage.spots(f)) {
            Vector3f p = stage.view.screen(s.grip());
            if (p == null) continue;
            int x = (int) (p.x * width), y = (int) (p.y * height);
            boolean chosen = s.key().equals(studio.part);
            int r = chosen || s == near ? 3 : 2;
            fill(x - r, y - r, x + r + 1, y + r + 1, Fair.INK);
            fill(x - r + 1, y - r + 1, x + r, y + r, chosen ? Fair.YELLOW : s == near ? 0xFFFFFFFF : Fair.CREAM);
            if (s == near) Fair.outlined(this, stage.name(s.key()), x + 6, y - 4, Fair.CREAM);
        }
    }

    private void arrow(Figure f, int color) {
        Entity e = stage.cast.entity(f);
        if (e == null) return;
        Vector3f top = stage.view.screen(new Vec3(f.x, e.getBoundingBox().maxY + .25, f.z).subtract(stage.view.eye).toVector3f());
        if (top == null) return;
        int x = (int) (top.x * width), y = (int) (top.y * height);
        for (int i = 0; i < 4; i++) fill(x - 3 + i, y - 4 + i, x + 4 - i, y - 3 + i, color);
    }

    private Limbs.Spot spot(Figure f, double mouseX, double mouseY) {
        Limbs.Spot best = null;
        double near = REACH * REACH;
        for (Limbs.Spot s : stage.spots(f)) {
            Vector3f p = stage.view.screen(s.grip());
            if (p == null) continue;
            double dx = p.x * width - mouseX, dy = p.y * height - mouseY, d = dx * dx + dy * dy;
            if (d < near) {
                near = d;
                best = s;
            }
        }
        return best;
    }

    // Caméra

    private boolean down(KeyMapping key) {
        InputConstants.Key bound = KeyBindingHelper.getBoundKeyOf(key);
        return bound.getType() == InputConstants.Type.KEYSYM && bound.getValue() >= 0 && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), bound.getValue());
    }

    /** Les touches de déplacement du jeu bougent la caméra. */
    private void fly() {
        long now = System.nanoTime();
        double seconds = Math.min(.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (editor.typing() || hasControlDown()) return;
        var o = minecraft.options;
        double ahead = (down(o.keyUp) ? 1 : 0) - (down(o.keyDown) ? 1 : 0), side = (down(o.keyRight) ? 1 : 0) - (down(o.keyLeft) ? 1 : 0);
        double up = (down(o.keyJump) ? 1 : 0) - (down(o.keyShift) ? 1 : 0);
        if (ahead == 0 && side == 0 && up == 0) return;
        PhotoScene.Shot c = studio.scene.camera;
        Vec3 step = Vec3.directionFromRotation(0, c.yaw).scale(ahead).add(Vec3.directionFromRotation(0, c.yaw + 90).scale(side)).add(0, up, 0).scale(5 * seconds);
        move(step);
    }

    private void move(Vec3 step) {
        PhotoScene.Shot c = studio.scene.camera;
        c.x += step.x;
        c.y += step.y;
        c.z += step.z;
    }

    // Souris

    /** Où le rayon de la souris coupe un plan qui passe par un point. @return {@code null} s'il ne le coupe pas */
    private Vec3 onPlane(double x, double y, Vec3 point, Vec3 normal) {
        Vec3 ray = new Vec3(stage.view.ray(x / width, y / height));
        double facing = ray.dot(normal);
        if (Math.abs(facing) < .02) return null;
        double far = point.subtract(stage.view.eye).dot(normal) / facing;
        return far <= 0 || far > 200 ? null : stage.view.eye.add(ray.scale(far));
    }

    private Vec3 forward() {
        return new Vec3(stage.view.forward());
    }

    /** Le sol sous les pieds, ou un plan face à la caméra pour monter et descendre. */
    private Vec3 under(double x, double y, Vec3 feet, boolean vertical) {
        Vec3 look = forward();
        return onPlane(x, y, feet, vertical ? new Vec3(look.x, 0, look.z).normalize() : new Vec3(0, 1, 0));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (stage.shooting() != null) return true;
        if (editor.press(x, y, button, width)) return true;
        if (button != 0) {
            drag = button == 1 ? Drag.LOOK : Drag.PAN;
            return true;
        }
        Figure f = studio.figure();
        if (editor.posing() && f != null && !f.hidden) {
            Limbs.Spot s = spot(f, x, y);
            if (s != null) {
                studio.part = s.key();
                drag = Drag.LIMB;
                return true;
            }
        }
        Figure hit = stage.pick(x / width, y / height);
        boolean twice = hit != null && hit == f && System.currentTimeMillis() - lastClick < 300;
        lastClick = System.currentTimeMillis();
        if (hit == null) {
            if (hasShiftDown()) return true;
            // Cliquer dans le vide pendant une pose ne perd pas le personnage.
            if (!editor.posing()) studio.select(0);
            return true;
        }
        if (hasShiftDown() && hit.id != studio.selected) {
            studio.toggle(hit.id);
            return true;
        }
        // Attraper un personnage du groupe déplace tout le groupe.
        if (hit.id != studio.selected) {
            List<Integer> group = studio.chosen(hit.id) ? studio.chosen().stream().map(o -> o.id).filter(o -> o != hit.id).toList() : List.of();
            studio.select(hit.id);
            studio.also.addAll(group);
        }
        if (twice) editor.pose();
        else if (!editor.posing()) {
            drag = Drag.FIGURE;
            Vec3 feet = new Vec3(hit.x, hit.y, hit.z), at = under(x, y, feet, hasControlDown());
            hold = at == null ? null : at.subtract(feet);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        PhotoScene.Shot c = studio.scene.camera;
        Figure f = studio.figure(), before = f == null || studio.also.isEmpty() ? null : f.snapshot();
        switch (drag) {
            case LOOK -> {
                double speed = .3 * c.fov / 50;
                c.yaw += (float) (dx * speed);
                c.pitch = Math.max(-90, Math.min(90, (float) (c.pitch + dy * speed)));
            }
            case PAN -> {
                Vec3 look = forward(), right = Vec3.directionFromRotation(0, c.yaw + 90);
                move(right.scale(-dx * .02).add(right.cross(look).scale(dy * .02)));
            }
            case FIGURE -> {
                if (f != null) drag(f, x, y, dx);
            }
            case LIMB -> {
                if (f != null) bend(f, x, y);
            }
            default -> {}
        }
        if (before != null) studio.follow(before);
        return true;
    }

    private void drag(Figure f, double x, double y, double dx) {
        if (hasShiftDown()) {
            f.yaw += (float) dx;
            hold = null;
            return;
        }
        Vec3 feet = new Vec3(f.x, f.y, f.z), at = under(x, y, feet, hasControlDown());
        if (at == null) return;
        // Une touche vient de changer : on reprend le personnage là où il est, sans saut.
        if (hold == null || hasControlDown() != (hold.y != 0)) {
            hold = at.subtract(feet);
            if (hasControlDown() && hold.y == 0) hold = hold.add(0, 1e-6, 0);
            return;
        }
        Vec3 to = at.subtract(hold);
        if (hasControlDown()) {
            f.y = to.y;
        } else {
            f.x = to.x;
            f.z = to.z;
        }
    }

    private void bend(Figure f, double x, double y) {
        for (Limbs.Spot s : stage.spots(f)) {
            if (!s.key().equals(studio.part)) continue;
            Vec3 grip = new Vec3(s.grip()).add(stage.view.eye), at = onPlane(x, y, grip, forward());
            if (at == null) return;
            Vector3f from = new Vector3f(s.grip()).sub(s.pivot()), to = at.subtract(stage.view.eye).toVector3f().sub(s.pivot());
            Vector3f turned = Grip.drag(s.parent(), s.rotation(), from, to).sub(s.base());
            Limb limb = f.limb(s.key());
            limb.rx = (float) Math.toDegrees(turned.x);
            limb.ry = (float) Math.toDegrees(turned.y);
            limb.rz = (float) Math.toDegrees(turned.z);
            f.limb(s.key(), limb);
            return;
        }
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        drag = Drag.NONE;
        editor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (stage.shooting() != null || editor.scroll(x, dy, width)) return true;
        move(forward().scale(dy * (hasShiftDown() ? .1 : .5)));
        return true;
    }

    /** Des fichiers lâchés sur la fenêtre : rangés dans le bon dossier, puis ajoutés à la scène. */
    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (stage.shooting() == null) files.forEach(stage::bring);
    }

    // Clavier

    @Override
    public boolean charTyped(char c, int modifiers) {
        return editor.type(String.valueOf(c));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (stage.shooting() != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) stage.cancel();
            return true;
        }
        if (editor.key(key == GLFW.GLFW_KEY_BACKSPACE, key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_ESCAPE)) return true;
        if (hasControlDown()) {
            // GLFW donne la place de la touche sur un clavier américain : Z et W sont échangés sur un clavier français.
            String letter = GLFW.glfwGetKeyName(key, scan);
            switch (letter == null ? "" : letter.toLowerCase(java.util.Locale.ROOT)) {
                case "z" -> studio.undo(!hasShiftDown());
                case "y" -> studio.undo(false);
                case "d" -> studio.duplicate();
                case "a" -> studio.selectAll();
                default -> {}
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_DELETE) studio.delete();
        else if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) studio.view(key - GLFW.GLFW_KEY_1);
        else if (key == GLFW.GLFW_KEY_INSERT) editor.add();
        else if (key == GLFW.GLFW_KEY_TAB) editor.togglePanels();
        else if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        return true;
    }

    @Override
    public void removed() {
        thumb.close();
        stage.leave();
    }

    @Override
    public boolean isPauseScreen() {
        return stage.paused();
    }

    // Dessin

    void icon(ItemStack stack, int x, int y) {
        g.renderItem(stack, x, y);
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
