package com.worive.forma.common.world;

import java.util.List;

import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;

/** Cache one proximity rule's sampled vertical intervals. Sparse or distant edits use the same fixed storage. */
final class ProximitySamples {

    private static final int SIZE = 4096;
    private final long[] keys = new long[SIZE];
    private final long[] known = new long[SIZE];
    private final long[] hits = new long[SIZE];

    boolean matches(BlockMask.Site site, int dx, int dz, int height, List<BlockMask.Entry> entries) {
        BlockPos pos = site.position();
        int x = pos.x + dx, z = pos.z + dz;
        int bottom = pos.y - height, top = pos.y + height;
        for (int base = bottom & ~63; base <= top; base += 64) {
            // 26 bits per horizontal coordinate and 12 for the signed vertical section.
            long key = ((long) x << 38) | ((long) (z & 0x3ffffff) << 12) | ((base >> 6) & 4095);
            int slot = (x * 67 + z + (base >> 6) * 1365) & (SIZE - 1);
            if (keys[slot] != key) {
                keys[slot] = key;
                known[slot] = hits[slot] = 0;
            }
            long range = (-1L << Math.max(0, bottom - base)) & (-1L >>> Math.max(0, base + 63 - top));
            if (dx == 0 && dz == 0 && (pos.y & ~63) == base) range &= ~(1L << pos.y);
            if ((hits[slot] & range) != 0) return true;
            for (long pending = range & ~known[slot]; pending != 0; pending &= pending - 1) {
                int bit = Long.numberOfTrailingZeros(pending);
                known[slot] |= 1L << bit;
                if (site.neighbor(dx, base + bit - pos.y, dz, entries)) {
                    hits[slot] |= 1L << bit;
                    return true;
                }
            }
        }
        return false;
    }
}
