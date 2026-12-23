package io.github.yanney.photostudio.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.yanney.photostudio.model.Album;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Les images de l'album. Elles sont lues à côté du jeu, une petite et une grande à la fois : à chaque image, celles qui sont
 * à l'écran se redemandent, et la première qui manque passe. Rien n'attend pour ce qu'on ne regarde plus.
 */
final class Gallery {
    /** Ce que la carte graphique garde en même temps, en pixels. Au-delà, ce qui n'a pas été montré depuis longtemps s'en va. */
    private static final long MOST = 16_000_000;
    /** Une petite image, telle qu'elle est montrée dans le menu. */
    private static final int WIDE = 480;

    /** @param id {@code null} pour une image illisible @param clear on voit au travers : elle se pose sur un damier, comme dans Photoshop */
    record Seen(ResourceLocation id, int width, int height, boolean clear) {}

    private record Made(NativeImage image, boolean clear) {}

    private final Minecraft mc = Minecraft.getInstance();
    private static final Seen NONE = new Seen(null, 0, 0, false);
    /** Dans l'ordre où elles ont été montrées. */
    private final Map<String, Seen> seen = new LinkedHashMap<>(16, .75f, true);
    private boolean busySmall, busyLarge;
    private int count, age;

    /**
     * @param wide la largeur du cadre en pixels de l'écran, puis sa hauteur
     * @return {@code null} tant qu'elle n'est pas lue
     */
    Seen get(Path small, Path from, int wide, int tall) {
        String key = small != null ? small.toString() : from + "@" + wide + "x" + tall;
        Seen known = seen.get(key);
        if (known != null) return known;
        if (small != null ? busySmall : busyLarge) return null;
        busy(small != null, true);
        int now = age;
        CompletableFuture.supplyAsync(() -> {
            try {
                BufferedImage read = small == null ? Album.read(from, wide, tall) : Album.small(small, from);
                return read == null ? null : image(small == null ? read : Album.reduce(read, WIDE, WIDE));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Image illisible : " + key, e);
                return null;
            }
        }).thenAcceptAsync(made -> {
            busy(small != null, false);
            // Le studio s'est fermé entre-temps, ou l'image a changé.
            if (now == age) keep(key, made);
            else if (made != null) made.image.close();
        }, mc);
        return null;
    }

    private void busy(boolean small, boolean on) {
        if (small) busySmall = on;
        else busyLarge = on;
    }

    private static Made image(BufferedImage read) {
        int w = read.getWidth(), h = read.getHeight();
        int[] argb = read.getRGB(0, 0, w, h, null, 0, w);
        NativeImage image = new NativeImage(w, h, false);
        boolean clear = false;
        for (int i = 0; i < argb.length; i++) {
            int c = argb[i];
            clear |= c >>> 24 < 250;
            image.setPixelRGBA(i % w, i / w, c & 0xFF00FF00 | c >> 16 & 255 | (c & 255) << 16);
        }
        return new Made(image, clear);
    }

    private void keep(String key, Made made) {
        if (made == null) {
            seen.put(key, NONE);
            return;
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("photostudio", "album/" + count++);
        DynamicTexture texture = new DynamicTexture(made.image);
        texture.setFilter(true, false);
        mc.getTextureManager().register(id, texture);
        seen.put(key, new Seen(id, made.image.getWidth(), made.image.getHeight(), made.clear));
        long total = 0;
        for (Seen s : seen.values()) total += (long) s.width * s.height;
        for (Iterator<Seen> all = seen.values().iterator(); total > MOST && all.hasNext(); ) {
            Seen old = all.next();
            if (old == NONE) continue;
            total -= (long) old.width * old.height;
            mc.getTextureManager().release(old.id);
            all.remove();
        }
    }

    /** Ce fichier vient de changer. */
    void forget(Path small) {
        Seen old = seen.remove(small.toString());
        if (old != null && old != NONE) mc.getTextureManager().release(old.id);
    }

    void clear() {
        age++;
        for (Seen s : seen.values()) if (s != NONE) mc.getTextureManager().release(s.id);
        seen.clear();
    }
}
