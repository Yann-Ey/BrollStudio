package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.film.Shaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Pixels;
import io.github.yanney.photostudio.model.Shoot;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.awt.image.DataBufferUShort;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Prend toutes les images d'une photo, l'une après l'autre, sans que rien ne bouge entre elles.
 * Le monde est redessiné à la taille de la photo, puis lu sur la carte graphique.
 */
final class Shooting {
    /** Un décor très grand peut ne jamais finir de charger : au bout de ce nombre d'images, on prend la photo. */
    private static final int PATIENCE = 900;
    /** Le jeu découvre le décor morceau par morceau : il doit être complet ce temps-là, en millisecondes, avant d'y croire. */
    private static final long CALM = 700;
    /** Et pendant ce nombre d'images, pour les ordinateurs qui en font peu par seconde. */
    private static final int CALM_FRAMES = 12;
    /** Images en attente d'écriture : chacune pèse jusqu'à 130 Mo. */
    private static final int WAITING = 2;

    private final Minecraft mc = Minecraft.getInstance();
    private final Stage stage;
    private final Path folder;
    private final List<Shoot> list = new ArrayList<>();
    private final int total;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "Studio photo"));
    private final AtomicInteger pending = new AtomicInteger(), empty = new AtomicInteger();
    private volatile String error;

    private final int oldWidth, oldHeight;
    private final String oldShader;
    /** La scène montée par le joueur. Pendant les prises, on travaille sur une copie. */
    private final PhotoScene original;
    /** Le clip en cours d'écriture. Ne sert que dans le fil d'écriture. */
    private Clip clip;
    private int at = -1, done, wait, waited, factor = 1, maskFactor = 1;
    /** Depuis quand tout le décor est dessiné. */
    private long calm;
    private int calmFrames;
    private boolean ready, stopped;
    /** Le décor seul, vu par le shader : ce qui est devant un personnage le cache aussi dans son détourage. */
    private RenderTarget decor;

    Shooting(Stage stage, List<Shoot> wanted, Path folder) {
        this.stage = stage;
        this.folder = folder;
        total = wanted.size();
        for (Shoot s : wanted) {
            boolean first = list.stream().noneMatch(o -> same(o, s));
            if (first && !plain(s) && s.kind() != Shoot.Kind.EMPTY && wanted.stream().anyMatch(o -> same(o, s) && cutOut(o))) {
                list.add(new Shoot(s.look(), Shoot.Kind.EMPTY, 0, s.batch(), ""));
            }
            list.add(s);
        }
        oldWidth = mc.getWindow().getWidth();
        oldHeight = mc.getWindow().getHeight();
        oldShader = Shaders.current();
        original = stage.studio.scene;
        stage.studio.scene = PhotoScene.fromJson(original.toJson());
        mc.tell(this::next);
    }

    int done() {
        return done;
    }

    int total() {
        return total;
    }

    /** Le même rendu, la même vue et la même heure : seul ce qui est montré change. */
    private static boolean same(Shoot a, Shoot b) {
        return a.look().equals(b.look()) && a.batch().equals(b.batch());
    }

    private static boolean plain(Shoot s) {
        return s.look().equals(PhotoSettings.PLAIN);
    }

    private static boolean cutOut(Shoot s) {
        return s.kind() == Shoot.Kind.GROUP || s.kind() == Shoot.Kind.ONE || s.kind() == Shoot.Kind.CLIP;
    }

    boolean filming() {
        return list.getLast().kind() == Shoot.Kind.CLIP;
    }

    private Shoot now() {
        return at >= 0 && at < list.size() ? list.get(at) : null;
    }

    boolean fogless() {
        return now() != null && now().kind() == Shoot.Kind.SKYLESS;
    }

    boolean shows(Figure f) {
        // Le jeu dessine encore quelques images avant la première photo et après la dernière.
        Shoot s = now();
        if (f.hidden && (s == null || s.figure() != f.id)) return false;
        if (s == null) return true;
        return s.kind() != Shoot.Kind.EMPTY && (s.kind() != Shoot.Kind.ONE || s.figure() == f.id);
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        ready = false;
        end(stage.text("photostudio.cancelled", done));
    }

    /** Prépare l'image suivante. Toujours entre deux images du jeu. */
    private void next() {
        if (stopped) return;
        at++;
        if (at == list.size() || error != null) {
            stopped = true;
            end(null);
            return;
        }
        Shoot s = list.get(at);
        boolean look = at == 0 || !list.get(at - 1).look().equals(s.look());
        if (look) {
            if (!Shaders.use(s.look())) {
                error = stage.text("photostudio.error.shader");
                stopped = true;
                end(null);
                return;
            }
            PhotoSettings o = stage.studio.settings;
            int most = GL11C.glGetInteger(GL11C.GL_MAX_TEXTURE_SIZE), side = Math.max(o.width(), o.height());
            maskFactor = o.smooth && side * 2 <= most ? 2 : 1;
            // Un shader lisse déjà ses bords, et le double de 4K ne tiendrait pas dans la carte graphique.
            factor = plain(s) ? maskFactor : 1;
            size(o.width() * factor, o.height() * factor);
            // Certains mods ne voient la nouvelle taille qu'au deuxième appel.
            size(o.width() * factor, o.height() * factor);
        }
        PhotoScene scene = stage.studio.scene;
        boolean other = s.batch().version() >= 0 && s.batch().version() != scene.variant;
        if (other) scene.toVariant(s.batch().version());
        scene.camera = s.batch().camera().copy();
        scene.hour = s.batch().hour();
        wait = plain(s) ? 3 : stage.studio.settings.settle + (look ? 20 : 0);
        if (s.kind() == Shoot.Kind.CLIP) {
            Shoot.advance(original, scene, stage.studio.settings, s.frame());
            // D'une image à la suivante presque rien ne change : le shader n'a que son lissage à refaire.
            if (s.frame() > 0) wait = plain(s) ? 0 : 2;
        }
        waited = 0;
        if (at == 0 || other || !list.get(at - 1).look().equals(s.look()) || !list.get(at - 1).batch().camera().same(s.batch().camera())) unsettle();
        ready = true;
    }

    private void size(int width, int height) {
        mc.getWindow().setWidth(width);
        mc.getWindow().setHeight(height);
        mc.resizeDisplay();
    }

    void worldDrawn() {
        if (!ready) return;
        if (mc.levelRenderer.hasRenderedAllSections()) calmFrames++;
        else unsettle();
        if (++waited < PATIENCE && (System.currentTimeMillis() - calm < CALM || calmFrames < CALM_FRAMES || pending.get() >= WAITING)) return;
        if (wait-- > 0) return;
        ready = false;
        Shoot s = list.get(at);
        try {
            take(s);
        } catch (RuntimeException | OutOfMemoryError e) {
            System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Photo impossible : " + s, e);
            error = stage.text("photostudio.error.shoot");
        }
        if (!s.file().isEmpty()) done++;
        mc.tell(this::next);
    }

    private void unsettle() {
        calm = System.currentTimeMillis();
        calmFrames = 0;
    }

    private void take(Shoot s) {
        RenderTarget main = mc.getMainRenderTarget();
        int width = main.width, height = main.height, f = factor;
        if (s.kind() == Shoot.Kind.EMPTY && !plain(s)) {
            if (decor != null) decor.destroyBuffers();
            decor = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            decor.copyDepthFrom(main);
            main.bindWrite(true);
        }
        if (s.file().isEmpty()) return;
        if (s.kind() == Shoot.Kind.DEPTH) {
            ByteBuffer raw = read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT);
            float near = stage.view.projection.perspectiveNear(), far = stage.view.projection.perspectiveFar(), end = depthRange();
            write(s, () -> gray(Pixels.depth(raw.asFloatBuffer(), width, height, f, near, far, 0, end), width / f, height / f), raw);
            return;
        }
        if (s.kind() == Shoot.Kind.SKYLESS) {
            ByteBuffer raw = read(main), depth = read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT);
            write(s, () -> image(Pixels.convert(Pixels.skyless(raw, depth.asFloatBuffer()), width, height, f, true), width / f, height / f), raw, depth);
            return;
        }
        if (!cutOut(s)) {
            ByteBuffer raw = read(main);
            write(s, () -> image(Pixels.convert(raw, width, height, f, false), width / f, height / f), raw);
            return;
        }
        int m = plain(s) ? 1 : maskFactor, w = width * m, h = height * m;
        ByteBuffer alone = alone(s, w, h, plain(s) ? null : decor);
        if (plain(s)) {
            write(s, () -> image(Pixels.convert(alone, w, h, f, true), w / f, h / f), alone);
            return;
        }
        ByteBuffer raw = read(main);
        write(s, () -> image(Pixels.cut(Pixels.convert(raw, width, height, 1, false), Pixels.convert(alone, w, h, m, true), width, height), width, height), raw, alone);
    }

    /** Jusqu'où va le dégradé de profondeur : trois fois la distance du personnage le plus loin. */
    private float depthRange() {
        var c = stage.studio.scene.camera;
        double most = 8;
        for (Figure f : stage.studio.scene.figures) if (!f.hidden) most = Math.max(most, Math.sqrt((f.x - c.x) * (f.x - c.x) + (f.y - c.y) * (f.y - c.y) + (f.z - c.z) * (f.z - c.z)));
        return (float) most * 3;
    }

    /** Dessine les personnages seuls, sur du vide, exactement au même endroit que dans le monde. */
    private ByteBuffer alone(Shoot s, int width, int height, RenderTarget behind) {
        RenderTarget target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        var dispatcher = mc.getEntityRenderDispatcher();
        var modelView = RenderSystem.getModelViewStack();
        var buffers = mc.renderBuffers().bufferSource();
        RenderSystem.backupProjectionMatrix();
        modelView.pushMatrix();
        stage.aside = true;
        try {
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            if (behind != null) target.copyDepthFrom(behind);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f(stage.view.projection), VertexSorting.DISTANCE_TO_ORIGIN);
            modelView.identity().mul(stage.view.view);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            if (mc.level.effects().constantAmbientLight()) Lighting.setupNetherLevel();
            else Lighting.setupLevel();
            dispatcher.setRenderShadow(false);
            for (Figure f : stage.studio.scene.figures) {
                Entity e = stage.cast.entity(f);
                if (e == null || !shows(f)) continue;
                dispatcher.render(e, f.x - stage.view.eye.x, f.y - stage.view.eye.y, f.z - stage.view.eye.z, f.yaw, 1, new PoseStack(), buffers, dispatcher.getPackedLightCoords(e, 1));
            }
            buffers.endBatch();
            return read(target);
        } finally {
            stage.aside = false;
            dispatcher.setRenderShadow(true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static ByteBuffer read(RenderTarget from) {
        return read(from, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE);
    }

    private static ByteBuffer read(RenderTarget from, int format, int type) {
        ByteBuffer buffer = MemoryUtil.memAlloc(from.width * from.height * 4);
        int old = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glPixelStorei(GL12C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glReadPixels(0, 0, from.width, from.height, format, type, buffer);
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, old);
        return buffer;
    }

    private interface Making {
        BufferedImage make();
    }

    private void write(Shoot s, Making making, ByteBuffer... used) {
        pending.incrementAndGet();
        writer.execute(() -> {
            try {
                Files.createDirectories(folder);
                if (s.kind() == Shoot.Kind.CLIP) {
                    film(s, making.make());
                    return;
                }
                BufferedImage made = making.make();
                // Un personnage hors du cadre : son image à part serait vide.
                if (s.kind() == Shoot.Kind.ONE && Pixels.empty(pixels(made))) {
                    empty.incrementAndGet();
                    return;
                }
                if (!ImageIO.write(made, "png", folder.resolve(s.file() + ".png").toFile())) throw new IOException("Format PNG absent");
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Image non enregistrée : " + s.file(), e);
                error = stage.text("photostudio.error.write", s.file());
            } finally {
                for (ByteBuffer b : used) MemoryUtil.memFree(b);
                pending.decrementAndGet();
            }
        });
    }

    private void film(Shoot s, BufferedImage image) throws IOException {
        if (clip != null && !clip.name.equals(s.file())) {
            clip.close();
            clip = null;
        }
        if (clip == null) clip = new Clip(folder, s.file(), image.getWidth(), image.getHeight(), stage.studio.settings.clipRate, stage.studio.folder);
        clip.add(image);
    }

    private static int[] pixels(BufferedImage i) {
        return ((DataBufferInt) i.getRaster().getDataBuffer()).getData();
    }

    private static BufferedImage image(int[] pixels, int w, int h) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        System.arraycopy(pixels, 0, pixels(i), 0, pixels.length);
        return i;
    }

    private static BufferedImage gray(short[] pixels, int w, int h) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_USHORT_GRAY);
        System.arraycopy(pixels, 0, ((DataBufferUShort) i.getRaster().getDataBuffer()).getData(), 0, pixels.length);
        return i;
    }

    private void end(String notice) {
        if (decor != null) decor.destroyBuffers();
        decor = null;
        stage.studio.scene = original;
        Shaders.use(oldShader);
        size(oldWidth, oldHeight);
        size(oldWidth, oldHeight);
        // Le message attend la dernière image écrite : « fini » veut dire que les fichiers sont là.
        writer.execute(() -> {
            String made = null;
            if (clip != null) {
                try {
                    if (notice == null && error == null) clip.close();
                    else clip.abort();
                    made = stage.text(clip.video() ? "photostudio.clip.done" : "photostudio.clip.images", clip.name);
                } catch (IOException e) {
                    System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Clip non terminé : " + clip.name, e);
                    error = stage.text("photostudio.error.write", clip.name);
                }
            }
            String done = made != null ? made : stage.text("photostudio.done", total - empty.get(), folder.getFileName().toString());
            mc.execute(() -> stage.finished(notice != null ? notice : error != null ? error : done));
        });
        writer.shutdown();
    }
}
