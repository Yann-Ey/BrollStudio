package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.model.Bones.Piece;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BonesTest {
    /** Un bipède façon Cobblemon : le corps tient tout, les bras et les jambes ont plusieurs morceaux. */
    private static final List<String> BIPED = List.of("body", "body/torso", "body/torso/neck", "body/torso/neck/head", "body/torso/neck/head/jaw", "body/torso/arm_left", "body/torso/arm_left/arm_left2", "body/torso/arm_left/arm_left2/hand_left",
            "body/torso/arm_right", "body/torso/arm_right/arm_right2", "body/torso/arm_right/arm_right2/hand_right", "body/torso/wing_left", "body/leg_left", "body/leg_left/leg_left2", "body/leg_left/leg_left2/foot_left", "body/leg_right", "body/leg_right/leg_right2");
    private static final List<String> DOG = List.of("body", "body/head", "body/leg_front_left", "body/leg_front_left/paw_front_left", "body/leg_front_right", "body/leg_front_right/paw_front_right", "body/leg_back_left", "body/leg_back_right", "body/tail");

    private static String one(List<String> keys, int slot) {
        List<Bones.Worn> all = Bones.wear(keys, slot, "");
        assertEquals(1, all.size(), all.toString());
        return all.getFirst().key();
    }

    @Test
    void bipedWearsLikeAPlayer() {
        assertEquals("body/torso/arm_right/arm_right2/hand_right", one(BIPED, 0));
        assertEquals("body/torso/arm_left/arm_left2/hand_left", one(BIPED, 1));
        assertEquals("body/torso/neck/head", one(BIPED, 5));
        assertEquals(List.of(new Bones.Worn("body/leg_left/leg_left2/foot_left", Piece.LEFT_FOOT), new Bones.Worn("body/leg_right/leg_right2", Piece.RIGHT_FOOT)), Bones.wear(BIPED, 2, ""));
        assertEquals(List.of(new Bones.Worn("body/leg_left", Piece.LEFT_LEG), new Bones.Worn("body/leg_right", Piece.RIGHT_LEG)), Bones.wear(BIPED, 3, ""));
        assertEquals(List.of(new Bones.Worn("body/torso", Piece.BODY), new Bones.Worn("body/torso/arm_left", Piece.LEFT_ARM), new Bones.Worn("body/torso/arm_right", Piece.RIGHT_ARM)), Bones.wear(BIPED, 4, ""));
    }

    @Test
    void fourLegsWearFourBootsAndHoldWithTheMouth() {
        assertEquals(4, Bones.wear(DOG, 2, "").size());
        assertEquals("body/leg_front_left/paw_front_left", Bones.wear(DOG, 2, "").getFirst().key());
        assertEquals(4, Bones.wear(DOG, 3, "").size());
        assertEquals("body/head", one(DOG, 0));
        assertEquals("body", one(DOG, 4));
    }

    @Test
    void somethingWithoutLimbsStillWearsAlmostEverything() {
        List<String> ball = List.of("body");
        assertEquals("body", one(ball, 0));
        assertEquals("body", one(ball, 5));
        assertEquals(Piece.WAIST, Bones.wear(ball, 3, "").getFirst().piece());
        assertTrue(Bones.wear(ball, 2, "").isEmpty());
        assertTrue(Bones.wear(List.of(), 5, "").isEmpty());
    }

    @Test
    void handPickedLimbWins() {
        assertEquals(List.of(new Bones.Worn("body/tail", Piece.HEAD)), Bones.wear(DOG, 5, "body/tail"));
        assertEquals(2, Bones.wear(DOG, 2, "body/leg_back_left").size());
        assertTrue(Bones.wear(DOG, 5, "body/horn").isEmpty());
    }

    @Test
    void capeLiesNearTheNeckOnFourLegs() {
        assertEquals("body/torso", Bones.back(BIPED));
        assertEquals("body", Bones.back(DOG));
        List<String> long4 = List.of("body", "body/torso", "body/torso/upper_torso", "body/torso/upper_torso/neck", "body/torso/upper_torso/neck/head", "body/leg_front_left", "body/leg_front_right", "body/leg_back_left", "body/leg_back_right");
        assertTrue(Bones.lying(long4));
        assertEquals("body/torso/upper_torso", Bones.back(long4));
    }

    @Test
    void armorAndCharmAreNotArms() {
        assertEquals("body", one(List.of("body", "body/armor_left", "body/charm_right"), 4));
    }
}
