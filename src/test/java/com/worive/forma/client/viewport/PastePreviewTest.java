package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.client.editor.MaskSettings;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class PastePreviewTest {

    private static final BlockPos ANCHOR = new BlockPos(-12, 72, 30);
    private static final BlockVariant STONE = new BlockVariant("minecraft:stone", 0);

    private static BlockPos x(int x) {
        return new BlockPos(x, 0, 0);
    }

    private static final BlockClipboard SOURCE = BlockClipboard.restored(
        x(5),
        List.of(new BlockClipboard.Cell(x(0), STONE), new BlockClipboard.Cell(x(5), STONE)),
        List.of(new Cuboid(x(0), x(1)), new Cuboid(x(3), x(5))),
        Set.of(x(3)),
        List.of());

    @Test
    public void angledAirClearsOnlyCellsInTheRotatedRow() {
        BlockTransform turn = BlockTransform.NONE.rotatedDegrees(1, 38);
        BlockClipboard source = new BlockClipboard(x(10), List.of());
        Cuboid span = source.span(ANCHOR);
        Cuboid bounds = turn.apply(span, span);
        BlockClipboard turned = new BlockClipboard(bounds.max.add(bounds.min.times(-1)), List.of());
        PastePreview preview = new PastePreview(
            new PastePreview.Key(source, ANCHOR, turn, true, null, false, 0),
            turned,
            null,
            pos -> true,
            pos -> true,
            cell -> false);
        Set<BlockPos> expected = new HashSet<>();
        for (BlockPos cell : span) expected.add(turn.apply(cell, span));
        assertEquals(expected, preview.clears);
    }

    @Test
    public void pinnedTotalsExcludeUnchangedBlocksAndCountProtectedAirOnce() {
        PastePreview preview = new PastePreview(
            new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, null, true, 0),
            SOURCE,
            null);
        assertEquals("", preview.totals());
        preview.advance(
            pos -> pos.equals(ANCHOR.add(x(1))) ? preview.denied(true, pos) : true,
            pos -> true,
            cell -> false,
            cell -> cell.offset.equals(x(5)),
            pos -> SOURCE.cells.get(0).block,
            Long.MAX_VALUE);
        assertEquals("1 place · 1 clear · 1 device", preview.totals());
        assertEquals(java.util.Map.of(ANCHOR.add(x(4)), SOURCE.cells.get(0).block), preview.reviewedClears);
    }

    @Test
    public void unmaskedMeshIsReusedAndOnlyCopiedAirCanClearOccupiedCells() {
        PastePreview preview = new PastePreview(
            new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            SOURCE,
            null,
            pos -> false,
            pos -> !pos.equals(ANCHOR.add(x(4))),
            cell -> false);
        assertSame(SOURCE, preview.ghosts);
        assertEquals(Set.of(ANCHOR.add(x(1))), preview.clears);
    }

    @Test
    public void turnedAirAndGhostsReadTheMaskAtTheirDestinations() {
        BlockTransform turn = BlockTransform.NONE.rotated(1, 1);
        Cuboid span = SOURCE.span(ANCHOR);
        BlockPos first = turn.apply(ANCHOR, span);
        BlockPos clear = turn.apply(ANCHOR.add(x(1)), span);
        BlockPos last = turn.apply(ANCHOR.add(x(5)), span);
        BlockPos end = new BlockPos(0, 0, 5);
        BlockClipboard turned = new BlockClipboard(
            end,
            List.of(new BlockClipboard.Cell(end, STONE), new BlockClipboard.Cell(x(0), STONE)));
        MaskSettings mask = new MaskSettings();
        mask.solid = true;
        Set<BlockPos> denied = Set.of(last, turn.apply(ANCHOR.add(x(4)), span));
        for (boolean air : new boolean[] { true, false }) {
            PastePreview preview = new PastePreview(
                new PastePreview.Key(SOURCE, ANCHOR, turn, air, mask.mask(), false, 0),
                turned,
                null,
                pos -> !denied.contains(pos),
                pos -> true,
                cell -> false);
            assertEquals(1, preview.ghosts.cells.size());
            assertEquals(first, preview.from.add(preview.ghosts.cells.get(0).offset));
            assertEquals(air ? Set.of(clear) : Set.of(), preview.clears);
        }
    }

    @Test
    public void maskedAimingReusesMeshesOnlyForMatchingMembership() {
        MaskSettings mask = new MaskSettings();
        mask.solid = true;
        PastePreview.Key start = new PastePreview.Key(
            SOURCE,
            ANCHOR,
            BlockTransform.NONE,
            false,
            mask.mask(),
            false,
            0);
        PastePreview all = new PastePreview(start, SOURCE, null, pos -> true, pos -> false, cell -> false);
        assertSame(SOURCE, all.ghosts);

        PastePreview first = new PastePreview(start, SOURCE, all, ANCHOR::equals, pos -> false, cell -> false);
        BlockPos next = ANCHOR.add(x(1));
        PastePreview.Key moved = new PastePreview.Key(SOURCE, next, BlockTransform.NONE, false, mask.mask(), false, 0);
        PastePreview same = new PastePreview(moved, SOURCE, first, next::equals, pos -> false, cell -> false);
        assertSame(first.ghosts, same.ghosts);
        assertEquals(next, same.from);

        PastePreview.Key refreshed = new PastePreview.Key(
            SOURCE,
            next,
            BlockTransform.NONE,
            false,
            mask.mask(),
            false,
            1);
        PastePreview swapped = new PastePreview(
            refreshed,
            SOURCE,
            same,
            pos -> !next.equals(pos),
            pos -> false,
            cell -> false);
        assertEquals(List.of(SOURCE.cells.get(1)), swapped.ghosts.cells);
        PastePreview restored = new PastePreview(refreshed, SOURCE, swapped, pos -> true, pos -> false, cell -> false);
        assertSame(SOURCE, restored.ghosts);
    }

    @Test
    public void stationaryPasteResamplesAirAndUnloadedDestinationsWithoutKeepingStaleClears() {
        MaskSettings mask = new MaskSettings();
        mask.solid = true;
        PastePreview.Key start = new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, mask.mask(), false, 1);
        assertEquals(start, new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, mask.mask(), false, 1));
        BlockPos air = ANCHOR.add(x(1));
        Set<BlockPos> loaded = Set.of(ANCHOR, air);
        PastePreview pinned = new PastePreview(start, SOURCE, null, loaded::contains, loaded::contains, cell -> false);
        assertEquals(List.of(SOURCE.cells.get(0)), pinned.ghosts.cells);
        assertEquals(Set.of(air), pinned.clears);

        PastePreview.Key solids = new PastePreview.Key(
            SOURCE,
            ANCHOR,
            BlockTransform.NONE,
            false,
            mask.mask(),
            false,
            1);
        assertNotEquals(start, solids);
        PastePreview noAir = new PastePreview(
            solids,
            SOURCE,
            pinned,
            loaded::contains,
            loaded::contains,
            cell -> false);
        assertSame(pinned.ghosts, noAir.ghosts);
        assertTrue(noAir.clears.isEmpty());

        PastePreview.Key tick = new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, mask.mask(), false, 2);
        assertNotEquals(start, tick);
        PastePreview emptied = new PastePreview(tick, SOURCE, pinned, ANCHOR::equals, pos -> false, cell -> false);
        assertSame(pinned.ghosts, emptied.ghosts);
        assertTrue(emptied.clears.isEmpty());

        mask.solid = false;
        mask.air = true;
        PastePreview.Key changed = new PastePreview.Key(
            SOURCE,
            ANCHOR,
            BlockTransform.NONE,
            true,
            mask.mask(),
            false,
            2);
        assertNotEquals(tick, changed);
        BlockPos last = ANCHOR.add(x(5));
        PastePreview reloaded = new PastePreview(changed, SOURCE, emptied, last::equals, pos -> false, cell -> false);
        assertEquals(List.of(SOURCE.cells.get(1)), reloaded.ghosts.cells);
        assertTrue(reloaded.clears.isEmpty());
        assertEquals(Set.of(air), pinned.clears);
    }

    @Test
    public void changingVariantsAtTheSameOffsetsCannotReuseAnOldFilteredMesh() {
        MaskSettings mask = new MaskSettings();
        mask.solid = true;
        PastePreview.Key before = new PastePreview.Key(
            SOURCE,
            ANCHOR,
            BlockTransform.NONE,
            false,
            mask.mask(),
            false,
            1);
        PastePreview pinned = new PastePreview(before, SOURCE, null, ANCHOR::equals, pos -> false, cell -> false);
        BlockVariant different = new BlockVariant(STONE.registry(), 15);
        BlockClipboard edited = new BlockClipboard(
            SOURCE.extent,
            List.of(new BlockClipboard.Cell(x(0), different), SOURCE.cells.get(1)));
        PastePreview.Key after = new PastePreview.Key(
            edited,
            ANCHOR,
            BlockTransform.NONE,
            false,
            mask.mask(),
            false,
            1);
        assertNotEquals(before, after);
        PastePreview updated = new PastePreview(after, edited, pinned, ANCHOR::equals, pos -> false, cell -> false);
        assertNotSame(pinned.ghosts, updated.ghosts);
        assertEquals(different, updated.ghosts.cells.get(0).block);
        assertEquals(STONE, pinned.ghosts.cells.get(0).block);
    }

    @Test
    public void skipProtectsSourceAndDestinationTilesIncludingAirClears() {
        PastePreview preview = new PastePreview(
            new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, null, true, 0),
            SOURCE,
            null,
            pos -> !pos.equals(ANCHOR.add(x(5))) && !pos.equals(ANCHOR.add(x(1))),
            pos -> true,
            cell -> cell.offset.equals(x(0)));
        assertTrue(preview.ghosts.cells.isEmpty());
        assertEquals(Set.of(ANCHOR.add(x(4))), preview.clears);
    }

    @Test
    public void movedAndTurnedAirMatchesOriginalBoxesWithGapsOverlapsAndOmissions() {
        BlockPos extent = new BlockPos(4, 3, 5);
        BlockPos solid = new BlockPos(2, 2, 2);
        BlockClipboard source = BlockClipboard.restored(
            extent,
            List.of(new BlockClipboard.Cell(solid, STONE)),
            List.of(new Cuboid(x(0), new BlockPos(2, 3, 3)), new Cuboid(new BlockPos(1, 1, 2), extent)),
            Set.of(x(1), extent),
            List.of());
        PastePreview previous = null;
        for (int axis = 0; axis < 3; axis++) {
            BlockTransform turn = BlockTransform.NONE.rotated(axis, 1)
                .mirrored((axis + 1) % 3);
            Cuboid local = source.span(x(0));
            Cuboid landed = turn.apply(local, local);
            BlockPos shift = landed.min.times(-1);
            BlockClipboard turned = new BlockClipboard(
                landed.max.add(shift),
                List.of(
                    new BlockClipboard.Cell(
                        turn.apply(solid, local)
                            .add(shift),
                        STONE)));
            for (BlockPos anchor : List.of(ANCHOR, new BlockPos(31, -8, -23))) {
                Set<BlockPos> expected = new HashSet<>();
                for (Cuboid box : source.region) for (BlockPos offset : box) {
                    if (!offset.equals(solid) && !source.omitted.contains(offset))
                        expected.add(turn.apply(anchor.add(offset), source.span(anchor)));
                }
                Set<BlockPos> sampled = new HashSet<>();
                previous = new PastePreview(
                    new PastePreview.Key(source, anchor, turn, true, null, false, 0),
                    turned,
                    previous,
                    pos -> true,
                    pos -> {
                        assertTrue(sampled.add(pos));
                        return pos.y % 2 == 0;
                    },
                    cell -> false);
                assertEquals(expected, sampled);
                expected.removeIf(pos -> pos.y % 2 != 0);
                assertEquals(expected, previous.clears);
            }
        }
    }

    @Test
    public void newSourceWithSameExtentAndTurnedMeshReplacesAirMembership() {
        PastePreview first = new PastePreview(
            new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            SOURCE,
            null,
            pos -> true,
            pos -> true,
            cell -> false);
        BlockClipboard changed = new BlockClipboard(SOURCE.extent, SOURCE.cells);
        PastePreview next = new PastePreview(
            new PastePreview.Key(changed, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            SOURCE,
            first,
            pos -> true,
            pos -> true,
            cell -> false);
        assertEquals(Set.of(ANCHOR.add(x(1)), ANCHOR.add(x(4))), first.clears);
        assertEquals(Set.of(ANCHOR.add(x(1)), ANCHOR.add(x(2)), ANCHOR.add(x(3)), ANCHOR.add(x(4))), next.clears);
    }

    @Test
    public void filteredLinkedSnapshotCanShrinkAndGrowAfterAMatchingPrefix() {
        BlockClipboard.Builder builder = new BlockClipboard.Builder();
        for (int i = 0; i < 6; i++) builder.add(new BlockClipboard.Cell(x(i), STONE));
        BlockClipboard linked = builder.build(x(5), List.of(new Cuboid(x(0), x(5))), List.of());
        PastePreview previous = null;
        for (List<Integer> allowed : List.of(List.of(0, 2, 4), List.of(0, 2), List.of(0, 2, 5), List.of(0, 2, 5))) {
            PastePreview next = new PastePreview(
                new PastePreview.Key(linked, x(0), BlockTransform.NONE, false, null, true, 0),
                linked,
                previous,
                p -> allowed.contains(p.x),
                p -> false,
                cell -> false);
            assertEquals(allowed.size(), next.ghosts.cells.size());
            for (int i = 0; i < allowed.size(); i++)
                assertSame(linked.cells.get(allowed.get(i)), next.ghosts.cells.get(i));
            if (previous != null && previous.ghosts.cells.equals(next.ghosts.cells))
                assertSame(previous.ghosts, next.ghosts);
            previous = next;
        }
    }

    @Test
    public void largeAirPreviewYieldsAndStillReportsTheLastRemoval() {
        BlockPos extent = new BlockPos(64, 63, 63);
        BlockClipboard source = new BlockClipboard(extent, List.of(new BlockClipboard.Cell(x(0), STONE)));
        PastePreview preview = new PastePreview(
            new PastePreview.Key(source, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            source,
            null);
        BlockPos last = ANCHOR.add(extent);
        preview.advance(p -> true, last::equals, cell -> false, 0);
        assertTrue(preview.scanning());
        assertTrue(preview.ghosts == null);
        preview.advance(p -> true, last::equals, cell -> false, Long.MAX_VALUE);
        assertEquals("", preview.problem());
        assertEquals(Set.of(last), preview.clears);
        assertSame(source, preview.ghosts);
    }

    @Test
    public void incompleteReadWithholdsSolidsAndCanRecoverOnRefresh() {
        for (boolean air : List.of(false, true)) {
            var key = new PastePreview.Key(SOURCE, ANCHOR, BlockTransform.NONE, air, null, false, 1);
            PastePreview partial = new PastePreview(key, SOURCE, null);
            partial.advance(pos -> {
                if (!air && pos.equals(ANCHOR.add(x(5)))) partial.unloaded();
                return true;
            }, pos -> {
                if (pos.equals(ANCHOR.add(x(4)))) partial.unloaded();
                return true;
            }, cell -> false, Long.MAX_VALUE);
            assertTrue(
                partial.problem()
                    .contains("chunks"));
            assertTrue(partial.ghosts == null);
            PastePreview ready = new PastePreview(key, SOURCE, partial);
            ready.advance(pos -> true, pos -> true, cell -> false, Long.MAX_VALUE);
            assertEquals("", ready.problem());
            assertSame(SOURCE, ready.ghosts);
            assertEquals(air ? Set.of(ANCHOR.add(x(1)), ANCHOR.add(x(4))) : Set.of(), ready.clears);
        }
    }

    @Test
    public void oversizedSpanSkipsAirScan() {
        BlockClipboard huge = new BlockClipboard(x(1 << 20), List.of());
        PastePreview preview = new PastePreview(
            new PastePreview.Key(huge, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            huge,
            null,
            pos -> true,
            pos -> { throw new AssertionError("Unexpected scan"); },
            cell -> false);
        assertTrue(preview.clears.isEmpty());
        assertTrue(
            preview.problem()
                .contains("too large"));
    }
}
