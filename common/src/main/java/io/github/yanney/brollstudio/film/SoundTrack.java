package io.github.yanney.brollstudio.film;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Les sons entendus pendant un plan, remixés dans un WAV séparé : on garde ou on coupe au montage. */
public final class SoundTrack {
    /** @param pan de -1 (gauche) à 1 (droite) */
    public record Hit(double seconds, Path ogg, double volume, double pitch, double pan) {}

    private static final int MAX = 400;
    private final List<Hit> hits = new ArrayList<>();

    public synchronized void add(Hit hit) {
        if (hits.size() < MAX && hit.volume > .01) hits.add(hit);
    }

    public synchronized boolean isEmpty() {
        return hits.isEmpty();
    }

    public synchronized void render(Path ffmpeg, Path wav, double seconds) throws IOException {
        Path script = Files.createTempFile("brollstudio", ".txt");
        try {
            List<String> command = new ArrayList<>(List.of(ffmpeg.toString(), "-y", "-hide_banner", "-loglevel", "error"));
            for (Hit h : hits) command.addAll(List.of("-i", h.ogg.toString()));
            Files.writeString(script, graph(hits, seconds));
            command.addAll(List.of("-filter_complex_script", script.toString(), "-map", "[out]", "-c:a", "pcm_s16le", "-ar", "48000", wav.toString()));
            Path log = wav.resolveSibling("ffmpeg-sons.log");
            Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new IOException("Mixage des sons impossible, voir " + log);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(script);
        }
    }

    static String graph(List<Hit> hits, double seconds) {
        StringBuilder g = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            double left = h.volume * Math.min(1, 1 - h.pan), right = h.volume * Math.min(1, 1 + h.pan);
            // Comme le jeu, la hauteur change avec la vitesse de lecture.
            g.append(String.format(Locale.ROOT, "[%d:a]aresample=48000,aformat=channel_layouts=mono,asetrate=%d,aresample=48000,pan=stereo|c0=%.3f*c0|c1=%.3f*c0,adelay=%d:all=1[s%d];%n",
                    i, Math.round(48000 * Math.clamp(h.pitch, .5, 2)), left, right, Math.round(h.seconds * 1000), i));
        }
        g.append("anullsrc=r=48000:cl=stereo[base];[base]");
        for (int i = 0; i < hits.size(); i++) g.append("[s").append(i).append(']');
        g.append(String.format(Locale.ROOT, "amix=inputs=%d:normalize=0:duration=longest,alimiter=limit=0.95,atrim=0:%.3f[out]", hits.size() + 1, seconds));
        return g.toString();
    }
}
