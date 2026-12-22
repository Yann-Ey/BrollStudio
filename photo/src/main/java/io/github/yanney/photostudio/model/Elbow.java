package io.github.yanney.photostudio.model;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Le coude ou le genou d'un membre que Minecraft dessine d'un seul bloc. Repère du membre, en pixels, y vers le bas.
 * @param angle en radians, @param hx et @param hz la direction, à plat, où part le bas du membre
 */
public record Elbow(float x, float y, float z, float angle, float hx, float hz) {
    /** Au-delà, l'avant-bras rentre dans le bras. */
    public static final float MOST = 150;
    /** Le pli ne mange pas plus que cette longueur de chaque côté. */
    private static final float FOLD = 5;

    /** @param to en degrés : 0 plie un bras vers l'avant et une jambe vers l'arrière */
    public static Elbow of(float x, float y, float z, float bend, float to, boolean leg) {
        double turn = Math.toRadians(to), way = leg ? 1 : -1;
        return new Elbow(x, y, z, (float) Math.toRadians(Math.clamp(bend, 0, MOST)), (float) (-way * Math.sin(turn)), (float) (way * Math.cos(turn)));
    }

    /** Les réglages qui amènent le bas du membre dans cette direction. @return l'angle et le sens, en degrés */
    public static float[] toward(Vector3f direction, float oldTo, boolean leg) {
        Vector3f d = new Vector3f(direction).normalize();
        float bend = (float) Math.toDegrees(Math.acos(Math.clamp(d.y, -1, 1)));
        // Presque droit, le sens n'a plus de sens : on garde l'ancien.
        float to = Math.hypot(d.x, d.z) < .03 ? oldTo : (float) Math.toDegrees(leg ? Math.atan2(-d.x, d.z) : Math.atan2(d.x, -d.z));
        return new float[] {Math.min(MOST, bend), to};
    }

    private Quaternionf turn() {
        return new Quaternionf().rotationAxis(angle, hz, 0, -hx);
    }

    /** Un point du bas du membre, après le pli. */
    public Vector3f lower(Vector3f p) {
        return turn().transform(new Vector3f(p).sub(x, y, z)).add(x, y, z);
    }

    public Vector3f normal(Vector3f n) {
        return turn().transform(new Vector3f(n));
    }

    /** Un point du pli : les deux moitiés se rejoignent sur le plan qui coupe l'angle en deux, sans trou ni épaisseur perdue. */
    public Vector3f fold(float px, float pz) {
        double shift = -((px - x) * hx + (pz - z) * hz) * Math.tan(angle / 2);
        return new Vector3f(px, y + (float) Math.clamp(shift, -FOLD, FOLD), pz);
    }

    /** Le même mouvement pour l'objet tenu, en blocs. */
    public Matrix4f matrix() {
        return new Matrix4f().translate(x / 16, y / 16, z / 16).rotate(turn()).translate(-x / 16, -y / 16, -z / 16);
    }
}
