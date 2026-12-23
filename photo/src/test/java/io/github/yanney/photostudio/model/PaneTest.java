package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaneTest {
    private static int[] frame(Pane p) {
        return new int[] {p.left, p.top, p.right, p.bottom};
    }

    @Test
    void inTheWholeWindowNothingMoves() {
        for (double aspect : new double[] {16 / 9., 1, 9 / 16., 21 / 9.}) {
            Pane p = Pane.whole(960, 540, aspect);
            assertEquals(480, p.x(.5), 1e-4);
            assertEquals(135, p.y(.25), 1e-4);
            assertEquals(.75, p.u(720), 1e-9);
            assertEquals(.1, p.v(54), 1e-9);
            assertEquals(540, p.tall(), 1e-9);
        }
        assertArrayEquals(new int[] {210, 0, 750, 540}, frame(Pane.whole(960, 540, 1)));
    }

    /** Un écran 1920 × 1080 : le menu prend 300 pixels à gauche, la troupe 30 à droite, les outils 24 en bas. */
    @Test
    void besideTheMenuTheWholePhotoShows() {
        assertArrayEquals(new int[] {300, 81, 930, 435}, frame(Pane.within(960, 540, 16 / 9., 300, 0, 930, 516)));
        for (double aspect : new double[] {16 / 9., 1, 9 / 16., 21 / 9., 4 / 5.}) {
            Pane p = Pane.within(960, 540, aspect, 300, 0, 930, 516);
            assertTrue(p.left >= 300 && p.top >= 0 && p.right <= 930 && p.bottom <= 516);
            assertTrue(p.left == 300 && p.right == 930 || p.top == 0 && p.bottom == 516, "La photo remplit la place dans un sens");
            assertEquals(aspect, (double) (p.right - p.left) / (p.bottom - p.top), .01);
            // Ses coins sont ceux du cadre dans l'image du jeu.
            int[] f = Framing.frame(960, 540, aspect);
            assertEquals(f[0] / 960., p.u(p.left), 1e-9);
            assertEquals((f[1] + f[3]) / 540., p.v(p.bottom), 1e-9);
        }
    }

    @Test
    void thereAndBack() {
        Pane p = Pane.within(1130, 720, 1.5, 300, 0, 1100, 696);
        for (double part : new double[] {-.2, 0, .3, .5, 1, 1.4}) {
            assertEquals(part, p.u(p.x(part)), 1e-6);
            assertEquals(part, p.v(p.y(part)), 1e-6);
        }
        assertTrue(p.holds(p.x(.5), p.y(.5)));
        assertFalse(p.holds(p.x(.5), p.y(-.1)));
    }

    /** Une fenêtre minuscule ne laisse aucune place : rien ne doit se diviser par zéro. */
    @Test
    void aTinyWindowStillWorks() {
        Pane p = Pane.within(320, 240, 16 / 9., 214, 0, 200, 216);
        assertEquals(.5, p.u(p.x(.5)), 1e-6);
        assertTrue(p.right > p.left && p.bottom > p.top);
    }
}
