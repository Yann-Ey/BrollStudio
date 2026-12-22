package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.film.Encoder;
import io.github.yanney.photostudio.film.Ffmpeg;
import io.github.yanney.photostudio.model.Pixels;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Un clip sur fond transparent en cours d'écriture : une vidéo, ou une suite d'images PNG si ffmpeg n'est pas installé. */
final class Clip {
    final String name;
    private final Encoder encoder;
    private final Path images;
    private int count;

    Clip(Path folder, String name, int width, int height, int fps, Path home) throws IOException {
        this.name = name;
        Path ffmpeg = Ffmpeg.find("", home);
        encoder = ffmpeg == null ? null : Encoder.transparent(ffmpeg, folder.resolve(name + ".mov"), width, height, fps);
        images = folder.resolve(name);
        if (encoder == null) Files.createDirectories(images);
    }

    boolean video() {
        return encoder != null;
    }

    void add(BufferedImage image) throws IOException {
        count++;
        if (encoder == null) {
            if (!ImageIO.write(image, "png", images.resolve(String.format("%05d.png", count)).toFile())) throw new IOException("Format PNG absent");
            return;
        }
        ByteBuffer frame = encoder.buffer();
        frame.clear();
        frame.put(Pixels.video(((DataBufferInt) image.getRaster().getDataBuffer()).getData(), image.getWidth(), image.getHeight()));
        encoder.submit(frame);
    }

    void close() throws IOException {
        if (encoder != null) encoder.finish();
    }

    void abort() throws IOException {
        if (encoder == null) return;
        encoder.abort();
        Files.deleteIfExists(encoder.file);
    }
}
