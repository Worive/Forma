package com.worive.forma.server;

import java.util.List;

import net.minecraft.init.Blocks;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PlanSteps;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

@GameTestHolder("forma")
public final class MaskedPlacementTests {

    @GameTest(timeoutTicks = 100)
    public static void gravityRespectsBarriersThroughUndoAndRedo(GameTestHelper helper) {
        helper.afterTest(() -> clear(helper));
        clear(helper);
        for (int x = 0; x <= 1; x++) for (int z = 0; z <= 1; z++) helper.setBlock(x, 3, z, Blocks.stone);
        var landing = pos(helper, 0, 1, 0);
        var source = pos(helper, 1, 3, 0);
        var barrier = pos(helper, 0, 2, 1);
        var mask = new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            BlockMask.Face.ANY,
            false,
            BlockMask.Slope.ANY,
            null,
            List.of(
                new BlockMask.Reserved(landing, landing),
                new BlockMask.Reserved(source, source),
                new BlockMask.Reserved(barrier, barrier)));
        var gravity = new BuildRequest.Sculpt(
            List.of(pos(helper, 1, 2, 1)),
            3,
            Brush.Footprint.CUBE,
            Terrain.Mode.GRAVITY,
            1,
            false,
            List.of(new Cuboid(pos(helper, 0, 1, 0), pos(helper, 1, 3, 1))),
            Terrain.Intent.KEEP,
            Symmetry.OFF,
            Terrain.Falloff.FLAT);
        BlockEdits edits = new BlockEdits();
        run(helper, edits, new BuildRequest.Masked(gravity, mask));
        checkColumns(helper, true);
        run(helper, edits, new BuildRequest.Navigate(0));
        checkColumns(helper, false);
        run(helper, edits, new BuildRequest.Navigate(1));
        checkColumns(helper, true);
        helper.succeed();
    }

    private static void checkColumns(GameTestHelper helper, boolean fallen) {
        for (int y = 1; y <= 3; y++) {
            helper.assertBlockPresent(y == (fallen ? 2 : 3) ? Blocks.stone : Blocks.air, 0, y, 0);
            helper.assertBlockPresent(y == 3 ? Blocks.stone : Blocks.air, 1, y, 0);
            helper.assertBlockPresent(y == 3 ? Blocks.stone : Blocks.air, 0, y, 1);
            helper.assertBlockPresent(y == (fallen ? 1 : 3) ? Blocks.stone : Blocks.air, 1, y, 1);
        }
    }

    @GameTest(timeoutTicks = 100)
    public static void scatterAbortsWhenSupportChangesBeforeFreeze(GameTestHelper helper) {
        helper.afterTest(() -> clear(helper));
        clear(helper);
        helper.setBlock(0, 1, 0, Blocks.stone);
        helper.setBlock(1, 1, 0, Blocks.stone);
        var origin = new BlockPos(0, 0, 0);
        var end = new BlockPos(1, 0, 0);
        var gold = new BlockVariant("minecraft:gold_block", 0);
        var source = new BlockClipboard(
            end,
            List.of(new BlockClipboard.Cell(origin, gold), new BlockClipboard.Cell(end, gold)));
        var scatter = new BuildRequest.ScatterSchematics(
            List.of(new Cuboid(pos(helper, 0, 2, 0), pos(helper, 1, 2, 0))),
            List.of(source),
            new Scatter.Settings(100, 0, false, false, 37),
            false,
            BuildRequest.Entities.SKIP);
        var job = new EditJob(helper.getWorld(), new BuildHistory(), true);
        job.mask = new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(),
            List.of(new BlockMask.Entry(new BlockVariant("minecraft:stone", 0), true)),
            List.of(),
            false);
        var steps = new PlanSteps();
        new BlockEdits().scatter(job, helper.getWorld(), scatter, steps);
        // Run after acceptance and before the first freeze step, independent of server tick speed.
        steps.then(() -> helper.setBlock(1, 1, 0, Blocks.dirt));
        BuildResult result = finish(helper, job);
        helper.assertEquals(BuildResult.Outcome.BLOCKED, result.outcome(), result.message());
        helper.assertEquals(pos(helper, 1, 2, 0), result.conflict(), result.message());
        helper.assertBlockPresent(Blocks.air, 0, 2, 0);
        helper.assertBlockPresent(Blocks.air, 1, 2, 0);
        helper.succeed();
    }

    private static BlockPos pos(GameTestHelper helper, int x, int y, int z) {
        var at = helper.absolute(x, y, z);
        return new BlockPos(at.x(), at.y(), at.z());
    }

    private static void run(GameTestHelper helper, BlockEdits edits, BuildRequest request) {
        EditJob job = edits.start(helper.getWorld(), request);
        BuildResult result = finish(helper, job);
        helper.assertEquals(BuildResult.Outcome.COMPLETED, result.outcome(), result.message());
    }

    private static BuildResult finish(GameTestHelper helper, EditJob job) {
        for (int tick = 0; tick < 100; tick++) {
            BuildResult result = job.tick(helper.getWorld());
            if (result != null) return result;
        }
        throw new AssertionError("Edit still running");
    }

    private static void clear(GameTestHelper helper) {
        for (int y = 3; y >= 1; y--) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            helper.setBlock(x, y, z, Blocks.air);
        }
    }
}
