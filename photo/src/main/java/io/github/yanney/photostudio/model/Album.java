package io.github.yanney.photostudio.model;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.awt.image.DataBufferUShort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Les photos déjà prises : un dossier pour chacune, avec ses images, ses fichiers Photoshop et la scène qui l'a faite. */
public final class Album {
    /** La scène, à côté des images. */
    public static final String SCENE = "scene.json";
    /** La taille des petites images gardées : assez pour en voir une en grand quand il n'y a qu'un fichier Photoshop. */
    public static final int WIDE = 960, TALL = 960;
    /** Le fond du menu, sous une image transparente. */
    private static final int BACK = 0x1B1722;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final Pattern NAME = Pattern.compile("(\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d)(?:_(.*))?");
    /** Ce qui montre le mieux une photo, dans l'ordre. */
    private static final List<String> BEST = List.of("_1-tout", "_5-sans-ciel", "_3-sujet", "_4-", "_2-decor");

    /**
     * Une photo, ou une série.
     * @param name   le nom de la scène, ou celui que le joueur a donné au dossier ; vide quand il n'y a que la date
     * @param images ses images, dans l'ordre de leur nom
     * @param sheets ses fichiers Photoshop
     * @param scene  vrai si l'on peut remonter la scène
     */
    public record Photo(Path folder, String name, LocalDateTime when, List<Path> images, List<Path> sheets, boolean scene) {
        public String id() {
            return folder.getFileName().toString();
        }

        /** L'image qui la montre le mieux, ou {@code null} si elle n'a que des fichiers Photoshop. */
        public Path best() {
            for (String part : BEST) for (Path i : images) if (i.getFileName().toString().contains(part)) return i;
            return images.isEmpty() ? null : images.getFirst();
        }

        /** Les images entières d'une série : une par version, par vue ou par lumière. */
        public List<Path> whole() {
            for (String part : BEST) {
                List<Path> all = images.stream().filter(i -> i.getFileName().toString().contains(part)).toList();
                if (!all.isEmpty()) return part.equals("_4-") ? all.subList(0, 1) : all;
            }
            return images;
        }

        /** Ce qu'on peut feuilleter : ses images, ou ses fichiers Photoshop quand il n'y a qu'eux. */
        public List<Path> pages() {
            return images.isEmpty() ? sheets : images;
        }

        /** La page à montrer d'abord. */
        public int first() {
            Path best = best();
            return best == null ? 0 : images.indexOf(best);
        }

        /** Le fichier Photoshop qui contient cette image, ou {@code null} s'il n'y en a aucun. */
        public Path sheet(Path page) {
            String name = page == null ? "" : page.getFileName().toString();
            Path found = null;
            int most = -1;
            for (Path s : sheets) {
                String start = s.getFileName().toString().replaceFirst("_calques\\.psd$", "");
                if (s.equals(page)) return s;
                if (name.startsWith(start) && start.length() > most) {
                    found = s;
                    most = start.length();
                }
            }
            return found != null ? found : sheets.isEmpty() ? null : sheets.getFirst();
        }
    }

    private Album() {}

    /** Le nom du dossier d'une nouvelle photo : la date, puis la scène si elle a un nom. */
    public static String folder(LocalDateTime now, String scene) {
        return STAMP.format(now) + (scene.isBlank() ? "" : "_" + Shoot.slug(scene));
    }

    /** Toutes les photos, la plus récente d'abord. */
    public static List<Photo> read(Path photos) {
        List<Path> folders;
        try (Stream<Path> all = Files.list(photos)) {
            folders = all.filter(Files::isDirectory).toList();
        } catch (IOException e) {
            return List.of();
        }
        List<Photo> found = new ArrayList<>();
        for (Path folder : folders) {
            Photo p = photo(folder);
            if (p != null) found.add(p);
        }
        found.sort(Comparator.comparing(Photo::when).thenComparing(Photo::id).reversed());
        return List.copyOf(found);
    }

    private static Photo photo(Path folder) {
        List<Path> images = new ArrayList<>(), sheets = new ArrayList<>();
        boolean scene = false;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path f : files.sorted().toList()) {
                String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".png")) images.add(f);
                else if (name.endsWith(".psd")) sheets.add(f);
                else if (name.equals(SCENE)) scene = true;
            }
            // Une série arrêtée avant sa première image, ou un dossier qui n'a rien à voir.
            if (images.isEmpty() && sheets.isEmpty()) return null;
            Matcher m = NAME.matcher(folder.getFileName().toString());
            LocalDateTime when = null;
            if (m.matches()) try {
                when = LocalDateTime.parse(m.group(1), STAMP);
            } catch (DateTimeParseException e) {
                // Un nom de dossier écrit à la main peut ressembler à une date sans en être une.
            }
            String name = when == null ? folder.getFileName().toString() : m.group(2) == null ? "" : m.group(2).replace('-', ' ');
            if (when == null) when = LocalDateTime.ofInstant(Files.getLastModifiedTime(folder).toInstant(), ZoneId.systemDefault());
            return new Photo(folder, name, when, List.copyOf(images), List.copyOf(sheets), scene);
        } catch (IOException e) {
            return null;
        }
    }

    // Images

    /** Lit une image, réduite pour tenir dans ce cadre. Une très grande n'est lue qu'un pixel sur deux ou plus : c'est bien plus rapide. */
    public static BufferedImage read(Path file, int wide, int tall) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = in == null ? java.util.Collections.emptyIterator() : ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("Image illisible : " + file);
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int step = Math.max(1, Math.max(reader.getWidth(0) / (2 * wide), reader.getHeight(0) / (2 * tall)));
                ImageReadParam how = reader.getDefaultReadParam();
                how.setSourceSubsampling(step, step, 0, 0);
                return reduce(reader.read(0, how), wide, tall);
            } finally {
                reader.dispose();
            }
        }
    }

    private static int[] argb(BufferedImage i) {
        if (i.getRaster().getDataBuffer() instanceof DataBufferUShort gray) return Pixels.opaque(gray.getData());
        return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
    }

    public static BufferedImage reduce(BufferedImage image, int wide, int tall) {
        return shrink(argb(image), image.getWidth(), image.getHeight(), wide, tall);
    }

    public static BufferedImage shrink(int[] argb, int w, int h, int wide, int tall) {
        int[] to = Pixels.within(w, h, wide, tall);
        BufferedImage out = new BufferedImage(to[0], to[1], BufferedImage.TYPE_INT_ARGB);
        int[] small = Pixels.shrink(argb, w, h, to[0], to[1]);
        System.arraycopy(small, 0, ((DataBufferInt) out.getRaster().getDataBuffer()).getData(), 0, small.length);
        return out;
    }

    /** Garde la petite image d'une photo ou d'une scène. */
    public static void keep(BufferedImage small, Path file) throws IOException {
        int w = small.getWidth(), h = small.getHeight();
        BufferedImage flat = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        flat.setRGB(0, 0, w, h, Pixels.over(argb(small), BACK), 0, w);
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        if (!ImageIO.write(flat, "jpg", temp.toFile())) throw new IOException("Format JPEG absent");
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * La petite image. Celle d'une photo prise avant que le studio les garde est faite à la première demande.
     * @param from l'image d'où la tirer, ou {@code null}
     * @return {@code null} s'il n'y en a pas et qu'on ne peut pas la faire
     */
    public static BufferedImage small(Path file, Path from) throws IOException {
        if (Files.exists(file)) return read(file, WIDE, TALL);
        if (from == null) return null;
        BufferedImage made = read(from, WIDE, TALL);
        keep(made, file);
        return made;
    }
}
