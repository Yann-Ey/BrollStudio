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
        Matrix3f back = unscaled(parent).transpose();
        Vector3f a = back.transform(new Vector3f(from)).normalize(), b = back.transform(new Vector3f(to)).normalize();
        Quaternionf turn = new Quaternionf().rotationTo(a, b).mul(new Quaternionf().rotationZYX(rotation.z, rotation.y, rotation.x));
        return angles(turn, rotation);
    }

    /** Le même repère sans l'échelle du personnage, qui ne doit pas entrer dans une rotation. */
    static Matrix3f unscaled(Matrix3f basis) {
        return new Matrix3f(basis).scale(1 / basis.getColumn(0, new Vector3f()).length(), 1 / basis.getColumn(1, new Vector3f()).length(), 1 / basis.getColumn(2, new Vector3f()).length());
    }

    /** Les trois angles d'une rotation, dans l'ordre de Minecraft. */
    public static Vector3f angles(Quaternionf turn) {
        // Par une matrice : demandé au quaternion, x est faux dans la version de JOML livrée avec Minecraft 1.21.1.
        return new Matrix3f().rotation(turn).getEulerAnglesZYX(new Vector3f());
    }

    /** Les mêmes, écrits au plus près des anciens. */
    static Vector3f angles(Quaternionf turn, Vector3f old) {
        Vector3f angles = angles(turn);
        return new Vector3f(near(angles.x, old.x), near(angles.y, old.y), near(angles.z, old.z));
    }

    /** Le même angle, écrit au plus près de l'ancien : les réglages ne sautent pas de 180 à -180. */
    private static float near(float angle, float old) {
        float turn = (float) (Math.PI * 2);
        return angle + Math.round((old - angle) / turn) * turn;
    }
}
