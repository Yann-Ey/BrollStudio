package io.github.yanney.photostudio.model;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Le fichier Photoshop d'une photo : chacune de ses images y devient un calque, déjà à sa place. */
public final class Sheet implements AutoCloseable {
    /** Les mots de la liste des calques, dans la langue du jeu. */
    public interface Words {
        String text(String key, Object... args);
    }

    private record Taken(Shoot shoot, Psd.Image image, Psd.Image mask) {}

    /** Le nom du fichier, sans « .psd ». */
    public final String name;
    private final Path file;
    private final Psd psd;
    private final List<Taken> taken = new ArrayList<>();

    public Sheet(Path folder, String name, int width, int height) throws IOException {
        this.name = name;
        file = folder.resolve(name + ".psd");
        psd = new Psd(folder.resolve(name + ".psd.tmp"), width, height);
    }

    /** @param mask ce qu'on doit voir de cette image par-dessus les autres ({@link Pixels#veil}), ou {@code null} pour tout */
    public void add(Shoot shoot, int[] argb, int[] mask) throws IOException {
        Psd.Image image = psd.keep(argb);
        taken.add(new Taken(shoot, image, mask == null ? null : psd.mask(mask, image)));
    }

    public void finish(Words words) throws IOException {
        psd.write(file, stack(words));
    }

    @Override
    public void close() throws IOException {
        psd.close();
    }

    /** Du bas vers le haut : le décor, les ombres, les personnages, le plus loin d'abord, puis la lueur de leurs attaques. */
    private List<Psd.Item> stack(Words words) {
        List<Taken> bases = new ArrayList<>();
        // Une même image prise avec plusieurs lumières ne compte qu'une fois : elles iront dans un dossier.
        for (Taken t : taken) if (bases.stream().noneMatch(b -> alike(b.shoot, t.shoot))) bases.add(t);
        bases.sort(Comparator.comparingInt((Taken t) -> rank(t.shoot)).thenComparingDouble(t -> -t.shoot.who().far()));
        boolean any = bases.stream().anyMatch(b -> shown(b.shoot));
        List<Psd.Item> all = new ArrayList<>();
        for (Taken b : bases) {
            // Rien que des images d'aide : on montre au moins celle du dessus.
            boolean shown = shown(b.shoot) || !any && b == bases.getLast();
            String title = title(b.shoot, words);
            boolean glow = b.shoot.kind() == Shoot.Kind.GLOW;
            if (!b.shoot.batch().lights() || b.shoot.kind() == Shoot.Kind.DEPTH) {
                all.add(new Psd.Layer(title, shown, glow ? Psd.Blend.ADD : Psd.Blend.NORMAL, b.image, b.mask));
                continue;
            }
            Sunlight.Side main = taken.getFirst().shoot.batch().light();
            List<Psd.Item> lights = new ArrayList<>();
            for (Taken t : taken) if (alike(b.shoot, t.shoot)) {
                Sunlight.Side side = t.shoot.batch().light();
                // Allumer un calque de plus ajoute sa lumière à la première. Une ombre, elle, ne peut qu'assombrir.
                Psd.Blend blend = glow ? Psd.Blend.ADD : side == main || t.shoot.kind() == Shoot.Kind.SHADOW ? Psd.Blend.NORMAL : Psd.Blend.LIGHTEN;
                lights.add(new Psd.Layer(words.text("photostudio.layer.light", words.text("photostudio.sun.side." + side.ordinal())), side == main, blend, t.image, t.mask));
            }
            all.add(new Psd.Folder(title, shown, lights));
        }
        return all;
    }

    private static boolean alike(Shoot a, Shoot b) {
        return a.kind() == b.kind() && a.figure() == b.figure();
    }

    private static int rank(Shoot s) {
        return switch (s.kind()) {
            case DEPTH -> 0;
            case SKYLESS -> 1;
            case EMPTY -> 2;
            case SHADOW -> s.figure() == 0 ? 3 : 4;
            case ONE -> 5;
            case GROUP -> 6;
            case GLOW -> 7;
            default -> 8;
        };
    }

    /** Les calques visibles refont la photo. Les autres montreraient deux fois la même chose : ils sont là, mais éteints. */
    private boolean shown(Shoot s) {
        return switch (s.kind()) {
            case EMPTY, ONE, GLOW -> true;
            case SHADOW -> s.figure() != 0 || taken.stream().noneMatch(t -> t.shoot.kind() == Shoot.Kind.SHADOW && t.shoot.figure() != 0);
            case GROUP -> taken.stream().noneMatch(t -> t.shoot.kind() == Shoot.Kind.ONE);
            default -> false;
        };
    }

    private static String title(Shoot s, Words words) {
        String who = s.who().name();
        return switch (s.kind()) {
            case EMPTY -> words.text("photostudio.image.empty");
            case SKYLESS -> words.text("photostudio.image.skyless");
            case DEPTH -> words.text("photostudio.image.depth");
            case GLOW -> words.text("photostudio.image.glow");
            case SHADOW -> who.isEmpty() ? words.text("photostudio.image.shadow") : words.text("photostudio.layer.shadow", who);
            case ONE, GROUP -> who.isEmpty() ? words.text("photostudio.image.group") : who;
            default -> words.text("photostudio.image.whole");
        };
    }
}
