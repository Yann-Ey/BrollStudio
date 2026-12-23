package io.github.yanney.photostudio.model;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ChainTest {
    /** Une chaîne comme le jeu en dessine : chaque membre est placé et tourné dans le repère du précédent. */
    private static final class Body {
        final Matrix4f root;
        final List<Vector3f> angles = new ArrayList<>();
        final float link;

        Body(Matrix4f root, int count, float link) {
            this.root = root;
            this.link = link;
            for (int i = 0; i < count; i++) angles.add(new Vector3f());
        }

        List<Chain.Link> links() {
            List<Chain.Link> all = new ArrayList<>();
            Matrix4f in = new Matrix4f(root);
            for (Vector3f a : angles) {
                Matrix4f at = place(in, a);
                all.add(new Chain.Link(new Matrix3f(in), new Vector3f(a), at.getTranslation(new Vector3f())));
                in = at;
            }
            return all;
        }

        private Matrix4f place(Matrix4f in, Vector3f a) {
            return new Matrix4f(in).translate(0, 0, link).rotateZYX(a.z, a.y, a.x);
        }

        Vector3f end() {
            Matrix4f in = new Matrix4f(root);
            for (Vector3f a : angles) in = place(in, a);
            return in.transformPosition(new Vector3f(0, 0, link / 2));
        }

        void pull(Vector3f to) {
            List<Vector3f> now = Chain.pull(links(), end(), to);
            angles.clear();
            angles.addAll(now);
        }

        float length() {
            return (angles.size() - .5f) * link * root.getScale(new Vector3f()).x;
        }

        /** Le plus fort pli entre deux membres, en degrés. */
        double sharpest() {
            double most = 0;
            for (Vector3f a : angles) most = Math.max(most, Math.toDegrees(new org.joml.Quaternionf().rotationZYX(a.z, a.y, a.x).angle()));
            return most > 180 ? 360 - most : most;
        }
    }

    /** Le jeu retourne ses modèles, et un personnage peut être tourné et agrandi. */
    private static Matrix4f standing(float yaw, float scale) {
        return new Matrix4f().translate(3, 70, -5).rotateY((float) Math.toRadians(yaw)).scale(scale).scale(-1, -1, 1);
    }

    @Test
    void theEndGoesWhereItIsPulled() {
        Random r = new Random(7);
        for (int count : new int[] {2, 5, 9, 20}) for (float scale : new float[] {.4f, 1, 3}) for (int i = 0; i < 20; i++) {
            Body b = new Body(standing(r.nextFloat() * 360, scale), count, .3f);
            for (Vector3f a : b.angles) a.set(r.nextFloat() * .3f, r.nextFloat() * .3f, r.nextFloat() * .3f);
            Vector3f base = b.links().getFirst().pivot();
            // N'importe où, à portée de la chaîne mais pas contre sa base.
            Vector3f way = new Vector3f(r.nextFloat() - .5f, r.nextFloat() - .5f, r.nextFloat() - .5f).normalize(b.length() * (.45f + .45f * r.nextFloat()));
            Vector3f to = new Vector3f(base).add(way);
            b.pull(to);
            assertEquals(0, b.end().distance(to), b.length() * .02, count + " membres, taille " + scale + ", essai " + i);
        }
    }

    @Test
    void theCurveStaysSmooth() {
        Body b = new Body(standing(30, 1), 10, .3f);
        Vector3f base = b.links().getFirst().pivot();
        b.pull(new Vector3f(base).add(0, b.length() * .7f, 0));
        assertTrue(b.sharpest() < 45, "pli de " + b.sharpest());
    }

    @Test
    void tooFarItStretchesTowardThePoint() {
        Body b = new Body(standing(0, 1), 8, .3f);
        Vector3f base = b.links().getFirst().pivot(), to = new Vector3f(base).add(4, 9, 1);
        b.pull(to);
        Vector3f got = b.end().sub(base);
        assertTrue(got.length() > b.length() * .95, "tendue à " + got.length() / b.length());
        assertTrue(Math.toDegrees(got.angle(to.sub(base))) < 6);
    }

    @Test
    void pullingNowhereChangesNothing() {
        Body b = new Body(standing(120, 2), 6, .3f);
        for (Vector3f a : b.angles) a.set(.2f, -.4f, .1f);
        List<Vector3f> now = Chain.pull(b.links(), b.end(), b.end());
        for (int i = 0; i < now.size(); i++) assertEquals(0, now.get(i).distance(b.angles.get(i)), 1e-3);
    }

    // Les noms des membres de Cobblemon

    private static int usual(String path) {
        List<String> keys = new ArrayList<>();
        for (int i = path.indexOf('/'); i >= 0; i = path.indexOf('/', i + 1)) keys.add(path.substring(0, i));
        keys.add(path);
        return Chain.usual(Chain.line(keys, path));
    }

    @Test
    void theWholeTailIsFoundByItsNames() {
        assertEquals(5, usual("body/tail/tail2/tail3/tail4/tail5"));
        assertEquals(4, usual("body/torso/arm_left/arm_left2/arm_left3/hand_left"));
        assertEquals(7, usual("body/tail/tail2/tail3/tail4/tail_rattle/tail_rattle2/tail_rattle3"));
        assertEquals(6, usual("body/torso/segment1/segment1_squish/segment2/segment3/segment3_squish/tail_blade"));
        assertEquals(4, usual("body/neck/neck2/neck3/head"));
        assertEquals(6, usual("body/torso/segment1/segment/segment2/tail1/tail/tail2"));
        assertEquals(4, usual("body/top_body/top_body2/top_body3/chest"));
        // Un rocher d'Onix est posé au bout de chaque segment.
        assertEquals(4, usual("body/segment1/segment2/segment3/boulder3"));
        assertEquals(7, usual("bodyseg10/bodyseg1/bone/bodyseg2/bodyseg3/bodyseg4/seg10/seg11/seg12/tip"));
        assertEquals(1, usual("body"));
        assertEquals(1, usual("body/torso/eyes"));
    }

    @Test
    void theLineGoesFromTheLimbToTheBody() {
        List<String> keys = List.of("body", "body/tail", "body/tail/tail2", "body/tail/hidden/tail3", "body/head");
        assertEquals(List.of("body/tail/hidden/tail3", "body/tail", "body"), Chain.line(keys, "body/tail/hidden/tail3"));
    }
}
