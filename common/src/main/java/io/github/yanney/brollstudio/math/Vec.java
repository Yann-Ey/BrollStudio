package io.github.yanney.brollstudio.math;

/** Point ou direction, sans dépendre de Minecraft (les deux versions n'ont pas les mêmes classes). */
public record Vec(double x, double y, double z) {
    public static final Vec ZERO = new Vec(0, 0, 0);

    public Vec add(double dx, double dy, double dz) {
        return new Vec(x + dx, y + dy, z + dz);
    }

    public Vec add(Vec o) {
        return add(o.x, o.y, o.z);
    }

    public Vec sub(Vec o) {
        return new Vec(x - o.x, y - o.y, z - o.z);
    }

    public Vec scale(double f) {
        return new Vec(x * f, y * f, z * f);
    }

    public double length() {
        return Math.sqrt(x * x + y * y + z * z);
    }

    public Vec lerp(Vec to, double t) {
        return new Vec(x + (to.x - x) * t, y + (to.y - y) * t, z + (to.z - z) * t);
    }

    /** Direction horizontale d'un angle de Minecraft (0 = sud, 90 = ouest). */
    public static Vec heading(double yaw) {
        double r = Math.toRadians(yaw);
        return new Vec(-Math.sin(r), 0, Math.cos(r));
    }

    /** Angle de Minecraft qui regarde dans cette direction. */
    public double yaw() {
        return Math.toDegrees(Math.atan2(-x, z));
    }

    public double pitch() {
        return -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z)));
    }

    /** Du repère d'une scène (x à droite, z devant) vers le monde. */
    public Vec toWorld(Vec origin, double yaw) {
        Vec forward = heading(yaw);
        return new Vec(origin.x + forward.x * z - forward.z * x, origin.y + y, origin.z + forward.z * z + forward.x * x);
    }
}
