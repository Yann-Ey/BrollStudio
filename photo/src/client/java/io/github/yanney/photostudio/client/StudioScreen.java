package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.model.Elbow;
import io.github.yanney.photostudio.model.Chain;
import io.github.yanney.photostudio.model.Descent;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Gizmo;
import io.github.yanney.photostudio.model.Grip;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Pane;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Poses;
import io.github.yanney.photostudio.model.Shortcut;
import io.github.yanney.photostudio.ui.Board;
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
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** L'écran du studio : le monde au milieu se règle à la souris, le menu commun s'occupe des bords. */
final class StudioScreen extends Screen implements Board {
    private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath("photostudio", "textures/gui/fairground.png");
    /** Distance de la souris à un point de membre, en pixels de l'interface. */
    private static final double REACH = 7;
    private static final int RAISED = 250;
    /** Autour de la photo réduite. */
    private static final int BACK = 0xFF0E0C12;

    private enum Drag { NONE, FIGURE, LIMB, LOW, HANDLE, LOOK, PAN, CAMERA }

    /** Rouge, vert et bleu, comme dans tous les logiciels 3D, puis le milieu. */
    private static final int[] AXES = {0xFFE4523F, 0xFF7CC142, 0xFF4C8FE8, Fair.CREAM};

    private final Stage stage;
    private final Studio studio;
    private final Editor editor;
    private final Snap snap = new Snap();
    private final Thumb thumb = new Thumb(snap);
    private GuiGraphics g;
    /** Où se montre ce que voit la caméra. */
    private Pane pane = Pane.whole(16, 9, 1);
    private int monitorBottom, thumbLeft, thumbRight;
    private Drag drag = Drag.NONE;
    /** Où le personnage a été attrapé, par rapport à ses pieds. */
    private Vec3 hold = Vec3.ZERO;
    /** La poignée tenue, et tout ce qu'elle règle tel que c'était au moment de l'attraper. */
    private Gizmo.Pull pull;
    private Figure start;
    private Limbs.Spot startSpot;
    private Vector3f[] startAxes;
    private String readout = "";
    /** La queue ou le cou qu'on tire par un membre, du corps vers lui, tel qu'il était au moment de l'attraper. */
    private List<Limbs.Spot> pulled = List.of();
    private Vec3 pulledFrom = Vec3.ZERO;
    /** La caméra gardée qu'on déplace. */
    private int shot;
    private long lastFrame = System.nanoTime(), lastClick;
    private final Descent descent = new Descent();
    /** Le bouton gauche est enfoncé, dans le monde ou dans un menu. */
    private boolean pressed;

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
        stage.bare();
        boolean thumb = studio.settings.thumb && !editor.covered(), beside = editor.beside();
        previews(thumb, beside);
        // Avant tout dessin de l'interface : la copie ne doit montrer que le monde.
        if (thumb || beside) snap.take(studio.settings.aspect());
        if (beside) {
            fill(0, 0, width, height, BACK);
            g.flush();
            snap.image(g, pane.left, pane.top, pane.right - pane.left, pane.bottom - pane.top, true);
        }
        fly(mouseX, mouseY);
        editor.fine(hasShiftDown());
        Figure f = studio.figure();
        if (f != null && !f.hidden && !editor.covered()) mark(f, mouseX, mouseY);
        if (!editor.covered()) for (Figure o : studio.chosen()) if (o != f && !o.hidden) arrow(o, 0xFF000000 | studio.settings.others);
        if (f != null && !f.hidden && !editor.covered()) handles(f, mouseX, mouseY);
        if (!editor.covered() && (editor.filming() || studio.settings.cameras)) cameras(mouseX, mouseY);
        if (editor.aiming()) {
            int x = (int) pane.x(.5), y = (int) pane.y(.5);
            fill(x - 3, y, x + 4, y + 1, Fair.CREAM);
            fill(x, y - 3, x + 1, y + 4, Fair.CREAM);
        }
        if (!editor.covered()) stage.monitor.show(this, g, editor.free(width), monitorBottom, mouseX, mouseY);
        editor.draw(this, pane, mouseX, mouseY);
        if (thumb) this.thumb.draw(g, font, studio.settings.aspect(), thumbLeft, thumbRight, editor.floor(height));
        if (editor.takeSound()) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    /** Range la photo et ses aperçus : en bas, ou à droite quand la photo y gagne en taille, comme une photo verticale. */
    private void previews(boolean thumb, boolean beside) {
        double aspect = studio.settings.aspect();
        int[] free = editor.free(width);
        int wide = editor.covered() ? 0 : stage.monitor.wide(free), tall = editor.covered() ? 0 : stage.monitor.tall(free);
        int thumbWide = thumb ? this.thumb.wide(aspect) : 0, thumbTall = thumb ? this.thumb.tall(aspect) : 0;
        pane = editor.pane(width, height, 0, Math.max(tall, thumbTall));
        monitorBottom = editor.floor(height);
        thumbLeft = free[0];
        thumbRight = free[1] - wide;
        if (!beside || tall + thumbTall == 0 || tall + thumbTall > monitorBottom) return;
        int side = Math.max(wide, thumbWide);
        Pane next = editor.pane(width, height, side, 0);
        if (next.bottom - next.top <= pane.bottom - pane.top) return;
        pane = next;
        monitorBottom -= thumbTall;
        thumbLeft = free[1] - side;
        thumbRight = free[1];
    }

    /** Ce point du monde, compté depuis l'œil, en pixels de l'interface. @return {@code null} derrière la caméra */
    private Vector3f onScreen(Vector3f at) {
        Vector3f p = stage.view.screen(at);
        return p == null ? null : new Vector3f(pane.x(p.x), pane.y(p.y), p.z);
    }

    // Vues gardées

    private Vector3f eye(PhotoScene.Shot s) {
        return new Vec3(s.x, s.y, s.z).subtract(stage.view.eye).toVector3f();
    }

    /** Chaque vue gardée est une petite caméra : son œil, et le cadre de ce qu'elle voit. */
    private void cameras(int mouseX, int mouseY) {
        int near = editor.filming() && drag == Drag.NONE && !editor.over(mouseX, mouseY, width, height) ? camera(mouseX, mouseY) : drag == Drag.CAMERA ? shot : -1;
        for (int i = 0; i < studio.scene.shots.size(); i++) {
            PhotoScene.Shot s = studio.scene.shots.get(i);
            Vector3f eye = eye(s), at = onScreen(eye);
            // On est dedans : son cadre remplirait l'écran.
            if (at == null || eye.length() < .4f) continue;
            int color = i == near ? Fair.YELLOW : Fair.CREAM;
            Vector3f[] ends = s.corners(studio.settings.aspect(), .7f);
            for (int k = 0; k < 4; k++) {
                between(eye, new Vector3f(eye).add(ends[k]), color);
                between(new Vector3f(eye).add(ends[k]), new Vector3f(eye).add(ends[(k + 1) % 4]), color);
            }
            // La pointe dit où est le haut.
            between(new Vector3f(eye).add(ends[0]), new Vector3f(eye).add(ends[4]), color);
            between(new Vector3f(eye).add(ends[1]), new Vector3f(eye).add(ends[4]), color);
            int x = (int) at.x, y = (int) at.y;
            fill(x - 3, y - 3, x + 4, y + 4, Fair.INK);
            fill(x - 2, y - 2, x + 3, y + 3, color);
            Fair.outlined(this, i == near ? studio.shotName(i) : String.valueOf(i + 1), x + 6, y - 4, color);
        }
    }

    private void between(Vector3f from, Vector3f to, int color) {
        Vector3f a = onScreen(from), b = onScreen(to);
        if (a != null && b != null) line(new float[] {a.x, a.y, b.x, b.y}, color);
    }

    /** La caméra gardée sous la souris, ou -1. */
    private int camera(double mouseX, double mouseY) {
        int best = -1;
        double near = REACH;
        for (int i = 0; i < studio.scene.shots.size(); i++) {
            Vector3f eye = eye(studio.scene.shots.get(i)), p = onScreen(eye);
            if (p == null || eye.length() < .4f) continue;
            double d = Math.hypot(p.x - mouseX, p.y - mouseY);
            if (d < near) {
                near = d;
                best = i;
            }
        }
        return best;
    }

    // Poignées

    private Limbs.Spot held(Figure f) {
        for (Limbs.Spot s : stage.spots(f)) if (s.key().equals(studio.part)) return s;
        return null;
    }

    /** Les poignées de ce qu'on règle, ou {@code null} dans les onglets où il n'y en a pas. */
    private Gizmo gizmo(Figure f) {
        if (editor.posing()) {
            if (!studio.settings.gizmo) return null;
            Limbs.Spot s = held(f);
            return s == null ? null : new Gizmo(stage.view, pane, studio.settings.limbTool, s.pivot(), axes(s, studio.settings.limbTool));
        }
        if (!editor.placing()) return null;
        Vector3f feet = new Vec3(f.x, f.y, f.z).subtract(stage.view.eye).toVector3f();
        return new Gizmo(stage.view, pane, studio.settings.tool, feet, axes(f, studio.settings.tool));
    }

    private Vector3f[] axes(Figure f, Gizmo.Tool tool) {
        // Une seule taille pour tout le personnage : une seule poignée.
        if (tool == Gizmo.Tool.SIZE) return new Vector3f[] {null, new Vector3f(0, 1, 0), null};
        if (tool == Gizmo.Tool.MOVE && !studio.settings.ownAxes) return new Vector3f[] {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};
        Quaternionf turn = new Quaternionf().rotateY((float) Math.toRadians(-f.yaw));
        Vector3f side = turn.transform(new Vector3f(0, 0, 1));
        // Chaque anneau tourne un seul réglage : le personnage se penche de côté, puis en avant.
        if (tool == Gizmo.Tool.TURN) turn.rotateZ((float) Math.toRadians(f.leanSide));
        return new Vector3f[] {turn.transform(new Vector3f(1, 0, 0)), new Vector3f(0, 1, 0), side};
    }

    private static Vector3f[] axes(Limbs.Spot s, Gizmo.Tool tool) {
        Matrix3f in = new Matrix3f(s.parent());
        Vector3f r = s.rotation();
        Vector3f[] all = new Vector3f[3];
        if (tool == Gizmo.Tool.SIZE) in.rotateZYX(r.z, r.y, r.x);
        for (int i = 0; i < 3; i++) all[i] = in.getColumn(i, new Vector3f());
        if (tool == Gizmo.Tool.TURN) {
            // Les trois angles s'appliquent l'un dans l'autre : chaque anneau est dans le repère de celui qui le porte.
            all[1] = new Matrix3f(in).rotateZ(r.z).getColumn(1, new Vector3f());
            all[0] = new Matrix3f(in).rotateZ(r.z).rotateY(r.y).getColumn(0, new Vector3f());
        }
        for (Vector3f a : all) a.normalize();
        return all;
    }

    private void handles(Figure f, int mouseX, int mouseY) {
        Gizmo gizmo = gizmo(f);
        if (gizmo == null) return;
        int near = drag == Drag.HANDLE ? pull.axis : drag == Drag.NONE && !editor.over(mouseX, mouseY, width, height) ? gizmo.over(mouseX, mouseY) : -1;
        for (int i = 0; i <= Gizmo.CENTER; i++) {
            if (drag == Drag.HANDLE && i != near) continue;
            for (float[] l : gizmo.lines(i)) line(l, i == near ? Fair.YELLOW : AXES[i]);
        }
        if (drag == Drag.HANDLE) Fair.outlined(this, readout, mouseX + 10, mouseY - 12, Fair.CREAM);
    }

    /** Un trait en pixels bien carrés, bordé de sombre pour se voir sur la neige comme la nuit. */
    private void line(float[] l, int color) {
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(l[2] - l[0]), Math.abs(l[3] - l[1]))));
        if (steps > 4 * width) return;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i <= steps; i++) {
                int x = Math.round(l[0] + (l[2] - l[0]) * i / steps), y = Math.round(l[1] + (l[3] - l[1]) * i / steps);
                if (pass == 0) fill(x, y + 1, x + 2, y + 2, 0x66180F0A);
                else fill(x, y, x + 1, y + 1, color);
            }
        }
    }

    private boolean grabHandle(Figure f, double x, double y) {
        Gizmo gizmo = gizmo(f);
        int axis = gizmo == null ? -1 : gizmo.over(x, y);
        if (axis < 0) return false;
        // Un point de membre plus proche de la souris passe avant.
        Limbs.Spot s = editor.posing() && axis != Gizmo.CENTER ? spot(f, x, y) : null;
        if (s != null && !s.key().equals(studio.part)) {
            Vector3f p = onScreen(s.grip());
            if (Math.hypot(p.x - x, p.y - y) < gizmo.distance(axis, x, y)) return false;
        }
        start = f.snapshot();
        startSpot = editor.posing() ? held(f) : null;
        startAxes = startSpot == null ? axes(f, gizmo.tool) : axes(startSpot, gizmo.tool);
        pull = gizmo.pull(axis, x, y);
        readout = "";
        drag = Drag.HANDLE;
        return true;
    }

    private void pullHandle(Figure f, double x, double y) {
        PhotoSettings o = studio.settings;
        boolean snap = o.snap != hasControlDown();
        double far = snap ? o.snapMove : 0, turn = snap ? o.snapTurn : 0, size = snap ? o.snapSize : 0;
        if (startSpot != null) pullLimb(f, x, y, turn, size, snap);
        else pullFigure(f, x, y, far, turn, size);
    }

    private void pullFigure(Figure f, double x, double y, double far, double turn, double size) {
        int axis = pull.axis;
        switch (studio.settings.tool) {
            case MOVE -> {
                Vector3f by = axis == Gizmo.CENTER ? pull.free(x, y) : new Vector3f(startAxes[axis]).mul((float) pull.to(x, y));
                boolean own = studio.settings.ownAxes && axis != Gizmo.CENTER;
                if (own) by.set(startAxes[axis]).mul((float) Gizmo.snap(pull.to(x, y), far));
                double grid = own ? 0 : far;
                // Sur les axes du monde, on tombe sur la grille des blocs, d'où qu'on parte.
                f.x = by.x == 0 ? start.x : Gizmo.snap(start.x + by.x, grid);
                f.y = by.y == 0 ? start.y : Gizmo.snap(start.y + by.y, grid);
                f.z = by.z == 0 ? start.z : Gizmo.snap(start.z + by.z, grid);
                readout = stage.text("photostudio.readout.blocks", String.format("%.2f", Math.sqrt((f.x - start.x) * (f.x - start.x) + (f.y - start.y) * (f.y - start.y) + (f.z - start.z) * (f.z - start.z))));
            }
            case TURN -> {
                float by = (float) Math.toDegrees(pull.to(x, y));
                float was = axis == 0 ? start.leanForward : axis == 1 ? start.yaw : start.leanSide;
                float now = (float) Ease.wrap(Gizmo.snap(was + (axis == 1 ? -by : by), turn));
                if (axis == 0) f.leanForward = now;
                else if (axis == 1) {
                    float moved = (float) Ease.wrap(now - f.yaw);
                    f.yaw = now;
                    studio.orbit(moved);
                } else f.leanSide = now;
                readout = Math.round(now) + "°";
            }
            case SIZE -> {
                f.scale = (float) Math.clamp(Gizmo.snap(start.scale * pull.to(x, y), size), .1, 16);
                readout = "x" + String.format("%.2f", f.scale);
            }
        }
    }

    private void pullLimb(Figure f, double x, double y, double turn, double size, boolean snap) {
        int axis = pull.axis;
        Limb was = start.limb(studio.part), limb = f.limb(studio.part).copy();
        switch (studio.settings.limbTool) {
            case MOVE -> {
                Matrix3f in = startSpot.parent();
                Vector3f by = axis == Gizmo.CENTER ? new Matrix3f(in).invert().transform(pull.free(x, y))
                        : new Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0).mul((float) pull.to(x, y) / in.getColumn(axis, new Vector3f()).length());
                double step = snap ? 1 : 0;
                limb.px = (float) Math.clamp(by.x == 0 ? was.px : Gizmo.snap(was.px + by.x * 16, step), -64, 64);
                limb.py = (float) Math.clamp(by.y == 0 ? was.py : Gizmo.snap(was.py + by.y * 16, step), -64, 64);
                limb.pz = (float) Math.clamp(by.z == 0 ? was.pz : Gizmo.snap(was.pz + by.z * 16, step), -64, 64);
                readout = String.format("%.1f  %.1f  %.1f", limb.px, limb.py, limb.pz);
            }
            case TURN -> {
                // Dans un modèle retourné comme un gant, tout tourne à l'envers.
                double by = Math.toDegrees(pull.to(x, y)) * Math.signum(startSpot.parent().determinant());
                float now = (float) Ease.wrap(Gizmo.snap((axis == 0 ? was.rx : axis == 1 ? was.ry : was.rz) + by, turn));
                if (axis == 0) limb.rx = now;
                else if (axis == 1) limb.ry = now;
                else limb.rz = now;
                readout = Math.round(now) + "°";
            }
            case SIZE -> {
                double by = pull.to(x, y);
                float now = (float) Math.clamp(Gizmo.snap((axis == 0 ? was.sx : axis == 1 ? was.sy : axis == 2 ? was.sz : was.scale) * by, size), .1, 4);
                if (axis == 0) limb.sx = now;
                else if (axis == 1) limb.sy = now;
                else if (axis == 2) limb.sz = now;
                else limb.scale = now;
                readout = "x" + String.format("%.2f", now);
            }
        }
        f.limb(studio.part, limb);
    }

    /** Montre le personnage choisi, et ses membres dans l'onglet des poses. */
    private void mark(Figure f, int mouseX, int mouseY) {
        Entity e = stage.cast.entity(f);
        if (e == null) return;
        if (!editor.posing()) {
            arrow(f, 0xFF000000 | studio.settings.pick);
            return;
        }
        Limbs.Spot near = drag != Drag.NONE ? null : spot(f, mouseX, mouseY);
        List<int[]> drawn = new ArrayList<>();
        List<String> chain = chain(near == null ? studio.part : near.key());
        for (Limbs.Spot s : stage.spots(f)) {
            Vector3f p = grip(s);
            if (p == null) continue;
            int x = (int) p.x, y = (int) p.y;
            boolean chosen = s.key().equals(studio.part);
            // Doigts, griffes, yeux : de loin, un seul point suffit pour tout le paquet. En approchant, ils se séparent.
            boolean linked = chain.size() > 1 && chain.contains(s.key());
            if (!chosen && !linked && s != near && drawn.stream().anyMatch(o -> Math.abs(o[0] - x) < 5 && Math.abs(o[1] - y) < 5)) continue;
            drawn.add(new int[] {x, y});
            int r = chosen || s == near ? 3 : 2;
            fill(x - r, y - r, x + r + 1, y + r + 1, Fair.INK);
            fill(x - r + 1, y - r + 1, x + r, y + r, chosen || linked ? 0xFF000000 | studio.settings.pick : s == near ? 0xFFFFFFFF : Fair.CREAM);
            if (s == near) Fair.outlined(this, stage.name(s.key()), x + 6, y - 4, Fair.CREAM);
        }
    }

    /** Le point d'un membre à l'écran. À côté du menu, ce qui sort de la photo ne se voit pas : son point non plus. */
    private Vector3f grip(Limbs.Spot s) {
        Vector3f p = onScreen(s.grip());
        return p == null || editor.beside() && !pane.holds(p.x, p.y) ? null : p;
    }

    private void arrow(Figure f, int color) {
        Entity e = stage.cast.entity(f);
        if (e == null) return;
        Vector3f top = onScreen(new Vec3(f.x, e.getBoundingBox().maxY + .25, f.z).subtract(stage.view.eye).toVector3f());
        if (top == null) return;
        int x = (int) top.x, y = (int) top.y;
        for (int i = 0; i < 4; i++) fill(x - 3 + i, y - 4 + i, x + 4 - i, y - 3 + i, color);
    }

    private Limbs.Spot spot(Figure f, double mouseX, double mouseY) {
        Limbs.Spot best = null;
        double near = REACH * REACH;
        for (Limbs.Spot s : stage.spots(f)) {
            Vector3f p = grip(s);
            if (p == null) continue;
            double dx = p.x - mouseX, dy = p.y - mouseY, d = dx * dx + dy * dy;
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
    private void fly(int mouseX, int mouseY) {
        long now = System.nanoTime();
        double seconds = Math.min(.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (editor.typing() || hasControlDown() || drag == Drag.HANDLE) return;
        var o = minecraft.options;
        double ahead = (down(o.keyUp) ? 1 : 0) - (down(o.keyDown) ? 1 : 0), side = (down(o.keyRight) ? 1 : 0) - (down(o.keyLeft) ? 1 : 0);
        boolean rises = down(o.keyJump), shift = down(o.keyShift);
        boolean flying = ahead != 0 || side != 0 || rises || drag == Drag.LOOK || drag == Drag.PAN || !hasShiftDown();
        double up = (rises ? 1 : 0) - (descent.sinks(shift, flying, shift && aimed(mouseX, mouseY), System.currentTimeMillis()) ? 1 : 0);
        if (ahead == 0 && side == 0 && up == 0) return;
        PhotoScene.Shot c = studio.scene.camera;
        Vec3 step = Vec3.directionFromRotation(0, c.yaw).scale(ahead).add(Vec3.directionFromRotation(0, c.yaw + 90).scale(side)).add(0, up, 0).scale(5 * seconds);
        move(step);
    }

    /** Vrai si la souris est sur quelque chose que Maj change. */
    private boolean aimed(int mouseX, int mouseY) {
        Figure f = studio.figure();
        return pressed || editor.over(mouseX, mouseY, width, height) || editor.filming() && camera(mouseX, mouseY) >= 0
                || editor.posing() && f != null && !f.hidden && spot(f, mouseX, mouseY) != null;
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
        Vec3 ray = new Vec3(stage.view.ray(pane.u(x), pane.v(y)));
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
        if (button == 0) {
            pressed = true;
            if (hasShiftDown()) descent.use();
        }
        if (editor.press(x, y, button, width, height)) return true;
        if (button == 0 && stage.monitor.over(x, y)) {
            stage.monitor.press(x, y);
            return true;
        }
        if (button != 0) {
            drag = button == 1 ? Drag.LOOK : Drag.PAN;
            return true;
        }
        int camera = editor.filming() ? camera(x, y) : -1;
        if (camera >= 0) {
            boolean again = camera == shot && System.currentTimeMillis() - lastClick < 300;
            lastClick = System.currentTimeMillis();
            shot = camera;
            if (again) {
                studio.view(camera);
                return true;
            }
            if (studio.scene.shots.get(camera).locked) return true;
            drag = Drag.CAMERA;
            hold = null;
            return true;
        }
        Figure f = studio.figure();
        if (f != null && !f.hidden && grabHandle(f, x, y)) return true;
        if (editor.posing() && f != null && !f.hidden) {
            Limbs.Spot s = spot(f, x, y);
            if (s != null) {
                boolean low = s.key().endsWith(Poses.LOW);
                studio.part = low ? s.key().substring(0, s.key().length() - Poses.LOW.length()) : s.key();
                drag = low ? Drag.LOW : Drag.LIMB;
                grabChain(f);
                return true;
            }
        }
        // À côté de la photo réduite, on ne voit rien : on n'y attrape personne.
        Figure hit = editor.beside() && !pane.holds(x, y) ? null : stage.pick(pane.u(x), pane.v(y));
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
            case CAMERA -> {
                if (shot < studio.scene.shots.size()) drag(studio.scene.shots.get(shot), x, y, dx, dy);
            }
            case LIMB -> {
                if (f != null && pulled.size() > 1) pullChain(f, x, y);
                else if (f != null) bend(f, x, y);
            }
            case LOW -> {
                if (f != null) fold(f, x, y);
            }
            case HANDLE -> {
                if (f == null) break;
                Limb was = f.limb(studio.part).copy();
                pullHandle(f, x, y);
                if (startSpot != null) studio.curl(was);
            }
            default -> {}
        }
        if (before != null) studio.follow(before);
        return true;
    }

    /** Une caméra glisse dans le plan de l'écran, ou se tourne avec Maj. */
    private void drag(PhotoScene.Shot s, double x, double y, double dx, double dy) {
        if (hasShiftDown()) {
            s.yaw += (float) dx * .5f;
            s.pitch = (float) Math.clamp(s.pitch + dy * .5, -90, 90);
            hold = null;
            return;
        }
        Vec3 now = new Vec3(s.x, s.y, s.z), at = onPlane(x, y, now, forward());
        if (at == null) return;
        if (hold == null) {
            hold = at.subtract(now);
            return;
        }
        Vec3 to = at.subtract(hold);
        s.x = to.x;
        s.y = to.y;
        s.z = to.z;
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
            turn(f, s, Grip.drag(s.parent(), s.rotation(), from, to));
            return;
        }
    }

    private static void turn(Figure f, Limbs.Spot s, Vector3f to) {
        Vector3f by = to.sub(s.base());
        Limb limb = f.limb(s.key()).copy();
        limb.rx = (float) Math.toDegrees(by.x);
        limb.ry = (float) Math.toDegrees(by.y);
        limb.rz = (float) Math.toDegrees(by.z);
        f.limb(s.key(), limb);
    }

    /** Les membres qui bougeront avec celui qu'on tire. Maj fait l'inverse de la case du menu. */
    private List<String> chain(String part) {
        return studio.settings.chain != hasShiftDown() ? studio.chain(part) : List.of();
    }

    private void grabChain(Figure f) {
        List<String> keys = chain(studio.part);
        pulled = stage.spots(f).stream().filter(s -> keys.contains(s.key())).sorted(java.util.Comparator.comparingInt(s -> -keys.indexOf(s.key()))).toList();
        pulledFrom = stage.view.eye;
    }

    /** Le membre attrapé suit la souris, et toute la chaîne se plie avec lui. */
    private void pullChain(Figure f, double x, double y) {
        Vector3f end = pulled.getLast().grip();
        Vec3 at = onPlane(x, y, new Vec3(end).add(pulledFrom), forward());
        if (at == null) return;
        List<Vector3f> now = Chain.pull(pulled.stream().map(s -> new Chain.Link(s.parent(), s.rotation(), s.pivot())).toList(), end, at.subtract(pulledFrom).toVector3f());
        for (int i = 0; i < now.size(); i++) turn(f, pulled.get(i), now.get(i));
    }

    /** La main ou le pied suit la souris : le coude ou le genou se plie, le haut du membre ne bouge pas. */
    private void fold(Figure f, double x, double y) {
        for (Limbs.Spot s : stage.spots(f)) {
            if (!s.key().equals(studio.part + Poses.LOW)) continue;
            Vec3 at = onPlane(x, y, new Vec3(s.grip()).add(stage.view.eye), forward());
            if (at == null) return;
            Vector3f way = new Matrix3f(s.parent()).invert().transform(at.subtract(stage.view.eye).toVector3f().sub(s.pivot()));
            if (way.lengthSquared() < 1e-6f) return;
            Limb limb = f.limb(studio.part).copy();
            float[] to = Elbow.toward(way, limb.bendTo, Poses.isLeg(studio.part));
            limb.bend = to[0];
            limb.bendTo = to[1];
            f.limb(studio.part, limb);
            return;
        }
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) pressed = false;
        drag = Drag.NONE;
        editor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (hasShiftDown() && drag == Drag.NONE) descent.use();
        if (stage.shooting() != null || editor.scroll(x, y, dy, width, height)) return true;
        if (hasControlDown()) {
            // Zoomer change l'angle de vue, sans avancer.
            PhotoScene.Shot c = studio.scene.camera;
            c.fov = (float) Math.clamp(c.fov - dy * (hasShiftDown() ? .5 : 2), 5, 110);
            return true;
        }
        move(forward().scale(dy * (hasShiftDown() ? .1 : .5)));
        return true;
    }

    /** Des fichiers lâchés sur la fenêtre : rangés dans le bon dossier, puis ajoutés à la scène. */
    @Override
    public void onFilesDrop(List<java.nio.file.Path> files) {
        if (stage.shooting() == null) files.forEach(stage::bring);
    }

    boolean dressing() {
        return editor.dressing();
    }

    void wear(String skin) {
        editor.wear(skin);
    }

    boolean addingItems() {
        return editor.addingItems();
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
        if (editor.listening()) {
            // Échap et les chiffres des vues ne changent jamais de rôle.
            boolean kept = key == GLFW.GLFW_KEY_ESCAPE || key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9;
            editor.bind(kept ? 0 : key == GLFW.GLFW_KEY_BACKSPACE ? Shortcut.NONE : key);
            return true;
        }
        if (editor.typing() && hasControlDown() && "v".equalsIgnoreCase(GLFW.glfwGetKeyName(key, scan))) {
            editor.paste(minecraft.keyboardHandler.getClipboard());
            return true;
        }
        if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && editor.turnPage(key == GLFW.GLFW_KEY_LEFT ? -1 : 1)) return true;
        if (editor.key(key == GLFW.GLFW_KEY_BACKSPACE, key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER, key == GLFW.GLFW_KEY_ESCAPE)) return true;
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
        Shortcut does = studio.settings.shortcut(key);
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        else if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) studio.view(key - GLFW.GLFW_KEY_1);
        else if (does != null) editor.run(does);
        return true;
    }

    @Override
    public void removed() {
        snap.close();
        stage.leave();
    }

    @Override
    public boolean isPauseScreen() {
        return stage.paused();
    }

    // Dessin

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

    io.github.yanney.photostudio.Game.Shown card(Gallery gallery, java.nio.file.Path image, String title, boolean light, int x, int y, int w, int h) {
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
