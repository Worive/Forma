package com.worive.forma.common.world;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.worive.forma.common.core.BlockTransform;

/** GT5 stores the machine type and its side settings in the tile, not the block metadata. */
public final class GregTechOrientation {

    // StructureLib's local A axis at zero rotation for each Forge front. B points south for vertical fronts.
    private static final int[] LOCAL_A = { 4, 5, 4, 5, 3, 2 };

    private GregTechOrientation() {}

    public static NBTTagCompound turn(String registry, NBTTagCompound saved, BlockTransform turn) {
        if (saved == null || turn.identity() || !"gregtech:gt.blockmachines".equals(registry)) return saved;
        NBTTagCompound tile = (NBTTagCompound) saved.copy();
        if (tile.hasKey("mMainFacing", 3)) {
            int main = tile.getInteger("mMainFacing");
            if (main >= 2 && main < 6) {
                int next = turn.side(main);
                // Basic machines only allow a horizontal main face. Keep all sides together on unsupported tilts.
                if (next < 2) return saved;
                tile.setInteger("mMainFacing", next);
            }
        }
        if (tile.hasKey("mFacing", 2)) {
            int front = tile.getShort("mFacing");
            if (front >= 0 && front < 6) {
                align(tile, front, turn);
                tile.setShort("mFacing", (short) turn.side(front));
            }
        }
        NBTTagList covers = tile.getTagList("gt.covers", 10);
        for (int i = 0; i < covers.tagCount(); i++) {
            NBTTagCompound cover = covers.getCompoundTagAt(i);
            if (!cover.hasKey("s", 1)) continue;
            int side = cover.getByte("s");
            if (side >= 0 && side < 6) cover.setByte("s", (byte) turn.side(side));
        }
        rotateMask(tile, "mConnections", turn);
        rotateMask(tile, "mDisableInput", turn);
        rotateMask(tile, "mStrongRedstone", turn);
        byte[] signal = tile.getByteArray("mRedstoneSided");
        if (signal.length == 6) {
            byte[] result = new byte[6];
            for (int side = 0; side < 6; side++) result[turn.side(side)] = signal[side];
            tile.setByteArray("mRedstoneSided", result);
        }
        return tile;
    }

    private static void rotateMask(NBTTagCompound tile, String name, BlockTransform turn) {
        if (!tile.hasKey(name, 1)) return;
        int original = tile.getByte(name);
        int result = original & ~63;
        for (int side = 0; side < 6; side++) {
            if ((original & 1 << side) != 0) result |= 1 << turn.side(side);
        }
        tile.setByte(name, (byte) result);
    }

    /** Transform the controller's local frame. Encode reflections horizontally as GT5 disallows vertical flips. */
    private static void align(NBTTagCompound tile, int front, BlockTransform turn) {
        if (!tile.hasKey("eRotation", 1) || !tile.hasKey("eFlip", 1)) return;
        int rotation = tile.getByte("eRotation");
        int flip = tile.getByte("eFlip");
        if (rotation < 0 || rotation > 3 || flip < 0 || flip > 3) return;
        int axis = turn.side(localA(front, rotation, flip));
        int reflection = (flip & 1) ^ (flip >> 1) ^ (turn.flipsHand() ? 1 : 0);
        for (int r = 0; r < 4; r++) {
            if (localA(turn.side(front), r, reflection) != axis) continue;
            tile.setByte("eFlip", (byte) reflection);
            tile.setByte("eRotation", (byte) r);
            return;
        }
    }

    private static int localA(int front, int rotation, int flip) {
        int a = LOCAL_A[front] ^ (flip & 1);
        int b = (front < 2 ? 3 : 0) ^ (flip >> 1);
        return (rotation % 2 == 0 ? a : b) ^ (rotation >> 1);
    }
}
