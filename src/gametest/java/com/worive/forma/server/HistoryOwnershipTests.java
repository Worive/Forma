package com.worive.forma.server;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.ShapeRepeat;

@GameTestHolder("forma")
public final class HistoryOwnershipTests {

    @GameTest(timeoutTicks = 300)
    public static void ownerConflict(GameTestHelper helper) {
        Row row = new Row(helper);
        row.expect(row.place(3, 0, 101), Outcome.COMPLETED);
        row.expect(row.place(2, 101, 102), Outcome.COMPLETED);
        helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
        helper.setBlock(2, 1, 0, Blocks.stonebrick);
        row.expect(new BuildRequest.Navigate(1), Outcome.PARTIAL);
        row.assertReleased(101);
        row.reload(false);
        row.assertReleased(101);
        row.expect(new BuildRequest.Navigate(2), Outcome.COMPLETED);
        row.expect(row.place(1, 102, 103), Outcome.COMPLETED);
        helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void partialRedoThroughRecipe(GameTestHelper helper) {
        Row row = new Row(helper);
        row.expect(row.place(3, 0, 101), Outcome.COMPLETED);
        row.expect(row.place(3, 101, 102), Outcome.COMPLETED);
        row.expect(new BuildRequest.Navigate(0), Outcome.COMPLETED);
        helper.setBlock(2, 1, 0, Blocks.stonebrick);
        row.expect(new BuildRequest.Navigate(2), Outcome.PARTIAL);
        row.reload(false);
        row.assertReleased(102);
        row.expect(new BuildRequest.Navigate(1), Outcome.COMPLETED);
        row.assertReleased(101);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void legacyDiscardedCell(GameTestHelper helper) {
        Row row = new Row(helper);
        row.expect(row.place(3, 0, 101), Outcome.COMPLETED);
        // Old journals retained an active recipe even when the corresponding transition was discarded.
        BuildHistory history = BuildJournal.open(helper.getWorld(), row.owner);
        history.history.get(0).changes.discard(row.at(2));
        row.reload(true);
        row.assertReleased(101);
        row.expect(new BuildRequest.Navigate(0), Outcome.COMPLETED);
        helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void liquidRevisionUsesPlacedState(GameTestHelper helper) {
        Row row = new Row(helper);
        BlockVariant water = new BlockVariant("minecraft:flowing_water", 0);
        helper.setBlock(0, 1, 0, Blocks.flowing_water);
        row.expect(row.place(2, 0, 101, water), Outcome.COMPLETED);
        helper.assertBlockPresent(Blocks.water, 0, 1, 0);
        row.expect(row.place(3, 101, 102, water), Outcome.COMPLETED);
        row.reload(false);
        var rename = row.expect(row.place(3, 102, 103, water), Outcome.COMPLETED);
        helper.assertTrue(!rename.placementChanged(), "Renaming a liquid section rewrote it");
        row.expect(row.place(1, 103, 104, water), Outcome.COMPLETED);
        helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
        helper.succeed();
    }

    private static final class Row {

        final GameTestHelper helper;
        final String owner = "history_" + UUID.randomUUID();
        BlockEdits edits = new BlockEdits(owner);

        Row(GameTestHelper helper) {
            this.helper = helper;
            for (int x = 0; x < 3; x++) helper.setBlock(x, 1, 0, Blocks.dirt);
            helper.afterTest(() -> { for (int x = 0; x < 3; x++) helper.setBlock(x, 1, 0, Blocks.air); });
        }

        BlockPos at(int x) {
            var pos = helper.absolute(x, 1, 0);
            return new BlockPos(pos.x(), pos.y(), pos.z());
        }

        BuildRequest.PlaceShape place(int count, long old, long id) {
            return place(count, old, id, new BlockVariant("minecraft:stonebrick", 0));
        }

        BuildRequest.PlaceShape place(int count, long old, long id, BlockVariant block) {
            BlockPos zero = new BlockPos(0, 0, 0);
            BuildSection section = new BuildSection(
                new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, block))));
            var cells = section.cells(at(0), new ShapeRepeat(count, ShapeRepeat.Direction.EAST, 0), 256, 131072);
            return new BuildRequest.PlaceShape(
                new ArrayList<>(cells.keySet()),
                new BuildRequest.Material(block, "Section"),
                cells,
                old,
                id,
                "Row " + id);
        }

        void assertReleased(long id) {
            BuildResult lookup = expect(new BuildRequest.SavedBuilds(0, at(2)), Outcome.UNCHANGED);
            helper.assertTrue(lookup.timeline().designs.isEmpty(), "Reclaimed a hand-built brick");
            expect(place(2, id, 104), Outcome.BLOCKED);
            expect(place(3, id, 105), Outcome.BLOCKED);
            helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 0);
        }

        BuildResult expect(BuildRequest request, Outcome expected) {
            EditJob job = edits.start(helper.getWorld(), request);
            for (int tick = 0; tick < 100; tick++) {
                BuildResult result = job.tick(helper.getWorld());
                if (result == null) continue;
                helper.assertEquals(expected, result.outcome(), result.message());
                return result;
            }
            throw new AssertionError("Edit still running");
        }

        void reload(boolean legacy) {
            String key = "forma_" + owner;
            var storage = helper.getWorld().perWorldStorage;
            BuildJournal journal = (BuildJournal) storage.loadData(BuildJournal.class, key);
            NBTTagCompound tag = new NBTTagCompound();
            journal.writeToNBT(tag);
            if (legacy) tag.removeTag("ownershipChecked");
            BuildJournal restored = new BuildJournal(key);
            restored.readFromNBT(WorldBlocks.unpack(WorldBlocks.pack(tag)));
            storage.setData(key, restored);
            edits = new BlockEdits(owner);
        }
    }
}
