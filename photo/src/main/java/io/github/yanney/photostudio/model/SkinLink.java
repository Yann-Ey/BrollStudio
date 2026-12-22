package io.github.yanney.photostudio.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Comprend ce qu'on colle pour prendre un skin : un pseudo, l'image elle-même, ou la page d'un site de skins. */
public final class SkinLink {
    /** Un skin pèse quelques kilo-octets ; une page web, un peu plus. */
    public static final int HEAVIEST = 2_000_000;
    private static final Pattern NAMEMC = Pattern.compile("https://(?:[a-z]+\\.)?namemc\\.com/skin/([0-9a-f]+).*");
    private static final Pattern SKINDEX = Pattern.compile("https://(?:www\\.)?minecraftskins\\.com/skin/(\\d+).*");
    private static final Pattern MOJANG = Pattern.compile("https?://textures\\.minecraft\\.net/texture/([0-9a-f]{32,64})");
    /** Bras et jambes d'un ancien skin, à recopier en miroir : départ, décalage et taille, comme le fait le jeu. */
    private static final int[][] OLD = {{4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
            {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}};

    private SkinLink() {}

    public static boolean isPseudo(String typed) {
        return typed.trim().matches("[A-Za-z0-9_]{1,16}");
    }

    /** @return l'adresse à télécharger, ou {@code null} si ce n'en est pas une */
    public static String address(String typed) {
        String s = typed.trim();
        if (s.matches("(www\\.|s\\.)?[a-z0-9-]+\\.[a-z]{2,}/\\S+")) s = "https://" + s;
        s = s.replaceFirst("^http://", "https://");
        if (!s.matches("https://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}/\\S+")) return null;
        Matcher m = NAMEMC.matcher(s);
        if (m.matches()) return "https://s.namemc.com/i/" + m.group(1) + ".png";
        m = SKINDEX.matcher(s);
        return m.matches() ? "https://www.minecraftskins.com/skin/download/" + m.group(1) : s;
    }

    /** Le skin cité dans une page web. @return {@code null} s'il n'y en a pas */
    public static String inside(String page) {
        Matcher m = MOJANG.matcher(page.replace("\\/", "/"));
        return m.find() ? "https://textures.minecraft.net/texture/" + m.group(1) : null;
    }

    /** Un nom de fichier court et lisible. */
    public static String name(String typed) {
        if (isPseudo(typed)) return typed.trim();
        String s = typed.trim().replaceFirst("[?#].*", "").replaceFirst("/+$", "");
        s = s.substring(s.lastIndexOf('/') + 1).replaceFirst("(?i)\\.png$", "").replaceAll("[^A-Za-z0-9_-]", "");
        return s.isEmpty() ? "skin" : s.substring(0, Math.min(20, s.length()));
    }

    public static boolean isPng(byte[] data) {
        return data.length > 24 && (data[0] & 255) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
    }

    /** @return le même skin en 64x64 : un ancien skin n'a qu'un bras et une jambe */
    public static byte[] ready(byte[] png) throws IOException {
        // La taille est écrite au début : on la lit avant d'ouvrir une image peut-être énorme.
        int w = isPng(png) ? size(png, 16) : 0, h = isPng(png) ? size(png, 20) : 0;
        if (w != 64 || h != 64 && h != 32) throw new IOException("Un skin doit faire 64x64");
        BufferedImage in = ImageIO.read(new ByteArrayInputStream(png));
        if (in == null) throw new IOException("Image illisible");
        if (h == 64) return png;
        BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) out.setRGB(x, y, in.getRGB(x, y));
        for (int[] r : OLD) for (int y = 0; y < r[5]; y++) for (int x = 0; x < r[4]; x++) {
            out.setRGB(r[0] + r[2] + r[4] - 1 - x, r[1] + r[3] + y, in.getRGB(r[0] + x, r[1] + y));
        }
        clearHat(out);
        ByteArrayOutputStream made = new ByteArrayOutputStream();
        ImageIO.write(out, "png", made);
        return made.toByteArray();
    }

    /** Les plus vieux skins ont un fond plein là où il n'y avait pas encore de chapeau : le jeu l'efface, sinon il cache la tête. */
    private static void clearHat(BufferedImage skin) {
        for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) if (skin.getRGB(x, y) >>> 24 < 128) return;
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) skin.setRGB(x, y, 0);
    }

    private static int size(byte[] png, int at) {
        return (png[at] & 255) << 24 | (png[at + 1] & 255) << 16 | (png[at + 2] & 255) << 8 | png[at + 3] & 255;
    }
}
