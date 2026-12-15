package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Set;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState.Operation;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.SelectionShapes;

public class WandGestureTest {

    private final EditorState state = new EditorState();
    private final BlockPos seed = new BlockPos(0, 64, 0);
    private final BlockPos neighbor = new BlockPos(1, 64, 0);
    private final BlockPos distant = new BlockPos(3, 64, 0);

    @Test
    public void releaseIncludesTheLastSampleEvenBeforeTheNextFrame() {
        state.wandRange = 1;
        state.wand = new WandGesture(state, seed, (origin, range, gap) -> {
            assertTrue(origin.contains(seed));
            return SelectionShapes.connected(
                origin,
                range,
                Set.of(seed, neighbor, distant)::contains,
                p -> true,
                gap,
                SelectionShapes.steps(false, false, true, false),
                20);
        });
        state.wand.sample(seed);
        state.wand.refresh(state.selection);
        assertEquals(
            2,
            state.visibleSelection()
                .count());
        assertEquals(0, state.selection.count());
        assertFalse(state.selection.canUndo());
        state.wand.sample(distant);
        state.wand.scroll(1);
        state.finishWand();
        assertEquals(3, state.selection.count());
        assertEquals(1, state.wandRange);
        assertEquals(0, state.wandGap);
        assertEquals(3, state.wandMatches());
        state.selection.undo();
        assertEquals(0, state.selection.count());
        assertFalse(state.selection.canUndo());
    }

    @Test
    public void modifiersRecombineFromTheOriginalAndReuseTheSearch() {
        state.operation = Operation.ADD;
        state.selection.commit(new Cuboid(seed, neighbor), false);
        int[] searches = { 0 };
        state.wand = new WandGesture(state, neighbor, (origin, range, gap) -> {
            searches[0]++;
            return Set.of(neighbor, distant);
        });
        var wand = state.wand;
        wand.modifiers(false, true);
        wand.refresh(state.selection);
        assertTrue(
            state.visibleSelection()
                .allows(0, 64, 0));
        assertEquals(
            1,
            state.visibleSelection()
                .count());
        wand.modifiers(true, true);
        wand.refresh(state.selection);
        assertTrue(
            state.visibleSelection()
                .allows(1, 64, 0));
        assertEquals(
            1,
            state.visibleSelection()
                .count());
        wand.modifiers(false, false);
        wand.refresh(state.selection);
        assertEquals(
            3,
            state.visibleSelection()
                .count());
        state.finishWand();
        assertEquals(1, searches[0]);
        assertEquals(Operation.ADD, state.operation);
        assertEquals(
            2,
            state.selection.parts()
                .size());
        state.selection.undo();
        assertEquals(2, state.selection.count());
        assertEquals(
            1,
            state.selection.parts()
                .size());
    }

    @Test
    public void cancelledDragPreservesHistoryAndRespectsSearchLimits() {
        state.tool(Tool.WAND);
        state.selection.commit(new Cuboid(seed, neighbor), false);
        state.selection.clear();
        state.selection.undo();
        long revision = state.selection.revision();
        state.wand = new WandGesture(state, seed, (origin, range, gap) -> Set.of(seed));
        state.wand.scroll(50);
        assertEquals(state.wandRange, state.wand.range());
        assertEquals(SelectionShapes.MAX_GAP, state.wand.gap());
        state.wand.scroll(-50);
        assertEquals(state.wandRange, state.wand.range());
        assertEquals(0, state.wand.gap());
        state.wand.refresh(state.selection);
        state.tool(Tool.BOX);
        assertNull(state.wand);
        assertEquals(revision, state.selection.revision());
        assertTrue(state.selection.canRedo());
        assertEquals(
            2,
            state.visibleSelection()
                .count());
    }
}
