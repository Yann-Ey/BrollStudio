package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.Studio;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandleTest {
    private static final int W = 640, H = 360;

    /** Une caméra qui regarde vers -z, un peu de haut. */
    private static Lens lens() {
        Lens l = new Lens();
        l.set(new Matrix4f().rotateX((float) Math.toRadians(20)), new Matrix4f().perspective((float) Math.toRadians(50), W / (float) H, .05f, 200));
        return l;
    }

    private static Gizmo gizmo(Gizmo.Tool tool) {
        return new Gizmo(lens(), Pane.whole(W, H, 1), tool, new Vector3f(.5f, -2, -5), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1));
    }

    private static double[] pixel(Vector3f at) {
        Vector3f s = lens().screen(at);
        return new double[] {s.x * W, s.y * H};
    }

    @Test
    void anArrowFollowsTheMouse() {
        for (int axis = 0; axis < 3; axis++) {
            Vector3f way = new Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0), center = new Vector3f(.5f, -2, -5);
            double[] from = pixel(new Vector3f(way).mul(.3f).add(center)), to = pixel(new Vector3f(way).mul(1.7f).add(center));
            assertEquals(1.4, gizmo(Gizmo.Tool.MOVE).pull(axis, from[0], from[1]).to(to[0], to[1]), .01);
        }
    }

    @Test
    void theArrowUnderTheMouseIsTheOneGrabbed() {
        Gizmo g = gizmo(Gizmo.Tool.MOVE);
        for (int axis = 0; axis < 3; axis++) {
            float[] shaft = g.lines(axis).getFirst();
            assertEquals(axis, g.over(shaft[2], shaft[3]));
        }
        assertEquals(-1, g.over(10, 10));
        double[] middle = pixel(new Vector3f(.5f, -2, -5));
        assertEquals(Gizmo.CENTER, g.over(middle[0], middle[1]));
    }

    @Test
    void aRingTurnsWithTheMouse() {
        Vector3f center = new Vector3f(.5f, -2, -5);
        Gizmo.Pull p = gizmo(Gizmo.Tool.TURN).pull(1, pixel(new Vector3f(center).add(.8f, 0, 0))[0], pixel(new Vector3f(center).add(.8f, 0, 0))[1]);
        double last = 0;
        // Plus d'un tour complet, sans revenir en arrière.
        for (int degrees = 10; degrees <= 400; degrees += 10) {
            Vector3f at = new Vector3f(.8f, 0, 0).rotateY((float) Math.toRadians(degrees)).add(center);
            last = p.to(pixel(at)[0], pixel(at)[1]);
        }
        assertEquals(400, Math.toDegrees(last), .5);
    }

    @Test
    void aRingSeenFromTheSideStillTurns() {
        Lens flat = new Lens();
        flat.set(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(50), W / (float) H, .05f, 200));
        Gizmo g = new Gizmo(flat, Pane.whole(W, H, 1), Gizmo.Tool.TURN, new Vector3f(0, 0, -5), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1));
        double turned = g.pull(1, W / 2., H / 2.).to(W / 2. + 42, H / 2.);
        assertEquals(1, turned, .15);
    }

    @Test
    void stepsLandOnTheGrid() {
        assertEquals(12.25, Gizmo.snap(12.31, .25), 1e-9);
        assertEquals(12.31, Gizmo.snap(12.31, 0), 1e-9);
        assertEquals(-45, Gizmo.snap(-41, 15), 1e-9);
    }

    @Test
    void anElbowKeepsItsLength() {
        for (float to : new float[] {0, 90, -135}) {
            Elbow e = Elbow.of(-1, 4, 0, 90, to, false);
            assertEquals(6, e.lower(new Vector3f(-1, 10, 0)).distance(-1, 4, 0), 1e-4);
        }
        // Un bras plie vers l'avant (z négatif), une jambe vers l'arrière.
        assertTrue(Elbow.of(0, 4, 0, 90, 0, false).lower(new Vector3f(0, 10, 0)).z < -5.9);
        assertTrue(Elbow.of(0, 6, 0, 90, 0, true).lower(new Vector3f(0, 12, 0)).z > 5.9);
    }

    /** Vu du haut du membre ou du bas, le pli est au même endroit : aucun trou. */
    @Test
    void bothHalvesMeet() {
        Elbow e = Elbow.of(-1, 4, 0, 80, 35, false), back = Elbow.of(-1, 4, 0, 80, 35, false);
        for (float x : new float[] {-3, 1}) {
            for (float z : new float[] {-2, 2}) {
                Vector3f fold = e.fold(x, z);
                // Depuis la moitié du bas, le même point est en face, décalé dans l'autre sens.
                Vector3f same = back.lower(new Vector3f(x, 8 - fold.y, z));
                assertEquals(0, same.distance(fold), 1e-3);
            }
        }
    }

    @Test
    void draggingAHandFindsItsElbow() {
        for (boolean leg : new boolean[] {false, true}) {
            for (float to : new float[] {0, 50, -120}) {
                Vector3f hand = Elbow.of(0, 4, 0, 70, to, leg).lower(new Vector3f(0, 10, 0)).sub(0, 4, 0);
                float[] found = Elbow.toward(hand, 0, leg);
                assertEquals(70, found[0], .01);
                assertEquals(to, found[1], .01);
            }
        }
        assertEquals(33, Elbow.toward(new Vector3f(0, 1, 0), 33, false)[1]);
    }

    @Test
    void aFoldedLimbIsKeptAndMirrored() {
        Limb l = new Limb();
        l.bend = 40;
        l.bendTo = 25;
        l.sx = 2;
        Figure f = new Figure();
        f.limb(Poses.RIGHT_ARM, l);
        PhotoScene s = new PhotoScene();
        s.add(f);
        Figure read = PhotoScene.fromJson(s.toJson()).figures.getFirst();
        assertEquals(l, read.limb(Poses.RIGHT_ARM));
        assertEquals(l, l.copy());
        read.mirror();
        assertEquals(-25, read.limb(Poses.LEFT_ARM).bendTo);
        assertEquals(2, read.limb(Poses.LEFT_ARM).sx);
        assertNotEquals(l, new Limb());
    }

    /** Une scène de la version d'avant n'a pas ces réglages : ses membres gardent leur taille. */
    @Test
    void olderScenesKeepTheirShape() {
        PhotoScene s = PhotoScene.fromJson("{\"figures\":[{\"role\":\"player:\",\"limbs\":{\"head\":{\"rx\":10,\"scale\":2}}}]}");
        Limb head = s.figures.getFirst().limb("head");
        assertEquals(1, head.sx);
        assertEquals(2, head.scale);
        assertEquals(0, head.bend);
    }

    @Test
    void aGroupTurnsAroundItsLeader() {
        Studio studio = new Studio(null, java.nio.file.Path.of("absent"));
        for (double[] at : List.of(new double[] {10, 5}, new double[] {10, 8})) {
            Figure f = new Figure();
            f.x = at[0];
            f.z = at[1];
            studio.scene.add(f);
        }
        studio.select(1);
        studio.also.add(2);
        studio.orbit(90);
        assertEquals(7, studio.scene.find(2).x, 1e-9);
        assertEquals(5, studio.scene.find(2).z, 1e-9);
        assertEquals(10, studio.scene.find(1).x);
    }
}
