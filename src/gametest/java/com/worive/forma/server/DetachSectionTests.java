package com.worive.forma.server;

import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

@GameTestHolder("forma")
public final class DetachSectionTests {

    private static final BuildRequest.Material BRICKS = new BuildRequest.Material(
        new BlockVariant("minecraft:stonebrick", 0),
        "Stone Bricks");
    private static final BlockVariant GLASS = new BlockVariant("minecraft:glass", 0);

    @GameTest(timeoutTicks = 300)
    public static void detachUndoRedoAndShrink(GameTestHelper helper) {
        Shape shape = new Shape(helper);
        shape.assertOriginal();
        BuildResult result = shape.run(shape.detach());
        helper.assertTrue(!result.placementChanged(), "Detach wrote world state");
        shape.reload();
        shape.assertDetached();
        shape.run(new BuildRequest.Navigate(1));
        shape.assertOriginal();
        shape.reload();
        shape.run(new BuildRequest.Navigate(2));
        shape.assertDetached();

        helper.setBlock(0, 1, 0, Blocks.diamond_block);
        shape.run(new BuildRequest.PlaceShape(List.of(shape.keep), BRICKS, Map.of(), 102, 103, "small"));
        shape.assertSaved(103, "small", Set.of(shape.keep));
        helper.assertBlockPresent(Blocks.diamond_block, 0, 1, 0);
        helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 0);
        helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
        helper.assertBlockPresent(Blocks.stonebrick, 3, 1, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void rejectStaleOrChangedSection(GameTestHelper helper) {
        Shape shape = new Shape(helper);
        shape.assertOriginal();
        helper.setBlock(1, 1, 0, Blocks.gold_block);
        shape.assertBlocked(shape.detach(), 1);
        shape.assertSaved(101, "whole", Set.of(shape.first, shape.second, shape.keep));
        helper.assertBlockPresent(Blocks.gold_block, 1, 1, 0);
        helper.setBlock(1, 1, 0, Blocks.stonebrick);
        shape.assertOriginal();

        shape.run(shape.detach());
        shape.assertDetached();
        shape.assertBlocked(new BuildRequest.DetachSection(101, 103, "stale", List.of(shape.keep)), 2);
        shape.assertDetached();
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void recipeOnlyRevision(GameTestHelper helper) {
        Shape shape = new Shape(helper);
        BlockPos restore = shape.pos(2);
        List<BlockPos> cells = List.of(shape.first, shape.second, restore, shape.keep);
        Map<BlockPos, BlockVariant> variants = Map.of(shape.first, GLASS, restore, GLASS);
        BuildRequest.PlaceShape rename = new BuildRequest.PlaceShape(cells, BRICKS, variants, 101, 102, "named");
        helper.setBlock(1, 1, 0, Blocks.gold_block);
        shape.assertBlocked(rename, 1);
        helper.setBlock(1, 1, 0, Blocks.stonebrick);
        BuildResult result = shape.run(rename);
        helper.assertEquals(BuildResult.Outcome.COMPLETED, result.outcome(), result.message());
        helper.assertTrue(!result.placementChanged(), "Recipe update wrote world state");
        helper.assertEquals(0, result.timeline().entries.get(1).blocks, "Recipe update recorded blocks");
        shape.reload();
        shape.assertSaved(102, "named", Set.of(shape.first, shape.second, shape.keep));
        shape.assertBlocked(rename, 2);
        shape.run(new BuildRequest.Navigate(1));
        shape.assertOriginal();
        shape.reload();
        shape.assertBlocked(rename, 1, 2);
        BuildResult same = shape.run(new BuildRequest.PlaceShape(cells, BRICKS, variants, 101, 103, "whole"));
        helper.assertEquals(BuildResult.Outcome.UNCHANGED, same.outcome(), same.message());
        helper.assertEquals(1, same.timeline().position, "Identical recipe recorded an edit");
        helper.setBlock(4, 1, 0, Blocks.stonebrick);
        BuildResult extra = shape.run(
            new BuildRequest.PlaceShape(
                List.of(shape.first, shape.second, restore, shape.keep, shape.pos(4)),
                BRICKS,
                variants,
                101,
                103,
                "larger"));
        helper.assertEquals(BuildResult.Outcome.UNCHANGED, extra.outcome(), extra.message());
        helper.setBlock(4, 1, 0, Blocks.air);
        shape.run(new BuildRequest.Navigate(2));
        shape.assertSaved(102, "named", Set.of(shape.first, shape.second, shape.keep));
        shape.assertBlocks();
        shape.run(new BuildRequest.PlaceShape(List.of(shape.keep), BRICKS, Map.of(), 102, 103, "small"));
        helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
        helper.succeed();
    }

    private static final class Shape {

        final GameTestHelper helper;
        final String owner = "detach_" + java.util.UUID.randomUUID();
        BlockEdits edits = new BlockEdits(owner);
        final BlockPos first, second, keep;

        Shape(GameTestHelper helper) {
            this.helper = helper;
            helper.afterTest(this::clear);
            clear();
            first = pos(0);
            second = pos(1);
            BlockPos restore = pos(2);
            keep = pos(3);
            helper.setBlock(2, 1, 0, Blocks.dirt);
            run(
                new BuildRequest.PlaceShape(
                    List.of(first, second, restore, keep),
                    BRICKS,
                    Map.of(first, GLASS, restore, GLASS),
                    0,
                    101,
                    "whole"));
        }

        void reload() {
            String key = "forma_" + owner;
            var storage = helper.getWorld().perWorldStorage;
            BuildJournal journal = (BuildJournal) storage.loadData(BuildJournal.class, key);
            NBTTagCompound tag = new NBTTagCompound();
            journal.writeToNBT(tag);
            BuildJournal restored = new BuildJournal(key);
            restored.readFromNBT(WorldBlocks.unpack(WorldBlocks.pack(tag)));
            storage.setData(key, restored);
            edits = new BlockEdits(owner);
        }

        void clear() {
            for (int x = 0; x < 4; x++) helper.setBlock(x, 1, 0, Blocks.air);
        }

        BlockPos pos(int x) {
            TestPos pos = helper.absolute(x, 1, 0);
            return new BlockPos(pos.x(), pos.y(), pos.z());
        }

        BuildRequest.DetachSection detach() {
            return new BuildRequest.DetachSection(101, 102, "remaining", List.of(first, second));
        }

        BuildResult run(BuildRequest request) {
            EditJob job = edits.start(helper.getWorld(), request);
            for (int tick = 0; tick < 100; tick++) {
                BuildResult result = job.tick(helper.getWorld());
                if (result != null) return result;
            }
            throw new AssertionError("Edit still running");
        }

        void assertBlocked(BuildRequest request, int position) {
            assertBlocked(request, position, position);
        }

        void assertBlocked(BuildRequest request, int position, int size) {
            BuildResult result = run(request);
            helper.assertEquals(BuildResult.Outcome.BLOCKED, result.outcome(), result.message());
            helper.assertTrue(!result.placementChanged(), "Rejected revision wrote world state");
            BuildTimeline timeline = result.timeline();
            helper.assertTrue(
                timeline.position == position && timeline.entries.size() == size,
                "Rejected revision changed history");
        }

        void assertSaved(long id, String recipe, Set<BlockPos> air) {
            BuildTimeline all = run(new BuildRequest.SavedBuilds(0)).timeline();
            helper.assertEquals(List.of(new BuildTimeline.Design(id, recipe, List.of())), all.designs, "Saved builds");
            BuildTimeline selected = run(new BuildRequest.SavedBuilds(id)).timeline();
            helper.assertEquals(
                air,
                Set.copyOf(
                    selected.designs.get(0)
                        .air()),
                "Owned original air");
        }

        void assertOriginal() {
            assertSaved(101, "whole", Set.of(first, second, keep));
            assertBlocks();
        }

        void assertDetached() {
            assertSaved(102, "remaining", Set.of(keep));
            assertBlocks();
        }

        void assertBlocks() {
            helper.assertBlockPresent(Blocks.glass, 0, 1, 0);
            helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 0);
            helper.assertBlockPresent(Blocks.glass, 2, 1, 0);
            helper.assertBlockPresent(Blocks.stonebrick, 3, 1, 0);
        }
    }
}
