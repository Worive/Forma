package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.GroundSnap;
import com.worive.forma.common.core.Navigation;

/** Finds how far a pending Paste, Move, or Stack has to move along Y to rest on the ground. */
public final class PlacementSnap {

    /** Most selected cells a snap reads before it gives up, so a huge selection cannot stall the client. */
    private static final long MAX_SCANNED = 1L << 22;
    private static final String AIR = "minecraft:air";

    private PlacementSnap() {}

    /** A failed snap keeps the pending placement intact. */
    public record Result(int shift, String problem) {

        private static Result failed(String problem) {
            return new Result(0, problem);
        }
    }

    private static Result land(List<BlockPos> cells, Navigation.Space ground, int height) {
        if (cells == null) return Result.failed("Too many blocks to scan · Select a smaller region");
        if (cells.isEmpty()) return Result.failed("No blocks to snap · Select a region with blocks");
        Integer shift = GroundSnap.shift(cells, ground, height);
        return shift == null ? Result.failed("Cannot land here · Try another spot above solid ground")
            : new Result(shift, "");
    }

    /** The clipboard pinned at {@code state.pasteAnchor} with its pending turn. */
    public static Result paste(EditorState state, BlockClipboard clipboard, Navigation.Space ground, int height) {
        if (state.pasteAnchor == null) return Result.failed("Pin the paste preview first");
        return paste(state, clipboard, state.pasteAnchor, ground, height);
    }

    public static Result paste(EditorState state, BlockClipboard clipboard, BlockPos anchor, Navigation.Space ground,
        int height) {
        if (clipboard.cells.isEmpty()) return Result.failed("No blocks to snap · Copy blocks or load a schematic");
        Cuboid span = clipboard.span(anchor);
        List<BlockPos> cells = new ArrayList<>(clipboard.cells.size());
        for (BlockClipboard.Cell cell : clipboard.cells) {
            cells.add(state.pasteTransform.apply(anchor.add(cell.offset), span));
        }
        return land(cells, ground, height);
    }

    /** The shift for the selected blocks after the pending offset, turn, and mirror. Their old cells are not ground. */
    public static Result move(EditorState state, Function<BlockPos, BlockVariant> blocks, Navigation.Space ground,
        int height) {
        Cuboid span = Cuboid.span(state.selection.outlines());
        BlockPos offset = state.moveOffset == null ? new BlockPos(0, 0, 0) : state.moveOffset;
        List<BlockPos> cells = lowestSolids(state, blocks, span, state.moveTransform, offset);
        Navigation.Space vacated = (x, y, z) -> ground.solid(x, y, z) && !state.selection.allows(x, y, z);
        return land(cells, vacated, height);
    }

    /** The shift for the first copy of the selection, which the rest of the stack follows. */
    public static Result stack(EditorState state, Function<BlockPos, BlockVariant> blocks, Navigation.Space ground,
        int height) {
        Cuboid span = Cuboid.span(state.selection.outlines());
        List<BlockPos> cells = lowestSolids(state, blocks, span, BlockTransform.NONE, state.stackStep());
        return land(cells, ground, height);
    }

    /** The non-air cells that can land lowest, placed, or null when the selection is too large to scan. */
    private static List<BlockPos> lowestSolids(EditorState state, Function<BlockPos, BlockVariant> blocks, Cuboid span,
        BlockTransform turn, BlockPos offset) {
        List<BlockPos> cells = new ArrayList<>();
        long scanned = 0;
        for (Cuboid box : state.selection.disjointSnapshot()) {
            for (int x = box.min.x; x <= box.max.x; x++) {
                for (int z = box.min.z; z <= box.max.z; z++) {
                    for (int y = box.min.y; y <= box.max.y; y++) {
                        if (++scanned > MAX_SCANNED) return null;
                        BlockVariant block = blocks.apply(new BlockPos(x, y, z));
                        if (block == null || AIR.equals(block.registry())) continue;
                        cells.add(
                            turn.apply(new BlockPos(x, y, z), span)
                                .add(offset));
                        // A turn can make any cell of a column the lowest, so only an untouched column stops early.
                        if (turn.identity()) break;
                    }
                }
            }
        }
        return cells;
    }
}
