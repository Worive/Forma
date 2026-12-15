package com.worive.forma.common.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/** Six-face flood traversal within a vertical cylinder. Call expand only for cells the operation can cross. */
public final class ConnectedArea {

    private static final int WORLD_EDGE = 30_000_000;
    private static final BlockPos[] ADJACENT = { new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, -1),
        new BlockPos(0, 0, 1), new BlockPos(0, -1, 0), new BlockPos(0, 1, 0) };

    private final BlockPos seed;
    private final int radius;
    private final int lower;
    private final int upper;
    private final boolean allowUp;
    private final Set<BlockPos> seen = new HashSet<>();
    private final Deque<BlockPos> pending = new ArrayDeque<>();

    public ConnectedArea(BlockPos seed, int radius, int below, int above, boolean allowUp, int worldHeight) {
        this.seed = seed;
        this.radius = radius;
        lower = Math.max(0, seed.y - below);
        upper = Math.min(worldHeight - 1, seed.y + above);
        this.allowUp = allowUp;
        offer(seed);
    }

    /** The queue can be consumed in one pass or by a tick-sliced job. */
    public Deque<BlockPos> pending() {
        return pending;
    }

    public void expand(BlockPos pos) {
        for (BlockPos offset : ADJACENT) {
            if (allowUp || offset.y <= 0) offer(pos.add(offset));
        }
    }

    private void offer(BlockPos pos) {
        if (pos.y >= lower && pos.y <= upper
            && pos.x >= -WORLD_EDGE
            && pos.x < WORLD_EDGE
            && pos.z >= -WORLD_EDGE
            && pos.z < WORLD_EDGE
            && withinRadius(seed, pos, radius)
            && seen.add(pos)) pending.addLast(pos);
    }

    public static boolean withinRadius(BlockPos seed, BlockPos pos, int radius) {
        long dx = (long) pos.x - seed.x;
        long dz = (long) pos.z - seed.z;
        return dx * dx + dz * dz <= (long) radius * radius;
    }
}
