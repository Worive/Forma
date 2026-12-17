package com.worive.forma.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.internal.GameTestSequence;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.StepBlocks;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;
import com.worive.forma.common.world.PartMaterials;
import com.worive.forma.common.world.WorldMask;

@GameTestHolder("forma")
public final class BuildEditTests {

    private static final int CELL = 5;
    private static final BuildRequest.Material STONE_BRICKS = new BuildRequest.Material(
        new BlockVariant("minecraft:stonebrick", 0),
        "Stone Bricks");
    private static final BuildRequest.Material GLASS = new BuildRequest.Material(
        new BlockVariant("minecraft:glass", 0),
        "Glass");

    @GameTest(timeoutTicks = 300)
    public static void naturalizePin(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 0, 0, 2, 4, 2, Blocks.stone);
        BlockPos pin = edits.box(1, 2, 1, 1, 2, 1).min;
        edits.run(() -> new BuildRequest.Surface(List.of(), pin, 1, 1, BuildRequest.Surface.Mode.NATURALIZE))
            .thenExecute("stay inside the pinned radius and depth", () -> {
                helper.assertBlockPresent(Blocks.grass, 1, 3, 1);
                helper.assertBlockPresent(Blocks.grass, 2, 3, 1);
                helper.assertBlockPresent(Blocks.stone, 2, 3, 2);
                helper.assertBlockPresent(Blocks.stone, 1, 4, 1);
                helper.assertBlockPresent(Blocks.stone, 1, 0, 1);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void naturalizeSelection(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 0, 0, 3, 4, 0, Blocks.stone);
        var boxes = List.of(edits.box(0, 0, 0, 0, 4, 0), edits.box(2, 1, 0, 2, 3, 0));
        edits.run(() -> new BuildRequest.Surface(boxes, null, 8, 5, BuildRequest.Surface.Mode.NATURALIZE))
            .thenExecute("naturalize only the selected columns and levels", () -> {
                helper.assertTrue(edits.result.placementChanged(), edits.result.message());
                helper.assertBlockPresent(Blocks.grass, 0, 4, 0);
                edits.assertBox(0, 1, 0, 0, 3, 0, Blocks.dirt);
                helper.assertBlockPresent(Blocks.stone, 0, 0, 0);
                edits.assertBox(1, 0, 0, 1, 4, 0, Blocks.stone);
                helper.assertBlockPresent(Blocks.grass, 2, 3, 0);
                helper.assertBlockPresent(Blocks.stone, 2, 4, 0);
                edits.start(new BuildRequest.Navigate(0));
                edits.finishNow();
                edits.assertBox(0, 0, 0, 3, 4, 0, Blocks.stone);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void independentBuildersRetainChangesAcrossUndoAndReload(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        String first = "test_" + java.util.UUID.randomUUID(), second = "other_" + first;
        edits.edits = new BlockEdits(first);
        edits.start(new BuildRequest.Fill(List.of(edits.box(0, 1, 0, 2, 1, 0)), STONE_BRICKS));
        edits.finishNow();
        edits.edits = new BlockEdits(second);
        edits.start(new BuildRequest.Fill(List.of(edits.box(1, 1, 0, 1, 1, 0)), GLASS));
        edits.finishNow();
        reload(edits, first);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.PARTIAL, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.air, 0, 1, 0);
        helper.assertBlockPresent(Blocks.glass, 1, 1, 0);
        helper.assertBlockPresent(Blocks.air, 2, 1, 0);
        reload(edits, first);
        edits.start(new BuildRequest.Navigate(1));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
        helper.assertBlockPresent(Blocks.glass, 1, 1, 0);
        helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 0);
        reload(edits, second);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        edits.assertBox(0, 1, 0, 2, 1, 0, Blocks.stonebrick);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void savedBuildSurvivesReloadAndAnotherOwner(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        String owner = "test_" + java.util.UUID.randomUUID();
        BlockPos a = edits.pos(0, 1, 0), b = edits.pos(1, 1, 0), c = edits.pos(2, 1, 0);
        edits.edits = new BlockEdits(owner);
        edits.sequence()
            .thenExecute("reload private builds and protect edits", () -> {
                helper.setBlock(0, 1, 0, Blocks.dirt);
                edits.start(new BuildRequest.PlaceShape(List.of(a, b), STONE_BRICKS, Map.of(), 0, 101, "arch"));
                edits.finishNow();
                edits.start(new BuildRequest.PlaceShape(List.of(c), GLASS, Map.of(), 0, 102, "tower"));
                edits.finishNow();
                reload(edits, owner);
                edits.edits = new BlockEdits("other_" + owner);
                edits.start(new BuildRequest.SavedBuilds(0));
                edits.finishNow();
                helper.assertTrue(edits.result.timeline().designs.isEmpty(), "Different owners share builds");
                edits.start(new BuildRequest.SavedBuilds(0, b));
                edits.finishNow();
                helper
                    .assertTrue(edits.result.timeline().designs.isEmpty(), "Point lookup leaked another owner's build");
                edits.edits = new BlockEdits(owner);
                edits.start(new BuildRequest.SavedBuilds(0, b));
                edits.finishNow();
                helper.assertTrue(
                    edits.result.timeline().designs.size() == 1 && edits.result.timeline().designs.get(0)
                        .id() == 101
                        && edits.result.timeline().designs.get(0)
                            .air()
                            .equals(List.of(b)),
                    "Point lookup lost the saved footprint");
                edits.start(new BuildRequest.SavedBuilds(101));
                edits.finishNow();
                helper.assertTrue(
                    edits.result.timeline().designs.size() == 1 && edits.result.timeline().designs.get(0)
                        .air()
                        .equals(List.of(b)),
                    "Original air did not survive");
                edits.start(new BuildRequest.PlaceShape(List.of(b), GLASS, Map.of(), 101, 103, "revised"));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                helper.assertBlockPresent(Blocks.glass, 1, 1, 0);
                helper.assertBlockPresent(Blocks.glass, 2, 1, 0);
                edits.start(new BuildRequest.Navigate(2));
                edits.finishNow();
                reload(edits, owner);
                edits.start(new BuildRequest.SavedBuilds(101));
                edits.finishNow();
                helper.assertTrue(
                    edits.result.timeline().designs.get(0)
                        .recipe()
                        .equals("arch"),
                    "Original recipe lost after undo");
                helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
                edits.start(new BuildRequest.Navigate(3));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                helper.setBlock(1, 1, 0, Blocks.diamond_block);
                edits.start(new BuildRequest.PlaceShape(List.of(a), GLASS, Map.of(), 103, 104, "conflict"));
                edits.finishNow();
                helper.assertTrue(edits.result.outcome() == BuildResult.Outcome.BLOCKED, "Overwrote another builder");
                helper.assertBlockPresent(Blocks.diamond_block, 1, 1, 0);
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                edits.start(new BuildRequest.SavedBuilds(0, a));
                edits.finishNow();
                helper.assertTrue(edits.result.timeline().designs.isEmpty(), "Returned a removed cell");
                edits.start(new BuildRequest.PlaceShape(List.of(c), STONE_BRICKS, Map.of(), 0, 105, "overlap"));
                edits.finishNow();
                edits.start(new BuildRequest.SavedBuilds(0, c));
                edits.finishNow();
                helper.assertTrue(
                    edits.result.outcome() == BuildResult.Outcome.BLOCKED && edits.result.timeline().designs.isEmpty(),
                    "Ambiguous lookup picked an arbitrary layer");
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void interruptedRedoAndBiomeConflicts(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        BlockPos at = edits.pos(1, 1, 1);
        int original = WorldBlocks.biome(edits.world, at.x, at.z);
        helper.afterTest(() -> WorldBlocks.setBiome(edits.world, at.x, at.z, original));
        BuildJournal journal = new BuildJournal("test_interrupted");
        BuildHistory history = journal.attach(edits.world);
        for (int i = 0; i < 65; i++) {
            BuildHistory.Changes changes = new BuildHistory.Changes();
            changes.addBiome(new BuildHistory.BiomeChange(at.x, at.z, i, i + 1));
            history.record("Column " + i, changes);
        }
        history.position = 64;
        history.interruptedAction = 64;
        NBTTagCompound data = new NBTTagCompound();
        journal.writeToNBT(data);
        BuildJournal fresh = new BuildJournal("test_reload");
        fresh.readFromNBT(WorldBlocks.unpack(WorldBlocks.pack(data)));
        BuildHistory loaded = fresh.attach(edits.world);
        helper.assertTrue(
            loaded.timeline()
                .interruptedRedo() && loaded.timeline().entries.size() == 64,
            "Lost interrupted redo at the journal limit");
        // Another editor changed 65 back to 64. Older transitions must not undo their work.
        WorldBlocks.setBiome(edits.world, at.x, at.z, 64);
        edits.job = new EditJob(edits.world, loaded, true);
        loaded.navigate(edits.job, edits.world, 0);
        edits.finishNow();
        helper.assertTrue(
            WorldBlocks.biome(edits.world, at.x, at.z) == 64 && edits.result.outcome() == BuildResult.Outcome.PARTIAL,
            "Older history overwrote a conflicting column");
        helper.succeed();
    }

    private static void reload(Edits edits, String owner) {
        String key = "forma_" + owner;
        BuildJournal journal = (BuildJournal) edits.world.perWorldStorage.loadData(BuildJournal.class, key);
        edits.helper.assertTrue(journal.isDirty(), "Journal was never scheduled for saving");
        NBTTagCompound tag = new NBTTagCompound();
        journal.writeToNBT(tag);
        BuildJournal restored = new BuildJournal(key);
        restored.readFromNBT(WorldBlocks.unpack(WorldBlocks.pack(tag)));
        edits.world.perWorldStorage.setData(key, restored);
        edits.edits = new BlockEdits(owner);
    }

    @GameTest(timeoutTicks = 300)
    public static void reviseShapeProtectsMatchingTerrain(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        BlockPos a = edits.pos(0, 1, 0), b = edits.pos(1, 1, 0), c = edits.pos(2, 1, 0);
        edits.sequence()
            .thenExecute("protect matching cells and restore flowing liquid", () -> {
                helper.setBlock(0, 1, 0, Blocks.stonebrick);
                helper.setBlock(1, 1, 0, Blocks.flowing_water);
                edits.start(new BuildRequest.PlaceShape(List.of(a, b), STONE_BRICKS, Map.of(), 0, 101));
                edits.finishNow();
                helper.setBlock(0, 1, 0, Blocks.chest);
                edits.start(new BuildRequest.PlaceShape(List.of(a, c), GLASS, Map.of(), 101, 102));
                edits.finishNow();
                helper.assertTrue(edits.result.outcome() == BuildResult.Outcome.BLOCKED, "stale matching block");
                helper.assertEquals(a, edits.result.conflict(), "find the changed block");
                helper.assertBlockPresent(Blocks.chest, 0, 1, 0);
                helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 0);
                helper.assertBlockPresent(Blocks.air, 2, 1, 0);
                helper.setBlock(0, 1, 0, Blocks.stonebrick);
                edits.start(new BuildRequest.PlaceShape(List.of(c), GLASS, Map.of(), 101, 102));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
                helper.assertBlockPresent(Blocks.flowing_water, 1, 1, 0);
                helper.assertBlockPresent(Blocks.glass, 2, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void reviseShapeAndUndo(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        BlockPos a = edits.pos(0, 1, 0), b = edits.pos(1, 1, 0), c = edits.pos(2, 1, 0);
        edits.sequence()
            .thenExecute("original spans dirt and air", () -> {
                helper.setBlock(0, 1, 0, Blocks.dirt);
                edits.start(new BuildRequest.PlaceShape(List.of(a, b), STONE_BRICKS, Map.of(), 0, 101));
                edits.finishNow();
                edits.assertBox(0, 1, 0, 1, 1, 0, Blocks.stonebrick);
            })
            .thenExecute("move and change material", () -> {
                edits.start(new BuildRequest.PlaceShape(List.of(b, c), GLASS, Map.of(), 101, 102));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                edits.assertBox(1, 1, 0, 2, 1, 0, Blocks.glass);
            })
            .thenExecute("shrinking restores the terrain under a shared cell", () -> {
                edits.start(new BuildRequest.PlaceShape(List.of(a), GLASS, Map.of(), 101, 103));
                edits.finishNow();
                helper.assertTrue(edits.result.outcome() == BuildResult.Outcome.BLOCKED, "stale shape id");
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                edits.assertBox(1, 1, 0, 2, 1, 0, Blocks.glass);
                edits.start(new BuildRequest.PlaceShape(List.of(c), GLASS, Map.of(), 102, 103));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.air, 1, 1, 0);
                helper.assertBlockPresent(Blocks.glass, 2, 1, 0);
            })
            .thenExecute("conflict refuses the entire revision", () -> {
                helper.setBlock(2, 1, 0, Blocks.gold_block);
                edits.start(new BuildRequest.PlaceShape(List.of(a), GLASS, Map.of(), 103, 104));
                edits.finishNow();
                helper.assertTrue(edits.result.outcome() == BuildResult.Outcome.BLOCKED, "expected conflict");
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                helper.assertBlockPresent(Blocks.gold_block, 2, 1, 0);
                helper.setBlock(2, 1, 0, Blocks.glass);
            })
            .thenExecute("each version is one undo step", () -> {
                edits.start(new BuildRequest.Navigate(2));
                edits.finishNow();
                edits.assertBox(1, 1, 0, 2, 1, 0, Blocks.glass);
                edits.start(new BuildRequest.Navigate(1));
                edits.finishNow();
                edits.assertBox(0, 1, 0, 1, 1, 0, Blocks.stonebrick);
                helper.assertBlockPresent(Blocks.air, 2, 1, 0);
                edits.start(new BuildRequest.Navigate(0));
                edits.finishNow();
                helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
                edits.assertBox(1, 1, 0, 2, 1, 0, Blocks.air);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void centerFillAcrossBoxesUndoesTogether(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        Cuboid left = edits.box(0, 1, 0, 1, 3, 2);
        Cuboid right = edits.box(2, 1, 0, 4, 3, 2);
        edits.run(() -> new BuildRequest.Fill(List.of(right, left), STONE_BRICKS, BuildRequest.Fill.Mode.CENTER))
            .thenExecute("only the middle cells changed", () -> {
                edits.assertBox(0, 2, 1, 1, 2, 1, Blocks.stonebrick);
                helper.assertBlockPresent(Blocks.stonebrick, 3, 2, 1);
                helper.assertEquals(3, edits.result.timeline().entries.get(0).blocks, "blocks recorded");
            })
            .thenExecute(
                "undo both centers",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("both boxes are clear", () -> edits.assertBox(0, 1, 0, 4, 3, 2, Blocks.air))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void fillUndoRedo(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        Cuboid box = edits.box(0, 1, 0, 2, 2, 2);
        edits.sequence()
            .thenExecute("start fill", () -> edits.start(new BuildRequest.Fill(List.of(box), STONE_BRICKS)))
            .thenWaitUntil("fill finishes", edits::finish)
            .thenExecute("box filled", () -> edits.assertBox(0, 1, 0, 2, 2, 2, Blocks.stonebrick))
            .thenExecute("timeline has the fill", () -> {
                helper.assertEquals(1, edits.result.timeline().entries.size(), "timeline entries");
                helper.assertEquals(3 * 2 * 3, edits.result.timeline().entries.get(0).blocks, "blocks recorded");
            })
            .thenExecute(
                "start undo",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("box is air again", () -> edits.assertBox(0, 1, 0, 2, 2, 2, Blocks.air))
            .thenExecute(
                "start redo",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .redoTarget())))
            .thenWaitUntil("redo finishes", edits::finish)
            .thenExecute("box filled again", () -> edits.assertBox(0, 1, 0, 2, 2, 2, Blocks.stonebrick))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void fillRecordsTheEditBounds(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        Cuboid box = edits.box(0, 1, 0, 2, 2, 2);
        edits.sequence()
            .thenExecute("start fill", () -> edits.start(new BuildRequest.Fill(List.of(box), STONE_BRICKS)))
            .thenWaitUntil("fill finishes", edits::finish)
            .thenExecute("entry carries the filled box", () -> {
                Cuboid bounds = edits.result.timeline().entries.get(0).bounds;
                helper.assertTrue(bounds != null, "bounds recorded");
                helper.assertTrue(
                    bounds.min.equals(box.min) && bounds.max.equals(box.max),
                    "bounds " + bounds.min + " " + bounds.max);
            })
            .thenSucceed();
    }

    @GameTest
    public static void recolorPartMaterials(GameTestHelper helper) {
        var red = new BlockVariant("minecraft:wool", 14);
        var blue = new BlockVariant("minecraft:wool", 11);
        NBTTagCompound tile = new NBTTagCompound();
        tile.setInteger("tilesCount", 4);
        for (int i = 0; i < 4; i++) {
            var part = new NBTTagCompound();
            part.setString("tID", "BlockTileBlock");
            part.setString("block", red.registry());
            part.setInteger("meta", i == 1 ? 11 : 14);
            part.setInteger("bSize", 1);
            part.setInteger("bBox0minX", i * 4);
            if (i == 3) part.setInteger("cutoutType", 1);
            tile.setTag("t" + i, part);
        }
        var original = tile.copy();
        var result = PartMaterials.replace(PartMaterials.LITTLE, tile, Map.of(red, blue, blue, red));
        helper.assertTrue(original.equals(tile), "original tile retained for undo");
        for (int i = 0; i < 4; i++) {
            var part = result.getCompoundTag("t" + i);
            helper.assertTrue(part.getInteger("meta") == (i % 2 == 0 ? 11 : 14), "simultaneous swap, cutout untouched");
            helper.assertTrue(part.getInteger("bBox0minX") == i * 4, "box bounds preserved");
        }
        helper.assertTrue(
            PartMaterials.replace(PartMaterials.LITTLE, tile, Map.of(GLASS.block(), red)) == null,
            "stale source");
        helper.assertTrue(
            PartMaterials.replace(PartMaterials.LITTLE, tile, Map.of(red, GLASS.block())) == null,
            "non-opaque target");
        tile.getCompoundTag("t0")
            .setBoolean("isStructure", true);
        helper.assertTrue(
            PartMaterials.slots(PartMaterials.LITTLE, tile)
                .isEmpty(),
            "structure protected");

        var parts = new NBTTagList();
        var strip = new NBTTagCompound();
        strip.setString("id", "mcr_edge");
        strip.setString("material", "minecraft:stained_hardened_clay_11");
        parts.appendTag(strip);
        tile.setTag("parts", parts);
        helper.assertTrue(
            PartMaterials.slots(PartMaterials.MICRO, tile)
                .get(0)
                .source()
                .equals(new BlockVariant("minecraft:stained_hardened_clay", 11)),
            "variant suffix after underscores");
        parts.appendTag(new NBTTagCompound());
        helper.assertTrue(
            PartMaterials.slots(PartMaterials.MICRO, tile)
                .isEmpty(),
            "functional assembly protected");
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void grassDecaySurvivesRecolorAndUndo(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.stone);
        var grass = new BlockVariant("minecraft:grass", 0);
        var stone = new BlockVariant("minecraft:stone", 0);
        var cells = List.of(edits.pos(0, 1, 0));
        edits.start(new BuildRequest.Recolor(List.of(new BuildRequest.Recolor.Row(stone, grass, cells))));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.grass, 0, 1, 0);
        helper.setBlock(0, 1, 0, Blocks.dirt);
        edits.start(new BuildRequest.Recolor(List.of(new BuildRequest.Recolor.Row(grass, GLASS.block(), cells))));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.glass, 0, 1, 0);
        edits.start(new BuildRequest.Navigate(1));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.dirt, 0, 1, 0);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.stone, 0, 1, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void recolorChecksSourceBeforeWriting(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.stone);
        helper.setBlock(1, 1, 0, Blocks.dirt);
        var stone = new BlockVariant("minecraft:stone", 0);
        var first = new BuildRequest.Recolor.Row(stone, GLASS.block(), List.of(edits.pos(0, 1, 0)));
        var stale = new BuildRequest.Recolor.Row(stone, GLASS.block(), List.of(edits.pos(1, 1, 0)));
        var second = new BuildRequest.Recolor.Row(
            new BlockVariant("minecraft:dirt", 0),
            GLASS.block(),
            List.of(edits.pos(1, 1, 0)));
        edits.run(() -> new BuildRequest.Recolor(List.of(first, stale)))
            .thenExecute("stale draft writes nothing", () -> {
                helper.assertBlockPresent(Blocks.stone, 0, 1, 0);
                helper.assertBlockPresent(Blocks.dirt, 1, 1, 0);
                edits.start(new BuildRequest.Recolor(List.of(first, second)));
            })
            .thenWaitUntil("apply both rows", edits::finish)
            .thenExecute("both sources map to glass", () -> {
                helper.assertBlockPresent(Blocks.glass, 0, 1, 0);
                helper.assertBlockPresent(Blocks.glass, 1, 1, 0);
                edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget()));
            })
            .thenWaitUntil("undo the palette", edits::finish)
            .thenExecute("restore distinct materials", () -> {
                helper.assertBlockPresent(Blocks.stone, 0, 1, 0);
                helper.assertBlockPresent(Blocks.dirt, 1, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void replaceChangesOnlyMatchingBlocks(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        for (int x = 0; x < CELL; x++) helper.setBlock(x, 1, 0, x % 2 == 0 ? Blocks.stone : Blocks.dirt);
        Cuboid row = edits.box(0, 1, 0, CELL - 1, 1, 0);
        edits
            .run(
                () -> new BuildRequest.Replace(
                    List.of(row),
                    List.of(new BlockMask.Entry(new BlockVariant("minecraft:dirt", 0), true)),
                    GLASS))
            .thenExecute("dirt became glass, stone stayed", () -> {
                for (int x = 0; x < CELL; x++) {
                    helper.assertBlockPresent(x % 2 == 0 ? Blocks.stone : Blocks.glass, x, 1, 0);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void hollowKeepsTheShell(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 2, 3, 2, Blocks.stone);
        Cuboid cube = edits.box(0, 1, 0, 2, 3, 2);
        edits.run(() -> new BuildRequest.Hollow(List.of(cube), 1, null))
            .thenExecute("only the core is carved", () -> {
                for (int x = 0; x <= 2; x++) for (int y = 1; y <= 3; y++) for (int z = 0; z <= 2; z++) {
                    boolean core = x == 1 && y == 2 && z == 1;
                    helper.assertBlockPresent(core ? Blocks.air : Blocks.stone, x, y, z);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stackRepeatsByStep(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.gold_block);
        Cuboid source = edits.box(0, 1, 0, 0, 1, 0);
        edits
            .run(
                () -> new BuildRequest.Stack(
                    List.of(source),
                    new BlockPos(2, 0, 0),
                    2,
                    false,
                    true,
                    BlockEntities.WITH_DATA,
                    Entities.SKIP))
            .thenExecute("copies at every step", () -> {
                for (int x = 0; x < CELL; x++) {
                    helper.assertBlockPresent(x % 2 == 0 ? Blocks.gold_block : Blocks.air, x, 1, 0);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void distributedStackHandlesUnequalGapsAndOverlaps(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.gold_block);
        helper.setBlock(1, 1, 0, Blocks.stone);
        Cuboid source = edits.box(0, 1, 0, 1, 1, 0);
        edits
            .run(
                () -> new BuildRequest.Stack(
                    List.of(source),
                    new BlockPos(3, 0, 0),
                    2,
                    false,
                    true,
                    BlockEntities.WITH_DATA,
                    Entities.SKIP,
                    true))
            .thenExecute("copies at +2 and +3, with the last one winning", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 2, 1, 0);
                helper.assertBlockPresent(Blocks.gold_block, 3, 1, 0);
                helper.assertBlockPresent(Blocks.stone, 4, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void overlappingStackKeepsTheLastCopyAndUndoesAsOneEdit(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.gold_block);
        helper.setBlock(1, 1, 0, Blocks.stone);
        Cuboid source = edits.box(0, 1, 0, 1, 1, 0);
        edits
            .run(
                () -> new BuildRequest.Stack(
                    List.of(source),
                    new BlockPos(1, 0, 0),
                    2,
                    false,
                    true,
                    BlockEntities.WITH_DATA,
                    Entities.SKIP))
            .thenExecute("the later copy wins at the shared destination", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 1, 1, 0);
                helper.assertBlockPresent(Blocks.gold_block, 2, 1, 0);
                helper.assertBlockPresent(Blocks.stone, 3, 1, 0);
            })
            .thenExecute(
                "start undo",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("the source and destinations were restored", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 0, 1, 0);
                helper.assertBlockPresent(Blocks.stone, 1, 1, 0);
                helper.assertBlockPresent(Blocks.air, 2, 1, 0);
                helper.assertBlockPresent(Blocks.air, 3, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stackOnBothSides(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(2, 1, 2, Blocks.gold_block);
        Cuboid source = edits.box(2, 1, 2, 2, 1, 2);
        edits
            .run(
                () -> new BuildRequest.Stack(
                    List.of(source),
                    new BlockPos(0, 0, 2),
                    1,
                    true,
                    true,
                    BlockEntities.WITH_DATA,
                    Entities.SKIP))
            .thenExecute("one copy each way", () -> {
                for (int z = 0; z < CELL; z++) {
                    helper.assertBlockPresent(z % 2 == 0 ? Blocks.gold_block : Blocks.air, 2, 1, z);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stackUprightWheelTurnsLogs(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(2, 4, 2, Blocks.log, 0);
        Cuboid source = edits.box(2, 4, 2, 2, 4, 2);
        edits
            .run(
                () -> new BuildRequest.StackAround(
                    List.of(source),
                    edits.pos(2, 2, 2),
                    false,
                    3,
                    0,
                    360,
                    true,
                    BlockEntities.SKIP,
                    Revolve.Axis.X))
            .thenExecute("logs follow the spokes around X", () -> {
                helper.assertBlockPresent(Blocks.log, 0, 2, 4, 2);
                helper.assertBlockPresent(Blocks.log, 8, 2, 2, 4);
                helper.assertBlockPresent(Blocks.log, 0, 2, 0, 2);
                helper.assertBlockPresent(Blocks.log, 8, 2, 2, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stackRotatedCopiesMaskAndUndo(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(4, 1, 2, Blocks.stone_stairs, 0);
        helper.setBlock(2, 1, 0, Blocks.dirt);
        Cuboid source = edits.box(4, 1, 2, 4, 1, 2);
        BlockMask onlyAir = new BlockMask(false, List.of(), true, false, false, null, null);
        edits
            .run(
                () -> new BuildRequest.Masked(
                    new BuildRequest.StackAround(
                        List.of(source),
                        edits.pos(2, 1, 2),
                        false,
                        7,
                        0,
                        360,
                        true,
                        BlockEntities.WITH_DATA),
                    onlyAir))
            .thenExecute("quarter turns rotate stairs, diagonals keep facing, and dirt is protected", () -> {
                helper.assertBlockPresent(Blocks.stone_stairs, 0, 4, 1, 2);
                helper.assertBlockPresent(Blocks.stone_stairs, 0, 3, 1, 3);
                helper.assertBlockPresent(Blocks.stone_stairs, 2, 2, 1, 4);
                helper.assertBlockPresent(Blocks.stone_stairs, 1, 0, 1, 2);
                helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
                helper.assertEquals(1, edits.result.timeline().entries.size(), "history entries");
                helper.assertEquals(6, edits.result.timeline().entries.get(0).blocks, "destinations recorded");
            })
            .thenExecute(
                "undo the copies",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("all copies were undone together", () -> {
                helper.assertBlockPresent(Blocks.stone_stairs, 0, 4, 1, 2);
                helper.assertBlockPresent(Blocks.dirt, 2, 1, 0);
                helper.assertBlockPresent(Blocks.air, 3, 1, 3);
                helper.assertBlockPresent(Blocks.air, 2, 1, 4);
                helper.assertBlockPresent(Blocks.air, 0, 1, 2);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stackRevolveBuildsAProfileByHeight(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(4, 1, 2, Blocks.gold_block);
        helper.setBlock(3, 2, 2, Blocks.lapis_block);
        Cuboid source = edits.box(3, 1, 2, 4, 2, 2);
        edits
            .run(
                () -> new BuildRequest.StackAround(
                    List.of(source),
                    edits.pos(2, 1, 2),
                    true,
                    1,
                    0,
                    360,
                    true,
                    BlockEntities.WITH_DATA))
            .thenExecute("the base and cap sweep their own radius", () -> {
                for (int x = 0; x < CELL; x++) for (int z = 0; z < CELL; z++) {
                    long radius = Math.round(Math.hypot(x - 2, z - 2));
                    helper.assertBlockPresent(radius == 2 ? Blocks.gold_block : Blocks.air, x, 1, z);
                    helper.assertBlockPresent(radius == 1 ? Blocks.lapis_block : Blocks.air, x, 2, z);
                }
                helper.assertEquals(1, edits.result.timeline().entries.size(), "history entries");
                helper.assertEquals(18, edits.result.timeline().entries.get(0).blocks, "destinations recorded");
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void moveVacatesTheSource(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.lapis_block);
        Cuboid source = edits.box(0, 1, 0, 0, 1, 0);
        edits
            .run(
                () -> new BuildRequest.Move(
                    List.of(source),
                    new BlockPos(3, 0, 3),
                    BlockTransform.NONE,
                    false,
                    BlockEntities.WITH_DATA,
                    Entities.SKIP))
            .thenExecute("block moved", () -> {
                helper.assertBlockPresent(Blocks.air, 0, 1, 0);
                helper.assertBlockPresent(Blocks.lapis_block, 3, 1, 3);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void copyThenPasteAtAnchor(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 0, Blocks.gold_block);
        helper.setBlock(0, 2, 0, Blocks.lapis_block);
        Cuboid column = edits.box(0, 1, 0, 0, 2, 0);
        BlockPos anchor = edits.pos(4, 1, 4);
        edits.run(() -> new BuildRequest.Copy(List.of(column)))
            .thenExecute(
                "clipboard holds the column",
                () -> helper.assertNotNull(edits.result.clipboard(), "clipboard"))
            .thenExecute("start paste", () -> edits.start(new BuildRequest.Paste(edits.result.clipboard(), anchor)))
            .thenWaitUntil("paste finishes", edits::finish)
            .thenExecute("column pasted, source kept", () -> {
                helper.assertBlockPresent(Blocks.gold_block, 4, 1, 4);
                helper.assertBlockPresent(Blocks.lapis_block, 4, 2, 4);
                helper.assertBlockPresent(Blocks.gold_block, 0, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void eraseRegionLeavesAir(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 2, 1, 2, Blocks.stone);
        Cuboid slab = edits.box(0, 1, 0, 2, 1, 2);
        edits.run(() -> new BuildRequest.Erase(List.of(slab), null, 0, BuildRequest.Erase.Mode.REGION, null))
            .thenExecute("slab erased", () -> edits.assertBox(0, 1, 0, 2, 1, 2, Blocks.air))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void clearHistoryForgetsEdits(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        Cuboid block = edits.box(0, 1, 0, 0, 1, 0);
        edits.run(() -> new BuildRequest.Fill(List.of(block), STONE_BRICKS))
            .thenExecute("start clear history", () -> edits.start(new BuildRequest.ClearHistory()))
            .thenWaitUntil("clear finishes", edits::finish)
            .thenExecute("timeline is empty, world kept", () -> {
                helper.assertTrue(
                    edits.result.timeline().entries.isEmpty(),
                    "entries " + edits.result.timeline().entries.size());
                helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void maskPreviewAndEditAgreeAtLiquidAndWorldEdges(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(1, 1, 1, 3, 3, 3, Blocks.stone);
        BlockPos pos = edits.pos(2, 2, 2);
        BlockMask surface = new BlockMask(false, List.of(), false, false, true, null, null);
        helper.assertTrue(!WorldMask.allows(edits.world, surface, pos), "Buried stone passed the surface mask");
        helper.setBlock(2, 3, 2, Blocks.water);
        BlockMask waterAbove = new BlockMask(
            false,
            List.of(),
            false,
            false,
            true,
            null,
            null,
            List.of(new BlockMask.Entry(new BlockVariant("minecraft:water", 0), true)),
            List.of(),
            List.of(),
            false);
        helper.assertTrue(WorldMask.allows(edits.world, waterAbove, pos), "Liquid above should expose the surface");
        helper.assertTrue(
            WorldMask.allows(waterAbove, edits.world, pos, Blocks.stone, 0),
            "Snapshot rejected the same destination");
        helper.assertTrue(
            !WorldMask.allows(edits.world, surface, new BlockPos(30000000, pos.y, pos.z)),
            "Preview accepted an invalid x");
        helper.assertTrue(
            !WorldMask.allows(edits.world, surface, new BlockPos(pos.x, -1, pos.z)),
            "Preview accepted an invalid y");
        edits.start(new BuildRequest.Masked(new BuildRequest.Fill(List.of(new Cuboid(pos, pos)), GLASS), waterAbove));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.glass, 2, 2, 2);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void surfaceRimAndDeviceMasks(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(1, 1, 1, 3, 2, 3, Blocks.stone);
        helper.setBlock(3, 2, 2, Blocks.chest);
        BlockMask rim = new BlockMask(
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
            BlockMask.Face.RIM,
            false);
        BlockMask safe = skipDevices();
        helper.assertTrue(WorldMask.allows(edits.world, rim, edits.pos(1, 2, 2)), "Missing exposed rim");
        helper.assertTrue(!WorldMask.allows(edits.world, rim, edits.pos(1, 1, 2)), "Side alone is not a rim");
        helper.assertTrue(!WorldMask.allows(edits.world, rim, edits.pos(2, 2, 2)), "Top alone is not a rim");
        helper.assertTrue(!WorldMask.allows(edits.world, safe, edits.pos(3, 2, 2)), "Chest must be skipped");
        edits.start(new BuildRequest.Masked(new BuildRequest.Fill(List.of(edits.box(1, 2, 2, 3, 2, 2)), GLASS), safe));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.glass, 1, 2, 2);
        helper.assertBlockPresent(Blocks.glass, 2, 2, 2);
        helper.assertBlockPresent(Blocks.chest, 3, 2, 2);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void reserveAirAndStone(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 2, 1, 0, Blocks.stone);
        var protectedColumn = new BlockMask.Reserved(edits.pos(1, 1, 0), edits.pos(1, 2, 0));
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
            List.of(protectedColumn));
        edits.start(new BuildRequest.Masked(new BuildRequest.Fill(List.of(edits.box(0, 1, 0, 2, 2, 0)), GLASS), mask));
        edits.finishNow();
        for (int x = 0; x < 3; x++) {
            helper.assertBlockPresent(x == 1 ? Blocks.stone : Blocks.glass, x, 1, 0);
            helper.assertBlockPresent(x == 1 ? Blocks.air : Blocks.glass, x, 2, 0);
        }
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        for (int x = 0; x < 3; x++) {
            helper.assertBlockPresent(Blocks.stone, x, 1, 0);
            helper.assertBlockPresent(Blocks.air, x, 2, 0);
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void terrainMaskPreservesBuildBuffer(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        helper.setBlock(0, 1, 2, Blocks.stonebrick);
        helper.setBlock(3, 2, 3, Blocks.stone);
        var brick = new BlockMask.Entry(new BlockVariant("minecraft:stonebrick", 0), true);
        BlockMask mask = new BlockMask(
            false,
            List.of(),
            false,
            true,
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
            BlockMask.Slope.FLAT,
            new BlockMask.Proximity(List.of(brick), 1, true));
        for (int x = 1; x <= 3; x++) {
            BlockPos pos = edits.pos(x, 1, 2);
            helper.assertTrue(WorldMask.allows(edits.world, mask, pos) == (x == 2), "Wrong terrain preview at " + pos);
        }
        edits.start(new BuildRequest.Masked(new BuildRequest.Fill(List.of(edits.box(1, 1, 2, 3, 1, 2)), GLASS), mask));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.stone, 1, 1, 2);
        helper.assertBlockPresent(Blocks.glass, 2, 1, 2);
        helper.assertBlockPresent(Blocks.stone, 3, 1, 2);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void maskedFillSkipsUnmatchedBlocks(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        for (int x = 0; x < CELL; x++) helper.setBlock(x, 1, 0, x % 2 == 0 ? Blocks.stone : Blocks.air);
        Cuboid row = edits.box(0, 1, 0, CELL - 1, 1, 0);
        BlockMask onlyStone = new BlockMask(
            false,
            List.of(new BlockMask.Entry(new BlockVariant("minecraft:stone", 0), true)),
            false,
            false,
            false,
            null,
            null);
        edits.run(() -> new BuildRequest.Masked(new BuildRequest.Fill(List.of(row), GLASS), onlyStone))
            .thenExecute("stone became glass, air stayed", () -> {
                for (int x = 0; x < CELL; x++) {
                    helper.assertBlockPresent(x % 2 == 0 ? Blocks.glass : Blocks.air, x, 1, 0);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void flatRaiseIncludesCornersAndUndoesAsOneStroke(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        edits.start(
            new BuildRequest.Sculpt(
                List.of(edits.pos(2, 1, 2)),
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.RAISE,
                2,
                true,
                List.of(),
                Terrain.Intent.KEEP,
                Symmetry.OFF,
                Terrain.Falloff.FLAT));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        edits.assertBox(0, 2, 0, 4, 3, 4, Blocks.stone);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        edits.assertBox(0, 2, 0, 4, 3, 4, Blocks.air);
        edits.assertBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void raiseAndFlattenThroughWaterAndUndoAtShore(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        helper.setBlock(3, 1, 2, Blocks.bedrock);
        // Avoid neighbor updates turning still water into flowing water during setup.
        for (int x = 2; x <= 4; x++) for (int y = 2; y <= 4; y++) for (int z = 0; z <= 4; z++) {
            BlockPos pos = edits.pos(x, y, z);
            Block water = x == 2 && y == 2 && z == 2 ? Blocks.flowing_water : Blocks.water;
            edits.world.setBlock(pos.x, pos.y, pos.z, water, 0, 2);
        }
        for (Terrain.Mode mode : List.of(Terrain.Mode.RAISE, Terrain.Mode.FLATTEN)) {
            int target = mode == Terrain.Mode.FLATTEN ? 3 : 1;
            edits.start(
                new BuildRequest.Sculpt(
                    List.of(edits.pos(1, target, 2)),
                    5,
                    Brush.Footprint.CUBE,
                    mode,
                    2,
                    true,
                    List.of(),
                    Terrain.Intent.KEEP,
                    Symmetry.OFF,
                    Terrain.Falloff.FLAT));
            edits.finishNow();
            helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
            edits.assertBox(0, 2, 0, 2, 3, 4, Blocks.stone);
            helper.assertBlockPresent(Blocks.water, 3, 2, 2);
            edits.assertBox(2, 4, 0, 4, 4, 4, Blocks.water);
            edits.assertBox(4, 2, 0, 4, 3, 4, Blocks.water);
            edits.start(new BuildRequest.Navigate(0));
            edits.finishNow();
            edits.assertBox(0, 2, 0, 1, 3, 4, Blocks.air);
            edits.assertBox(2, 3, 0, 3, 4, 4, Blocks.water);
            helper.assertBlockPresent(Blocks.flowing_water, 2, 2, 2);
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void overlayAndNearestFillUnderwater(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(2, 1, 2, Blocks.stone);
        BlockPos bottom = edits.pos(2, 2, 2);
        edits.world.setBlock(bottom.x, bottom.y, bottom.z, Blocks.water, 0, 2);
        edits.world.setBlock(bottom.x, bottom.y + 1, bottom.z, Blocks.flowing_water, 3, 2);
        List<Cuboid> column = List.of(edits.box(2, 1, 2, 2, 4, 2));
        for (BuildRequest.Fill.Mode mode : List.of(BuildRequest.Fill.Mode.OVERLAY, BuildRequest.Fill.Mode.NEAREST)) {
            edits.start(new BuildRequest.Fill(column, GLASS, mode));
            edits.finishNow();
            helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
            if (mode == BuildRequest.Fill.Mode.OVERLAY) {
                helper.assertBlockPresent(Blocks.glass, 2, 2, 2);
                helper.assertBlockPresent(Blocks.flowing_water, 2, 3, 2);
                helper.assertBlockPresent(Blocks.air, 2, 4, 2);
            } else {
                edits.assertBox(2, 1, 2, 2, 4, 2, Blocks.stone);
            }
            edits.start(new BuildRequest.Navigate(0));
            edits.finishNow();
            helper.assertBlockPresent(Blocks.water, 2, 2, 2);
            helper.assertBlockPresent(Blocks.flowing_water, 2, 3, 2);
            helper.assertEquals(3, edits.world.getBlockMetadata(bottom.x, bottom.y + 1, bottom.z), "water level");
            helper.assertBlockPresent(Blocks.air, 2, 4, 2);
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void meadowMatchesPlantPreviewAndUndoKeepsTheSoil(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 1, 4, Blocks.grass);
        BuildRequest.Vegetation meadow = new BuildRequest.Vegetation(
            List.of(edits.box(1, 2, 1, 3, 2, 3)),
            BuildRequest.Vegetation.Plant.MEADOW,
            100,
            57L);
        edits.start(meadow);
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) {
            BlockPos pos = edits.pos(x, 2, z);
            helper.assertBlockPresent(
                WorldBlocks.resolve(
                    meadow.plantAt(pos)
                        .get(pos)).block,
                x,
                2,
                z);
        }
        helper.assertBlockPresent(Blocks.air, 0, 2, 0);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        edits.assertBox(0, 1, 0, 4, 1, 4, Blocks.grass);
        edits.assertBox(0, 2, 0, 4, 2, 4, Blocks.air);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void softTaperRaisesALevelCenterAndUndoesTheStroke(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        edits.start(
            new BuildRequest.Sculpt(
                List.of(edits.pos(2, 1, 2)),
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.RAISE,
                3,
                true,
                List.of(),
                Terrain.Intent.KEEP,
                Symmetry.OFF,
                Terrain.Falloff.SOFT,
                35));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        edits.assertBox(1, 2, 1, 3, 4, 3, Blocks.stone);
        helper.assertBlockPresent(Blocks.stone, 0, 3, 2);
        helper.assertBlockPresent(Blocks.air, 0, 4, 2);
        helper.assertBlockPresent(Blocks.air, 0, 2, 0);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        edits.assertBox(0, 1, 0, 4, 1, 4, Blocks.stone);
        edits.assertBox(0, 2, 0, 4, 4, 4, Blocks.air);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void riverbedAndBlendUndoEachStroke(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, 4, 3, 4, Blocks.stone);
        edits.start(
            new BuildRequest.Sculpt(
                List.of(edits.pos(2, 3, 2)),
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.RIVERBED,
                2,
                true,
                List.of(),
                Terrain.Intent.KEEP));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.stone, 2, 1, 2);
        helper.assertBlockPresent(Blocks.air, 2, 2, 2);
        helper.assertBlockPresent(Blocks.stone, 0, 3, 0);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        edits.assertBox(0, 1, 0, 4, 3, 4, Blocks.stone);

        helper.setBlock(1, 3, 2, Blocks.air);
        helper.setBlock(3, 4, 2, Blocks.stone);
        edits.start(
            new BuildRequest.Sculpt(
                List.of(edits.pos(2, 3, 2)),
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.BLEND,
                2,
                true,
                List.of(),
                Terrain.Intent.KEEP));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.stone, 1, 3, 2);
        helper.assertBlockPresent(Blocks.air, 3, 4, 2);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.air, 1, 3, 2);
        helper.assertBlockPresent(Blocks.stone, 3, 4, 2);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void terraceProtectsContainersAndUndoesTheStroke(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 2, 4, 1, 2, Blocks.stone);
        edits.setBox(1, 2, 2, 1, 3, 2, Blocks.stone);
        helper.setBlock(2, 2, 2, Blocks.stone);
        helper.setBlock(3, 2, 2, Blocks.chest);
        edits.start(
            new BuildRequest.Sculpt(
                List.of(edits.pos(2, 2, 2)),
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.TERRACE,
                3,
                true,
                List.of(edits.box(0, 1, 2, 3, 3, 2)),
                Terrain.Intent.KEEP));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.stone, 0, 2, 2);
        helper.assertBlockPresent(Blocks.air, 1, 3, 2);
        helper.assertBlockPresent(Blocks.chest, 3, 2, 2);
        helper.assertBlockPresent(Blocks.air, 4, 2, 2);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.air, 0, 2, 2);
        helper.assertBlockPresent(Blocks.stone, 1, 3, 2);
        helper.assertBlockPresent(Blocks.chest, 3, 2, 2);
        helper.succeed();
    }

    /** A one-block plateau edge: Keep volume leaves it, Erode removes the edge, Build up fills the inside corner. */
    @GameTest(timeoutTicks = 300)
    public static void smoothIntentsErodeOrBuildUpAStep(GameTestHelper helper) {
        for (Terrain.Intent intent : Terrain.Intent.values()) smoothStep(helper, intent);
        helper.succeed();
    }

    private static void smoothStep(GameTestHelper helper, Terrain.Intent intent) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, CELL - 1, 1, CELL - 1, Blocks.stone);
        edits.setBox(0, 2, 0, 1, 2, CELL - 1, Blocks.stone);
        edits.start(new BuildRequest.SmoothSelection(List.of(edits.box(1, 2, 1, 3, 3, 3)), 1, false, intent));
        edits.finishNow();
        for (int z = 1; z <= 3; z++) {
            helper.assertBlockPresent(intent == Terrain.Intent.ERODE ? Blocks.air : Blocks.stone, 1, 2, z);
            helper.assertBlockPresent(intent == Terrain.Intent.BUILD_UP ? Blocks.stone : Blocks.air, 2, 2, z);
            helper.assertBlockPresent(Blocks.air, 3, 2, z);
        }
        int entries = edits.result.timeline().entries.size();
        helper.assertEquals(intent == Terrain.Intent.KEEP ? 0 : 1, entries, intent + " history entries");
    }

    /** A Distort stroke copies each brushed cell from the pre-edit block at its noise source, as one undo step. */
    @GameTest(timeoutTicks = 300)
    public static void distortBrushCopiesFromSeededSources(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        Block[] palette = { Blocks.stone, Blocks.glass, Blocks.gold_block, Blocks.lapis_block };
        for (int x = 0; x < CELL; x++) for (int y = 1; y <= 4; y++)
            for (int z = 0; z < CELL; z++) helper.setBlock(x, y, z, palette[(x + 2 * y + 3 * z) % palette.length]);
        Distort distort = new Distort(2, 1, 4242);
        Map<BlockPos, Block> expected = new HashMap<>();
        for (int x = 1; x <= 3; x++) for (int y = 2; y <= 4; y++) for (int z = 1; z <= 3; z++) {
            BlockPos pos = edits.pos(x, y, z);
            BlockPos source = distort.source(pos);
            expected.put(pos, edits.world.getBlock(source.x, source.y, source.z));
        }
        helper.assertTrue(
            expected.entrySet()
                .stream()
                .anyMatch(
                    cell -> cell.getValue() != edits.world.getBlock(cell.getKey().x, cell.getKey().y, cell.getKey().z)),
            "seed moves some cell to a different block");
        edits
            .run(
                () -> new BuildRequest.Formula(
                    List.of(),
                    BuildRequest.Formula.Mode.DISTORT,
                    "",
                    Expression.Coordinates.NORMALIZED,
                    false,
                    null,
                    List.of(edits.pos(2, 3, 2)),
                    3,
                    Brush.Footprint.CUBE,
                    distort))
            .thenExecute("every cell holds its source's old block", () -> {
                expected.forEach(
                    (pos, block) -> helper
                        .assertTrue(edits.world.getBlock(pos.x, pos.y, pos.z) == block, "block at " + pos));
                helper.assertEquals(1, edits.result.timeline().entries.size(), "history entries");
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void scatterCopiesBlockEntitiesAsOneUndoStep(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 0, 0, CELL - 1, 0, CELL - 1, Blocks.stone);
        helper.setBlock(0, 1, 0, Blocks.chest);
        TestPos source = helper.absolute(0, 1, 0);
        ((TileEntityChest) edits.world.getTileEntity(source.x(), source.y(), source.z()))
            .setInventorySlotContents(0, new ItemStack(Items.diamond));
        Cuboid air = edits.box(0, 1, 0, CELL - 1, 1, CELL - 1);
        edits.run(() -> new BuildRequest.Copy(List.of(edits.box(0, 1, 0, 0, 1, 0))))
            .thenExecute(
                "start scatter",
                () -> edits.start(
                    new BuildRequest.ScatterSchematics(
                        List.of(air),
                        List.of(edits.result.clipboard()),
                        new Scatter.Settings(100, 2, false, false, 1),
                        false,
                        Entities.SKIP)))
            .thenWaitUntil("scatter finishes", edits::finish)
            .thenExecute("several full chests, one history entry", () -> {
                int chests = 0;
                for (int x = 0; x < CELL; x++) for (int z = 0; z < CELL; z++) {
                    BlockPos at = edits.pos(x, 1, z);
                    if (x == 0 && z == 0 || edits.world.getBlock(at.x, at.y, at.z) != Blocks.chest) continue;
                    ItemStack item = ((TileEntityChest) edits.world.getTileEntity(at.x, at.y, at.z)).getStackInSlot(0);
                    helper.assertTrue(
                        item != null && item.getItem() == Items.diamond,
                        "chest at " + at + " holds a diamond");
                    chests++;
                }
                helper.assertTrue(chests >= 2, "scattered chests " + chests);
                helper.assertEquals(1, edits.result.timeline().entries.size(), "timeline entries");
            })
            .thenExecute(
                "start undo",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("only the source chest is left", () -> {
                for (int x = 0; x < CELL; x++) for (int z = 0; z < CELL; z++) {
                    helper.assertBlockPresent(x == 0 && z == 0 ? Blocks.chest : Blocks.air, x, 1, z);
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void scatterFoundationReachesTheGround(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 0, 0, CELL - 1, 0, CELL - 1, Blocks.stone);
        helper.setBlock(0, 1, 0, Blocks.stone);
        BlockVariant bricks = new BlockVariant("minecraft:stonebrick", 0);
        BlockClipboard pair = new BlockClipboard(
            new BlockPos(1, 0, 0),
            List.of(
                new BlockClipboard.Cell(new BlockPos(0, 0, 0), bricks),
                new BlockClipboard.Cell(new BlockPos(1, 0, 0), bricks)));
        edits
            .run(
                () -> new BuildRequest.ScatterSchematics(
                    List.of(edits.box(0, 1, 0, 1, 3, 0)),
                    List.of(pair),
                    new Scatter.Settings(100, 0, false, false, 5),
                    true,
                    Entities.SKIP))
            .thenExecute("copy rests on the raised block with a foundation under its low side", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 0, 2, 0);
                helper.assertBlockPresent(Blocks.stonebrick, 1, 2, 0);
                helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 0);
                helper.assertBlockPresent(Blocks.stone, 0, 1, 0);
                helper.assertBlockPresent(Blocks.air, 0, 3, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void clusteredFillMatchesThePatternAcrossBatches(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        OutputPattern pattern = new OutputPattern(
            List.of(wool(0, 1), wool(1, 2), wool(2, 1), wool(14, 3)),
            -77L,
            new OutputPattern.Clustered(2));
        // Two requests split the box, as separate batches or strokes would; each cell must still match the pattern.
        Cuboid left = edits.box(0, 1, 0, 1, 4, CELL - 1);
        Cuboid right = edits.box(2, 1, 0, CELL - 1, 4, CELL - 1);
        edits.run(() -> new BuildRequest.Fill(List.of(right), pattern, BuildRequest.Fill.Mode.VOLUME))
            .thenExecute(
                "start second half",
                () -> edits.start(new BuildRequest.Fill(List.of(left), pattern, BuildRequest.Fill.Mode.VOLUME)))
            .thenWaitUntil("second half finishes", edits::finish)
            .thenExecute("every cell holds the pattern's block", () -> {
                edits.assertPattern(pattern, 0, 1, 0, CELL - 1, 4, CELL - 1);
                helper.assertTrue(edits.distinct(0, 1, 0, CELL - 1, 4, CELL - 1) > 1, "the mix placed one block");
            })
            .thenSucceed();
    }

    private static BlockMask skipDevices() {
        return new BlockMask(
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
            true);
    }

    @GameTest(timeoutTicks = 300)
    public static void architecturePasteProtectsDevicesFromBlocksAndAir(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(0, 1, 1, Blocks.chest);
        helper.setBlock(2, 1, 1, Blocks.chest);
        helper.setBlock(3, 1, 1, Blocks.gold_block);
        var stone = new BlockVariant("minecraft:stone", 0);
        var shell = new BlockClipboard(
            new BlockPos(3, 0, 0),
            List.of(
                new BlockClipboard.Cell(new BlockPos(0, 0, 0), stone),
                new BlockClipboard.Cell(new BlockPos(1, 0, 0), stone)));
        var paste = new BuildRequest.Paste(
            shell,
            edits.pos(0, 1, 1),
            BlockTransform.NONE,
            true,
            BuildRequest.BlockEntities.SKIP,
            BuildRequest.Entities.SKIP);
        edits.run(() -> new BuildRequest.Masked(paste, skipDevices()))
            .thenExecute("only ordinary destinations change", () -> {
                helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
                helper.assertBlockPresent(Blocks.chest, 0, 1, 1);
                helper.assertBlockPresent(Blocks.stone, 1, 1, 1);
                helper.assertBlockPresent(Blocks.chest, 2, 1, 1);
                helper.assertBlockPresent(Blocks.air, 3, 1, 1);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void pasteRejectsUnreviewedRemovalsBeforeWriting(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        var target = edits.pos(2, 1, 1);
        var stone = new BlockVariant("minecraft:stone", 0);
        var source = new BlockClipboard(
            new BlockPos(1, 0, 0),
            List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), stone)));
        helper.setBlock(2, 1, 1, Blocks.gold_block);
        for (var review : List.of(
            Map.<BlockPos, BlockVariant>of(),
            Map.of(target, stone),
            Map.of(target, new BlockVariant("minecraft:gold_block", 1)))) {
            edits.start(
                new BuildRequest.Paste(
                    source,
                    edits.pos(1, 1, 1),
                    BlockTransform.NONE,
                    true,
                    BuildRequest.BlockEntities.SKIP,
                    BuildRequest.Entities.SKIP,
                    false,
                    review));
            edits.finishNow();
            if (edits.result.outcome() != BuildResult.Outcome.BLOCKED || !edits.result.timeline().entries.isEmpty())
                throw new AssertionError(edits.result.message());
            helper.assertBlockPresent(Blocks.air, 1, 1, 1);
            helper.assertBlockPresent(Blocks.gold_block, 2, 1, 1);
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void stampRefusesOccupiedDestination(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(2, 1, 1, Blocks.gold_block);
        var stone = new BlockVariant("minecraft:stone", 0);
        var last = new BlockPos(1, 0, 0);
        var pair = new BlockClipboard(
            last,
            List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), stone), new BlockClipboard.Cell(last, stone)));
        edits
            .run(
                () -> new BuildRequest.Paste(
                    pair,
                    edits.pos(1, 1, 1),
                    BlockTransform.NONE,
                    false,
                    BuildRequest.BlockEntities.SKIP,
                    BuildRequest.Entities.SKIP,
                    true))
            .thenExecute("server refuses both cells if a destination became occupied", () -> {
                helper.assertBlockPresent(Blocks.air, 1, 1, 1);
                helper.assertBlockPresent(Blocks.gold_block, 2, 1, 1);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void surfacePaletteUsesTheOriginalBuild(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(1, 1, 1, 3, 3, 3, Blocks.stone);
        helper.setBlock(3, 3, 3, Blocks.air);
        var stone = new BlockMask.Entry(new BlockVariant("minecraft:stone", 0), false);
        var depth = new OutputPattern(List.of(wool(0, 1), wool(14, 1)), 0L, new OutputPattern.Depth(2));
        var wear = new OutputPattern(List.of(wool(1, 1), wool(4, 3)), 8L, new OutputPattern.Wear(4));
        Cuboid region = edits.box(1, 1, 1, 3, 3, 3);
        edits.run(() -> new BuildRequest.Replace(List.of(region), List.of(stone), depth))
            .thenExecute("the top layer follows the step", () -> {
                helper.assertBlockPresent(Blocks.wool, 3, 2, 3);
                helper.assertEquals(0, edits.metadata(3, 2, 3), "low surface is white");
                helper.assertEquals(0, edits.metadata(2, 3, 2), "high surface is white");
                helper.assertEquals(14, edits.metadata(2, 2, 2), "covered layer is red");
                helper.assertBlockPresent(Blocks.air, 3, 3, 3);
                edits.start(new BuildRequest.PaintStroke(Set.of(edits.pos(1, 3, 1), edits.pos(2, 2, 2)), wear, true));
            })
            .thenWaitUntil("paint finishes", edits::finish)
            .thenExecute("weathering favors exposed corners", () -> {
                helper.assertEquals(4, edits.metadata(1, 3, 1), "exposed corner is yellow");
                helper.assertEquals(1, edits.metadata(2, 2, 2), "interior is orange");
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void anyNeighborKeepsOtherFilters(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 2, 1, 2, 2, 1, Blocks.stone);
        helper.setBlock(0, 3, 1, Blocks.dirt);
        helper.setBlock(1, 1, 1, Blocks.dirt);
        helper.setBlock(3, 3, 1, Blocks.dirt);
        var dirt = new BlockMask.Entry(new BlockVariant("minecraft:dirt", 0), false);
        var either = new BlockMask(
            false,
            List.of(),
            false,
            true,
            false,
            null,
            null,
            List.of(dirt),
            List.of(dirt),
            List.of(),
            false,
            true);
        var fill = new BuildRequest.Fill(List.of(edits.box(0, 2, 1, 3, 2, 1)), GLASS);
        edits.run(() -> new BuildRequest.Masked(fill, either))
            .thenExecute("above or below suffices only at solid destinations", () -> {
                helper.assertBlockPresent(Blocks.glass, 0, 2, 1);
                helper.assertBlockPresent(Blocks.glass, 1, 2, 1);
                helper.assertBlockPresent(Blocks.stone, 2, 2, 1);
                helper.assertBlockPresent(Blocks.air, 3, 2, 1);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void gradientPaintFollowsItsPins(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(0, 1, 0, CELL - 1, 1, 0, Blocks.stone);
        OutputPattern pattern = new OutputPattern(
            List.of(wool(0, 1), wool(14, 1)),
            5L,
            new OutputPattern.Gradient(edits.pos(0, 1, 0), edits.pos(CELL - 1, 1, 0), false, 0));
        Set<BlockPos> stroke = new LinkedHashSet<>();
        for (int x = 0; x < CELL; x++) stroke.add(edits.pos(x, 1, 0));
        edits.run(() -> new BuildRequest.PaintStroke(stroke, pattern, false))
            .thenExecute("the row ramps from white to red", () -> {
                edits.assertPattern(pattern, 0, 1, 0, CELL - 1, 1, 0);
                helper.assertEquals(0, edits.metadata(0, 1, 0), "start is white");
                helper.assertEquals(14, edits.metadata(CELL - 1, 1, 0), "end is red");
            })
            .thenSucceed();
    }

    private static OutputPattern.Entry wool(int color, int weight) {
        return new OutputPattern.Entry(
            new BuildRequest.Material(new BlockVariant("minecraft:wool", color), "Wool " + color),
            weight);
    }

    @GameTest(timeoutTicks = 300)
    public static void steppedPathPlacesUphillStairsAndHumpSlabsThenUndoes(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        BlockPath path = new BlockPath(0, false, false).withStepped(true);
        BlockVariant full = STONE_BRICKS.block();
        StepBlocks family = StepBlocks.of(full);
        Map<BlockPos, BlockVariant> cells = new LinkedHashMap<>();
        for (List<BlockPos> pins : List.of(
            List.of(edits.pos(0, 1, 0), edits.pos(3, 4, 0)),
            List.of(edits.pos(0, 1, 2), edits.pos(1, 2, 2), edits.pos(1, 1, 2), edits.pos(2, 1, 2)))) {
            path.cells(BlockPath.pins(pins), null, 0)
                .forEach((cell, placed) -> cells.putIfAbsent(cell, family.step(placed, full)));
        }
        Map<BlockPos, BlockVariant> variants = new HashMap<>();
        cells.forEach((cell, block) -> { if (!block.equals(full)) variants.put(cell, block); });
        edits.run(() -> new BuildRequest.PlaceShape(new ArrayList<>(cells.keySet()), STONE_BRICKS, variants))
            .thenExecute("each column top is a stair ascending east over a full block", () -> {
                helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
                for (int x = 1; x <= 3; x++) {
                    helper.assertBlockPresent(Blocks.stone_brick_stairs, x, 1 + x, 0);
                    helper.assertEquals(0, edits.metadata(x, 1 + x, 0), "stairs metadata");
                    helper.assertBlockPresent(Blocks.stonebrick, x, x, 0);
                }
            })
            .thenExecute("a one-block hump becomes a bottom slab", () -> {
                helper.assertBlockPresent(Blocks.stone_slab, 1, 2, 2);
                helper.assertEquals(5, edits.metadata(1, 2, 2), "stone brick slab metadata");
                helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 2);
                helper.assertBlockPresent(Blocks.stonebrick, 2, 1, 2);
            })
            .thenExecute(
                "start undo",
                () -> edits.start(
                    new BuildRequest.Navigate(
                        edits.result.timeline()
                            .undoTarget())))
            .thenWaitUntil("undo finishes", edits::finish)
            .thenExecute("path is gone", () -> {
                helper.assertBlockPresent(Blocks.air, 2, 3, 0);
                helper.assertBlockPresent(Blocks.air, 1, 2, 2);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 300)
    public static void saveDuringPlacementKeepsOnlyWrittenCells(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        String owner = "checkpoint_" + java.util.UUID.randomUUID();
        BuildHistory history = BuildJournal.open(edits.world, owner);
        BuildHistory.Changes changes = new BuildHistory.Changes();
        history.track("Wall", changes);
        for (int x = 0; x < 2; x++) {
            BlockPos pos = edits.pos(x, 1, 1);
            WorldBlocks.State before = WorldBlocks.snapshot(edits.world, pos);
            helper.setBlock(x, 1, 1, Blocks.stonebrick);
            changes.add(new BuildHistory.Change(pos, before, WorldBlocks.snapshot(edits.world, pos)));
            if (x == 0) {
                history.dirty.run();
                edits.world.perWorldStorage.saveAllData();
                helper.assertTrue(history.history.isEmpty(), "A checkpoint finalized the running edit");
            }
        }
        // Open a separate MapStorage to read the compressed on-disk checkpoint, as after a restart.
        var storage = new net.minecraft.world.storage.MapStorage(
            new net.minecraftforge.common.WorldSpecificSaveHandler(edits.world, edits.world.getSaveHandler()));
        BuildJournal journal = (BuildJournal) storage.loadData(BuildJournal.class, "forma_" + owner);
        BuildHistory restored = journal.attach(edits.world);
        helper
            .assertTrue(restored.position == 1 && restored.history.get(0).changes.size() == 1, "Wrong partial history");
        edits.job = new EditJob(edits.world, restored, true);
        restored.navigate(edits.job, edits.world, 0);
        edits.finishNow();
        helper.assertBlockPresent(Blocks.air, 0, 1, 1);
        helper.assertBlockPresent(Blocks.stonebrick, 1, 1, 1);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void replayRetriesAfterTheRestOfTheEdit(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        var history = new BuildHistory();
        var changes = new BuildHistory.Changes();
        var air = new WorldBlocks.State(Blocks.air, 0);
        // Undo places the unlit lamp before removing the temporary power source. Its first placement lights it.
        helper.setBlock(1, 2, 1, Blocks.redstone_block);
        changes.add(new BuildHistory.Change(edits.pos(1, 2, 1), air, new WorldBlocks.State(Blocks.redstone_block, 0)));
        changes.add(new BuildHistory.Change(edits.pos(2, 2, 1), new WorldBlocks.State(Blocks.redstone_lamp, 0), air));
        history.record("Replace lamp", changes);
        edits.job = new EditJob(edits.world, history, true);
        history.navigate(edits.job, edits.world, 0);
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.air, 1, 2, 1);
        helper.assertBlockPresent(Blocks.redstone_lamp, 2, 2, 1);
        helper.assertTrue(!history.interrupted(), "Lamp restored without another undo");
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void replayPreservesContainerFacingAndInventory(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(1, 2, 1, Blocks.chest);
        helper.setBlock(2, 2, 1, Blocks.furnace);
        var chest = edits.pos(1, 2, 1);
        var furnace = edits.pos(2, 2, 1);
        edits.world.setBlockMetadataWithNotify(chest.x, chest.y, chest.z, 4, 0);
        edits.world.setBlockMetadataWithNotify(furnace.x, furnace.y, furnace.z, 5, 0);
        ((TileEntityChest) edits.world.getTileEntity(chest.x, chest.y, chest.z))
            .setInventorySlotContents(0, new ItemStack(Items.diamond, 7));
        var original = WorldBlocks.snapshot(edits.world, chest);
        var box = edits.box(1, 2, 1, 2, 2, 1);
        edits.start(new BuildRequest.Erase(List.of(box), null, 0, BuildRequest.Erase.Mode.REGION, null));
        edits.finishNow();
        edits.assertBox(1, 2, 1, 2, 2, 1, Blocks.air);
        for (int target : new int[] { 0, 1, 0 }) {
            edits.start(new BuildRequest.Navigate(target));
            edits.finishNow();
            helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
            if (target == 1) edits.assertBox(1, 2, 1, 2, 2, 1, Blocks.air);
            else {
                helper.assertTrue(
                    original.sameSaved(WorldBlocks.snapshot(edits.world, chest)),
                    "Chest contents or facing changed");
                helper.assertBlockPresent(Blocks.furnace, 2, 2, 1);
                helper.assertEquals(5, edits.metadata(2, 2, 1), "Furnace facing");
            }
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void refusedTileDoesNotStrandOtherBlocks(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        var history = new BuildHistory();
        var changes = new BuildHistory.Changes();
        var air = new WorldBlocks.State(Blocks.air, 0);
        changes.add(new BuildHistory.Change(edits.pos(1, 2, 1), new WorldBlocks.State(Blocks.planks, 0), air));
        // A saved chest from a missing tile type cannot safely be restored.
        NBTTagCompound missing = new NBTTagCompound();
        missing.setString("id", "MissingChest");
        changes.add(new BuildHistory.Change(edits.pos(2, 2, 1), new WorldBlocks.State(Blocks.chest, 3, missing), air));
        history.record("Mine", changes);
        edits.job = new EditJob(edits.world, history, true);
        history.navigate(edits.job, edits.world, 0);
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.PARTIAL, edits.result.outcome(), edits.result.message());
        helper.assertTrue(
            edits.result.message()
                .contains("minecraft:chest"),
            edits.result.message());
        helper.assertTrue(history.interrupted(), "Keep the unmodified snapshot available");
        helper.assertBlockPresent(Blocks.air, 2, 2, 1);
        helper.assertBlockPresent(Blocks.planks, 1, 2, 1);
        edits.job = new EditJob(edits.world, history, true);
        history.navigate(edits.job, edits.world, 1);
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertTrue(!history.interrupted(), "Reverse direction resolves the partial undo");
        helper.assertBlockPresent(Blocks.air, 1, 2, 1);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void undoRestoresIsolatedRailDirection(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(2, 1, 1, Blocks.planks);
        helper.setBlock(2, 2, 1, Blocks.rail);
        var point = edits.pos(2, 2, 1);
        edits.world.setBlockMetadataWithNotify(point.x, point.y, point.z, 1, 0);
        helper.assertEquals(1, edits.metadata(2, 2, 1), "initial east-west rail");
        var box = edits.box(2, 2, 1, 2, 2, 1);
        edits.start(new BuildRequest.Erase(List.of(box), null, 0, BuildRequest.Erase.Mode.REGION, null));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.air, 2, 2, 1);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertBlockPresent(Blocks.planks, 2, 1, 1);
        helper.assertBlockPresent(Blocks.rail, 2, 2, 1);
        helper.assertEquals(1, edits.metadata(2, 2, 1), edits.result.message());
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void undoRestoresMineRails(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        edits.setBox(1, 1, 1, 3, 1, 1, Blocks.planks);
        edits.setBox(1, 2, 1, 3, 2, 1, Blocks.rail);
        helper.assertEquals(1, edits.metadata(2, 2, 1), "initial east-west rail");
        var box = edits.box(1, 1, 1, 3, 2, 1);
        edits.start(new BuildRequest.Erase(List.of(box), null, 0, BuildRequest.Erase.Mode.REGION, null));
        edits.finishNow();
        edits.assertBox(1, 1, 1, 3, 2, 1, Blocks.air);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        edits.assertBox(1, 1, 1, 3, 1, 1, Blocks.planks);
        edits.assertBox(1, 2, 1, 3, 2, 1, Blocks.rail);
        for (int x = 1; x <= 3; x++) helper.assertEquals(1, edits.metadata(x, 2, 1), "rail direction");
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void undoRestoresMineSupports(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        helper.setBlock(1, 2, 2, Blocks.planks);
        helper.setBlock(2, 2, 2, Blocks.torch, 1);
        helper.assertBlockPresent(Blocks.torch, 2, 2, 2);
        var box = edits.box(1, 2, 2, 2, 2, 2);
        edits.start(new BuildRequest.Erase(List.of(box), null, 0, BuildRequest.Erase.Mode.REGION, null));
        edits.finishNow();
        edits.assertBox(1, 2, 2, 2, 2, 2, Blocks.air);
        edits.start(new BuildRequest.Navigate(0));
        edits.finishNow();
        helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), edits.result.message());
        helper.assertBlockPresent(Blocks.planks, 1, 2, 2);
        helper.assertBlockPresent(Blocks.torch, 2, 2, 2);
        helper.assertEquals(1, edits.metadata(2, 2, 2), "wall torch facing");
        helper.succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void resumeInterruptedUndoAndRedo(GameTestHelper helper) {
        Edits edits = new Edits(helper);
        BuildHistory history = new BuildHistory();
        BuildHistory.Changes changes = new BuildHistory.Changes();
        for (int x = 0; x < 2; x++) {
            BlockPos pos = edits.pos(x, 1, 0);
            WorldBlocks.State before = WorldBlocks.snapshot(edits.world, pos);
            helper.setBlock(x, 1, 0, Blocks.stonebrick);
            changes.add(new BuildHistory.Change(pos, before, WorldBlocks.snapshot(edits.world, pos)));
        }
        history.record("Two bricks", changes);
        for (boolean redo : new boolean[] { false, true }) {
            int target = redo ? 1 : 0;
            // Exhaust this tick's budget immediately after the first history write.
            EditJob job = new EditJob(
                edits.world,
                history,
                true,
                () -> history.interrupted() ? Long.MAX_VALUE : 0L,
                (chunk, sections) -> WorldBlocks.sendSections(edits.world, chunk, sections));
            history.navigate(job, edits.world, target);
            job.tick(edits.world);
            BuildResult stopped = job.stop();
            helper.assertEquals(BuildResult.Outcome.PARTIAL, stopped.outcome(), "partial replay");
            helper.assertTrue(
                stopped.timeline()
                    .interrupted(),
                "resume required");
            helper.assertEquals(
                redo,
                stopped.timeline()
                    .interruptedRedo(),
                "resume direction");
            helper.assertBlockPresent(Blocks.stonebrick, 0, 1, 0);
            helper.assertBlockPresent(Blocks.air, 1, 1, 0);

            int resume = redo ? stopped.timeline()
                .redoTarget()
                : stopped.timeline()
                    .undoTarget();
            edits.job = new EditJob(edits.world, history, true);
            history.navigate(edits.job, edits.world, resume);
            edits.finishNow();
            helper.assertEquals(BuildResult.Outcome.COMPLETED, edits.result.outcome(), "replay completed");
            helper.assertTrue(
                !edits.result.timeline()
                    .interrupted(),
                "interruption cleared");
            helper.assertEquals(target, edits.result.timeline().position, "history position");
            edits.assertBox(0, 1, 0, 1, 1, 0, redo ? Blocks.stonebrick : Blocks.air);
        }
        helper.succeed();
    }

    private static final class Edits {

        final GameTestHelper helper;
        final WorldServer world;
        BlockEdits edits = new BlockEdits();
        EditJob job;
        BuildResult result;

        Edits(GameTestHelper helper) {
            this.helper = helper;
            this.world = helper.getWorld();
            helper.afterTest(this::clearCell);
            clearCell();
        }

        GameTestSequence sequence() {
            return helper.startSequence();
        }

        GameTestSequence run(Supplier<BuildRequest> request) {
            return sequence().thenExecute("start edit", () -> start(request.get()))
                .thenWaitUntil("edit finishes", this::finish);
        }

        void start(BuildRequest request) {
            job = edits.start(world, request);
        }

        void finish() {
            BuildResult done = job.tick(world);
            if (done == null) throw new AssertionError("Edit still running");
            result = done;
        }

        /** Finishes a small edit within this tick, for tests that run several edits in a row. */
        void finishNow() {
            for (int tick = 0; tick < 100 && (result = job.tick(world)) == null; tick++);
            if (result == null) throw new AssertionError("Edit still running");
        }

        BlockPos pos(int x, int y, int z) {
            TestPos pos = helper.absolute(x, y, z);
            return new BlockPos(pos.x(), pos.y(), pos.z());
        }

        Cuboid box(int x0, int y0, int z0, int x1, int y1, int z1) {
            return new Cuboid(pos(x0, y0, z0), pos(x1, y1, z1));
        }

        void setBox(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                helper.setBlock(x, y, z, block);
            }
        }

        void assertBox(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                helper.assertBlockPresent(block, x, y, z);
            }
        }

        void assertPattern(OutputPattern pattern, int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                BlockPos pos = pos(x, y, z);
                WorldBlocks.State expected = WorldBlocks.resolve(
                    pattern.entries()
                        .get(pattern.index(pos))
                        .material()
                        .block());
                helper.assertTrue(
                    world.getBlock(pos.x, pos.y, pos.z) == expected.block
                        && world.getBlockMetadata(pos.x, pos.y, pos.z) == expected.metadata,
                    "pattern block at " + pos);
            }
        }

        int metadata(int x, int y, int z) {
            BlockPos pos = pos(x, y, z);
            return world.getBlockMetadata(pos.x, pos.y, pos.z);
        }

        int distinct(int x0, int y0, int z0, int x1, int y1, int z1) {
            Set<Integer> metadata = new HashSet<>();
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                metadata.add(metadata(x, y, z));
            }
            return metadata.size();
        }

        private void clearCell() {
            setBox(0, 1, 0, CELL - 1, 4, CELL - 1, Blocks.air);
        }
    }
}
