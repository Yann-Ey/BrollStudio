package io.github.yanney.brollstudio.camera;

import io.github.yanney.brollstudio.math.Vec;

import java.util.List;

/** Ce que la caméra filme : les pieds, la taille et l'orientation du personnage (ou du groupe). */
public record Subject(Vec feet, double width, double height, double yaw) {
    /** Le plus petit volume qui contient tout le groupe, orienté comme le premier. */
    public static Subject group(List<Subject> all) {
        if (all.size() == 1) return all.getFirst();
        double x0 = 1e9, y0 = 1e9, z0 = 1e9, x1 = -1e9, y1 = -1e9, z1 = -1e9;
        for (Subject s : all) {
            double r = s.width / 2;
            x0 = Math.min(x0, s.feet.x() - r);
            x1 = Math.max(x1, s.feet.x() + r);
            y0 = Math.min(y0, s.feet.y());
            y1 = Math.max(y1, s.feet.y() + s.height);
            z0 = Math.min(z0, s.feet.z() - r);
            z1 = Math.max(z1, s.feet.z() + r);
        }
        return new Subject(new Vec((x0 + x1) / 2, y0, (z0 + z1) / 2), Math.hypot(x1 - x0, z1 - z0), y1 - y0, all.getFirst().yaw);
    }

    /** Suit sans à-coups : un personnage qui saute ne fait pas sauter l'image. */
    public Subject follow(Subject target, double amount) {
        return new Subject(feet.lerp(target.feet, amount), width + (target.width - width) * amount,
                height + (target.height - height) * amount, yaw + io.github.yanney.brollstudio.math.Ease.wrap(target.yaw - yaw) * amount);
    }
}
