package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FitTest {
    private static final double ASPECT = 16 / 9.;

    /** Un sujet fait de points, dans un monde vide ou posé sur un sol plat. */
    private static class Dots implements Fit.Eye {
        final List<Vec> all = new ArrayList<>();
        /** La hauteur du sol, ou rien. */
        Double ground;
        /** Un mur derrière la caméra, à cette distance vers z négatif. */
        Double wall;
        int looks;

        static Dots box(Vec from, Vec to) {
            Dots d = new Dots();
            for (int i = 0; i < 8; i++) d.all.add(new Vec((i & 1) == 0 ? from.x() : to.x(), (i & 2) == 0 ? from.y() : to.y(), (i & 4) == 0 ? from.z() : to.z()));
            return d;
        }

        @Override
        public float[] see(PhotoScene.Shot s) {
            looks++;
            Lens lens = new Lens();
            lens.set(new Matrix4f().rotation(s.turn().conjugate()), new Matrix4f().perspective((float) Math.toRadians(s.fov), (float) ASPECT, .05f, 1000));
            float edge = (float) (Fit.WIDE - 1) / 2;
            float[] r = {9, 9, -9, -9};
            for (Vec v : all) {
                Vec d = v.sub(s.position());
                Vector3f p = lens.screen(new Vector3f((float) d.x(), (float) d.y(), (float) d.z()));
                // Derrière la caméra : l'image serait pleine.
                if (p == null) return new float[] {-edge, -edge, 1 + edge, 1 + edge};
                r[0] = Math.min(r[0], p.x);
                r[1] = Math.min(r[1], p.y);
                r[2] = Math.max(r[2], p.x);
                r[3] = Math.max(r[3], p.y);
            }
            for (int i = 0; i < 4; i++) r[i] = Math.clamp(r[i], -edge, 1 + edge);
            return r[0] == r[2] || r[1] == r[3] ? null : r;
        }

        @Override
        public double free(Vec from, Vec to) {
            double free = 1;
            if (ground != null && to.y() < ground) free = (from.y() - ground) / (from.y() - to.y());
            if (wall != null && to.z() < wall) free = Math.min(free, (from.z() - wall) / (from.z() - to.z()));
            return free;
        }

        @Override
        public Vec middle() {
            Vec sum = Vec.ZERO;
            for (Vec v : all) sum = sum.add(v);
            return sum.scale(1. / all.size());
        }

        @Override
        public double size() {
            return all.stream().mapToDouble(v -> v.sub(middle()).length()).max().orElse(1);
        }
    }

    private static PhotoScene.Shot looking(float yaw, float pitch, float fov) {
        PhotoScene.Shot s = new PhotoScene.Shot();
        s.yaw = yaw;
        s.pitch = pitch;
        s.fov = fov;
        return s;
    }

    private static final double MARGIN = .08;

    /** Le sujet touche exactement la marge d'un côté, et il est centré là où on l'a demandé. */
    private static void fills(float[] r, double place) {
        double air = Math.min(place, 1 - place) - (r[2] - r[0]) / 2, over = .5 - (r[3] - r[1]) / 2;
        assertEquals(MARGIN, Math.min(air * ASPECT, over), .006);
        assertEquals(place, (r[0] + r[2]) / 2, .006);
        assertEquals(.5, (r[1] + r[3]) / 2, .006);
    }

    @Test
    void aStandingSubjectFillsTheHeight() {
        for (float yaw : new float[] {0, 73, -140}) for (float pitch : new float[] {-18, 0, 25}) for (float fov : new float[] {20, 50, 85}) for (double place : Fit.PLACE) {
            Dots d = Dots.box(new Vec(10, 64, -3), new Vec(10.6, 65.8, -2.4));
            PhotoScene.Shot s = looking(yaw, pitch, fov);
            assertTrue(Fit.settle(s, ASPECT, place, MARGIN, d));
            fills(d.see(s), place);
            assertEquals(yaw, s.yaw);
            assertEquals(fov, s.fov, 1e-3);
        }
    }

    @Test
    void aWideSubjectFillsTheWidth() {
        Dots d = Dots.box(new Vec(-4, 0, 0), new Vec(4, 1, 1));
        PhotoScene.Shot s = looking(180, 0, 50);
        assertTrue(Fit.settle(s, ASPECT, .5, MARGIN, d));
        float[] r = d.see(s);
        fills(r, .5);
        assertTrue(r[3] - r[1] < .4);
    }

    /** Un long serpent qui vient vers la caméra, dont la hitbox ne dit presque rien. */
    @Test
    void aLongSnakeTowardTheCameraFits() {
        Dots d = new Dots() {
            @Override
            public Vec middle() {
                return new Vec(0, 1, 0);
            }

            @Override
            public double size() {
                return 1;
            }
        };
        for (int i = 0; i < 40; i++) d.all.add(new Vec(Math.sin(i * .4) * 2, 1 + i * .15 + Math.cos(i * .4), -i * .4));
        for (float fov : new float[] {30, 60, 90}) for (double place : Fit.PLACE) {
            PhotoScene.Shot s = looking(20, -10, fov);
            assertTrue(Fit.settle(s, ASPECT, place, MARGIN, d));
            fills(d.see(s), place);
        }
        assertTrue(d.looks < 220, d.looks + " essais");
    }

    /** D'en bas, la caméra ne passe pas sous terre : elle s'approche et ouvre son angle. */
    @Test
    void theGroundOpensTheLens() {
        Dots d = Dots.box(new Vec(-2.5, 0, 0), new Vec(2.5, 1.6, 1));
        d.ground = 0.;
        PhotoScene.Shot s = looking(180, -18, 40);
        assertTrue(Fit.settle(s, ASPECT, .5, MARGIN, d));
        assertTrue(s.y > 0, "sous terre : " + s.y);
        assertTrue(s.fov > 45, "angle " + s.fov);
        fills(d.see(s), .5);
    }

    @Test
    void aWallBehindTheCameraOpensTheLensButNotForever() {
        Dots d = Dots.box(new Vec(-1, 0, 0), new Vec(1, 4, 1));
        d.wall = -2.5;
        PhotoScene.Shot s = looking(0, 0, 50);
        assertTrue(Fit.settle(s, ASPECT, 1 / 3., MARGIN, d));
        assertTrue(s.z > -2.5, "dans le mur : " + s.z);
        fills(d.see(s), 1 / 3.);
        d.wall = -.6;
        s = looking(0, 0, 50);
        assertTrue(Fit.settle(s, ASPECT, .5, MARGIN, d));
        assertTrue(s.z > -.6);
        assertEquals(Fit.MOST, s.fov, .01);
    }

    @Test
    void nothingToSeeLeavesTheCameraAlone() {
        Dots d = new Dots();
        d.all.add(new Vec(5, 5, 5));
        PhotoScene.Shot s = looking(10, 0, 50), before = s.copy();
        assertFalse(Fit.settle(s, ASPECT, .5, MARGIN, d));
        assertTrue(s.same(before));
    }

    @Test
    void theRectangleOfAnImageStartsAtTheTop() {
        java.nio.ByteBuffer image = java.nio.ByteBuffer.allocate(10 * 5 * 4);
        assertNull(Pixels.bounds(image, 10, 5));
        // La carte graphique range la ligne du bas en premier.
        image.put((0 * 10 + 2) * 4 + 3, (byte) 255);
        image.put((3 * 10 + 6) * 4 + 3, (byte) 90);
        image.put((4 * 10 + 9) * 4 + 3, (byte) 3);
        assertArrayEquals(new float[] {.2f, .2f, .7f, 1}, Pixels.bounds(image, 10, 5), 1e-6f);
    }

    private static Figure body(float yaw) {
        Figure f = new Figure();
        f.role = Figure.MOB + "cow";
        f.yaw = yaw;
        return f;
    }

    @Test
    void theSideIsTheOneTheSubjectLooksAt() {
        // Vers où il regarde dans l'image : le côté droit de la caméra est à +90 degrés de son regard.
        for (float facing : new float[] {0, 130, -75}) {
            assertEquals(0, across(facing, Fit.Side.FRONT.yaw(facing)), 1e-6);
            assertTrue(across(facing, Fit.Side.LEFT.yaw(facing)) < -.5);
            assertTrue(across(facing, Fit.Side.PROFILE_RIGHT.yaw(facing)) > .99);
        }
        assertEquals(90, Fit.facing(List.of(body(80), body(100))), 1e-3);
        assertEquals(180, Math.abs(Fit.facing(List.of(body(170), body(-170)))), 1e-3);
        assertEquals(20, Fit.facing(List.of(body(20), body(200))), 1e-3);
    }

    private static double across(float facing, float camera) {
        Vec look = Vec.heading(facing), right = Vec.heading(camera + 90);
        return look.x() * right.x() + look.z() * right.z();
    }
}
