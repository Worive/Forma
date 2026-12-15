package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;

/** One placement's rendered blocks and removal shells. Only the block mesh uses turned local coordinates. */
final class PastePreview {

    record Key(BlockClipboard source, BlockPos anchor, BlockTransform turn, boolean air, BlockMask mask,
        boolean skipTiles, long tick) {}

    final Key key;
    final BlockPos from;
    final BlockClipboard ghosts;
    final Set<BlockPos> clears = new HashSet<>();

    PastePreview(Key key, BlockClipboard turned, PastePreview previous, Predicate<BlockPos> allows,
        Predicate<BlockPos> occupied, Predicate<BlockClipboard.Cell> hasTile) {
        this.key = key;
        BlockClipboard source = key.source();
        Cuboid span = source.span(key.anchor());
        from = key.turn()
            .apply(span, span).min;
        boolean filtered = key.mask() != null || key.skipTiles();
        if (!filtered) ghosts = turned;
        else {
            List<BlockClipboard.Cell> cells = null;
            int index = 0;
            Iterator<BlockClipboard.Cell> originals = source.cells.iterator();
            for (BlockClipboard.Cell cell : turned.cells) {
                // Turning preserves cell order. Test the original metadata before rotation, as the server does.
                if ((!key.skipTiles() || !hasTile.test(originals.next())) && allows.test(from.add(cell.offset))) {
                    if (cells != null) cells.add(cell);
                } else if (cells == null) cells = new ArrayList<>(turned.cells.subList(0, index));
                index++;
            }
            // PlacementPreview caches by clipboard identity. The turned cells retain their identity across anchors.
            if (cells == null) ghosts = turned;
            else if (previous != null && previous.ghosts.extent.equals(turned.extent)
                && cells.equals(previous.ghosts.cells)) ghosts = previous.ghosts;
            else ghosts = new BlockClipboard(turned.extent, cells);
        }

        // Test membership before turning, using the original boxes, omissions and every solid (even masked ones).
        if (!key.air() || span.volume() > WorldViewport.MAX_REPLACED_SPAN) return;
        Set<BlockPos> filled = new HashSet<>();
        for (BlockClipboard.Cell cell : source.cells) filled.add(cell.offset);
        for (Cuboid box : source.region) {
            for (BlockPos offset : box) {
                if (filled.contains(offset) || source.omitted.contains(offset)) continue;
                BlockPos pos = key.turn()
                    .apply(
                        key.anchor()
                            .add(offset),
                        span);
                if (occupied.test(pos) && (!filtered || allows.test(pos))) clears.add(pos);
            }
        }
    }
}
