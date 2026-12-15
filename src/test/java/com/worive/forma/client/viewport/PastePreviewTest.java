package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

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
    public void oversizedSpanSkipsAirScan() {
        BlockClipboard huge = new BlockClipboard(x(1 << 18), List.of());
        PastePreview preview = new PastePreview(
            new PastePreview.Key(huge, ANCHOR, BlockTransform.NONE, true, null, false, 0),
            huge,
            null,
            pos -> true,
            pos -> { throw new AssertionError("Unexpected scan"); },
            cell -> false);
        assertTrue(preview.clears.isEmpty());
    }
}
