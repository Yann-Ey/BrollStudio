package io.github.yanney.photostudio.model;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Tourne un membre pour que le point attrapé suive la souris. */
public final class Grip {
    private Grip() {}

    /**
     * @param parent   rotation du parent du membre, du modèle vers le monde
     * @param rotation rotation actuelle du membre (x, y, z en radians, ordre de Minecraft)
     * @param from     du pivot au point attrapé, dans le monde
     * @param to       du pivot à l'endroit voulu
     * @return la nouvelle rotation, en radians
     */
    public static Vector3f drag(Matrix3f parent, Vector3f rotation, Vector3f from, Vector3f to) {
        if (from.lengthSquared() < 1e-8f || to.lengthSquared() < 1e-8f) return new Vector3f(rotation);
        Matrix3f basis = new Matrix3f(parent);
        // L'échelle du personnage ne doit pas entrer dans la rotation.
        basis.scale(1 / basis.getColumn(0, new Vector3f()).length(), 1 / basis.getColumn(1, new Vector3f()).length(), 1 / basis.getColumn(2, new Vector3f()).length());
        Matrix3f back = new Matrix3f(basis).transpose();
        Vector3f a = back.transform(new Vector3f(from)).normalize(), b = back.transform(new Vector3f(to)).normalize();
        Quaternionf turn = new Quaternionf().rotationTo(a, b).mul(new Quaternionf().rotationZYX(rotation.z, rotation.y, rotation.x));
        Vector3f angles = turn.getEulerAnglesZYX(new Vector3f());
        return new Vector3f(near(angles.x, rotation.x), near(angles.y, rotation.y), near(angles.z, rotation.z));
    }

    /** Le même angle, écrit au plus près de l'ancien : les réglages ne sautent pas de 180 à -180. */
    private static float near(float angle, float old) {
        float turn = (float) (Math.PI * 2);
        return angle + Math.round((old - angle) / turn) * turn;
    }
}
