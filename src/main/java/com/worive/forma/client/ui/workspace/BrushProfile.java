package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Stroke;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.common.api.BuildRequest.Sculpt;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Terrain;

/** A single dab seen from above and a cut through its center on flat ground. */
final class BrushProfile {

    private static final List<BlockPos> CENTER = List.of(new BlockPos(0, 0, 0));
    private Terrain.Area area;
    private Brush.Footprint footprint;
    private Terrain.Profile profile;
    private int[] heights;

    static String idleStatus(EditorState state) {
        return state.selection.count() > 0 ? "Brush limited to selection" : "Ready · One undo step per stroke";
    }

    static String strokeStatus(Stroke stroke, String verb, String detail) {
        if (stroke == Stroke.AIMING) return "Move onto a block to start";
        String release = "Release to " + verb;
        return switch (stroke) {
            case REACH_LIMIT -> Sculpt.MAX_REACH + "-block reach · " + release;
            case DAB_LIMIT -> "Stroke limit · " + release;
            default -> detail.isEmpty() ? release : release + " · " + detail;
        };
    }

    private void updateArea(EditorState state) {
        if (area == null || area.width != state.brushSize || footprint != state.brushFootprint) {
            footprint = state.brushFootprint;
            area = Terrain.area(CENTER, state.brushSize, footprint);
            heights = null;
        }
    }

    void drawSize(Paint paint, EditorState state, int x, int y) {
        updateArea(state);
        int side = 3 + (int) Math.round(16 * Math.sqrt((area.width - 1.0) / (Brush.MAX_SIZE - 1)));
        for (int row = 0; row < side; row++) {
            int z = sample(row, side);
            int inset = 0;
            while (inset < side / 2 && !area.edits(z * area.width + sample(inset, side))) inset++;
            paint.fill(
                new Rect(x - side / 2 + inset, y - side / 2 + row, side - 2 * inset, 1),
                ToolStyle.color(Tool.Family.BRUSH));
        }
    }

    private int sample(int pixel, int side) {
        return (2 * pixel + 1) * area.width / (2 * side);
    }

    void drawFalloff(Paint paint, EditorState state, int x, int y) {
        updateArea(state);
        Terrain.Profile current = state.sculptProfile();
        if (current == null) return;
        // Roughen's actual displacement depends on world position. Show its maximum amplitude here.
        Terrain.Mode directionMode = current.mode() == Terrain.Mode.LOWER || current.mode() == Terrain.Mode.RIVERBED
            ? Terrain.Mode.LOWER
            : Terrain.Mode.RAISE;
        if (heights == null || !current.equals(profile)) {
            profile = current;
            heights = Terrain.reshape(
                area,
                new int[area.columns()],
                directionMode,
                profile.strength(),
                0,
                profile.falloff(),
                profile.taper());
        }
        int direction = directionMode == Terrain.Mode.LOWER ? -1 : 1;
        int baseline = y + direction * 7;
        for (int i = 0; i < 21; i++) {
            int offset = heights[area.depth / 2 * area.width + sample(i, 21)];
            int height = Math.abs(offset) + 1;
            paint.fill(new Rect(x + i, baseline - Math.max(offset, 0), 1, height), ToolStyle.color(Tool.Family.BRUSH));
        }
    }
}
