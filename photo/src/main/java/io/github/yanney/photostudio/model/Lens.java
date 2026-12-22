package io.github.yanney.photostudio.model;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** La caméra de la dernière image : passe de l'écran au monde et du monde à l'écran. Tout est compté depuis l'œil. */
public class Lens {
    public final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private final Matrix4f both = new Matrix4f(), back = new Matrix4f();

    public void set(Matrix4f v, Matrix4f p) {
        view.set(v);
        projection.set(p);
        both.set(p).mul(v);
        back.set(both).invert();
    }

    /** @return x et y de 0 à 1, z la profondeur ; {@code null} derrière la caméra */
    public Vector3f screen(Vector3f at) {
        Vector4f p = both.transform(new Vector4f(at, 1));
        return p.w <= .01f ? null : new Vector3f(p.x / p.w / 2 + .5f, .5f - p.y / p.w / 2, p.w);
    }

    /** Direction qui part de l'œil et passe par ce point de l'écran. */
    public Vector3f ray(double x, double y) {
        Vector4f p = back.transform(new Vector4f((float) x * 2 - 1, 1 - (float) y * 2, 1, 1));
        return new Vector3f(p.x / p.w, p.y / p.w, p.z / p.w).normalize();
    }

    /** Direction du regard. */
    public Vector3f forward() {
        return new Matrix4f(view).transpose().transformDirection(new Vector3f(0, 0, -1));
    }
}
