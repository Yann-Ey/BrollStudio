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
        // Windows refuse une commande de plus de 32 000 caractères : chaque son n'y est qu'une fois, par son seul nom de fichier.
        List<Path> files = hits.stream().map(Hit::ogg).distinct().toList();
        Path folder = files.getFirst().toAbsolutePath().getParent(), script = Files.createTempFile("brollstudio", ".txt"), log = wav.resolveSibling("ffmpeg-sons.log");
        try {
            Files.writeString(script, graph(hits, files, seconds));
            // Les versions de ffmpeg qui suivent la 8.0 n'ont plus que la deuxième écriture.
            for (String option : List.of("-filter_complex_script", "-/filter_complex")) {
                Process p = new ProcessBuilder(command(ffmpeg, files, folder, option, script, wav)).directory(folder.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
                if (!p.waitFor(120, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    break;
                }
                if (p.exitValue() == 0) return;
            }
            throw new IOException("Mixage des sons impossible, voir " + log);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(script);
        }
    }

    /** @param folder d'où ffmpeg est lancé, et où sont presque tous les sons */
    static List<String> command(Path ffmpeg, List<Path> files, Path folder, String option, Path script, Path wav) {
        List<String> command = new ArrayList<>(List.of(ffmpeg.toAbsolutePath().toString(), "-y", "-hide_banner", "-loglevel", "error"));
        for (Path f : files) command.addAll(List.of("-i", folder.equals(f.toAbsolutePath().getParent()) ? f.getFileName().toString() : f.toAbsolutePath().toString()));
        command.addAll(List.of(option, script.toAbsolutePath().toString(), "-map", "[out]", "-c:a", "pcm_s16le", "-ar", "48000", wav.toAbsolutePath().toString()));
        return command;
    }

    private static String graph(List<Hit> hits, List<Path> files, double seconds) {
        StringBuilder g = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            double left = h.volume * Math.min(1, 1 - h.pan), right = h.volume * Math.min(1, 1 + h.pan);
            // Comme le jeu, la hauteur change avec la vitesse de lecture.
            g.append(String.format(Locale.ROOT, "[%d:a]aresample=48000,aformat=channel_layouts=mono,asetrate=%d,aresample=48000,pan=stereo|c0=%.3f*c0|c1=%.3f*c0,adelay=%d:all=1[s%d];%n",
                    files.indexOf(h.ogg), Math.round(48000 * Math.clamp(h.pitch, .5, 2)), left, right, Math.round(h.seconds * 1000), i));
        }
        g.append("anullsrc=r=48000:cl=stereo[base];[base]");
        for (int i = 0; i < hits.size(); i++) g.append("[s").append(i).append(']');
        g.append(String.format(Locale.ROOT, "amix=inputs=%d:normalize=0:duration=longest,alimiter=limit=0.95,atrim=0:%.3f[out]", hits.size() + 1, seconds));
        return g.toString();
    }
}
