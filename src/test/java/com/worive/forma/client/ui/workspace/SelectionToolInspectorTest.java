package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Operation;
import com.worive.forma.client.editor.EditorState.SolidMode;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.WandGesture;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class SelectionToolInspectorTest {

    private final EditorState state = new EditorState();
    private final BuildActions builds = new BuildActions(state, null, () -> 256);
    private final Widget actions = new Widget();
    private final NumberFormat numbers = NumberFormat.getIntegerInstance(Locale.ROOT);
    private final SelectionToolInspector inspector = new SelectionToolInspector(
        state,
        builds,
        numbers,
        actions,
        () -> "",
        () -> "Enter");
    private final BlockPos start = new BlockPos(0, 64, 0);

    @Test
    public void wandReportsTheLastSearchIndependentlyOfSelectionAndCurrentLimit() {
        state.tool(Tool.WAND);
        state.selection.commit(new Cuboid(start, new BlockPos(2, 64, 0)), false);
        assertEquals("", inspector.status(true));
        state.operation = Operation.SUBTRACT;
        state.wandLimit = 1;
        state.wand = new WandGesture(state, start, (seed, range, gap) -> Set.of(start));
        state.finishWand();
        state.wandLimit = 50;
        assertEquals(2, state.selection.count());
        assertEquals("Last search · limit of 1 block reached", inspector.status(false));
        state.selection.undo();
        assertEquals(-1, state.wandMatches());
        state.operation = Operation.ADD;
        state.wand = new WandGesture(state, start, (seed, range, gap) -> Set.of(start));
        state.finishWand();
        assertEquals("Last search · 1 block", inspector.status(false));
        assertEquals(3, state.selection.count());
        state.clearSelection();
        assertEquals(-1, state.wandMatches());
    }

    @Test
    public void emptyIntersectionPreservesPicksUntilAnApplicableOperationIsChosen() {
        state.tool(Tool.POLYGON);
        state.operation = Operation.INTERSECT;
        Button commit = (Button) actions.childrenView()
            .get(0);
        state.polygon.addAll(List.of(start, new BlockPos(1, 64, 0), new BlockPos(1, 64, 1)));
        assertFalse(commit.press());
        assertTrue(
            commit.tooltip(0, 0)
                .contains("Replace"));
        state.addPolygonPoint(start, 256);
        assertEquals(3, state.polygon.size());
        state.operation = Operation.REPLACE;
        assertEquals("Preview · 3 blocks", inspector.status(false));
        assertTrue(commit.press());
        assertEquals(3, state.selection.count());
        assertTrue(state.polygon.isEmpty());
        state.polygon.addAll(List.of(start, new BlockPos(1, 64, 0), new BlockPos(2, 64, 0)));
        assertFalse(commit.press());
        assertEquals(inspector.status(true), commit.tooltip(0, 0));
        assertEquals(3, state.selection.count());
    }

    @Test
    public void hullNeedsVolumeAndPendingSphereSurvivesEmptySubtraction() {
        state.tool(Tool.SHAPE_SELECT);
        SolidSelectionInspector solid = new SolidSelectionInspector(
            state,
            builds,
            numbers,
            actions,
            () -> "",
            () -> "Enter");
        Button commit = (Button) actions.childrenView()
            .get(1);
        state.solidMode = SolidMode.CONVEX;
        state.polygon.addAll(List.of(start, new BlockPos(1, 64, 0), new BlockPos(1, 64, 1), new BlockPos(0, 64, 1)));
        assertFalse(commit.press());
        assertTrue(
            solid.status(true)
                .contains("outside the plane"));
        state.polygon.clear();
        state.solidMode = SolidMode.SPHERE;
        state.solidX = 0;
        state.pickSolid(start, 256);
        state.operation = Operation.SUBTRACT;
        assertFalse(commit.press());
        assertFalse(state.commitSolid(256));
        assertEquals(start, state.solidCenter);
        state.operation = Operation.ADD;
        assertEquals("Preview · 1 block", solid.status(false));
        assertTrue(commit.press());
        assertEquals(1, state.selection.count());
    }
}
