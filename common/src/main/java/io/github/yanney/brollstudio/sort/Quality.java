package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Vec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleBiFunction;

/** Reconnaît les plans ratés : le sujet mesuré dans le jeu pour chaque image, et la lumière des images elles-mêmes. */
public final class Quality {
    /** Une image réduite à si peu de cases ne garde que ses grandes zones sombres. */
    static final int COLUMNS = 16, ROWS = 9;
    private static final int DARK = 14;
    /** En dessous de cette part de la hauteur de l'image, on ne reconnaît plus personne sur un téléphone. */
    private static final double TINY = .07;
    /** Au moins cette part du sujet doit être dans l'image. */
    private static final double INSIDE = .7;

    private Quality() {}

    /**
     * Le sujet dans une image.
     *
     * @param height  sa hauteur, en part de celle de l'image
     * @param inside  la part de lui qui est dans l'image
     * @param blocked rien de lui n'est visible, un bloc est devant
     */
    public record Look(double height, double inside, boolean blocked) {}

    /** @param clear part du trajet libre entre deux points, de 0 à 1 */
    public static Look look(CameraPose eye, double aspect, Subject s, ToDoubleBiFunction<Vec, Vec> clear) {
        double yaw = Math.toRadians(eye.yaw()), pitch = Math.toRadians(eye.pitch()), tan = Math.tan(Math.toRadians(eye.fov()) / 2);
        Vec ahead = new Vec(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec right = new Vec(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec up = new Vec(-Math.sin(yaw) * Math.sin(pitch), Math.cos(pitch), Math.cos(yaw) * Math.sin(pitch));
        double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9, r = s.width() / 2;
        for (int i = 0; i < 8; i++) {
            Vec d = s.feet().add((i & 1) == 0 ? -r : r, (i & 2) == 0 ? 0 : s.height(), (i & 4) == 0 ? -r : r).sub(eye.position());
            double depth = dot(d, ahead);
            if (depth < .05) return new Look(0, 0, false);
            double x = dot(d, right) / (depth * tan * aspect), y = dot(d, up) / (depth * tan);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        double inside = part(x0, x1) * part(y0, y1);
        boolean blocked = true;
        for (double h : new double[] {.9, .5, .15}) blocked &= clear.applyAsDouble(eye.position(), s.feet().add(0, s.height() * h, 0)) < .97;
        return new Look((y1 - y0) / 2, inside, blocked);
    }

    private static double part(double from, double to) {
        return Math.max(0, Math.min(1, to) - Math.max(-1, from)) / Math.max(1e-6, to - from);
    }

    private static double dot(Vec a, Vec b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    /**
     * @param looks le sujet, image par image, {@code null} quand il n'est pas là ; vide si le plan n'a pas un sujet unique
     * @param light les images, réduites par {@link Reel}
     */
    public static List<Fault> judge(List<Look> looks, List<byte[]> light) {
        List<Fault> faults = new ArrayList<>();
        // Un Pokémon capturé disparaît : ses images d'après ne comptent pas.
        List<Look> seen = looks.stream().filter(java.util.Objects::nonNull).toList();
        if (!looks.isEmpty()) {
            long small = seen.stream().filter(l -> l.height < TINY).count(), cut = seen.stream().filter(l -> l.inside < INSIDE).count();
            long blocked = seen.stream().filter(l -> l.blocked && l.inside > 0).count();
            // Il faut le reconnaître tout de suite : un quart de seconde sans lui au début se remarque.
            boolean late = seen.size() >= 3 && seen.subList(0, 3).stream().allMatch(l -> l.blocked || l.inside < INSIDE / 2);
            if (seen.size() * 4 < looks.size() || blocked * 4 > seen.size() || late && seen.getFirst().blocked) faults.add(Fault.HIDDEN);
            if (cut * 4 > seen.size() || late && !seen.getFirst().blocked) faults.add(Fault.CUT);
            if (small * 3 > seen.size()) faults.add(Fault.SMALL);
        }
        double[] dark = light.stream().mapToDouble(Quality::dark).toArray();
        int jumps = 0;
        double total = 0;
        for (int i = 0; i < dark.length; i++) {
            total += dark[i];
            if (i > 0 && Math.abs(dark[i] - dark[i - 1]) > .12) jumps++;
        }
        if (dark.length > 0 && total / dark.length > .92) faults.add(Fault.BLACK);
        // Une caméra de combat change de place : quelques coupes vers une zone sombre sont normales.
        else if (jumps >= (looks.isEmpty() ? 5 : 2)) faults.add(Fault.FLICKER);
        return faults;
    }

    /** En dessous de cette clarté moyenne, sur 255, un plan est difficile à voir sur un téléphone en plein jour. */
    private static final double DIM = 48;

    /** Un plan de nuit : on y voit quelque chose, mais trop peu. */
    public static boolean dim(List<byte[]> light) {
        return !light.isEmpty() && light.stream().mapToDouble(Quality::mean).average().orElse(255) < DIM;
    }

    static double mean(byte[] cells) {
        int sum = 0;
        for (byte b : cells) sum += b & 0xFF;
        return sum / (double) cells.length;
    }

    private static double dark(byte[] cells) {
        int n = 0;
        for (byte b : cells) if ((b & 0xFF) < DARK) n++;
        return n / (double) cells.length;
    }
}
