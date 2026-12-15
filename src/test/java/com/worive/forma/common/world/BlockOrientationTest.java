package com.worive.forma.common.world;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.StepBlocks;

public class BlockOrientationTest {

    private static final BlockTransform QUARTER = BlockTransform.NONE.rotated(1, -1);
    private static final BlockTransform MIRROR_X = BlockTransform.NONE.mirrored(0);
    // East turns up and down turns east.
    private static final BlockTransform TILT_Z = BlockTransform.NONE.rotated(2, 1);
    // East stays, and down turns north.
    private static final BlockTransform TILT_X = BlockTransform.NONE.rotated(0, 1);

    @Test
    public void stairsTurnUprightAndTradeFacingWithHalfWhenTilted() {
        // East-facing upside-down stairs face south after a quarter turn.
        assertEquals(4 | 2, BlockOrientation.stairs(4, QUARTER));
        assertEquals(1, BlockOrientation.stairs(0, MIRROR_X));
        // Bottom east stairs fill the east and bottom halves, which turn into the top and east halves.
        assertEquals(4, BlockOrientation.stairs(0, TILT_Z));
        // Turned around the axis they face, they would lie on their side, so they stay.
        assertEquals(0, BlockOrientation.stairs(0, TILT_X));
    }

    @Test
    public void pathStairsAscendTowardTheSideTheOrientationTableGivesTheirMetadata() {
        StepBlocks quartz = StepBlocks.of(new BlockVariant("minecraft:quartz_block", 0));
        for (int side = 2; side <= 5; side++) {
            assertEquals(
                side,
                BlockOrientation.STAIRS[quartz.stairs(side)
                    .metadata()]);
        }
    }

    @Test
    public void sidedBlocksTurnOntoFloorsAndWallsOnlyWhereTheyCanStand() {
        // A torch on a wall facing east stands on the floor after the tilt, and a floor torch goes onto a wall.
        assertEquals(5, BlockOrientation.facing(1, 7, BlockOrientation.ATTACHED, TILT_Z, false));
        assertEquals(2, BlockOrientation.facing(5, 7, BlockOrientation.ATTACHED, TILT_Z, false));
        // Torches cannot hang from a ceiling.
        assertEquals(
            5,
            BlockOrientation.facing(5, 7, BlockOrientation.ATTACHED, BlockTransform.NONE.mirrored(1), false));
        // Pistons can face any side, and keep their extended bit.
        assertEquals(8 | 1, BlockOrientation.facing(8 | 5, 7, BlockOrientation.SIDE, TILT_Z, true));
        // A pressed east button keeps its pressed bit when it turns south.
        assertEquals(8 | 3, BlockOrientation.facing(8 | 1, 7, BlockOrientation.BUTTON, QUARTER, false));
    }

    @Test
    public void pillarsAndLeversFollowTheirAxis() {
        int[] log = { 4, 0, 8 };
        assertEquals(8, BlockOrientation.pillar(4, 0xC, log, QUARTER));
        assertEquals(0, BlockOrientation.pillar(4, 0xC, log, TILT_Z));
        assertEquals(1, BlockOrientation.pillar(1 | 8, 0xC, log, TILT_X));
        // A wall lever facing east stands on the floor with its handle swinging along X.
        assertEquals(6, BlockOrientation.lever(1, TILT_Z));
        // Tilting back puts a powered floor lever on the east wall.
        assertEquals(8 | 1, BlockOrientation.lever(8 | 6, BlockTransform.NONE.rotated(2, -1)));
    }

    @Test
    public void vinesAndMushroomCapsMoveEverySide() {
        // A vine on the south and north sides covers west and east after a quarter turn.
        assertEquals(2 | 8, BlockOrientation.vine(1 | 4, QUARTER));
        assertEquals(3, BlockOrientation.mushroom(1, QUARTER));
        assertEquals(3, BlockOrientation.mushroom(1, MIRROR_X));
        assertEquals(5, BlockOrientation.mushroom(5, QUARTER));
        assertEquals(10, BlockOrientation.mushroom(10, QUARTER));
        // A tilted cap would point sideways, so it stays.
        assertEquals(1, BlockOrientation.mushroom(1, TILT_Z));
    }
}
