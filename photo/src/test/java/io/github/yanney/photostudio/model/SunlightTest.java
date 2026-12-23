package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Ease;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SunlightTest {
    /** Le soleil tel que le jeu et Iris le placent : le ciel tourné, un quart de tour, la course penchée, puis l'heure. */
    private static Vector3f sun(double angle, float tilt, float turn) {
        return new Matrix4f().rotateY((float) Math.toRadians(turn - 90)).rotateZ((float) Math.toRadians(tilt)).rotateX((float) angle).transformDirection(new Vector3f(0, 1, 0));
    }

    private static double skyAngle(long hour) {
        double d = hour / 24000.0 - .25;
        d -= Math.floor(d);
        return (d * 2 + .5 - Math.cos(d * Math.PI) / 2) / 3 * 2 * Math.PI;
    }

    @Test
    void theLightComesFromTheSideAskedFor() {
        for (Sunlight.Moment m : Sunlight.Moment.values()) for (float tilt : new float[] {-40, -25, 30}) for (float camera : new float[] {0, 73, -160}) for (Sunlight.Side side : Sunlight.Side.values()) {
            float turn = Sunlight.turn(Sunlight.heading(m.hour, tilt), camera, side.at);
            Vector3f light = sun(skyAngle(m.hour), tilt, turn);
            if (light.y < 0) light.negate();
            double yaw = Math.toDegrees(Math.atan2(-light.x, light.z));
            assertEquals(0, Ease.wrap(yaw - camera - side.at), .01, m + " " + tilt + " " + camera + " " + side);
            assertEquals(side.at, Ease.wrap(Sunlight.side(Sunlight.heading(m.hour, tilt), camera, turn) - side.at) + side.at, .01);
        }
    }

    @Test
    void theMoonLightsTheNight() {
        assertTrue(Sunlight.moon(Sunlight.Moment.NIGHT.hour));
        assertFalse(Sunlight.moon(Sunlight.Moment.DUSK.hour));
        assertFalse(Sunlight.moon(Sunlight.Moment.MORNING.hour));
        // Le soir, le soleil est à l'ouest ; le matin, à l'est.
        assertEquals(90, Sunlight.heading(12100, 0), 1e-3);
        assertEquals(-90, Sunlight.heading(1500, 0), 1e-3);
        // En début de nuit, la lune monte à l'est.
        assertEquals(-90, Sunlight.heading(15000, 0), 1e-3);
    }

    @Test
    void theLastDuskLightIsLow() {
        double up = Math.toDegrees(Math.asin(sun(skyAngle(Sunlight.Moment.DUSK.hour), -40, 0).y));
        assertTrue(up > 4 && up < 14, "hauteur " + up);
    }
}
