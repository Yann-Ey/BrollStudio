package io.github.yanney.brollstudio.film;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Envoie les images à ffmpeg. Si l'encodeur est en retard, le jeu l'attend : aucune image n'est jamais perdue.
 */
public final class Encoder {
    private static final ByteBuffer END = ByteBuffer.allocate(0);

    private final Process process;
    private final BlockingQueue<ByteBuffer> full = new ArrayBlockingQueue<>(4);
    private final BlockingQueue<ByteBuffer> free = new ArrayBlockingQueue<>(6);
    private final Thread writer;
    private final int frameSize;
    private volatile IOException failure;
    public final Path file;
    public final Path log;

    public Encoder(Path ffmpeg, Path file, int width, int height, int fps, boolean editing) throws IOException {
        this(command(ffmpeg, file, width, height, fps, editing), file, width, height);
    }

    /** Une vidéo dont le fond reste transparent, que Premiere lit directement. La première ligne reçue est celle du haut. */
    public static Encoder transparent(Path ffmpeg, Path file, int width, int height, int fps) throws IOException {
        return new Encoder(List.of(ffmpeg.toString(), "-y", "-hide_banner", "-loglevel", "warning", "-f", "rawvideo", "-pix_fmt", "rgba",
                "-s", width + "x" + height, "-r", String.valueOf(fps), "-i", "-",
                "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuva444p10le",
                "-c:v", "prores_ks", "-profile:v", "4444", "-vendor", "apl0", "-alpha_bits", "16",
                "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", file.toString()), file, width, height);
    }

    private Encoder(List<String> command, Path file, int width, int height) throws IOException {
        this.file = file;
        this.log = file.resolveSibling("ffmpeg.log");
        this.frameSize = width * height * 4;
        process = new ProcessBuilder(command)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        for (int i = 0; i < 5; i++) free.add(ByteBuffer.allocateDirect(frameSize));
        writer = new Thread(this::write, "BrollStudio encoder");
        writer.setDaemon(true);
        writer.start();
    }

    static List<String> command(Path ffmpeg, Path file, int width, int height, int fps, boolean editing) {
        // L'image d'OpenGL est à l'envers ; les couleurs sont étiquetées BT.709, ce que Premiere attend.
        return List.of(ffmpeg.toString(), "-y", "-hide_banner", "-loglevel", "warning", "-f", "rawvideo", "-pix_fmt", "rgba",
                "-s", width + "x" + height, "-r", String.valueOf(fps), "-i", "-",
                "-vf", "vflip,scale=out_color_matrix=bt709:out_range=tv,format=yuv420p",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", editing ? "14" : "18", "-g", editing ? "1" : String.valueOf(fps),
                "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart", file.toString());
    }

    private void write() {
        // Par gros morceaux : une image en 4K fait 33 Mo, et Java les enverrait par 8 Ko.
        byte[] piece = new byte[1 << 20];
        try (OutputStream out = process.getOutputStream()) {
            while (true) {
                ByteBuffer frame = full.take();
                if (frame == END) break;
                while (frame.hasRemaining()) {
                    int n = Math.min(piece.length, frame.remaining());
                    frame.get(piece, 0, n);
                    out.write(piece, 0, n);
                }
                frame.clear();
                free.add(frame);
            }
        } catch (IOException e) {
            failure = e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Un tampon à remplir avec l'image, puis à rendre à {@link #submit}. */
    public ByteBuffer buffer() throws IOException {
        try {
            while (true) {
                ByteBuffer b = free.poll(250, TimeUnit.MILLISECONDS);
                if (b != null) return b;
                check();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    public void submit(ByteBuffer frame) throws IOException {
        frame.position(0).limit(frameSize);
        put(frame);
    }

    private void put(ByteBuffer frame) throws IOException {
        try {
            while (!full.offer(frame, 250, TimeUnit.MILLISECONDS)) check();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private void check() throws IOException {
        if (failure != null) throw failure;
        if (!writer.isAlive() || !process.isAlive()) throw new IOException("ffmpeg s'est arrêté, voir " + log);
    }

    /** Termine le fichier. À appeler hors du fil du jeu : l'encodeur peut avoir encore du travail. */
    public void finish() throws IOException {
        put(END);
        try {
            writer.join(60_000);
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("ffmpeg ne répond plus");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
        if (failure != null || process.exitValue() != 0) throw new IOException("ffmpeg a échoué, voir " + log, failure);
    }

    public void abort() {
        writer.interrupt();
        process.destroyForcibly();
        try {
            // Tant que ffmpeg n'est pas parti, Windows refuse d'effacer sa vidéo incomplète.
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
