package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Lens;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** La caméra de la dernière image, avec sa place dans le monde. */
final class View extends Lens {
    Vec3 eye = Vec3.ZERO;

    void set(Camera camera, Matrix4f v, Matrix4f p) {
        eye = camera.getPosition();
        set(v, p);
    }
}
