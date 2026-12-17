package com.worive.forma.client.viewport;

import java.util.BitSet;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Selected cells in one 16 × 16 × 16 chunk section, packed in X, Z, Y order. */
class SelectionSection {

    private static final PreviewSections GRID = new PreviewSections(16, 16, 16);

    final BlockPos origin;
    final BitSet mask = new BitSet(4096);

    SelectionSection(BlockPos origin) {
        this.origin = origin;
    }

    static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    void include(Cuboid box) {
        GRID.include(mask, box, origin);
    }
}
