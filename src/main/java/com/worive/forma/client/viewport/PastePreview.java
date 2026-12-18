package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.worive.forma.common.api.EditCodec;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

/** One placement's rendered blocks and removal shells. The mesh and copied air share turned local coordinates. */
final class PastePreview {

    record Key(BlockClipboard source, BlockPos anchor, BlockTransform turn, boolean air, BlockMask mask,
        boolean skipTiles, long tick) {}

    final Key key;
    final BlockPos from;
    BlockClipboard ghosts;
    final Map<BlockPos, BlockVariant> reviewedClears = new HashMap<>();
    final Set<BlockPos> clears = reviewedClears.keySet();
    private final BlockClipboard turned;
    private final Air air;
    private final BlockClipboard baseline;
    private final Iterator<BlockClipboard.Cell> originals, solids, prefix;
    private List<BlockClipboard.Cell> cells;
    private int kept;
    private int unchanged, devices, reserved, filtered;

    /** Count a denied destination once, even when a device also lies inside a reservation. */
    boolean denied(boolean device, BlockPos pos) {
        if (device) devices++;
        else if (key.mask() != null && key.mask()
            .reserved()
            .stream()
            .anyMatch(box -> box.contains(pos))) reserved++;
        else filtered++;
        return false;
    }

    String totals() {
        if (!complete) return "";
        String result = (kept - unchanged) + " place · " + clears.size() + " clear";
        if (devices > 0) result += " · " + devices + (devices == 1 ? " device" : " devices");
        if (reserved > 0) result += " · " + reserved + " reserved";
        if (filtered > 0) result += " · " + filtered + " skipped";
        return result;
    }

    private int nextAir;
    private boolean complete;
    private String problem = "";

    PastePreview(Key key, BlockClipboard turned, PastePreview previous) {
        this.key = key;
        this.turned = turned;
        Cuboid span = key.source()
            .span(key.anchor());
        from = key.turn()
            .apply(span, span).min;
        boolean sameGeometry = previous != null && previous.turned == turned
            && previous.key.source() == key.source()
            && previous.key.turn()
                .equals(key.turn());
        baseline = sameGeometry && previous.ghosts != null ? previous.ghosts : turned;
        prefix = baseline.cells.iterator();
        originals = key.source().cells.iterator();
        solids = turned.cells.iterator();
        // Only the copied shape is stable. Resample occupancy and mask at each new anchor or world tick.
        air = !key.air() ? null : sameGeometry && previous.key.air() ? previous.air : buildAir();
        if (key.air() && air == null) problem = "Paste air too large · Use a smaller selection";
        nextAir = air == null ? -1 : air.bits.nextSetBit(0);
    }

    PastePreview(Key key, BlockClipboard turned, PastePreview previous, Predicate<BlockPos> allows,
        Predicate<BlockPos> occupied, Predicate<BlockClipboard.Cell> hasTile) {
        this(key, turned, previous);
        advance(key.mask() != null || key.skipTiles() ? allows : p -> true, occupied, hasTile, Long.MAX_VALUE);
    }

    void unloaded() {
        problem = "Load all destination chunks to preview";
    }

    String problem() {
        return !problem.isEmpty() ? problem : complete ? "" : "Scanning paste…";
    }

    boolean scanning() {
        return !complete && problem.isEmpty();
    }

    /** Never publish the prefix of a scan as the placement. Predicates live for this frame only. */
    void advance(Predicate<BlockPos> allows, Predicate<BlockPos> occupied, Predicate<BlockClipboard.Cell> hasTile,
        long deadline) {
        advance(allows, occupied, hasTile, cell -> false, pos -> null, deadline);
    }

    void advance(Predicate<BlockPos> allows, Predicate<BlockPos> occupied, Predicate<BlockClipboard.Cell> hasTile,
        Predicate<BlockClipboard.Cell> same, Function<BlockPos, BlockVariant> variant, long deadline) {
        int work = 0;
        while (solids.hasNext() && problem.isEmpty()) {
            BlockClipboard.Cell cell = solids.next();
            if (key.skipTiles() && hasTile.test(originals.next())) filtered++;
            else if (allows.test(from.add(cell.offset))) {
                if (same.test(cell)) unchanged++;
                // Keep the previous mesh while the accepted cells match.
                if (cells == null && (!prefix.hasNext() || prefix.next() != cell)) {
                    cells = new ArrayList<>(baseline.cells.size());
                    if (kept > 0) cells.addAll(baseline.cells.subList(0, kept));
                }
                if (cells != null) cells.add(cell);
                kept++;
            }
            if ((++work & 255) == 0 && System.nanoTime() >= deadline) return;
        }
        while (nextAir >= 0 && problem.isEmpty()) {
            BlockPos pos = air.grid.position(nextAir, from);
            if (occupied.test(pos) && allows.test(pos)) {
                if (clears.size() == WorldViewport.MAX_MODELED_CLIPBOARD_CELLS) {
                    problem = "Too many removals · Turn off Paste air";
                    return;
                }
                reviewedClears.put(pos, variant.apply(pos));
            }
            nextAir = air.bits.nextSetBit(nextAir + 1);
            if ((++work & 255) == 0 && System.nanoTime() >= deadline) return;
        }
        if (!problem.isEmpty()) return;
        if (kept == turned.cells.size()) ghosts = turned;
        else if (cells == null && kept == baseline.cells.size()) ghosts = baseline;
        else ghosts = new BlockClipboard(turned.extent, cells == null ? baseline.cells.subList(0, kept) : cells);
        complete = true;
    }

    private record Air(PreviewSections grid, BitSet bits) {}

    private Air buildAir() {
        PreviewSections grid = PreviewSections.bounded(turned.extent, EditCodec.MAX_VOLUME);
        if (grid == null) return null;
        BitSet bits = new BitSet(grid.volume);
        BlockClipboard source = key.source();
        Cuboid local = source.span(new BlockPos(0, 0, 0));
        BlockPos origin = key.turn()
            .apply(local, local).min;
        BlockPos shift = origin.times(-1);
        for (Cuboid box : source.region) {
            if (key.turn()
                .angled()) {
                // A rotated bounding box also contains cells outside the copied region.
                for (BlockPos cell : box) {
                    BlockPos p = key.turn()
                        .apply(cell, local)
                        .add(shift);
                    bits.set(grid.index(p.x, p.y, p.z));
                }
            } else grid.include(
                bits,
                key.turn()
                    .apply(box, local),
                origin);
        }
        for (BlockPos offset : source.omitted) grid.exclude(
            bits,
            key.turn()
                .apply(offset, local)
                .add(shift));
        for (BlockClipboard.Cell cell : turned.cells) grid.exclude(bits, cell.offset);
        return new Air(grid, bits);
    }
}
