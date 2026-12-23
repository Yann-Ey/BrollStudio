package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DescentTest {
    private final Descent descent = new Descent();

    @Test
    void shiftAloneLeavesTimeForAClick() {
        assertFalse(descent.sinks(true, false, false, 1000));
        assertFalse(descent.sinks(true, false, false, 1299));
        assertTrue(descent.sinks(true, false, false, 1300));
        assertFalse(descent.sinks(false, false, false, 1400));
        assertFalse(descent.sinks(true, false, false, 1500));
    }

    @Test
    void aClickKeepsTheCameraStillUntilShiftIsReleased() {
        descent.use();
        assertFalse(descent.sinks(true, false, false, 1000));
        assertFalse(descent.sinks(true, false, false, 9000));
        assertFalse(descent.sinks(true, true, false, 9100));
        descent.sinks(false, false, false, 9200);
        assertTrue(descent.sinks(true, true, false, 9300));
    }

    @Test
    void whoeverIsFlyingGoesDownAtOnce() {
        assertTrue(descent.sinks(true, true, false, 1000));
        assertTrue(descent.sinks(true, true, true, 1001));
    }

    /** D'un membre à l'autre, Maj tenue, la souris passe par le vide. */
    @Test
    void somethingUnderTheMouseHoldsTheCamera() {
        for (long t = 0; t < 5000; t += 50) assertFalse(descent.sinks(true, false, true, t));
        assertFalse(descent.sinks(true, false, false, 5100));
        assertFalse(descent.sinks(true, false, true, 5250));
        assertFalse(descent.sinks(true, false, false, 5400));
        assertTrue(descent.sinks(true, false, false, 5550));
    }
}
