package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.WorldViewport.ProjectedPoint;
import com.worive.forma.common.core.BlockPath.Curve;
import com.worive.forma.common.core.BlockPos;

public class PathSegmentsTest {

    private final EditorState state = new EditorState();
    private final PathSegments segments = new PathSegments();
    private final ScreenMetrics screen = new ScreenMetrics(800, 600, 2);
    private final PathSegments.Projector side = (x, y, z) -> new ProjectedPoint(40 * x, 40 * y, 1, (float) z / 20);

    @Test
    public void surfaceOffersInsertionOnBothProfilesButNeverAcrossTheirBreak() {
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.addPathPoint(new BlockPos(0, 10, 0));
        state.addPathPoint(new BlockPos(8, 10, 0));
        state.addPathPoint(new BlockPos(0, 6, 0));
        state.addPathPoint(new BlockPos(8, 6, 0));
        assertNull(segments.pick(state, side, screen, 90, 130, 256));
        assertEquals(
            1,
            segments.pick(state, side, screen, 90, 90, 256)
                .index());
        assertEquals(
            3,
            segments.pick(state, side, screen, 90, 170, 256)
                .index());
    }

    @Test
    public void insertionFollowsSagAcrossUiScalesAndIgnoresEndpointsAndEmptySpace() {
        state.addPathPoint(new BlockPos(0, 10, 0));
        state.addPathPoint(new BlockPos(8, 10, 0));
        assertNull(segments.pick(state, side, screen, 10, 90, 256));
        assertNull(segments.pick(state, side, screen, 90, 130, 256));
        state.path = state.path.withCurve(Curve.SAG);
        assertNull(segments.pick(state, side, screen, 90, 90, 256));
        var hit = segments.pick(state, side, screen, 90, 130, 256);
        assertEquals(new BlockPos(4, 8, 0), hit.pos());
        assertEquals(0.5, hit.fraction(), 1e-6);
        assertEquals(1, hit.index());
        assertEquals(
            hit.pos(),
            segments.pick(state, side, new ScreenMetrics(800, 600, 1), 180, 260, 256)
                .pos());
        assertNull(segments.pick(state, side, screen, 90, 130, 8));
    }

    @Test
    public void closestCrossingSpanWinsAndPinChangesInvalidateTheCurve() {
        state.addPathPoint(new BlockPos(0, 10, 5));
        state.addPathPoint(new BlockPos(8, 10, 5));
        state.addPathPoint(new BlockPos(8, 10, 1));
        state.addPathPoint(new BlockPos(0, 10, 1));
        var hit = segments.pick(state, side, screen, 90, 90, 256);
        assertEquals(new BlockPos(4, 10, 1), hit.pos());
        assertEquals(3, hit.index());
        state.removeFocusedPin();
        assertEquals(
            1,
            segments.pick(state, side, screen, 90, 90, 256)
                .index());
    }
}
