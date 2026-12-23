package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SheetTest {
    private static final int W = 300, H = 40;

    @TempDir
    Path folder;

    /** Ce qu'un autre logiciel lit dans le fichier, écrit ici sans rien reprendre du code qui l'a fait. */
    private record Read(String name, boolean shown, String blend, int section, int[] box, int[] argb, int[] mask) {}

    private record File(List<Read> layers, int channels, int[] flat) {}

    private static int[] unpack(ByteBuffer in, int rows, int width) {
        int[] sizes = new int[rows], out = new int[rows * width];
        for (int y = 0; y < rows; y++) sizes[y] = in.getShort() & 0xFFFF;
        for (int y = 0; y < rows; y++) {
            int end = in.position() + sizes[y], x = 0;
            while (in.position() < end) {
                int n = in.get();
                if (n >= 0) for (int i = 0; i <= n; i++) out[y * width + x++] = in.get() & 255;
                else for (int i = 0, v = in.get() & 255; i <= -n; i++) out[y * width + x++] = v;
            }
            assertEquals(width, x, "ligne " + y);
        }
        return out;
    }

    private static String word(ByteBuffer in) {
        byte[] b = new byte[4];
        in.get(b);
        return new String(b, StandardCharsets.US_ASCII);
    }

    private static File read(Path file) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(file));
        assertEquals("8BPS", word(in));
        assertEquals(1, in.getShort());
        in.position(12);
        int channels = in.getShort(), height = in.getInt(), width = in.getInt();
        assertEquals(List.of(H, W, 8, 3), List.of(height, width, (int) in.getShort(), (int) in.getShort()));
        in.position(in.getInt() + in.position());
        in.position(in.getInt() + in.position());
        int section = in.getInt(), end = in.position() + section, info = in.getInt(), pixels = in.position() + info;
        assertEquals(0, info % 4);
        int count = in.getShort();
        assertEquals(channels == 4, count < 0);
        List<Read> heads = new ArrayList<>();
        List<int[]> sizes = new ArrayList<>();
        for (int n = 0; n < Math.abs(count); n++) {
            int top = in.getInt(), left = in.getInt(), bottom = in.getInt(), right = in.getInt();
            int[] size = new int[in.getShort()];
            for (int c = 0; c < size.length; c++) {
                assertEquals(c == 4 ? -2 : c - 1, in.getShort());
                size[c] = in.getInt();
            }
            assertEquals("8BIM", word(in));
            String blend = word(in);
            assertEquals(255, in.get() & 255);
            assertEquals(0, in.get());
            boolean shown = (in.get() & 2) == 0;
            in.get();
            int after = in.getInt() + in.position(), masked = in.getInt();
            assertEquals(size.length == 5 ? 20 : 0, masked);
            if (masked > 0) {
                // Le masque a le cadre de son calque ; il est allumé, et ne cache rien autour.
                assertEquals(List.of(top, left, bottom, right), List.of(in.getInt(), in.getInt(), in.getInt(), in.getInt()));
                assertEquals(255 << 24, in.getInt());
            }
            assertEquals(0, in.getInt());
            int old = in.get() & 255;
            in.position(in.position() + old + (-(old + 1) & 3));
            String name = null;
            int divider = 0;
            while (in.position() < after) {
                assertEquals("8BIM", word(in));
                String key = word(in);
                int next = in.getInt() + in.position();
                if (key.equals("luni")) {
                    char[] all = new char[in.getInt()];
                    for (int i = 0; i < all.length; i++) all[i] = in.getChar();
                    name = new String(all);
                } else if (key.equals("lsct")) divider = in.getInt();
                in.position(next);
            }
            assertEquals(after, in.position());
            heads.add(new Read(name, shown, blend, divider, new int[] {left, top, right, bottom}, null, null));
            sizes.add(size);
        }
        List<Read> layers = new ArrayList<>();
        for (int n = 0; n < heads.size(); n++) {
            Read r = heads.get(n);
            int w = r.box[2] - r.box[0], h = r.box[3] - r.box[1];
            int[] argb = new int[w * h], mask = null;
            for (int c = 0; c < sizes.get(n).length; c++) {
                int next = in.position() + sizes.get(n)[c], packed = in.getShort();
                if (packed == 1) {
                    int[] one = unpack(in, h, w);
                    if (c == 4) mask = one;
                    else for (int i = 0; i < one.length; i++) argb[i] |= one[i] << new int[] {24, 16, 8, 0}[c];
                }
                assertEquals(next, in.position());
            }
            layers.add(new Read(r.name, r.shown, r.blend, r.section, r.box, argb, mask));
        }
        assertTrue(pixels - in.position() < 4);
        in.position(end);
        assertEquals(1, in.getShort());
        int[] all = unpack(in, H * channels, W), flat = new int[W * H];
        for (int i = 0; i < flat.length; i++) flat[i] = (channels == 4 ? all[3 * W * H + i] : 255) << 24 | all[i] << 16 | all[W * H + i] << 8 | all[2 * W * H + i];
        assertFalse(in.hasRemaining());
        return new File(layers, channels, flat);
    }

    /** Des aplats, des suites et du bruit : tout ce que la compression traite différemment. */
    private static int[] picture(long seed, boolean cut) {
        Random r = new Random(seed);
        int[] all = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; ) {
            int run = 1 + r.nextInt(r.nextBoolean() ? 3 : 200), color = r.nextInt();
            for (int i = 0; i < run && x < W; i++, x++) {
                boolean out = cut && (x < 20 || x >= 270 || y < 5 || y > 30);
                all[y * W + x] = out ? 0 : cut ? Math.max(1, color >>> 24) << 24 | color & 0xFFFFFF : 0xFF000000 | color;
            }
        }
        return all;
    }

    private static int[] plain(int color) {
        int[] all = new int[W * H];
        java.util.Arrays.fill(all, color);
        return all;
    }

    private static int[] crop(int[] all, int[] box) {
        int[] out = new int[(box[2] - box[0]) * (box[3] - box[1])];
        for (int y = box[1], i = 0; y < box[3]; y++) for (int x = box[0]; x < box[2]; x++) out[i++] = all[y * W + x];
        return out;
    }

    private static String words(String key, Object... args) {
        return key.replace("photostudio.", "") + (args.length == 0 ? "" : List.of(args));
    }

    @Test
    void everyPixelComesBackFromTheFile() throws IOException {
        int[] back = picture(1, false), front = picture(2, true);
        Path file = folder.resolve("a.psd");
        try (Psd psd = new Psd(folder.resolve("a.tmp"), W, H)) {
            Psd.Item low = new Psd.Layer("Décor", true, Psd.Blend.NORMAL, psd.keep(back)), high = new Psd.Layer("Évoli", true, Psd.Blend.NORMAL, psd.keep(front));
            psd.write(file, List.of(low, new Psd.Folder("Persos", true, List.of(high)), new Psd.Layer("Vide", false, Psd.Blend.LIGHTEN, psd.keep(plain(0)))));
        }
        assertFalse(Files.exists(folder.resolve("a.tmp")));
        File read = read(file);
        assertEquals(3, read.channels);
        assertEquals(List.of("Décor", "</Layer group>", "Évoli", "Persos", "Vide"), read.layers.stream().map(Read::name).toList());
        assertEquals(List.of(0, 3, 0, 2, 0), read.layers.stream().map(Read::section).toList());
        assertEquals(List.of("norm", "norm", "norm", "pass", "lite"), read.layers.stream().map(Read::blend).toList());
        assertEquals(List.of(true, true, true, true, false), read.layers.stream().map(Read::shown).toList());
        assertArrayEquals(new int[] {0, 0, W, H}, read.layers.getFirst().box);
        assertArrayEquals(back, read.layers.getFirst().argb);
        assertArrayEquals(new int[] {20, 5, 270, 31}, read.layers.get(2).box);
        assertArrayEquals(crop(front, read.layers.get(2).box), read.layers.get(2).argb);
        for (int i = 0; i < back.length; i++) for (int c = 0; c < 24; c += 8) {
            float a = (front[i] >>> 24) / 255f;
            assertEquals((front[i] >> c & 255) * a + (back[i] >> c & 255) * (1 - a), read.flat[i] >> c & 255, 1.01, "pixel " + i);
        }
    }

    @Test
    void theFlatPictureFollowsTheEyesAndTheBlending() throws IOException {
        Path file = folder.resolve("b.psd");
        try (Psd psd = new Psd(folder.resolve("b.tmp"), W, H)) {
            Psd.Image red = psd.keep(plain(0xFFC04020)), blue = psd.keep(plain(0xFF2050F0)), veil = psd.keep(plain(0x80FFFFFF));
            psd.write(file, List.of(new Psd.Layer("a", true, Psd.Blend.NORMAL, red), new Psd.Layer("b", true, Psd.Blend.LIGHTEN, blue),
                    new Psd.Folder("éteint", false, List.of(new Psd.Layer("c", true, Psd.Blend.NORMAL, veil)))));
            assertEquals(0xFFC050F0, read(file).flat[77]);
            // Une lueur s'ajoute, jusqu'au blanc. Sans rien dessous, on la voit telle quelle.
            psd.write(file, List.of(new Psd.Layer("a", true, Psd.Blend.NORMAL, red), new Psd.Layer("b", true, Psd.Blend.ADD, blue)));
            assertEquals(0xFFE090FF, read(file).flat[77]);
            assertEquals("lddg", read(file).layers.getLast().blend);
            psd.write(file, List.of(new Psd.Layer("b", true, Psd.Blend.ADD, blue)));
            assertEquals(0xFF2050F0, read(file).flat[77]);
            // Sans décor, le document reste transparent, et l'image à plat est sur fond blanc.
            psd.write(file, List.of(new Psd.Layer("c", true, Psd.Blend.NORMAL, psd.keep(plain(0x80000000)))));
            File clear = read(file);
            assertEquals(4, clear.channels);
            assertEquals(0x807F7F7F, clear.flat[77]);
        }
    }

    @Test
    void aMaskHidesWithoutErasing() throws IOException {
        int[] fire = picture(3, true), part = new int[W * H];
        // Un personnage passe devant la moitié droite, et une partie des flammes se voit au travers au milieu.
        for (int i = 0; i < part.length; i++) part[i] = i % W < 140 ? fire[i] : i % W < 160 ? (fire[i] >>> 25) << 24 : 0;
        Path file = folder.resolve("m.psd");
        try (Psd psd = new Psd(folder.resolve("m.tmp"), W, H)) {
            Psd.Image image = psd.keep(fire);
            psd.write(file, List.of(new Psd.Layer("a", true, Psd.Blend.NORMAL, psd.keep(plain(0xFF000000))), new Psd.Layer("b", true, Psd.Blend.NORMAL, image, psd.mask(Pixels.veil(part, fire), image))));
        }
        File read = read(file);
        Read layer = read.layers.getLast();
        assertArrayEquals(crop(fire, layer.box), layer.argb);
        assertEquals(255, layer.mask[0]);
        assertEquals(0, layer.mask[layer.box[2] - layer.box[0] - 1]);
        for (int i = 0; i < fire.length; i++) for (int c = 0; c < 24; c += 8) assertEquals((fire[i] >> c & 255) * (part[i] >>> 24) / 255f, read.flat[i] >> c & 255, 1.01, "pixel " + i);
    }

    private static PhotoScene scene() {
        PhotoScene s = new PhotoScene();
        for (String who : List.of("pokemon:pikachu", "pokemon:eevee")) s.add(new Figure()).role = who;
        s.figures.get(0).z = 5;
        s.figures.get(1).z = 20;
        return s;
    }

    private File shoot(PhotoSettings o, PhotoScene s) throws IOException {
        return shoot(o, s, PhotoSettings.PLAIN);
    }

    private File shoot(PhotoSettings o, PhotoScene s, String look) throws IOException {
        List<Shoot> plan = Shoot.plan(o, s, List.of(look), Figure::subject);
        assertEquals(1, plan.stream().map(Shoot::sheet).distinct().count());
        try (Sheet sheet = new Sheet(folder, plan.getFirst().sheet(), W, H)) {
            for (int i = 0; i < plan.size(); i++) sheet.add(plan.get(i), picture(i, plan.get(i).kind() != Shoot.Kind.EMPTY), null);
            sheet.finish(SheetTest::words);
        }
        return read(folder.resolve(plan.getFirst().sheet() + ".psd"));
    }

    private static List<String> lines(File f) {
        return f.layers.stream().filter(l -> l.section != 3).map(l -> (l.shown ? "" : "(") + l.name + (l.shown ? "" : ")")).toList();
    }

    @Test
    void theVisibleLayersMakeThePhotoAgain() throws IOException {
        PhotoSettings o = new PhotoSettings();
        o.depth = o.skyless = o.shadow = true;
        // Le plus loin est dessous, et rien n'est visible deux fois.
        assertEquals(List.of("(image.depth)", "(image.skyless)", "image.empty", "(image.shadow)", "layer.shadow[eevee]", "layer.shadow[pikachu]", "eevee", "pikachu", "(image.group)", "(image.whole)"), lines(shoot(o, scene())));
        PhotoScene one = scene();
        one.figures.removeLast();
        assertEquals(List.of("(image.depth)", "(image.skyless)", "image.empty", "image.shadow", "pikachu", "(image.whole)"), lines(shoot(o, one)));
        o = new PhotoSettings();
        o.empty = o.group = o.each = false;
        assertEquals(List.of("image.whole"), lines(shoot(o, one)));
    }

    @Test
    void theGlowOfAttacksLightsEverythingBelow() throws IOException {
        PhotoSettings o = new PhotoSettings();
        PhotoScene s = scene();
        s.add(new Figure()).role = "attack:flamethrower";
        File f = shoot(o, s, "a.zip");
        assertEquals(List.of("image.empty", "eevee", "pikachu", "flamethrower", "(image.group)", "image.glow", "(image.whole)"), lines(f));
        assertEquals("lddg", f.layers.stream().filter(l -> l.name.equals("image.glow")).findFirst().orElseThrow().blend);
        // Une lampe de plus éclaircit, mais chacune garde sa lueur.
        o.whole = o.group = false;
        o.lights = EnumSet.of(Sunlight.Side.BEHIND, Sunlight.Side.FRONT);
        assertEquals(List.of("norm", "lite", "pass", "norm", "lite", "pass", "norm", "lite", "pass", "norm", "lite", "pass", "lddg", "lddg", "pass"), shoot(o, s, "a.zip").layers.stream().filter(l -> l.section != 3).map(Read::blend).toList());
        // Sans shader rien ne brille, et sans personnage à part il n'y a rien à compléter.
        assertFalse(lines(shoot(o, s)).contains("image.glow"));
        o.each = false;
        assertFalse(lines(shoot(o, s, "a.zip")).contains("image.glow"));
        o.each = true;
        o.glow = false;
        assertFalse(lines(shoot(o, s, "a.zip")).contains("image.glow"));
    }

    @Test
    void eachLightIsALayerToSwitchOn() throws IOException {
        PhotoSettings o = new PhotoSettings();
        o.whole = o.group = false;
        o.shadow = true;
        o.lights = EnumSet.of(Sunlight.Side.BEHIND, Sunlight.Side.FRONT);
        PhotoScene s = scene();
        s.figures.removeLast();
        File f = shoot(o, s);
        String front = "layer.light[sun.side.3]", back = "(layer.light[sun.side.0])";
        assertEquals(List.of(front, back, "image.empty", front, back, "image.shadow", front, back, "pikachu"), lines(f));
        // Une seconde lumière éclaircit ; une seconde ombre assombrit.
        assertEquals(List.of("lite", "norm", "lite"), f.layers.stream().filter(l -> !l.shown).map(Read::blend).toList());
    }

    @Test
    void lightsAreOneMoreWayToRepeatThePhoto() {
        PhotoSettings o = new PhotoSettings();
        o.empty = o.each = false;
        o.depth = true;
        o.lights = EnumSet.of(Sunlight.Side.BEHIND, Sunlight.Side.LEFT);
        o.hours = "12h 18h";
        List<Shoot> all = Shoot.plan(o, scene(), List.of("a.zip", PhotoSettings.PLAIN), Figure::subject);
        assertEquals(List.of("sans-shader_12h00_lumiere-gauche_1-tout", "profondeur_12h00", "sans-shader_12h00_lumiere-gauche_3-sujet", "sans-shader_12h00_lumiere-derriere_1-tout", "sans-shader_12h00_lumiere-derriere_3-sujet"),
                all.stream().map(Shoot::file).limit(5).toList());
        assertEquals(List.of("sans-shader_12h00_calques", "sans-shader_18h00_calques", "a_12h00_calques", "a_18h00_calques"), all.stream().map(Shoot::sheet).distinct().toList());
        // Une seule lumière cochée remplace celle de la scène, sans rien ajouter au nom.
        o.lights = EnumSet.of(Sunlight.Side.LEFT);
        o.hours = "";
        Shoot first = Shoot.plan(o, scene(), List.of(PhotoSettings.PLAIN), Figure::subject).getFirst();
        assertEquals("sans-shader_1-tout", first.file());
        assertEquals(Sunlight.Side.LEFT, first.batch().light());
    }

    @Test
    void anEmptySceneIsAPhotoOfTheSky() {
        assertEquals(List.of("sans-shader_2-decor"), Shoot.plan(new PhotoSettings(), new PhotoScene(), List.of(PhotoSettings.PLAIN), Figure::subject).stream().map(Shoot::file).toList());
        PhotoScene s = new PhotoScene();
        s.camera.x = 12;
        assertTrue(s.blank());
        s.hour = 12100;
        assertFalse(s.blank());
        assertFalse(PhotoScene.fromJson(s.toJson()).blank());
    }

    @Test
    void settingsKeepTheLights() {
        PhotoSettings o = new PhotoSettings();
        o.lights = EnumSet.of(Sunlight.Side.RIGHT, Sunlight.Side.FRONT);
        o.png = o.psd = false;
        Path file = folder.resolve("reglages.json");
        o.save(file);
        PhotoSettings back = PhotoSettings.load(file);
        assertEquals(o.lights, back.lights);
        // Ne rien garder du tout n'a pas de sens.
        assertTrue(back.png);
    }
}
