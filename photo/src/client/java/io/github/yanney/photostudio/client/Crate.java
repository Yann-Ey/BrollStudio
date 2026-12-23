package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.model.Bench;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Mosaic;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Emballe la scène pour Blockbench : personnages dans leur pose, décor autour, lampes et cadrages. */
final class Crate {
    /** Au-delà, une image est un assemblage du jeu : on n'en garde que les morceaux utiles. */
    private static final int BIG = 512;
    /** Une image teinte de plus de couleurs que ça est découpée elle aussi. */
    private static final int MOST_TINTS = 4;
    private static final int MOST_LAMPS = 8;
    /** Deux torches côte à côte ne font qu'une lampe. */
    private static final float LAMP_GAP = 3;
    /** À 1, Lightflow donne une image bien plus terne que le jeu. */
    private static final float SUN = 2.2f, MOON = .8f;
    private static final int WARM = 0xFFC48A, SOUL = 0x7FE3FF, RED = 0xFF5A3C, PURPLE = 0xC79BFF;

    /** Ce que contient une image de la carte graphique. */
    private record Picture(int width, int height, ByteBuffer pixels) {
        int at(int x, int y) {
            int c = pixels.getInt((y * width + x) * 4);
            // Lu dans l'ordre rouge, vert, bleu, transparence.
            return c & 0xFF00FF00 | c >> 16 & 255 | (c & 255) << 16;
        }
    }

    private record Group(String name, Recorder recorded, boolean world) {}

    private final Minecraft mc = Minecraft.getInstance();
    private final Stage stage;
    private final List<Group> groups = new ArrayList<>();
    private final Map<ResourceLocation, Picture> pictures = new HashMap<>();
    private final double cx, cy, cz;

    private Crate(Stage stage) {
        this.stage = stage;
        double x = 0, y = Double.MAX_VALUE, z = 0;
        List<Figure> seen = stage.studio.scene.figures.stream().filter(f -> !f.hidden).toList();
        for (Figure f : seen) {
            x += f.x / seen.size();
            y = Math.min(y, f.y);
            z += f.z / seen.size();
        }
        PhotoScene.Shot c = stage.studio.scene.camera;
        cx = Math.floor(seen.isEmpty() ? c.x : x) + .5;
        cy = Math.floor(seen.isEmpty() ? c.y - 1.6 : y);
        cz = Math.floor(seen.isEmpty() ? c.z : z) + .5;
    }

    /** À appeler entre deux images du jeu. @param done reçoit une erreur, ou {@code null} */
    static void pack(Stage stage, Path file, String name, java.util.function.Consumer<Exception> done) {
        Crate crate = new Crate(stage);
        Bench bench;
        try {
            crate.figures();
            crate.world(stage.studio.settings.benchRadius);
            bench = crate.bench();
            crate.readPictures();
        } catch (RuntimeException | OutOfMemoryError e) {
            crate.free();
            done.accept(new IOException(e));
            return;
        }
        Thread t = new Thread(() -> {
            Exception wrong = null;
            try {
                crate.fill(bench);
                Files.createDirectories(file.getParent());
                Path making = file.resolveSibling(file.getFileName() + ".tmp");
                try (var to = Files.newBufferedWriter(making)) {
                    bench.write(to, name);
                }
                Files.move(making, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                wrong = new IOException(e);
            } finally {
                crate.free();
            }
            Exception result = wrong;
            Minecraft.getInstance().execute(() -> done.accept(result));
        }, "Studio photo vers Blockbench");
        t.setDaemon(true);
        t.start();
    }

    // Relever

    private void figures() {
        var dispatcher = mc.getEntityRenderDispatcher();
        stage.aside = true;
        dispatcher.setRenderShadow(false);
        try {
            Set<String> names = new LinkedHashSet<>();
            for (Figure f : stage.studio.scene.figures) {
                Entity e = stage.cast.entity(f);
                if (e == null || f.hidden || f.isAttack()) continue;
                Recorder r = new Recorder();
                try {
                    dispatcher.render(e, f.x - cx, f.y - cy, f.z - cz, f.yaw, 1, new PoseStack(), r, LightTexture.FULL_BRIGHT);
                } catch (RuntimeException ex) {
                    System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Personnage laissé de côté : " + f.role, ex);
                    continue;
                }
                String base = stage.studio.name(f), n = base;
                for (int i = 2; !names.add(n); i++) n = base + " " + i;
                groups.add(new Group(n, r, false));
            }
        } finally {
            stage.aside = false;
            dispatcher.setRenderShadow(true);
        }
    }

    private void world(int radius) {
        if (radius <= 0) return;
        BlockPos c = BlockPos.containing(cx, cy, cz);
        int down = Math.max(3, radius / 2);
        BoundingBox box = new BoundingBox(c.getX() - radius, c.getY() - down, c.getZ() - radius, c.getX() + radius, c.getY() + radius + 4, c.getZ() + radius);
        Cutting cut = new Cutting(mc.level, box);
        Recorder r = new Recorder();
        PoseStack pose = new PoseStack();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            var s = mc.level.getBlockState(p);
            if (s.isAir()) continue;
            pose.pushPose();
            pose.translate(p.getX() - cx, p.getY() - cy, p.getZ() - cz);
            r.block(s, p.immutable(), cut, pose, true);
            if (s.hasBlockEntity()) entity(mc.level.getBlockEntity(p), pose, r);
            pose.popPose();
        }
        groups.add(new Group(stage.text("photostudio.bench.world"), r, true));
    }

    private <E extends BlockEntity> void entity(E e, PoseStack pose, Recorder r) {
        var renderer = e == null ? null : mc.getBlockEntityRenderDispatcher().getRenderer(e);
        if (renderer == null) return;
        pose.pushPose();
        try {
            renderer.render(e, 0, pose, r, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException ex) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Bloc laissé de côté : " + e.getBlockState(), ex);
        }
        pose.popPose();
    }

    private Bench bench() {
        var o = stage.studio.settings;
        Bench b = new Bench(cx, cy, cz, o.width(), o.height());
        PhotoScene s = stage.studio.scene;
        b.eye(stage.text("photostudio.bench.photo"), s.camera);
        for (int i = 0; i < s.shots.size(); i++) b.eye(s.shots.get(i).name.isEmpty() ? stage.text("photostudio.shot", i + 1) : s.shots.get(i).name, s.shots.get(i));
        sky(b, s);
        List<Recorder.Light> kept = new ArrayList<>();
        groups.stream().flatMap(g -> g.recorded.lights.stream()).sorted(Comparator.comparingDouble(l -> l.at().lengthSquared())).forEach(l -> {
            if (kept.size() < MOST_LAMPS && kept.stream().noneMatch(k -> k.at().distance(l.at()) < LAMP_GAP)) kept.add(l);
        });
        for (Recorder.Light l : kept) {
            String block = BuiltInRegistries.BLOCK.getKey(l.state().getBlock()).getPath();
            int color = block.contains("soul") || block.contains("beacon") || block.contains("sea_lantern") ? SOUL : block.contains("redstone") ? RED : block.contains("portal") || block.contains("amethyst") || block.contains("crying") ? PURPLE : WARM;
            int level = l.state().getLightEmission();
            b.lamp(l.state().getBlock().getName().getString(), l.at().x + cx, l.at().y + cy, l.at().z + cz, color, level / 15f, level);
        }
        return b;
    }

    /** Le soleil de la scène, ou la lune quand il est couché. */
    private void sky(Bench b, PhotoScene s) {
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasFixedTime()) {
            b.sun(stage.text("photostudio.bench.light"), .4f, .8f, .45f, 0xFFFFFF, 1.8f);
            return;
        }
        float angle = mc.level.dimensionType().timeOfDay(s.time(mc.level.getDayTime())) * (float) Math.PI * 2;
        double turn = Math.toRadians(Hooks.sunTurn());
        float side = -(float) Math.sin(angle), up = (float) Math.cos(angle);
        boolean day = up > -.05f;
        if (!day) {
            side = -side;
            up = -up;
        }
        // À midi pile, une lumière un peu de côté garde du relief sur les visages.
        float height = Math.max(.12f, up), lean = .25f;
        double x = side * Math.cos(turn) + lean * Math.sin(turn), z = lean * Math.cos(turn) - side * Math.sin(turn);
        float length = (float) Math.sqrt(x * x + z * z + height * height);
        int color = !day ? 0x9DB8FF : up > .45f ? 0xFFF6E6 : up > .2f ? 0xFFE0B0 : 0xFFB878;
        b.sun(stage.text(day ? "photostudio.bench.sun" : "photostudio.bench.moon"), (float) x / length, height / length, (float) z / length, color, day ? SUN : MOON);
    }

    private void readPictures() {
        Set<ResourceLocation> wanted = new LinkedHashSet<>();
        for (Group g : groups) for (Recorder.Layer l : g.recorded.layers.keySet()) wanted.add(l.paint().texture());
        for (ResourceLocation id : wanted) pictures.put(id, read(id));
    }

    private Picture read(ResourceLocation id) {
        RenderSystem.bindTexture(mc.getTextureManager().getTexture(id).getId());
        int w = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_WIDTH), h = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_HEIGHT);
        if (w <= 0 || h <= 0) return null;
        ByteBuffer to = MemoryUtil.memAlloc(w * h * 4);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glPixelStorei(GL12C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL12C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glGetTexImage(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, to);
        return new Picture(w, h, to);
    }

    private void free() {
        pictures.values().forEach(p -> {
            if (p != null) MemoryUtil.memFree(p.pixels);
        });
        pictures.clear();
    }

    // Ranger

    /** Un Pokémon dessine tout son corps une fois par image d'effet, presque partout transparente : ces faces ne servent à rien. */
    private void lighten() {
        for (Group g : groups) {
            g.recorded.layers.forEach((l, faces) -> {
                Picture p = pictures.get(l.paint().texture());
                Map<Mosaic.Piece, Boolean> known = new HashMap<>();
                if (p != null) faces.removeIf(f -> known.computeIfAbsent(piece(f, p), k -> clear(k, p)));
            });
            g.recorded.layers.values().removeIf(List::isEmpty);
        }
    }

    private static boolean clear(Mosaic.Piece k, Picture p) {
        for (int y = k.y(); y < k.y() + k.h(); y++) for (int x = k.x(); x < k.x() + k.w(); x++) if (p.at(x, y) >>> 24 > 2) return false;
        return true;
    }

    private void fill(Bench b) throws IOException {
        lighten();
        Map<Recorder.Paint, Set<Integer>> tints = new LinkedHashMap<>();
        for (Group g : groups) g.recorded.layers.forEach((l, faces) -> {
            Set<Integer> t = tints.computeIfAbsent(l.paint(), k -> new LinkedHashSet<>());
            for (Recorder.Face f : faces) t.add(f.tint());
        });
        Map<Recorder.Paint, Mosaic> mosaics = new HashMap<>();
        Map<Recorder.Paint, Map<Integer, Integer>> skins = new HashMap<>();
        for (var e : tints.entrySet()) {
            Recorder.Paint paint = e.getKey();
            Picture p = pictures.get(paint.texture());
            if (p == null) continue;
            Map<Integer, Integer> made = new HashMap<>();
            skins.put(paint, made);
            String name = paint.texture().getPath().replaceFirst(".*/", "").replaceFirst("\\.png$", "");
            if (p.width <= BIG && p.height <= BIG && e.getValue().size() <= MOST_TINTS) {
                for (int tint : e.getValue()) {
                    int[] all = new int[p.width * p.height];
                    for (int i = 0; i < all.length; i++) all[i] = Mosaic.tinted(p.at(i % p.width, i / p.width), tint);
                    made.put(tint, b.skin(skin(name, p.width, p.height, all, paint)));
                }
                continue;
            }
            Set<Mosaic.Piece> pieces = new LinkedHashSet<>();
            for (Group g : groups) g.recorded.layers.forEach((l, faces) -> {
                if (l.paint().equals(paint)) for (Recorder.Face f : faces) pieces.add(piece(f, p));
            });
            Mosaic m = new Mosaic(pieces, p::at);
            mosaics.put(paint, m);
            made.put(0, b.skin(skin(name, m.width, m.height, m.pixels, paint)));
        }
        for (Group g : groups) {
            Map<String, Integer> seen = new HashMap<>();
            g.recorded.layers.forEach((l, faces) -> {
                Picture p = pictures.get(l.paint().texture());
                if (p == null) return;
                Mosaic m = mosaics.get(l.paint());
                Map<Integer, List<Bench.Corner[]>> bySkin = new LinkedHashMap<>();
                for (Recorder.Face f : faces) bySkin.computeIfAbsent(m == null ? f.tint() : 0, k -> new ArrayList<>()).add(m == null ? f.corners() : moved(f, p, m));
                String name = l.name().isEmpty() ? l.paint().texture().getPath().replaceFirst(".*/", "").replaceFirst("\\.png$", "") : l.name();
                bySkin.forEach((tint, list) -> b.mesh(g.name, name, skins.get(l.paint()).get(tint), Bench.settle(list, seen, g.world || m != null)));
            });
        }
    }

    private static Mosaic.Piece piece(Recorder.Face f, Picture p) {
        float u0 = 1, v0 = 1, u1 = 0, v1 = 0;
        for (Bench.Corner c : f.corners()) {
            u0 = Math.min(u0, c.u());
            v0 = Math.min(v0, c.v());
            u1 = Math.max(u1, c.u());
            v1 = Math.max(v1, c.v());
        }
        int x = Math.clamp((int) Math.floor(u0 * p.width + .02), 0, p.width - 1), y = Math.clamp((int) Math.floor(v0 * p.height + .02), 0, p.height - 1);
        int w = Math.clamp((int) Math.ceil(u1 * p.width - .02) - x, 1, p.width - x), h = Math.clamp((int) Math.ceil(v1 * p.height - .02) - y, 1, p.height - y);
        return new Mosaic.Piece(x, y, w, h, f.tint());
    }

    private static Bench.Corner[] moved(Recorder.Face f, Picture p, Mosaic m) {
        Mosaic.Piece from = piece(f, p);
        int[] at = m.place(from);
        Bench.Corner[] out = f.corners().clone();
        for (int i = 0; i < out.length; i++) {
            Bench.Corner c = out[i];
            out[i] = new Bench.Corner(c.x(), c.y(), c.z(), (at[0] + Math.clamp(c.u() * p.width - from.x(), 0f, from.w())) / m.width, (at[1] + Math.clamp(c.v() * p.height - from.y(), 0f, from.h())) / m.height);
        }
        return out;
    }

    private static Bench.Skin skin(String name, int w, int h, int[] pixels, Recorder.Paint paint) throws IOException {
        // Pour une image qui brille, Blockbench lit la transparence à l'envers : presque transparent veut dire très lumineux.
        if (paint.glow()) for (int i = 0; i < pixels.length; i++) pixels[i] = pixels[i] >>> 24 < 26 ? 0 : pixels[i] & 0xFFFFFF | 4 << 24;
        else for (int i = 0; i < pixels.length; i++) pixels[i] = Mosaic.settled(pixels[i], paint.sheer());
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, w, h, pixels, 0, w);
        ByteArrayOutputStream to = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", to)) throw new IOException("Format PNG absent");
        return new Bench.Skin(name, w, h, to.toByteArray(), paint.glow());
    }
}
