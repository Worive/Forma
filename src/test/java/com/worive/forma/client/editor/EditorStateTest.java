package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class EditorStateTest {

    @Test
    public void rotatedPasteKeepsItsMinimumCornerOnTarget() {
        var state = new EditorState();
        BlockPos end = new BlockPos(2, 0, 0);
        var source = new BlockClipboard(
            end,
            List.of(new BlockClipboard.Cell(end, new BlockVariant("minecraft:stone", 0))));
        for (int i = 0; i < 4; i++) {
            state.pasteTransform = state.pasteTransform.rotated(1, -1);
            BlockPos target = new BlockPos(-45 + i, 60, 22);
            var span = source.span(state.pasteAnchorAt(source, target));
            assertEquals(target, state.pasteTransform.apply(span, span).min);
        }
    }

    @Test
    public void nearestFillHidesGradientPinsUntilTheMixIsUsedAgain() {
        EditorState state = new EditorState();
        state.tool(Tool.FILL);
        state.weightedFill = true;
        state.patternMode = EditorState.PatternMode.GRADIENT;
        assertTrue(state.gradientPins());
        state.fillMode = Mode.NEAREST;
        assertFalse(state.gradientPins());
        state.fillMode = Mode.VOLUME;
        assertTrue(state.gradientPins());
    }

    @Test
    public void insertedPinKeepsLocalMaterialAndRadiusAndCanBeDeletedWithoutChangingNeighbors() {
        EditorState state = new EditorState();
        state.path = state.path.withRadius(1);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        state.addPathPoint(new BlockPos(0, 20, 0));
        state.addPathPoint(new BlockPos(8, 20, 0));
        state.setFocusedPinRadius(5);
        state.setFocusedPinMaterial(brick);
        state.setFocusedPinStrength(true, 150);
        state.addPathPoint(new BlockPos(8, 20, 8));
        var original = state.pathPoints;
        BlockPos at = new BlockPos(6, 20, 0);
        assertTrue(state.splitPath(1, at, 0.75));
        assertEquals(1, state.focusedPin);
        assertEquals(new EditorState.PathPin(at, 4, brick, 100, 100), state.focusedPathPin());
        assertFalse(state.splitPath(1, at, 0.5));
        assertTrue(state.removeFocusedPin());
        assertEquals(original, state.pathPoints);
    }

    @Test
    public void splittingHonorsBothLengthAndPinLimits() {
        EditorState state = new EditorState();
        state.addPathPoint(new BlockPos(0, 20, 0));
        state.addPathPoint(new BlockPos(BlockPath.MAX_LENGTH, 20, 0));
        assertFalse(state.splitPath(1, new BlockPos(2, 21, 0), 0.5));
        assertTrue(state.pathLimited);
        assertEquals(2, state.pathPoints.size());
        assertTrue(state.splitPath(1, new BlockPos(2, 20, 0), 0.5));
        assertFalse(state.pathLimited);
        state.clearShape();
        for (int i = 0; i < BlockPath.MAX_POINTS; i++) state.addPathPoint(new BlockPos(i * 2, 20, 0));
        assertFalse(state.splitPath(1, new BlockPos(1, 20, 0), 0.5));
        assertTrue(state.pathLimited);
        assertEquals(BlockPath.MAX_POINTS, state.pathPoints.size());
        assertEquals(BlockPath.MAX_POINTS - 1, state.focusedPin);
    }

    @Test
    public void measurePinsFocusTheLatestAndDeleteTheFocused() {
        EditorState state = new EditorState();
        BlockPos a = new BlockPos(0, 64, 0), b = new BlockPos(4, 64, 0), c = new BlockPos(4, 70, 0);
        assertFalse(state.removeMeasurePin());
        state.addMeasurePin(a);
        state.addMeasurePin(b);
        state.addMeasurePin(c);
        assertEquals(c, state.focusedPin());
        state.addMeasurePin(b);
        assertEquals(3, state.measurePins.size());
        assertEquals(b, state.focusedPin());
        state.moveMeasurePin(new BlockPos(4, 65, 0));
        assertTrue(state.removeMeasurePin());
        assertEquals(java.util.List.of(a, c), state.measurePins);
        assertEquals(c, state.focusedPin());
        assertTrue(state.removeMeasurePin());
        assertEquals(a, state.focusedPin());
        assertTrue(state.clearMeasurePins());
        assertNull(state.focusedPin());
    }

    @Test
    public void twoValidPointsCommitAndAThirdStartsAnotherBox() {
        EditorState state = new EditorState();
        BlockPos first = new BlockPos(-1, 64, 3);
        BlockPos second = new BlockPos(1, 64, 4);

        assertFalse(state.selectCorner(first));
        assertEquals(0, state.selection.count());
        assertFalse(state.selectCorner(null));
        assertEquals(first, state.first);
        assertTrue(state.selectCorner(second));
        assertNull(state.first);
        assertEquals(6, state.selection.count());

        assertFalse(state.selectCorner(second));
        state.tool(Tool.CLIPBOARD);
        assertNull(state.first);
        assertEquals(6, state.selection.count());
    }

    @Test
    public void pickingTheFirstPointAgainClosesThePolygonWithinTheWorld() {
        EditorState state = new EditorState();
        state.tool(Tool.POLYGON);
        state.addPolygonPoint(new BlockPos(0, 1, 0), 256);
        state.addPolygonPoint(new BlockPos(0, 3, 0), 256);
        state.addPolygonPoint(new BlockPos(0, 3, 0), 256);
        state.addPolygonPoint(new BlockPos(0, 1, 2), 256);
        assertEquals(3, state.polygon.size());

        state.addPolygonPoint(new BlockPos(0, 1, 0), 256);
        assertTrue(state.polygon.isEmpty());
        assertEquals(6, state.selection.count());
        assertTrue(state.selection.allows(0, 2, 1));
        assertFalse(state.selection.allows(1, 2, 1));
    }
}
