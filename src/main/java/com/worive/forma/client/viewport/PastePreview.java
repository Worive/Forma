package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.BitSet;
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

/** One placement's rendered blocks and removal shells. The mesh and copied air share turned local coordinates. */
final class PastePreview {

    record Key(BlockClipboard source, BlockPos anchor, BlockTransform turn, boolean air, BlockMask mask,
        boolean skipTiles, long tick) {}

    final Key key;
    final BlockPos from;
    final BlockClipboard ghosts;
    final Set<BlockPos> clears = new HashSet<>();

    private final BlockClipboard turned;
    private final Air air;

    PastePreview(Key key, BlockClipboard turned, PastePreview previous, Predicate<BlockPos> allows,
        Predicate<BlockPos> occupied, Predicate<BlockClipboard.Cell> hasTile) {
        this.key = key;
        this.turned = turned;
        Cuboid span = key.source()
            .span(key.anchor());
        from = key.turn()
            .apply(span, span).min;
        boolean filtered = key.mask() != null || key.skipTiles();
        boolean sameGeometry = previous != null && previous.turned == turned
            && previous.key.source() == key.source()
            && previous.key.turn()
                .equals(key.turn());

        ghosts = filtered ? filter(sameGeometry ? previous.ghosts : turned, allows, hasTile) : turned;

        // Only the copied shape is stable. Resample occupancy and mask at each new anchor or world tick.
        if (!key.air()) air = null;
        else if (sameGeometry && previous.key.air()) air = previous.air;
        else air = buildAir();
        if (air == null) return;
        for (int i = air.bits.nextSetBit(0); i >= 0; i = air.bits.nextSetBit(i + 1)) {
            BlockPos pos = air.grid.position(i, from);
            if (occupied.test(pos) && (!filtered || allows.test(pos))) clears.add(pos);
        }
    }

    private BlockClipboard filter(BlockClipboard baseline, Predicate<BlockPos> allows,
        Predicate<BlockClipboard.Cell> hasTile) {
        // Turning preserves cell order. Test the original metadata before rotation, as the server does.
        Iterator<BlockClipboard.Cell> originals = key.source().cells.iterator();
        Iterator<BlockClipboard.Cell> prefix = baseline.cells.iterator();
        List<BlockClipboard.Cell> cells = null;
        int kept = 0;
        for (BlockClipboard.Cell cell : turned.cells) {
            if ((key.skipTiles() && hasTile.test(originals.next())) || !allows.test(from.add(cell.offset))) continue;
            // Keep the previous mesh while the accepted cells match. Copy only on the first difference.
            if (cells == null && (!prefix.hasNext() || prefix.next() != cell)) {
                cells = new ArrayList<>(baseline.cells.size());
                if (kept > 0) cells.addAll(baseline.cells.subList(0, kept));
            }
            if (cells != null) cells.add(cell);
            kept++;
        }
        if (kept == turned.cells.size()) return turned;
        if (cells == null && kept == baseline.cells.size()) return baseline;
        return new BlockClipboard(turned.extent, cells == null ? baseline.cells.subList(0, kept) : cells);
    }

    private record Air(PreviewSections grid, BitSet bits) {}

    private Air buildAir() {
        PreviewSections grid = PreviewSections.bounded(turned.extent, WorldViewport.MAX_REPLACED_SPAN);
        if (grid == null) return null;
        BitSet bits = new BitSet(grid.volume);
        BlockClipboard source = key.source();
        Cuboid local = source.span(new BlockPos(0, 0, 0));
        BlockPos origin = key.turn()
            .apply(local, local).min;
        // A turn maps each copied box to a box. Union its rows, then remove omissions and ALL solids,
        // including those hidden by the current destination mask.
        for (Cuboid box : source.region) grid.include(
            bits,
            key.turn()
                .apply(box, local),
            origin);
        BlockPos shift = origin.times(-1);
        for (BlockPos offset : source.omitted) grid.exclude(
            bits,
            key.turn()
                .apply(offset, local)
                .add(shift));
        for (BlockClipboard.Cell cell : turned.cells) grid.exclude(bits, cell.offset);
        return new Air(grid, bits);
    }
}
