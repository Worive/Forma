package com.worive.forma.common.world;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockButton;
import net.minecraft.block.BlockCocoa;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockEndPortalFrame;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockHugeMushroom;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockLever;
import net.minecraft.block.BlockPistonBase;
import net.minecraft.block.BlockPistonExtension;
import net.minecraft.block.BlockPumpkin;
import net.minecraft.block.BlockQuartz;
import net.minecraft.block.BlockRail;
import net.minecraft.block.BlockRailBase;
import net.minecraft.block.BlockRedstoneRepeater;
import net.minecraft.block.BlockRotatedPillar;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.BlockTorch;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockTripWireHook;
import net.minecraft.block.BlockVine;

import com.worive.forma.common.core.BlockTransform;

/**
 * Turns and mirrors the metadata of vanilla blocks that face a direction, for the server edit and the client preview.
 * Directions are Forge sides: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. A block that cannot take its turned
 * shape, such as stairs on their side or a torch on a ceiling, keeps its metadata. This helper preserves metadata for
 * modded blocks.
 */
public final class BlockOrientation {

    private static final int DOWN = 0, UP = 1;

    // Sides by metadata value; -1 marks a value without a horizontal facing.
    static final int[] STAIRS = { 5, 4, 3, 2 };
    static final int[] SOUTH_FIRST = { 3, 4, 2, 5 };
    static final int[] DOOR = { 4, 2, 5, 3 };
    static final int[] REPEATER = { 2, 5, 3, 4 };
    static final int[] TRAPDOOR = { 3, 2, 5, 4 };
    static final int[] ATTACHED = { -1, 5, 4, 3, 2, UP, -1, -1 };
    static final int[] BUTTON = { -1, 5, 4, 3, 2, -1, -1, -1 };
    static final int[] WALL = { -1, -1, 2, 3, 4, 5, -1, -1 };
    static final int[] SIDE = { DOWN, UP, 2, 3, 4, 5, -1, -1 };
    static final int[] ASCENDING_RAIL = { -1, -1, 5, 4, 2, 3 };
    // Rail corners 6–9 by the two sides they join: south-east, south-west, north-west, north-east.
    private static final int[][] RAIL_CORNERS = { { 3, 5 }, { 3, 4 }, { 2, 4 }, { 2, 5 } };
    // Vine bits by side: south, west, north, east.
    private static final int[] VINE_SIDES = { 3, 4, 2, 5 };

    private BlockOrientation() {}

    /** Keeps orientation bits shared by compatible legacy block types while using the selected output variant. */
    public static int replacementMetadata(Block before, int oldMeta, Block after, int newMeta) {
        int mask;
        if (before instanceof BlockStairs && after instanceof BlockStairs) mask = 7;
        else if (before instanceof BlockRotatedPillar && after instanceof BlockRotatedPillar) mask = 12;
        else if (before instanceof BlockSlab && after instanceof BlockSlab
            && !before.isOpaqueCube()
            && !after.isOpaqueCube()) mask = 8;
        else if (before instanceof BlockTrapDoor && after instanceof BlockTrapDoor) mask = 11;
        else return newMeta;
        return newMeta & ~mask | oldMeta & mask;
    }

    public static int transform(Block block, int meta, BlockTransform t) {
        if (t.identity()) return meta;
        if (block instanceof BlockStairs) return stairs(meta, t);
        if (block instanceof BlockLadder) return facing(meta, 7, WALL, t, false);
        if (block instanceof BlockBed || block instanceof BlockPumpkin
            || block instanceof BlockFenceGate
            || block instanceof BlockEndPortalFrame
            || block instanceof BlockTripWireHook
            || block instanceof BlockCocoa) return upright(meta, 3, SOUTH_FIRST, t);
        if (block instanceof BlockDoor) return door(meta, t);
        if (block instanceof BlockRedstoneRepeater) return upright(meta, 3, REPEATER, t);
        if (block instanceof BlockTrapDoor) return halfBit(upright(meta, 3, TRAPDOOR, t), 8, t);
        if (block instanceof BlockTorch) return facing(meta, 7, ATTACHED, t, false);
        if (block instanceof BlockButton) return facing(meta, 7, BUTTON, t, false);
        if (block instanceof BlockLever) return lever(meta, t);
        if (block instanceof BlockRotatedPillar) return pillar(meta, 0xC, new int[] { 4, 0, 8 }, t);
        if (block instanceof BlockQuartz) return pillar(meta, 0xF, new int[] { 3, 2, 4 }, t);
        if (block instanceof BlockPistonBase || block instanceof BlockPistonExtension) {
            return facing(meta, 7, SIDE, t, true);
        }
        if (block instanceof BlockRail) return rail(meta, 0xF, t);
        if (block instanceof BlockRailBase) return rail(meta, 7, t);
        if (block instanceof BlockVine) return vine(meta, t);
        if (block instanceof BlockHugeMushroom) return mushroom(meta, t);
        if (block instanceof BlockSlab && !block.isOpaqueCube()) return halfBit(meta, 8, t);
        return meta;
    }

    /** Turns the side stored under {@code mask}, keeping the metadata when the new side has no value. */
    static int facing(int meta, int mask, int[] sideByValue, BlockTransform t, boolean anySide) {
        int value = meta & mask;
        if (value >= sideByValue.length || sideByValue[value] < 0) return meta;
        int turned = t.side(sideByValue[value]);
        for (int candidate = 0; candidate < sideByValue.length; candidate++) {
            if (sideByValue[candidate] == turned && (anySide || turned != DOWN)) return meta & ~mask | candidate;
        }
        return meta;
    }

    /** A horizontal facing on a block that only works upright, so it turns only while up stays vertical. */
    static int upright(int meta, int mask, int[] sideByValue, BlockTransform t) {
        int up = t.side(UP);
        return up == UP || up == DOWN ? facing(meta, mask, sideByValue, t, false) : meta;
    }

    /** Flips a top-half bit when the block turns upside down. */
    private static int halfBit(int meta, int bit, BlockTransform t) {
        return t.side(UP) == DOWN ? meta ^ bit : meta;
    }

    /**
     * Stairs fill the half toward their facing and the half toward their bottom, so the two directions can trade
     * places in a tilt, as long as one stays horizontal and the other vertical.
     */
    static int stairs(int meta, BlockTransform t) {
        int facing = t.side(STAIRS[meta & 3]);
        int half = t.side((meta & 4) == 0 ? DOWN : UP);
        if (facing <= UP) {
            int swap = facing;
            facing = half;
            half = swap;
        }
        if (facing <= UP || half > UP) return meta;
        int value = 0;
        while (STAIRS[value] != facing) value++;
        return meta & ~7 | value | (half == UP ? 4 : 0);
    }

    private static int door(int meta, BlockTransform t) {
        int up = t.side(UP);
        if (up != UP) return meta;
        // The upper half stores the hinge side instead of the facing.
        if ((meta & 8) != 0) return t.flipsHand() ? meta ^ 1 : meta;
        return facing(meta, 3, DOOR, t, false);
    }

    /** Levers on a floor (5, 6) or ceiling (7, 0) also store whether the handle swings along Z or X. */
    static int lever(int meta, BlockTransform t) {
        int value = meta & 7;
        int facing = value == 5 || value == 6 ? UP : value == 7 || value == 0 ? DOWN : ATTACHED[value];
        // The handle swings along Z or X on floors and ceilings, and up and down on walls.
        int handle = value == 5 || value == 7 ? 2 : value == 6 || value == 0 ? 4 : UP;
        int turned = t.side(facing);
        if (turned > UP) {
            int wall = 1;
            while (ATTACHED[wall] != turned) wall++;
            return meta & ~7 | wall;
        }
        boolean alongZ = t.side(handle) / 2 == 1;
        return meta & ~7 | (turned == UP ? alongZ ? 5 : 6 : alongZ ? 7 : 0);
    }

    /** Pillars store their axis: {@code valueByAxis} lists the values for X, Y, and Z. */
    static int pillar(int meta, int mask, int[] valueByAxis, BlockTransform t) {
        int value = meta & mask;
        int[] axisSide = { 5, UP, 3 };
        for (int axis = 0; axis < 3; axis++) {
            if (valueByAxis[axis] != value) continue;
            int turned = t.side(axisSide[axis]);
            int newAxis = turned <= UP ? 1 : turned <= 3 ? 2 : 0;
            return meta & ~mask | valueByAxis[newAxis];
        }
        return meta;
    }

    private static int rail(int meta, int mask, BlockTransform t) {
        if (t.side(UP) != UP) return meta;
        int value = meta & mask;
        if (value <= 1) return t.side(3) / 2 == 1 ? meta : meta & ~mask | value ^ 1;
        if (value <= 5) return facing(meta, mask, ASCENDING_RAIL, t, false);
        if (value > 9) return meta;
        int a = t.side(RAIL_CORNERS[value - 6][0]);
        int b = t.side(RAIL_CORNERS[value - 6][1]);
        for (int corner = 0; corner < RAIL_CORNERS.length; corner++) {
            int[] joined = RAIL_CORNERS[corner];
            if (joined[0] == a && joined[1] == b || joined[0] == b && joined[1] == a) return meta & ~mask | corner + 6;
        }
        return meta;
    }

    /** Vines keep each side that stays horizontal. */
    static int vine(int meta, BlockTransform t) {
        int result = meta & ~0xF;
        for (int bit = 0; bit < 4; bit++) {
            if ((meta & 1 << bit) == 0) continue;
            int turned = t.side(VINE_SIDES[bit]);
            for (int to = 0; to < 4; to++) if (VINE_SIDES[to] == turned) result |= 1 << to;
        }
        return result;
    }

    /** Mushroom caps 1–9 form a 3 × 3 grid from north-west to south-east, so they turn only while upright. */
    static int mushroom(int meta, BlockTransform t) {
        int value = meta & 0xF;
        if (value < 1 || value > 9 || t.side(UP) != UP) return meta;
        int[] turned = t.apply(new int[] { (value - 1) % 3 - 1, 0, (value - 1) / 3 - 1 });
        return meta & ~0xF | (turned[2] + 1) * 3 + turned[0] + 2;
    }
}
