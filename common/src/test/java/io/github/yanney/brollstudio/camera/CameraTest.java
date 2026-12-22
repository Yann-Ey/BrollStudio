package io.github.yanney.brollstudio.camera;

import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CameraTest {
    private static final Subject PIKACHU = new Subject(new Vec(10, 64, -5), .5, .5, 40), WAILORD = new Subject(new Vec(10, 64, -5), 9, 7, 40);

    /** Le centre du sujet est toujours devant la caméra et dans l'image. */
    @Test
    void keepsSubjectInFrame() {
        for (CameraMove m : CameraMove.values()) for (Subject s : List.of(PIKACHU, WAILORD)) for (int i = 0; i <= 20; i++) {
            CameraPose p = m.at(i / 20.0, s, 16 / 9.0, 1, s.yaw());
            Vec to = s.feet().add(0, s.height() * .55, 0).sub(p.position());
            double yaw = Math.abs(io.github.yanney.brollstudio.math.Ease.wrap(to.yaw() - p.yaw())), pitch = Math.abs(to.pitch() - p.pitch());
            assertTrue(pitch < p.fov() / 2 && yaw < 48, m + " " + i + " yaw " + yaw + " pitch " + pitch);
            assertTrue(to.length() > 1, m + " trop près");
        }
    }

    @Test
    void sceneAxesMatchMinecraft() {
        // Yaw 0 regarde vers le sud (+z) ; la droite est alors à l'ouest (-x).
        Vec v = new Vec(1, 0, 3).toWorld(Vec.ZERO, 0);
        assertEquals(-1, v.x(), 1e-9);
        assertEquals(3, v.z(), 1e-9);
        assertEquals(35, Vec.heading(35).yaw(), 1e-9);
    }
}
