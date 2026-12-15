package com.worive.forma.common.core;

/** An integer position independent of Minecraft's mutable vector types. */
public final class BlockPos {

    public final int x;
    public final int y;
    public final int z;

    public BlockPos(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public BlockPos times(int factor) {
        return new BlockPos(x * factor, y * factor, z * factor);
    }

    /**
     * The block direction a camera looks along: up or down when it pitches more than 45 degrees, else the nearest
     * horizontal direction. Minecraft yaw 0 faces south (+Z) and 90 faces west (-X).
     */
    public static BlockPos facing(float yaw, float pitch) {
        if (pitch > 45) return new BlockPos(0, -1, 0);
        if (pitch < -45) return new BlockPos(0, 1, 0);
        return switch ((int) Math.floor(yaw / 90.0 + 0.5) & 3) {
            case 0 -> new BlockPos(0, 0, 1);
            case 1 -> new BlockPos(-1, 0, 0);
            case 2 -> new BlockPos(0, 0, -1);
            default -> new BlockPos(1, 0, 0);
        };
    }

    public BlockPos add(BlockPos offset) {
        return new BlockPos(x + offset.x, y + offset.y, z + offset.z);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockPos pos && x == pos.x && y == pos.y && z == pos.z;
    }

    @Override
    public int hashCode() {
        return (x * 31 + y) * 31 + z;
    }

    @Override
    public String toString() {
        return x + ", " + y + ", " + z;
    }
}
