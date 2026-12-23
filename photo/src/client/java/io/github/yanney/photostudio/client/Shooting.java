package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.film.Shaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Pixels;
import io.github.yanney.photostudio.model.Sheet;
import io.github.yanney.photostudio.model.Shoot;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11C;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    /** Les lueurs vides : beaucoup de shaders n'en font pas, il n'y a rien à en dire. */
    private final AtomicInteger dull = new AtomicInteger();
    private volatile String error;
    /** L'image qui montre le mieux la photo : sa petite copie va dans l'album. */
    private final Shoot cover;

    private final int oldWidth, oldHeight;
    private final String oldShader;
    /** La scène montée par le joueur. Pendant les prises, on travaille sur une copie. */
    private final PhotoScene original;
    /** Le clip en cours d'écriture. Ne sert que dans le fil d'écriture. */
    private Clip clip;
    /** Le fichier Photoshop en préparation, et combien sont déjà écrits. Ne servent que dans le fil d'écriture. */
    private Sheet sheet;
    private int sheets;
    /** La taille et la qualité voulues. */
    private final PhotoSettings how;
    /** Le décor sans personne, pour en déduire leur ombre. Ne sert que dans le fil d'écriture. */
    private int[] bare;
    /** Le même avec son ciel, et tout sauf les attaques avec puis sans ciel : pour en détacher leurs flammes. Ne servent que dans le fil d'écriture. */
    private int[] vacant, calm, calmSkyless;
    /** Ce que les personnages cachent de l'attaque qu'on écrit, ou {@code null}. Ne sert que dans le fil d'écriture. */
    private int[] veil;
    private int at = -1, done, wait, waited, factor = 1, maskFactor = 1;
    /** Depuis quand tout le décor est dessiné. */
    private long settled;
    private int settledFrames;
    private boolean ready, stopped;
    /** Le décor seul, vu par le shader : ce qui est devant un personnage le cache aussi dans son détourage. */
    private RenderTarget decor;
    /** Le même avec les personnages : ils cachent une partie des attaques. */
    private RenderTarget crowd;
    /** Les attaques de chaque version de la scène qu'on a déjà regardée. */
    private final Map<Integer, List<Figure>> attacks = new HashMap<>();

    Shooting(Stage stage, List<Shoot> wanted, Path folder, PhotoSettings how) {
        this.stage = stage;
        this.folder = folder;
        this.how = how;
        original = stage.studio.scene;
        total = wanted.size();
        cover = how.isDraft() ? null : Shoot.cover(wanted);
        for (Shoot s : wanted) {
            boolean first = list.stream().noneMatch(o -> same(o, s));
            if (first && s.kind() != Shoot.Kind.EMPTY && wanted.stream().anyMatch(o -> same(o, s) && (cutOut(o) && !plain(o) || o.kind() == Shoot.Kind.SHADOW))) {
                list.add(new Shoot(s.look(), Shoot.Kind.EMPTY, Shoot.Who.ALL, s.batch(), ""));
            }
            if (!plain(s) && burns(s) && list.stream().noneMatch(o -> o.kind() == Shoot.Kind.CALM && same(o, s) && o.frame() == s.frame())) {
                list.add(new Shoot(s.look(), Shoot.Kind.CALM, Shoot.Who.ALL, s.batch(), "", s.frame()));
            }
            list.add(s);
        }
        oldWidth = mc.getWindow().getWidth();
        oldHeight = mc.getWindow().getHeight();
        oldShader = Shaders.current();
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

    /** Vrai si des attaques doivent être détachées, sur cette image, de personnages qui restent là. */
    private boolean burns(Shoot s) {
        return (s.kind() == Shoot.Kind.GROUP || s.kind() == Shoot.Kind.CLIP || s.kind() == Shoot.Kind.SKYLESS || s.kind() == Shoot.Kind.GLOW) && attacks(s).stream().anyMatch(f -> !f.hidden);
    }

    /** Vrai pour l'image d'une attaque seule. */
    private boolean attack(Shoot s) {
        return s.kind() == Shoot.Kind.ONE && attacks(s).stream().anyMatch(f -> f.id == s.figure());
    }

    private List<Figure> attacks(Shoot s) {
        int version = s.batch().version();
        return attacks.computeIfAbsent(version, v -> {
            PhotoScene scene = PhotoScene.fromJson(original.toJson());
            if (v >= 0 && v != scene.variant) scene.toVariant(v);
            return scene.figures.stream().filter(Figure::isAttack).toList();
        });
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

    /** Vrai quand un personnage doit laisser son ombre sans qu'on le voie lui-même. */
    boolean ghosts() {
        return now() != null && now().kind() == Shoot.Kind.SHADOW && !Shaders.castingShadows();
    }

    /** Faux quand les attaques ne doivent pas être dans le monde : elles n'ont pas d'ombre, et sans shader elles se posent après coup devant un ciel transparent. */
    boolean sparks() {
        Shoot s = now();
        return s == null || s.kind() != Shoot.Kind.SHADOW && !(s.kind() == Shoot.Kind.SKYLESS && plain(s));
    }

    boolean shows(Figure f) {
        // Le jeu dessine encore quelques images avant la première photo et après la dernière.
        Shoot s = now();
        if (f.hidden && (s == null || s.figure() != f.id)) return false;
        if (s == null) return true;
        return switch (s.kind()) {
            case EMPTY -> false;
            case CALM -> !f.isAttack();
            default -> s.figure() == 0 || s.figure() == f.id;
        };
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
            int most = GL11C.glGetInteger(GL11C.GL_MAX_TEXTURE_SIZE), side = Math.max(how.width(), how.height());
            maskFactor = how.smooth && side * 2 <= most ? 2 : 1;
            // Un shader lisse déjà ses bords, et le double de 4K ne tiendrait pas dans la carte graphique.
            factor = plain(s) ? maskFactor : 1;
            size(how.width() * factor, how.height() * factor);
            // Certains mods ne voient la nouvelle taille qu'au deuxième appel.
            size(how.width() * factor, how.height() * factor);
        }
        PhotoScene scene = stage.studio.scene;
        boolean other = s.batch().version() >= 0 && s.batch().version() != scene.variant;
        if (other) scene.toVariant(s.batch().version());
        scene.camera = s.batch().camera().copy();
        scene.hour = s.batch().hour();
        if (s.batch().light() != null) {
            scene.sunTied = true;
            scene.sunAt = s.batch().light().at;
        }
        wait = plain(s) ? 3 : how.settle + (look ? 20 : 0);
        if (filming()) {
            Shoot.advance(original, scene, how, s.frame());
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
        if (mc.levelRenderer.hasRenderedAllSections()) settledFrames++;
        else unsettle();
        if (++waited < PATIENCE && (System.currentTimeMillis() - settled < CALM || settledFrames < CALM_FRAMES || pending.get() >= WAITING)) return;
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
        settled = System.currentTimeMillis();
        settledFrames = 0;
    }

    private void take(Shoot s) {
        RenderTarget main = mc.getMainRenderTarget();
        int width = main.width, height = main.height, f = factor;
        if (s.kind() == Shoot.Kind.EMPTY && !plain(s)) decor = depth(main, decor);
        if (s.kind() == Shoot.Kind.CALM) {
            crowd = depth(main, crowd);
            boolean skyless = list.stream().anyMatch(o -> same(o, s) && o.kind() == Shoot.Kind.SKYLESS);
            ByteBuffer raw = Apart.read(main), depth = skyless ? Apart.read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT) : null;
            write(s, () -> {
                calm = Pixels.convert(raw, width, height, f, false);
                calmSkyless = depth == null ? null : Pixels.convert(Pixels.skyless(raw, depth.asFloatBuffer()), width, height, f, true);
                return null;
            }, raw, depth);
            return;
        }
        boolean shade = list.stream().anyMatch(o -> same(o, s) && o.kind() == Shoot.Kind.SHADOW), flame = !plain(s) && list.stream().anyMatch(o -> same(o, s) && attack(o));
        if (s.kind() == Shoot.Kind.EMPTY && (shade || flame)) {
            ByteBuffer raw = Apart.read(main), depth = shade ? Apart.read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT) : null;
            write(s, () -> {
                int[] whole = flame || !s.file().isEmpty() ? Pixels.convert(raw, width, height, f, false) : null;
                if (flame) vacant = whole;
                // Une ombre ne tombe pas sur le ciel, mais ses nuages peuvent avancer d'une image à l'autre.
                if (shade) bare = Pixels.convert(Pixels.skyless(raw, depth.asFloatBuffer()), width, height, f, true);
                return s.file().isEmpty() ? null : image(whole, width / f, height / f);
            }, raw, depth);
            return;
        }
        if (s.file().isEmpty()) return;
        if (s.kind() == Shoot.Kind.SHADOW) {
            ByteBuffer raw = Apart.read(main);
            write(s, () -> image(Pixels.tidy(Pixels.shade(bare, Pixels.convert(raw, width, height, f, false)), width / f, height / f), width / f, height / f), raw);
            return;
        }
        if (s.kind() == Shoot.Kind.DEPTH) {
            ByteBuffer raw = Apart.read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT);
            float near = stage.view.projection.perspectiveNear(), far = stage.view.projection.perspectiveFar(), end = depthRange();
            write(s, () -> gray(Pixels.depth(raw.asFloatBuffer(), width, height, f, near, far, 0, end), width / f, height / f), raw);
            return;
        }
        int m = plain(s) ? 1 : maskFactor, w = width * m, h = height * m;
        List<Figure> seen = stage.studio.scene.figures.stream().filter(this::shows).toList(), flames = seen.stream().filter(Figure::isAttack).toList(), solid = seen.stream().filter(a -> !a.isAttack()).toList();
        if (attack(s)) {
            // Entière, comme les autres personnages : on peut la déplacer. Ce qu'ils en cachent va dans le masque de son calque.
            List<Figure> before = stage.studio.scene.figures.stream().filter(a -> !a.isAttack() && !a.hidden).toList();
            RenderTarget behind = plain(s) ? null : decor;
            ByteBuffer raw = plain(s) ? null : Apart.read(main), alone = Apart.draw(stage, flames, List.of(), w, h, behind);
            ByteBuffer part = how.psd && !before.isEmpty() ? Apart.draw(stage, flames, before, w, h, behind) : null;
            write(s, () -> {
                int side = plain(s) ? f : m;
                int[] mask = Pixels.convert(alone, w, h, side, true);
                veil = part == null ? null : Pixels.veil(Pixels.convert(part, w, h, side, true), mask);
                return image(raw == null ? mask : Pixels.lift(Pixels.convert(raw, width, height, 1, false), vacant, mask, width, height), w / side, h / side);
            }, raw, alone, part);
            return;
        }
        if (!plain(s) && burns(s)) {
            boolean skyless = s.kind() == Shoot.Kind.SKYLESS, glow = s.kind() == Shoot.Kind.GLOW;
            ByteBuffer raw = Apart.read(main), mask = Apart.draw(stage, flames, List.of(), w, h, crowd);
            ByteBuffer bodies = skyless || glow ? null : Apart.draw(stage, solid, List.of(), w, h, decor);
            write(s, () -> {
                int[] lit = Pixels.convert(raw, width, height, 1, false), fire = Pixels.lift(lit, calm, Pixels.convert(mask, w, h, m, true), width, height);
                // Ce que la photo a de plus clair que ses flammes posées sur le décor : elles éclairent aussi autour d'elles.
                if (glow) return image(Pixels.tidy(Pixels.glow(lit, Pixels.over(fire, calm)), fire, width, height), width, height);
                int[] under = bodies == null ? calmSkyless : Pixels.cut(calm, Pixels.convert(bodies, w, h, m, true), width, height);
                return image(Pixels.over(fire, under), width, height);
            }, raw, mask, bodies);
            return;
        }
        if (s.kind() == Shoot.Kind.SKYLESS) {
            ByteBuffer raw = Apart.read(main), depth = Apart.read(main, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT);
            ByteBuffer above = flames.isEmpty() ? null : Apart.draw(stage, flames, List.of(), w, h, main);
            write(s, () -> {
                int[] clear = Pixels.convert(Pixels.skyless(raw, depth.asFloatBuffer()), width, height, f, true);
                return image(above == null ? clear : Pixels.over(Pixels.convert(above, w, h, f, true), clear), width / f, height / f);
            }, raw, depth, above);
            return;
        }
        if (!cutOut(s)) {
            ByteBuffer raw = Apart.read(main);
            write(s, () -> image(Pixels.convert(raw, width, height, f, false), width / f, height / f), raw);
            return;
        }
        ByteBuffer alone = Apart.draw(stage, seen, List.of(), w, h, plain(s) ? null : decor);
        if (plain(s)) {
            write(s, () -> image(Pixels.convert(alone, w, h, f, true), w / f, h / f), alone);
            return;
        }
        ByteBuffer raw = Apart.read(main);
        write(s, () -> image(Pixels.cut(Pixels.convert(raw, width, height, 1, false), Pixels.convert(alone, w, h, m, true), width, height), width, height), raw, alone);
    }

    /** Garde à quelle distance est chaque chose de cette image. @param old celle d'avant, à jeter */
    private static RenderTarget depth(RenderTarget main, RenderTarget old) {
        if (old != null) old.destroyBuffers();
        RenderTarget kept = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        kept.copyDepthFrom(main);
        main.bindWrite(true);
        return kept;
    }

    /** Jusqu'où va le dégradé de profondeur : trois fois la distance du personnage le plus loin. */
    private float depthRange() {
        var c = stage.studio.scene.camera;
        double most = 8;
        for (Figure f : stage.studio.scene.figures) if (!f.hidden) most = Math.max(most, Math.sqrt((f.x - c.x) * (f.x - c.x) + (f.y - c.y) * (f.y - c.y) + (f.z - c.z) * (f.z - c.z)));
        return (float) most * 3;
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
                veil = null;
                BufferedImage made = making.make();
                if (s.file().isEmpty()) return;
                // Un personnage hors du cadre ou en l'air : son image à part serait vide.
                if ((s.kind() == Shoot.Kind.ONE || s.kind() == Shoot.Kind.SHADOW || s.kind() == Shoot.Kind.GLOW) && Pixels.empty(pixels(made))) {
                    (s.kind() == Shoot.Kind.GLOW ? dull : empty).incrementAndGet();
                    return;
                }
                if (how.png && !ImageIO.write(made, "png", folder.resolve(s.file() + ".png").toFile())) throw new IOException("Format PNG absent");
                if (how.psd) layer(s, made);
                if (s.equals(cover)) Album.keep(Album.reduce(made, Album.WIDE, Album.TALL), stage.studio.small("photos", folder.getFileName().toString()));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Image non enregistrée : " + s.file(), e);
                error = stage.text("photostudio.error.write", s.file());
            } finally {
                for (ByteBuffer b : used) MemoryUtil.memFree(b);
                pending.decrementAndGet();
            }
        });
    }

    /** Toutes les images d'un même fichier Photoshop se suivent : dès qu'une autre commence, il est complet. */
    private void layer(Shoot s, BufferedImage image) throws IOException {
        if (sheet != null && !sheet.name.equals(s.sheet())) closeSheet(true);
        if (sheet == null) sheet = new Sheet(folder, s.sheet(), image.getWidth(), image.getHeight());
        sheet.add(s, image.getRaster().getDataBuffer() instanceof DataBufferUShort gray ? Pixels.opaque(gray.getData()) : pixels(image), veil);
    }

    private void closeSheet(boolean whole) throws IOException {
        try (Sheet done = sheet) {
            sheet = null;
            if (!whole) return;
            done.finish(stage::text);
            sheets++;
        }
    }

    private void film(Shoot s, BufferedImage image) throws IOException {
        if (clip != null && !clip.name.equals(s.file())) {
            clip.close();
            clip = null;
        }
        if (clip == null) clip = new Clip(folder, s.file(), image.getWidth(), image.getHeight(), how.clipRate, stage.studio.folder);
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

    /** Ce qui a été gardé, et où. */
    private String report() {
        List<String> all = new ArrayList<>();
        int none = empty.get();
        if (how.png) all.add(stage.text("photostudio.done.png", total - none - dull.get()));
        if (how.psd) all.add(stage.text("photostudio.done.psd", sheets));
        if (none > 0) all.add(stage.text("photostudio.done.empty", none));
        return stage.text("photostudio.done", String.join(". ", all), folder.getFileName());
    }

    private void end(String notice) {
        for (RenderTarget t : new RenderTarget[] {decor, crowd}) if (t != null) t.destroyBuffers();
        decor = crowd = null;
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
            if (sheet != null) {
                String name = sheet.name;
                try {
                    closeSheet(notice == null && error == null);
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    System.getLogger("photostudio").log(System.Logger.Level.ERROR, "Calques non enregistrés : " + name, e);
                    error = stage.text("photostudio.error.write", name);
                }
            }
            String done = made != null ? made : report();
            boolean fine = notice == null && error == null;
            mc.execute(() -> stage.finished(notice != null ? notice : error != null ? error : how.isDraft() ? "" : done, how.isDraft(), fine));
        });
        writer.shutdown();
    }
}
