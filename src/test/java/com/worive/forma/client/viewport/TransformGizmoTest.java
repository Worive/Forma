package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class TransformGizmoTest {

    @Test
    public void ringSnapsToSingleDegreesInBothDirectionsAndWraps() {
        assertEquals(1, TransformGizmo.snappedDegrees(Math.toRadians(0.6)));
        assertEquals(-37, TransformGizmo.snappedDegrees(Math.toRadians(-37.4)));
        assertEquals(0, TransformGizmo.snappedDegrees(Math.toRadians(359.8)));
        assertEquals(1, TransformGizmo.snappedDegrees(Math.toRadians(361)));
    }

    @Test
    public void draggingAwayFromCameraKeepsMovingPastThirtyBlocks() {
        Cuboid box = new Cuboid(new BlockPos(0, 64, 0), new BlockPos(22, 89, 8));
        double grab = position(80);
        int previous = -30;
        for (int pixels : new int[] { -520, -640, -760 }) {
            int dx = (int) Math.round(position(pixels) - grab);
            Cuboid moved = box.translated(new BlockPos(dx, 0, 0));
            assertTrue(moved.min.x < previous);
            previous = moved.min.x;
        }
    }

    @Test
    public void perspectiveTransitionsSmoothlyToConstantSpeed() {
        // The cutoff is at -455 pixels and the vanishing point at -700.
        assertEquals(-12, position(-300), 1e-9);
        assertEquals(position(-455) - position(-456), position(-454) - position(-455), 0.001);
        assertEquals(position(-455) - position(-555), position(-700) - position(-800), 1e-9);
        assertEquals(-position(-800), TransformGizmo.axisPosition(-800, 8, 100, 7, -2), 1e-9);
    }

    @Test
    public void orthographicDragStaysLinear() {
        assertEquals(-16, TransformGizmo.axisPosition(-800, 1, 100, 1, 2), 1e-9);
    }

    private static double position(double pixels) {
        return TransformGizmo.axisPosition(pixels, 8, 100, 7, 2);
    }
}
