package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class PlacementSnapTest {

    private final EditorState state = new EditorState();
    private final BlockPos at = new BlockPos(2, 10, 4);
    private final BlockVariant stone = new BlockVariant("minecraft:stone", 0);

    @Test
    public void noSupportDiffersFromAnEmptySourceAndAZeroShift() {
        state.selection.commit(new Cuboid(at, at), false);
        state.moveOffset = new BlockPos(5, 0, 0);
        PlacementSnap.Result unsupported = PlacementSnap.move(state, p -> stone, (x, y, z) -> false, 256);
        assertTrue(
            unsupported.problem()
                .contains("solid ground"));
        PlacementSnap.Result empty = PlacementSnap
            .move(state, p -> new BlockVariant("minecraft:air", 0), (x, y, z) -> y == 9, 256);
        assertTrue(
            empty.problem()
                .contains("Select a region with blocks"));
        assertEquals(new PlacementSnap.Result(0, ""), PlacementSnap.move(state, p -> stone, (x, y, z) -> y == 9, 256));
        assertEquals(new BlockPos(5, 0, 0), state.moveOffset);
    }

    @Test
    public void emptyClipboardHasItsOwnCorrectionAfterPinning() {
        BlockClipboard empty = new BlockClipboard(new BlockPos(1, 1, 1), List.of());
        assertTrue(
            PlacementSnap.paste(state, empty, (x, y, z) -> false, 256)
                .problem()
                .contains("Pin"));
        state.pasteAnchor = at;
        assertTrue(
            PlacementSnap.paste(state, empty, (x, y, z) -> false, 256)
                .problem()
                .contains("load a schematic"));
        assertEquals(at, state.pasteAnchor);
    }
}
