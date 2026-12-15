package com.worive.forma.client.viewport;

import java.util.BitSet;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Selected cells in one 16 × 16 × 16 chunk section, packed in X, Z, Y order. */
class SelectionSection {

    final BlockPos origin;
    final BitSet mask = new BitSet(4096);

    SelectionSection(BlockPos origin) {
        this.origin = origin;
    }

    static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    void include(Cuboid box) {
        if (box.contains(origin.x, origin.y, origin.z) && box.contains(origin.x + 15, origin.y + 15, origin.z + 15)) {
            mask.set(0, 4096);
            return;
        }
        for (int y = Math.max(origin.y, box.min.y); y <= Math.min(origin.y + 15, box.max.y); y++)
            for (int z = Math.max(origin.z, box.min.z); z <= Math.min(origin.z + 15, box.max.z); z++) mask
                .set(index(Math.max(origin.x, box.min.x), y, z), index(Math.min(origin.x + 15, box.max.x), y, z) + 1);
    }
}
