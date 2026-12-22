package io.github.yanney.photostudio.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** La caméra de la dernière image : passe de l'écran au monde et du monde à l'écran. */
final class View {
    Vec3 eye = Vec3.ZERO;
    final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private final Matrix4f both = new Matrix4f(), back = new Matrix4f();

    void set(Camera camera, Matrix4f v, Matrix4f p) {
        eye = camera.getPosition();
        view.set(v);
        projection.set(p);
        both.set(p).mul(v);
        back.set(both).invert();
    }

    /** @param at par rapport à la caméra. @return x et y de 0 à 1, z la profondeur ; {@code null} derrière la caméra */
    Vector3f screen(Vector3f at) {
        Vector4f p = both.transform(new Vector4f(at, 1));
        return p.w <= .01f ? null : new Vector3f(p.x / p.w / 2 + .5f, .5f - p.y / p.w / 2, p.w);
    }

    /** Direction qui part de l'œil et passe par ce point de l'écran. */
    Vector3f ray(double x, double y) {
        Vector4f p = back.transform(new Vector4f((float) x * 2 - 1, 1 - (float) y * 2, 1, 1));
        return new Vector3f(p.x / p.w, p.y / p.w, p.z / p.w).normalize();
    }

    /** Direction du regard. */
    Vector3f forward() {
        return new Matrix4f(view).transpose().transformDirection(new Vector3f(0, 0, -1));
    }
}
