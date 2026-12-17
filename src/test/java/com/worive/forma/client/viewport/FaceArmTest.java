package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FaceArmTest {

    @Test
    public void oppositeHandlesKeepTheSameReachAsTheCameraMoves() {
        FaceArm right = FaceArm.project(121, 92, 0.25, 0, 1);
        assertEquals(new FaceArm(121, 92, 181, 92), right);
        assertEquals(right, FaceArm.project(121, 92, 1400, 0, 1));
        assertEquals(new FaceArm(121, 92, 61, 92), FaceArm.project(121, 92, 1400, 0, -1));
        assertEquals(new FaceArm(121, 92, 121, 32), FaceArm.project(121, 92, 0, -5, 1));
    }

    @Test
    public void endpointHasMoreHitSlopThanTheShaft() {
        FaceArm arm = FaceArm.project(100, 100, 2, 0, 1);
        assertEquals(5, arm.distance(115, 105), 0);
        assertTrue(Double.isInfinite(arm.distance(115, 106)));
        assertEquals(9, arm.distance(160, 109), 0);
        assertTrue(Double.isInfinite(arm.distance(173, 100)));
        assertTrue(Double.isInfinite(arm.distance(93, 100)));
    }

    @Test
    public void diagonalHandlesArePickedAlongTheRenderedLine() {
        FaceArm arm = FaceArm.project(40, 40, 2, -2, 1);
        assertEquals(60, Math.hypot(arm.tipX() - 40, arm.tipY() - 40), 0.71);
        assertEquals(0, arm.distance(55, 25), 0);
        assertTrue(Double.isInfinite(arm.distance(55, 55)));
    }
}
