package com.worive.forma.server;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.world.GregTechOrientation;

public class GregTechOrientationTest {

    private static final String GT = "gregtech:gt.blockmachines";
    private static final BlockTransform TURN = BlockTransform.NONE.rotated(1, 1);

    @Test
    public void machineSidesMoveTogetherAndLeaveSourceIntact() {
        NBTTagCompound machine = new NBTTagCompound();
        machine.setInteger("mID", 123);
        machine.setShort("mFacing", (short) 2);
        machine.setInteger("mMainFacing", 3);
        machine.setByte("mStrongRedstone", (byte) 4);
        machine.setByteArray("mRedstoneSided", new byte[] { 1, 2, 3, 4, 5, 6 });
        NBTTagCompound cover = new NBTTagCompound();
        cover.setByte("s", (byte) 5);
        cover.setInteger("id", 321);
        NBTTagList covers = new NBTTagList();
        covers.appendTag(cover);
        machine.setTag("gt.covers", covers);
        NBTTagCompound original = (NBTTagCompound) machine.copy();
        NBTTagCompound result = GregTechOrientation.turn(GT, machine, TURN);
        assertEquals(4, result.getShort("mFacing"));
        assertEquals(5, result.getInteger("mMainFacing"));
        assertEquals(16, result.getByte("mStrongRedstone"));
        assertArrayEquals(new byte[] { 1, 2, 6, 5, 3, 4 }, result.getByteArray("mRedstoneSided"));
        assertEquals(
            2,
            result.getTagList("gt.covers", 10)
                .getCompoundTagAt(0)
                .getByte("s"));
        assertEquals(original, machine);
        assertEquals(original, GregTechOrientation.turn(GT, result, BlockTransform.NONE.rotated(1, -1)));
        assertSame(machine, GregTechOrientation.turn("example:machine", machine, TURN));
        assertSame(machine, GregTechOrientation.turn(GT, machine, BlockTransform.NONE.rotated(0, 1)));
    }

    @Test
    public void mirroredPipesKeepNonDirectionalFlagsAndUnknownSides() {
        NBTTagCompound pipe = new NBTTagCompound();
        pipe.setByte("mConnections", (byte) 0xD1);
        pipe.setByte("mDisableInput", (byte) 32);
        pipe.setShort("mFacing", (short) 6);
        NBTTagCompound result = GregTechOrientation.turn(GT, pipe, BlockTransform.NONE.mirrored(0));
        assertEquals(0xE1, result.getByte("mConnections") & 255);
        assertEquals(16, result.getByte("mDisableInput"));
        assertEquals(6, result.getShort("mFacing"));
    }

    @Test
    public void multiblockFramesSurviveEveryQuarterTurnAndMirror() {
        for (short side = 0; side < 6; side++) for (byte r = 0; r < 4; r++) for (byte f = 0; f < 2; f++) {
            NBTTagCompound tile = new NBTTagCompound();
            tile.setShort("mFacing", side);
            tile.setByte("eRotation", r);
            tile.setByte("eFlip", f);
            for (int axis = 0; axis < 3; axis++) {
                BlockTransform mirror = BlockTransform.NONE.mirrored(axis);
                NBTTagCompound flipped = GregTechOrientation.turn(GT, tile, mirror);
                assertEquals(f ^ 1, flipped.getByte("eFlip"));
                assertEquals(tile, GregTechOrientation.turn(GT, flipped, mirror));
                NBTTagCompound rotated = GregTechOrientation.turn(GT, tile, BlockTransform.NONE.rotated(axis, 1));
                assertEquals(tile, GregTechOrientation.turn(GT, rotated, BlockTransform.NONE.rotated(axis, -1)));
            }
        }
    }
}
