package io.github.yanney.brollstudio.sort;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** La petite vidéo d'un plan : toutes ses images côte à côte sur une ou deux planches, que le menu affiche sans lecteur vidéo. */
public final class Reel {
    public static final int WIDTH = 640, HEIGHT = 360;
    /** Un long plan est montré en accéléré, à cette cadence. */
    public static final int FPS = 12;
    /** Aux autres cadences, par exemple 12, un arrondi de Flashback saute une image de jeu sur cinq et le plan ralentit. */
    private static final double[] RATES = {16, 12.5, 10, 8, 6.25, 5, 4, 2.5, 2, 1, .5, .25};
    /** Une planche tient dans une texture de 4096 de côté. */
    public static final int COLUMNS = 6, ROWS = 11, SHEETS = 2;
    static final int CELLS = COLUMNS * ROWS;

    /** @param light une petite grille de lumière par image */
    public record Packed(int frames, int sheets, List<byte[]> light) {}

    private Reel() {}

    /** Images par seconde à demander : un long plan est résumé plutôt que coupé. */
    public static double fps(double seconds) {
        for (double r : RATES) if (r * seconds <= CELLS * SHEETS) return r;
        return RATES[RATES.length - 1];
    }

    /** @param pictures les images d'un plan, dans l'ordre de leur nom. Elles sont effacées. */
    public static Packed pack(Path pictures, Path folder, int number) throws IOException {
        List<Path> all;
        try (Stream<Path> files = Files.list(pictures)) {
            all = files.filter(f -> f.toString().endsWith(".png")).sorted().toList();
        }
        // Au ralenti il y en a plus que prévu.
        int every = Math.max(1, (all.size() + CELLS * SHEETS - 1) / (CELLS * SHEETS)), frames = (all.size() + every - 1) / every, sheets = (frames + CELLS - 1) / CELLS;
        List<byte[]> light = new ArrayList<>();
        Files.createDirectories(folder);
        for (int s = 0; s < sheets; s++) {
            int here = Math.min(CELLS, frames - s * CELLS);
            BufferedImage sheet = new BufferedImage(COLUMNS * WIDTH, (here + COLUMNS - 1) / COLUMNS * HEIGHT, BufferedImage.TYPE_INT_RGB);
            var g = sheet.createGraphics();
            for (int i = 0; i < here; i++) {
                BufferedImage one = ImageIO.read(all.get((s * CELLS + i) * every).toFile());
                if (one == null) throw new IOException("Image illisible");
                g.drawImage(one, i % COLUMNS * WIDTH, i / COLUMNS * HEIGHT, WIDTH, HEIGHT, null);
                light.add(light(sheet, i % COLUMNS * WIDTH, i / COLUMNS * HEIGHT));
            }
            g.dispose();
            write(sheet, sheet(folder, number, s));
        }
        for (Path f : all) Files.delete(f);
        Files.deleteIfExists(pictures);
        return new Packed(frames, sheets, light);
    }

    static Path sheet(Path folder, int number, int sheet) {
        return folder.resolve(number + "-" + sheet + ".jpg");
    }

    /** La lumière moyenne de chaque case d'une image, prise dans la planche. */
    private static byte[] light(BufferedImage sheet, int x, int y) {
        int[] rgb = ((DataBufferInt) sheet.getRaster().getDataBuffer()).getData();
        long[] sum = new long[Quality.COLUMNS * Quality.ROWS];
        int w = WIDTH / Quality.COLUMNS, h = HEIGHT / Quality.ROWS;
        for (int j = 0; j < HEIGHT; j += 2) for (int i = 0; i < WIDTH; i += 2) {
            int c = rgb[(y + j) * sheet.getWidth() + x + i];
            sum[j / h * Quality.COLUMNS + i / w] += (c >> 16 & 0xFF) * 3 + (c >> 8 & 0xFF) * 6 + (c & 0xFF);
        }
        byte[] cells = new byte[sum.length];
        for (int i = 0; i < cells.length; i++) cells[i] = (byte) (sum[i] / 10 / (w * h / 4));
        return cells;
    }

    private static void write(BufferedImage image, Path file) throws IOException {
        // Une planche déjà là, plus lourde, laisserait sa fin derrière la nouvelle.
        Files.deleteIfExists(file);
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var stream = ImageIO.createImageOutputStream(file.toFile())) {
            ImageWriteParam quality = writer.getDefaultWriteParam();
            quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            quality.setCompressionQuality(.85f);
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), quality);
        } finally {
            writer.dispose();
        }
    }

    /** Efface un dossier d'images laissé par un export arrêté. */
    public static void clear(Path pictures) {
        try (Stream<Path> files = Files.list(pictures)) {
            for (Path f : files.filter(f -> f.toString().endsWith(".png")).toList()) Files.delete(f);
            Files.deleteIfExists(pictures);
        } catch (IOException ignored) {
            // Il sera repris la prochaine fois.
        }
    }
}
