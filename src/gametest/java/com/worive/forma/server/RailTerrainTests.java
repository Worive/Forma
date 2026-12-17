package com.worive.forma.server;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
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
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

@GameTestHolder("forma")
public final class RailTerrainTests {

    @GameTest(timeoutTicks = 300)
    public static void raiseAndScatterBesideTrack(GameTestHelper helper) {
        helper.afterTest(() -> clear(helper));
        clear(helper);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(x, 1, z, x == 2 ? Blocks.planks : Blocks.stone);
        }
        // The bare ends are valid sites for both edits unless the reservation protects the air.
        for (int z = 1; z <= 3; z++) helper.setBlock(2, 2, z, Blocks.rail);
        var track = new BlockMask.Reserved(pos(helper, 2, 1, 0), pos(helper, 2, 4, 4));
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
            List.of(track));
        var raise = new BuildRequest.Sculpt(
            List.of(pos(helper, 1, 1, 2)),
            7,
            Brush.Footprint.CUBE,
            Terrain.Mode.RAISE,
            1,
            false,
            List.of(new Cuboid(pos(helper, 0, 1, 0), pos(helper, 4, 4, 4))),
            Terrain.Intent.KEEP,
            Symmetry.OFF,
            Terrain.Falloff.FLAT);
        var scatter = new BuildRequest.ScatterSchematics(
            List.of(new Cuboid(pos(helper, 0, 2, 0), pos(helper, 4, 4, 4))),
            List.of(source("minecraft:log"), source("minecraft:mossy_cobblestone")),
            new Scatter.Settings(100, 0, false, false, 37),
            false,
            BuildRequest.Entities.SKIP);
        BlockEdits edits = new BlockEdits();
        run(helper, edits, new BuildRequest.Masked(raise, mask));
        checkTerrain(helper, true, false);
        run(helper, edits, new BuildRequest.Masked(scatter, mask));
        List<Block> first = checkTerrain(helper, true, true);
        run(helper, edits, new BuildRequest.Navigate(1));
        checkTerrain(helper, true, false);
        run(helper, edits, new BuildRequest.Navigate(0));
        checkTerrain(helper, false, false);
        run(helper, edits, new BuildRequest.Masked(raise, mask));
        run(helper, edits, new BuildRequest.Masked(scatter, mask));
        helper.assertEquals(first, checkTerrain(helper, true, true), "seeded variation at each site");
        helper.succeed();
    }

    private static List<Block> checkTerrain(GameTestHelper helper, boolean raised, boolean scattered) {
        List<Block> layout = new ArrayList<>();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.assertBlockPresent(Blocks.air, x, 4, z);
            if (x == 2) {
                helper.assertBlockPresent(Blocks.planks, x, 1, z);
                helper.assertBlockPresent(z == 0 || z == 4 ? Blocks.air : Blocks.rail, x, 2, z);
                var rail = helper.absolute(x, 2, z);
                helper.assertEquals(
                    0,
                    helper.getWorld()
                        .getBlockMetadata(rail.x(), rail.y(), rail.z()),
                    "track direction");
                helper.assertBlockPresent(Blocks.air, x, 3, z);
                continue;
            }
            helper.assertBlockPresent(Blocks.stone, x, 1, z);
            helper.assertBlockPresent(raised ? Blocks.stone : Blocks.air, x, 2, z);
            if (scattered) {
                var at = helper.absolute(x, 3, z);
                Block block = helper.getWorld()
                    .getBlock(at.x(), at.y(), at.z());
                helper.assertTrue(block == Blocks.log || block == Blocks.mossy_cobblestone, "missing copy at " + at);
                layout.add(block);
            } else helper.assertBlockPresent(Blocks.air, x, 3, z);
        }
        if (scattered) helper.assertTrue(
            layout.contains(Blocks.log) && layout.contains(Blocks.mossy_cobblestone),
            "expected both variations");
        return layout;
    }

    private static BlockClipboard source(String name) {
        var origin = new BlockPos(0, 0, 0);
        return new BlockClipboard(origin, List.of(new BlockClipboard.Cell(origin, new BlockVariant(name, 0))));
    }

    private static BlockPos pos(GameTestHelper helper, int x, int y, int z) {
        var at = helper.absolute(x, y, z);
        return new BlockPos(at.x(), at.y(), at.z());
    }

    private static void run(GameTestHelper helper, BlockEdits edits, BuildRequest request) {
        EditJob job = edits.start(helper.getWorld(), request);
        for (int tick = 0; tick < 100; tick++) {
            BuildResult result = job.tick(helper.getWorld());
            if (result == null) continue;
            helper.assertEquals(BuildResult.Outcome.COMPLETED, result.outcome(), result.message());
            return;
        }
        throw new AssertionError("Edit still running");
    }

    private static void clear(GameTestHelper helper) {
        for (int y = 4; y >= 1; y--) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(x, y, z, Blocks.air);
        }
    }
}
