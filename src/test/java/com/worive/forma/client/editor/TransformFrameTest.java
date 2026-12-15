package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

public class TransformFrameTest {

    private final EditorState state = new EditorState();
    private final BlockPos pin = new BlockPos(-12, 61, 8);
    private final BlockTransform turn = BlockTransform.NONE.rotated(1, 1)
        .mirrored(2);

    @Test
    public void resizeKeepsThePivotUnlessThePickedCellIsRemoved() {
        Cuboid before = new Cuboid(pin, pin.add(new BlockPos(2, 2, 2)));
        Cuboid bigger = new Cuboid(pin.add(new BlockPos(-2, -2, -2)), before.max);
        state.frame.pick(before, turn, pin);
        state.frame.resized(before, bigger, turn);
        assertEquals(pin, state.frame.landed(bigger, turn));
        state.frame.resized(bigger, new Cuboid(before.max, before.max), turn);
        assertFalse(state.frame.custom());
    }

    @Test
    public void eachTurnKeepsPickedShapeBlockAndRestoringTheTurnRestoresThePin() {
        state.tool(Tool.SHAPE);
        state.shapePin = pin;
        state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 4, 3, 7);
        Cuboid box = state.shape.bounds(pin);
        state.frame.pick(box, state.shapeTurn, box.max);
        for (int axis = 0; axis < 3; axis++) {
            state.frame.turn(state, null, turn.rotated(axis, 1));
            Cuboid span = state.shape.bounds(state.shapePin);
            assertEquals(box.max, state.shapeTurn.apply(span.max, span));
            state.frame.turn(state, null, BlockTransform.NONE);
            assertEquals(pin, state.shapePin);
        }
        state.clearShape();
        assertFalse(state.frame.custom());
    }

    @Test
    public void pivotFollowsTranslatedMoveAndPasteWithoutChangingClipboard() {
        state.tool(Tool.MOVE);
        Cuboid source = new Cuboid(pin, pin.add(new BlockPos(3, 2, 6)));
        state.selection.commit(source, false);
        state.frame.pick(source, BlockTransform.NONE, pin);
        state.frame.turn(state, null, turn);
        assertEquals(
            pin,
            turn.apply(pin, source)
                .add(state.moveOffset));
        state.frame.turn(state, null, BlockTransform.NONE);
        assertNull(state.moveOffset);

        state.tool(Tool.CLIPBOARD);
        assertFalse(state.frame.custom());
        BlockClipboard clipboard = new BlockClipboard(new BlockPos(3, 2, 6), List.of());
        state.pasteAnchor = pin;
        state.pasteTransform = turn;
        BlockPos selected = turn.apply(source.max, source);
        state.frame.pick(source, turn, selected);
        state.frame.turn(state, clipboard, BlockTransform.NONE);
        assertEquals(selected, clipboard.span(state.pasteAnchor).max);
        state.frame.turn(state, clipboard, turn);
        assertEquals(pin, state.pasteAnchor);
    }

    @Test
    public void signedLocalAxesMapArrowsAndQuarterTurnsToTheSameWorldAxis() {
        state.tool(Tool.SHAPE);
        state.frame.local = true;
        BlockTransform rotated = BlockTransform.NONE.rotated(1, 1);
        assertEquals(2, state.frame.worldAxis(rotated, 0));
        assertEquals(-1, state.frame.direction(rotated, 2));
        assertEquals(rotated.rotated(2, -1), state.frame.rotated(rotated, 0, 1));
        state.cycleHandles();
        assertEquals(EditorState.Handles.RESIZE, state.handles);
        state.tool(Tool.BOX);
        assertFalse(state.frame.local);
        assertTrue(state.handles == EditorState.Handles.ALL);
    }
}
