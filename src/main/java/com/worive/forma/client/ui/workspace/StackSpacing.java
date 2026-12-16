package com.worive.forma.client.ui.workspace;

import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** A fixed step has an air gap only when it follows one axis without overlapping the source. */
final class StackSpacing {

    final int axis;
    final boolean negative;
    final int gap;
    private final int size;

    private StackSpacing(int axis, boolean negative, int distance, int size) {
        this.axis = axis;
        this.negative = negative;
        gap = distance - size;
        this.size = size;
    }

    static StackSpacing from(Cuboid source, BlockPos step) {
        int axis = step.x != 0 ? 0 : step.y != 0 ? 1 : 2;
        int value = axis == 0 ? step.x : axis == 1 ? step.y : step.z;
        if (value == 0 || !step.equals(along(axis, value))) return null;
        BlockPos adjacent = Stack.adjacent(source, axis, false);
        int size = adjacent.x + adjacent.y + adjacent.z;
        int distance = Math.abs(value);
        if (distance < size || distance > Stack.MAX_STEP) return null;
        return new StackSpacing(axis, value < 0, distance, size);
    }

    int maxGap() {
        return Stack.MAX_STEP - size;
    }

    BlockPos step(int airGap) {
        if (airGap < 0 || airGap > maxGap()) throw new IllegalArgumentException("Invalid stack gap");
        int distance = size + airGap;
        return along(axis, negative ? -distance : distance);
    }

    private static BlockPos along(int axis, int value) {
        return new BlockPos(axis == 0 ? value : 0, axis == 1 ? value : 0, axis == 2 ? value : 0);
    }
}
