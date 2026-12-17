package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.api.BuildTimeline.Design;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PathDeck;

public class ClosedPathTest {

    private static final BlockPos A = new BlockPos(0, 10, 0);
    private static final BlockPos B = new BlockPos(8, 10, 0);
    private static final BlockPos C = new BlockPos(8, 10, 8);
    private static final Material STONE = new Material("Stone", "minecraft:stone", 0, null);

    private final EditorState state = new EditorState();

    public ClosedPathTest() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.PATH);
        state.material = STONE;
        state.addPathPoint(A);
        state.addPathPoint(B);
    }

    @Test
    public void onlyTargetingTheStartOfAnOutlineClosesIt() {
        state.addPathPoint(A);
        assertFalse(state.path.closed());
        assertEquals(0, state.focusedPin);
        state.addPathPoint(C);
        state.focusPathPin(0);
        state.addPathPoint(B);
        assertFalse(state.path.closed());
        assertEquals(1, state.focusedPin);
        state.addPathPoint(A);
        state.addPathPoint(A);
        assertEquals(3, state.pathPoints.size());
        assertEquals(0, state.focusedPin);
        assertTrue(state.path.closed());
        state.navigatePins(true);
        assertFalse(state.path.closed());
        assertEquals(1, state.focusedPin);
        state.navigatePins(false);
        assertTrue(state.path.closed());
        assertFalse(state.moveFocusedPin(B));
        state.removeFocusedPin();
        assertFalse(state.path.closed());
        state.navigatePins(true);
        assertTrue(state.path.closed());
    }

    @Test
    public void closingWhileAwaitingPlacementKeepsTheNewDraft() {
        state.addPathPoint(C);
        assertFalse(state.moveFocusedPin(A));
        var submitted = state.pathPoints;
        state.addPathPoint(A);
        state.finishPlacement(null, submitted);
        state.setPathMode(false);
        state.setPathMode(true);
        assertTrue(state.path.closed());
        assertEquals(3, state.pathPoints.size());
    }

    @Test
    public void seamUsesOriginalPinsAndCanBeSplit() {
        state.addPathPoint(C);
        state.addPathPoint(A);
        var cells = state.path.cells(state.pathGeometry(), null, 0);
        assertEquals(
            0,
            cells.get(new BlockPos(1, 10, 1))
                .pin());
        assertEquals(
            2,
            cells.get(new BlockPos(7, 10, 7))
                .pin());
        var deck = state.path.cells(state.pathGeometry(), null, 0, new PathDeck(1, false));
        assertEquals(
            0,
            deck.get(new BlockPos(2, 10, 2))
                .pin());
        state.setFocusedPinRadius(4);
        state.setFocusedPinMaterial(STONE);
        assertTrue(state.splitPath(3, new BlockPos(2, 10, 2), 0.75));
        assertEquals(
            3,
            state.focusedPathPin()
                .radius());
        assertEquals(
            STONE,
            state.focusedPathPin()
                .material());
        assertTrue(state.path.closed());
    }

    @Test
    public void movingAndEditingTheSmoothJoinSurvivesReopening() {
        state.addPathPoint(C);
        state.addPathPoint(A);
        state.path = state.path.withCurve(BlockPath.Curve.SMOOTH);
        assertTrue(state.moveFocusedPin(new BlockPos(-1, 10, 0)));
        var before = state.path.centerline(state.pathGeometry());
        state.setFocusedPinStrength(true, 0);
        var line = state.path.centerline(state.pathGeometry());
        assertFalse(before.equals(line));
        assertEquals(
            line.get(0)
                .x(),
            line.get(line.size() - 1)
                .x(),
            0);
        Design design = new Design(1, BuildRecipe.encode(state, 256), List.of());
        EditorState reopened = new EditorState();
        BuildRecipe.decode(design, List.of(STONE), 256)
            .restore(reopened);
        assertEquals(line, reopened.path.centerline(reopened.pathGeometry()));
        assertEquals(0, reopened.focusedPin);
        reopened.clearShape();
        assertFalse(reopened.path.closed());
    }

    @Test
    public void closingSpanMustFitTheLengthBudget() {
        state.addPathPoint(new BlockPos(600, 10, 1));
        state.addPathPoint(A);
        assertFalse(state.path.closed());
        assertTrue(state.pathLimited);
        assertEquals(3, state.pathPoints.size());
    }

    @Test
    public void surfaceProfilesCanStillShareTheirFirstPin() {
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.addPathPoint(C);
        state.setSurfaceSplit(3);
        state.addPathPoint(A);
        assertFalse(state.path.closed());
        assertEquals(
            3,
            state.path.surface()
                .split());
        assertEquals(3, state.focusedPin);
        assertEquals(
            A,
            state.focusedPathPin()
                .pos());
    }
}
