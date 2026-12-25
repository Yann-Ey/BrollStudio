package io.github.yanney.brollstudio.ui;

import io.github.yanney.brollstudio.sort.Deck;
import io.github.yanney.brollstudio.sort.Reel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Les planches du plan affiché et du suivant, lues à l'avance : passer d'un plan à l'autre ne fait pas attendre. */
final class Sheets {
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("brollstudio-planches").factory());

    private record Loaded(Object pixels, int width, int height) {}

    private static final class Slot {
        Path file;
        CompletableFuture<Loaded> loading;
        int width, height;
        boolean shown;
    }

    private final Slot[] slots = new Slot[Reel.SHEETS * 2];
    private PictureCanvas canvas;

    Sheets() {
        for (int i = 0; i < slots.length; i++) slots[i] = new Slot();
    }

    /** À chaque image, avant de dessiner. */
    void keep(PictureCanvas c, Deck.Item now, Deck.Item next) {
        canvas = c;
        List<Path> wanted = new java.util.ArrayList<>(files(now));
        wanted.addAll(files(next));
        for (int i = 0; i < slots.length; i++) if (slots[i].file != null && !wanted.contains(slots[i].file)) free(i);
        for (Path p : wanted) if (find(p) == null) {
            for (Slot s : slots) if (s.file == null) {
                s.file = p;
                s.loading = CompletableFuture.supplyAsync(() -> read(c, p), READER);
                break;
            }
        }
    }

    private static List<Path> files(Deck.Item i) {
        return i == null ? List.of() : i.pile().sheets(i.card());
    }

    private static Loaded read(PictureCanvas c, Path file) {
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            return image == null ? null : new Loaded(c.decode(image), image.getWidth(), image.getHeight());
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private Slot find(Path p) {
        for (Slot s : slots) if (p.equals(s.file)) return s;
        return null;
    }

    /** Dessine une image de ce plan. @return faux si elle n'est pas encore lue */
    boolean draw(PictureCanvas c, Deck.Item item, int frame, int x, int y, int w, int h) {
        int cell = frame % (Reel.COLUMNS * Reel.ROWS), sheet = frame / (Reel.COLUMNS * Reel.ROWS);
        List<Path> files = files(item);
        if (sheet >= files.size()) return false;
        for (int i = 0; i < slots.length; i++) {
            Slot s = slots[i];
            if (!files.get(sheet).equals(s.file)) continue;
            if (!s.shown) {
                if (!s.loading.isDone()) return false;
                Loaded l = s.loading.join();
                if (l == null) return false;
                c.upload(i, l.pixels);
                s.width = l.width;
                s.height = l.height;
                s.shown = true;
            }
            c.picture(i, x, y, w, h, cell % Reel.COLUMNS * Reel.WIDTH, cell / Reel.COLUMNS * Reel.HEIGHT, Reel.WIDTH, Reel.HEIGHT, s.width, s.height);
            return true;
        }
        return false;
    }

    private void free(int i) {
        Slot s = slots[i];
        if (s.shown) canvas.free(i);
        // Lue pour rien : ses pixels ne sont pas dans la mémoire de Java, personne ne les rendrait.
        else {
            PictureCanvas c = canvas;
            s.loading.thenAccept(l -> {
                if (l != null) c.discard(l.pixels);
            });
        }
        slots[i] = new Slot();
    }

    void close() {
        for (int i = 0; i < slots.length; i++) if (slots[i].file != null) free(i);
    }
}
