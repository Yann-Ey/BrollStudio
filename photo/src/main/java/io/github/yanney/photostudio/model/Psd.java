package io.github.yanney.photostudio.model;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Un fichier Photoshop, écrit d'après la description publique du format : des calques, rangés en dossiers ou non,
 * puis une image à plat pour les logiciels qui ne lisent qu'elle.
 */
public final class Psd implements AutoCloseable {
    /** Comment un calque se mélange à ceux du dessous. */
    public enum Blend {
        NORMAL("norm"),
        /** « Éclaircir » : chaque couleur garde la plus claire des deux, comme si on allumait une lampe de plus. */
        LIGHTEN("lite"),
        /** « Densité linéaire - (Ajout) » : sa lumière s'ajoute à ce qu'il y a dessous. */
        ADD("lddg");

        private final String key;

        Blend(String key) {
            this.key = key;
        }
    }

    /**
     * Une image déjà compressée.
     * @param at    sa place dans le fichier provisoire
     * @param sizes le poids de son opacité, puis de son rouge, de son vert et de son bleu ; pour un masque, le sien seulement
     */
    public record Image(int left, int top, int right, int bottom, long at, int[] sizes) {
        private int weight() {
            int all = 0;
            for (int s : sizes) all += s;
            return all;
        }
    }

    /** Une ligne dans la liste des calques. */
    public sealed interface Item permits Layer, Folder {}

    /** @param mask ce qui en est caché sans être effacé, ou {@code null} */
    public record Layer(String name, boolean shown, Blend blend, Image image, Image mask) implements Item {
        public Layer(String name, boolean shown, Blend blend, Image image) {
            this(name, shown, blend, image, null);
        }
    }

    /** @param items du bas vers le haut */
    public record Folder(String name, boolean shown, List<Item> items) implements Item {}

    /** Ce que le format appelle un calque : il s'en sert aussi pour marquer le début et la fin d'un dossier. */
    private record Entry(String name, boolean shown, String blend, int section, Image image, Image mask) {
        private int weight() {
            return image.weight() + (mask == null ? 0 : mask.weight());
        }
    }

    private static final int CLOSED = 2, END = 3;
    private static final int[] SHIFTS = {24, 16, 8, 0};
    /** Un calque sans pixels : quatre couleurs « non compressées » et vides. */
    private static final Image NOTHING = new Image(0, 0, 0, 0, 0, new int[] {2, 2, 2, 2});
    /** Photoshop refuse un fichier plus lourd dans ce format. */
    private static final long MOST = 2_000_000_000L;

    private final int width, height;
    /** Le format annonce le poids de chaque calque avant leurs pixels : ils attendent ici, et pas en mémoire. */
    private final FileChannel temp;

    public Psd(Path temp, int width, int height) throws IOException {
        this.width = width;
        this.height = height;
        this.temp = FileChannel.open(temp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
        put(this.temp, ByteBuffer.allocate(NOTHING.weight()));
    }

    @Override
    public void close() throws IOException {
        temp.close();
    }

    /** Met de côté une image ARGB de la taille du document. Seul le rectangle où il y a quelque chose est gardé. */
    public Image keep(int[] argb) throws IOException {
        int left = width, top = height, right = 0, bottom = 0;
        for (int y = 0, i = 0; y < height; y++) for (int x = 0; x < width; x++, i++) {
            if (argb[i] >>> 24 == 0) continue;
            left = Math.min(left, x);
            right = Math.max(right, x + 1);
            top = Math.min(top, y);
            bottom = y + 1;
        }
        if (right == 0) return NOTHING;
        return keep(argb, left, top, right, bottom, SHIFTS);
    }

    /** Met de côté le masque d'un calque. @param shown un pixel par pixel du document : seule son opacité compte, et là où elle est nulle le calque est caché */
    public Image mask(int[] shown, Image layer) throws IOException {
        return keep(shown, layer.left, layer.top, layer.right, layer.bottom, new int[] {SHIFTS[0]});
    }

    private Image keep(int[] argb, int left, int top, int right, int bottom, int[] shifts) throws IOException {
        long at = temp.position();
        int[] sizes = new int[shifts.length];
        byte[] row = new byte[right - left];
        for (int c = 0; c < sizes.length; c++) {
            Rle rle = new Rle(bottom - top, row.length);
            for (int y = top; y < bottom; y++) {
                for (int x = 0; x < row.length; x++) row[x] = (byte) (argb[y * width + left + x] >> shifts[c]);
                rle.add(row);
            }
            sizes[c] = rle.write(temp);
        }
        return new Image(left, top, right, bottom, at, sizes);
    }

    /** @param items du bas vers le haut */
    public void write(Path file, List<Item> items) throws IOException {
        List<Entry> all = new ArrayList<>();
        list(items, all);
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        long pixels = 0;
        for (Entry e : all) {
            record(new DataOutputStream(records), e);
            pixels += e.weight();
        }
        long info = 2 + records.size() + pixels;
        int pad = (int) (-info & 3);
        info += pad;
        if (info > MOST) throw new IOException("Trop de calques pour un fichier Photoshop : " + info / 1_000_000 + " Mo");
        int[] flat = new int[width * height];
        lay(items, flat);
        boolean clear = false;
        for (int c : flat) clear |= c >>> 24 < 255;
        int colors = clear ? 4 : 3;
        try (FileChannel out = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer head = ByteBuffer.allocate(44 + records.size());
            head.put(ascii("8BPS")).putShort((short) 1).put(new byte[6]).putShort((short) colors).putInt(height).putInt(width);
            // Huit bits par couleur, en rouge, vert et bleu ; ni palette, ni réglages du document.
            head.putShort((short) 8).putShort((short) 3).putInt(0).putInt(0);
            // Un nombre négatif dit que la quatrième couleur de l'image à plat est son opacité.
            head.putInt((int) info + 8).putInt((int) info).putShort((short) (clear ? -all.size() : all.size())).put(records.toByteArray());
            put(out, head.flip());
            for (Entry e : all) {
                copy(e.image, out);
                if (e.mask != null) copy(e.mask, out);
            }
            put(out, ByteBuffer.allocate(pad + 4));
            Rle rle = new Rle(height * colors, width);
            byte[] row = new byte[width];
            for (int c = 0; c < colors; c++) for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int p = flat[y * width + x], a = p >>> 24;
                    // Là où l'image est transparente, le format attend du blanc derrière.
                    row[x] = (byte) (c == 3 ? a : ((p >> 16 - 8 * c & 255) * a + 255 * (255 - a) + 127) / 255);
                }
                rle.add(row);
            }
            rle.write(out);
        }
    }

    private static void list(List<Item> items, List<Entry> all) {
        for (Item i : items) switch (i) {
            case Layer l -> all.add(new Entry(l.name, l.shown, l.blend.key, 0, l.image, l.mask));
            case Folder f -> {
                all.add(new Entry("</Layer group>", true, Blend.NORMAL.key, END, NOTHING, null));
                list(f.items, all);
                all.add(new Entry(f.name, f.shown, "pass", CLOSED, NOTHING, null));
            }
        }
    }

    private static void record(DataOutputStream out, Entry e) throws IOException {
        Image i = e.image, m = e.mask;
        for (int side : new int[] {i.top, i.left, i.bottom, i.right}) out.writeInt(side);
        out.writeShort(i.sizes.length + (m == null ? 0 : 1));
        for (int c = 0; c < i.sizes.length; c++) {
            // -1 pour l'opacité, puis 0, 1 et 2 pour les couleurs.
            out.writeShort(c - 1);
            out.writeInt(i.sizes[c]);
        }
        if (m != null) {
            out.writeShort(-2);
            out.writeInt(m.sizes[0]);
        }
        out.write(ascii("8BIM" + e.blend));
        out.writeByte(255);
        out.writeByte(0);
        out.writeByte(8 | (e.shown ? 0 : 2) | (e.section == 0 ? 0 : 16));
        out.writeByte(0);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream more = new DataOutputStream(bytes);
        if (m == null) more.writeInt(0);
        else {
            more.writeInt(20);
            for (int side : new int[] {m.top, m.left, m.bottom, m.right}) more.writeInt(side);
            // Autour, rien n'est caché ; le masque est allumé et suit le calque.
            more.writeByte(255);
            more.write(new byte[3]);
        }
        // Pas de réglages de fusion.
        more.writeInt(0);
        // Le nom deux fois : sans accents pour les vieux logiciels, puis tel quel.
        byte[] plain = ascii(Normalizer.normalize(e.name, Normalizer.Form.NFD).replaceAll("\\p{M}", ""));
        int length = Math.min(plain.length, 255);
        more.writeByte(length);
        more.write(plain, 0, length);
        more.write(new byte[-(length + 1) & 3]);
        int half = e.name.length() % 2 * 2;
        more.write(ascii("8BIMluni"));
        more.writeInt(4 + e.name.length() * 2 + half);
        more.writeInt(e.name.length());
        more.writeChars(e.name);
        more.write(new byte[half]);
        if (e.section != 0) {
            more.write(ascii("8BIMlsct"));
            more.writeInt(e.section == END ? 4 : 12);
            more.writeInt(e.section);
            if (e.section != END) more.write(ascii("8BIM" + e.blend));
        }
        out.writeInt(bytes.size());
        bytes.writeTo(out);
    }

    /** Pose les calques visibles les uns sur les autres, comme Photoshop les montrera. */
    private void lay(List<Item> items, int[] flat) throws IOException {
        for (Item i : items) switch (i) {
            case Folder f when f.shown -> lay(f.items, flat);
            case Layer l when l.shown -> lay(l, flat);
            default -> {}
        }
    }

    private void lay(Layer l, int[] flat) throws IOException {
        Image i = l.image;
        int w = i.right - i.left, h = i.bottom - i.top;
        byte[][] colors = new byte[SHIFTS.length][];
        long at = i.at;
        for (int c = 0; c < colors.length; c++) {
            colors[c] = Rle.read(temp, at, i.sizes[c], w, h);
            at += i.sizes[c];
        }
        // Un masque a toujours le cadre de son calque.
        byte[] mask = l.mask == null ? null : Rle.read(temp, l.mask.at, l.mask.sizes[0], w, h);
        for (int y = 0, n = 0; y < h; y++) for (int x = 0; x < w; x++, n++) {
            int a = colors[0][n] & 255;
            if (mask != null) a = (a * (mask[n] & 255) + 127) / 255;
            if (a == 0) continue;
            int spot = (i.top + y) * width + i.left + x, under = flat[spot], b = under >>> 24, whole = a * 255 + b * (255 - a), color = 0;
            for (int c = 1; c < colors.length; c++) {
                int top = colors[c][n] & 255, low = under >> SHIFTS[c] & 255;
                if (l.blend == Blend.LIGHTEN && low > top) top += (low - top) * b / 255;
                if (l.blend == Blend.ADD) top += (Math.min(255, low + top) - top) * b / 255;
                color = color << 8 | (top * a * 255 + low * b * (255 - a) + whole / 2) / whole;
            }
            flat[spot] = (whole + 127) / 255 << 24 | color;
        }
    }

    private void copy(Image i, FileChannel out) throws IOException {
        long at = i.at, end = at + i.weight();
        while (at < end) {
            long moved = temp.transferTo(at, end - at, out);
            if (moved <= 0) throw new IOException("Fichier provisoire coupé");
            at += moved;
        }
    }

    private static void put(FileChannel out, ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) out.write(bytes);
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    /** Des lignes compressées : leurs longueurs d'abord, comme le veut le format, puis leurs octets. */
    static final class Rle {
        private static final int LONGEST = 128;

        private final ByteBuffer lengths;
        private final byte[] bytes;
        private int size;

        Rle(int rows, int width) {
            lengths = ByteBuffer.allocate(2 + rows * 2).putShort((short) 1);
            bytes = new byte[rows * (width + width / LONGEST + 1)];
        }

        /** Une suite d'octets égaux devient « combien, lequel » ; les autres sont recopiés tels quels, avec leur nombre devant. */
        void add(byte[] row) {
            int start = size, i = 0;
            while (i < row.length) {
                int from = i;
                while (i < row.length && i - from < LONGEST && row[i] == row[from]) i++;
                if (i - from > 2) {
                    bytes[size++] = (byte) (1 - (i - from));
                    bytes[size++] = row[from];
                    continue;
                }
                while (i < row.length && i - from < LONGEST && !(i + 2 < row.length && row[i] == row[i + 1] && row[i] == row[i + 2])) i++;
                bytes[size++] = (byte) (i - from - 1);
                System.arraycopy(row, from, bytes, size, i - from);
                size += i - from;
            }
            lengths.putShort((short) (size - start));
        }

        /** @return le nombre d'octets écrits */
        int write(FileChannel out) throws IOException {
            put(out, lengths.flip());
            put(out, ByteBuffer.wrap(bytes, 0, size));
            return lengths.capacity() + size;
        }

        static byte[] read(FileChannel in, long at, int size, int w, int h) throws IOException {
            ByteBuffer packed = ByteBuffer.allocate(size);
            while (packed.hasRemaining() && in.read(packed, at + packed.position()) > 0);
            byte[] from = packed.array(), out = new byte[w * h];
            for (int i = 2 + h * 2, to = 0; i < size && to < out.length; ) {
                int n = from[i++];
                if (n >= 0) {
                    System.arraycopy(from, i, out, to, n + 1);
                    i += n + 1;
                    to += n + 1;
                } else {
                    java.util.Arrays.fill(out, to, to + 1 - n, from[i++]);
                    to += 1 - n;
                }
            }
            return out;
        }
    }
}
