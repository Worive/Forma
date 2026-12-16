package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class StackSpacingTest {

    private final Cuboid source = new Cuboid(new BlockPos(4, 8, 2), new BlockPos(2, 5, -2));

    @Test
    public void gapAddsToInclusiveSpanInEitherDirection() {
        BlockPos[] spaced = { new BlockPos(5, 0, 0), new BlockPos(0, 6, 0), new BlockPos(0, 0, 7) };
        for (int axis = 0; axis < 3; axis++) {
            for (int sign : new int[] { -1, 1 }) {
                BlockPos adjacent = Stack.adjacent(source, axis, sign < 0);
                StackSpacing spacing = StackSpacing.from(source, spaced[axis].times(sign));
                assertEquals(2, spacing.gap);
                assertEquals(adjacent, spacing.step(0));
                assertEquals(
                    spaced[axis].times(sign),
                    StackSpacing.from(source, adjacent)
                        .step(2));
            }
        }
    }

    @Test
    public void overlappingAndDiagonalStepsStayCustom() {
        assertNull(StackSpacing.from(source, new BlockPos(0, 0, 0)));
        assertNull(StackSpacing.from(source, new BlockPos(-2, 0, 0)));
        assertNull(StackSpacing.from(source, new BlockPos(3, 0, -5)));
    }

    @Test
    public void gapRespectsStepLimit() {
        StackSpacing spacing = StackSpacing.from(source, new BlockPos(0, 0, -5));
        assertEquals(new BlockPos(0, 0, -Stack.MAX_STEP), spacing.step(Stack.MAX_STEP - 5));
        assertThrows(IllegalArgumentException.class, () -> spacing.step(-1));
        assertThrows(IllegalArgumentException.class, () -> spacing.step(Stack.MAX_STEP - 4));
    }
}
