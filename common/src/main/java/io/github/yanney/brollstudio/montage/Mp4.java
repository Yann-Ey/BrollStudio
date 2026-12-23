package io.github.yanney.brollstudio.montage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Taille, cadence et nombre d'images d'une vidéo, lus dans l'en-tête de son fichier MP4. */
record Mp4(int width, int height, double fps, int frames, boolean sound) {
    double seconds() {
        return frames / fps;
    }

    static Mp4 read(Path file) throws IOException {
        try (FileChannel in = FileChannel.open(file)) {
            ByteBuffer head = ByteBuffer.allocate(16);
            for (long at = 0, size; at + 8 <= in.size(); at += size) {
                in.read(head.clear(), at);
                size = Integer.toUnsignedLong(head.getInt(0));
                if (head.getInt(4) == code("moov")) {
                    ByteBuffer moov = ByteBuffer.allocate((int) Math.min(size, in.size() - at));
                    while (moov.hasRemaining() && in.read(moov, at + moov.position()) > 0) ;
                    return header(moov.flip().position(8));
                }
                // Au-delà de 4 Go, la vraie taille suit le nom.
                if (size == 1) size = head.getLong(8);
                if (size < 8) break;
            }
            throw new IOException("Vidéo sans en-tête, sans doute coupée : " + file);
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("Vidéo illisible : " + file, e);
        }
    }

    private static Mp4 header(ByteBuffer moov) {
        Mp4 video = null;
        boolean sound = false;
        for (ByteBuffer track : boxes(moov, "trak")) {
            ByteBuffer media = boxes(track, "mdia").getFirst(), time = boxes(media, "mdhd").getFirst();
            int kind = boxes(media, "hdlr").getFirst().getInt(8);
            sound |= kind == code("soun");
            if (kind != code("vide")) continue;
            ByteBuffer place = boxes(track, "tkhd").getFirst();
            int frames = boxes(boxes(boxes(media, "minf").getFirst(), "stbl").getFirst(), "stsz").getFirst().getInt(8);
            boolean wide = time.get(0) == 1;
            double seconds = (wide ? time.getLong(24) : Integer.toUnsignedLong(time.getInt(16))) / (double) time.getInt(wide ? 20 : 12);
            // Largeur et hauteur ont seize bits après la virgule.
            video = new Mp4(place.getInt(place.limit() - 8) >>> 16, place.getInt(place.limit() - 4) >>> 16, frames / seconds, frames, false);
        }
        if (video == null || video.frames <= 0) throw new IndexOutOfBoundsException("aucune image");
        return new Mp4(video.width, video.height, video.fps, video.frames, sound);
    }

    /** Les boîtes de ce nom rangées directement dans celle-ci. */
    private static List<ByteBuffer> boxes(ByteBuffer in, String name) {
        List<ByteBuffer> found = new ArrayList<>();
        for (int at = in.position(), size; at + 8 <= in.limit(); at += size) {
            size = in.getInt(at);
            if (size < 8 || size > in.limit() - at) break;
            if (in.getInt(at + 4) == code(name)) found.add(in.slice(at + 8, size - 8));
        }
        return found;
    }

    private static int code(String name) {
        return ByteBuffer.wrap(name.getBytes(StandardCharsets.US_ASCII)).getInt();
    }
}
