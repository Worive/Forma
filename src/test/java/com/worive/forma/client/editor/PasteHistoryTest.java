package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;

public class PasteHistoryTest {

    private final EditorState state = new EditorState();
    private final PasteHistory history = state.pasteHistory;
    private final BlockClipboard source = new BlockClipboard(new BlockPos(3, 2, 6), List.of());
    private final BlockPos pin = new BlockPos(-12, 61, 8);

    @Test
    public void ringDragRestoresBothPivotCompensationAndTurnInOneStep() {
        state.pasteAnchor = pin;
        state.frame.pick(source.span(pin), BlockTransform.NONE, pin);
        history.begin();
        for (int i = 0; i < 3; i++) state.frame.turn(state, source, state.pasteTransform.rotated(1, 1));
        history.finish(false);
        var landed = history.pose();
        assertFalse(pin.equals(state.pasteAnchor));
        history.navigate(true);
        assertEquals(pin, state.pasteAnchor);
        assertTrue(state.pasteTransform.identity());
        assertFalse(history.canNavigate(true));
        history.begin();
        state.frame.turn(state, source, BlockTransform.NONE.mirrored(0));
        history.finish(true);
        assertEquals(pin, state.pasteAnchor);
        assertTrue(state.pasteTransform.identity());
        history.navigate(false);
        assertEquals(landed, history.pose());
    }

    @Test
    public void boundedStepsIgnoreNoOpsAndOnlyBranchOnAChange() {
        for (int i = 0; i < 100; i++) history.move(new BlockPos(i, 61, 8));
        for (int i = 0; i < 100; i++) history.navigate(true);
        assertEquals(new BlockPos(35, 61, 8), state.pasteAnchor);
        assertFalse(history.canNavigate(true));
        history.move(new BlockPos(35, 61, 8));
        assertTrue(history.canNavigate(false));
        history.move(pin);
        assertFalse(history.canNavigate(false));
    }

    @Test
    public void pausedDraftCannotBeAppliedToADifferentClipboard() {
        history.move(pin);
        state.pausePaste(source);
        assertFalse(state.hasPasteDraft(new BlockClipboard(new BlockPos(3, 2, 6), List.of())));
        assertFalse(state.hasPasteDraft(source));
        assertFalse(state.pasteHistory.canNavigate(true));
    }
}
