package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.SolidMode;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.SelectionShapes;

/** The Shape Select tool: sphere, ellipsoid, cylinder, convex hull, and chunk modes with their radii and points. */
final class SolidSelectionInspector extends Widget {

    private final EditorState state;
    private final BuildActions builds;
    private final NumberFormat numbers;
    private final Button[] modes = new Button[SolidMode.values().length];
    private final Slider[] sliders = new Slider[3];
    private final Slider chunks;
    private final Slider cylinderHeight;
    private final Button undoPoint;
    private final Button clearPoints;
    final Button commit;

    SolidSelectionInspector(EditorState state, BuildActions builds, NumberFormat numbers, Widget actions,
        Supplier<String> placementStatus, Supplier<String> applyKey) {
        this.state = state;
        this.builds = builds;
        this.numbers = numbers;
        for (SolidMode mode : SolidMode.values()) {
            Button button = add(new Button(mode.title, null, () -> state.setSolidMode(mode)));
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.SHAPE_SELECT);
            button.active = () -> state.solidMode == mode;
            modes[mode.ordinal()] = button;
        }
        modes[SolidMode.SPHERE.ordinal()].help = "Pick a center, then a block on the surface";
        modes[SolidMode.ELLIPSOID.ordinal()].help = "Pick a center, then a corner of the radii box";
        modes[SolidMode.CYLINDER.ordinal()].help = "Pick a center block, then a radius. The height rises from it";
        modes[SolidMode.CONVEX.ordinal()].help = "Pick four or more points. The shape between them is selected";
        modes[SolidMode.CHUNK.ordinal()].help = "Right-click to select the full-height chunk under the target";
        sliders[0] = add(new NumberSlider(0, SelectionShapes.MAX_RADIUS, () -> value(0), v -> set(0, v), false));
        sliders[1] = add(new NumberSlider(0, SelectionShapes.MAX_RADIUS, () -> value(1), v -> set(1, v), false));
        sliders[2] = add(new NumberSlider(0, SelectionShapes.MAX_RADIUS, () -> value(2), v -> set(2, v), false));
        cylinderHeight = add(
            new NumberSlider(SelectionShapes.MAX_HEIGHT, () -> state.solidHeight, value -> state.solidHeight = value));
        chunks = add(
            new NumberSlider(
                0,
                SelectionShapes.MAX_CHUNK_RADIUS,
                () -> state.chunkRadius,
                value -> state.chunkRadius = value,
                false));
        chunks.help = "Radius in chunks · 0 selects only the targeted chunk";
        cylinderHeight.help = "Blocks upward, including the base";
        for (Slider slider : sliders) slider.help = "Radius in blocks · right-click a second block to set it";
        undoPoint = add(new Button("Undo point", null, () -> state.removeDrawingPoints(false)));
        undoPoint.centerLabel = true;
        undoPoint.enabled = () -> !state.polygon.isEmpty();
        undoPoint.disabledHelp = () -> "Pick a hull point first";
        clearPoints = add(new Button("Clear points", null, () -> state.removeDrawingPoints(true)));
        clearPoints.centerLabel = true;
        clearPoints.enabled = undoPoint.enabled;
        clearPoints.disabledHelp = undoPoint.disabledHelp;
        clearPoints.help = "Discard the hull and keep the selection";
        commit = actions.add(new Button("Select shape", Icon.SHAPE, () -> state.commitSolid(builds.worldHeight())));
        SelectionToolInspector.configureCommit(commit, state, "shape", placementStatus, this::problem, applyKey);
    }

    /** Cylinders use X and Z radii with a separate height range. */
    private int value(int slider) {
        boolean cylinder = state.solidMode == SolidMode.CYLINDER;
        return switch (slider) {
            case 0 -> state.solidX;
            case 1 -> cylinder ? state.solidZ : state.solidY;
            default -> state.solidZ;
        };
    }

    private void set(int slider, int value) {
        boolean cylinder = state.solidMode == SolidMode.CYLINDER;
        switch (slider) {
            case 0 -> state.solidX = value;
            case 1 -> {
                if (cylinder) state.solidZ = value;
                else state.solidY = value;
            }
            default -> state.solidZ = value;
        }
    }

    private String label(int slider) {
        return switch (state.solidMode) {
            case SPHERE -> "Radius";
            case ELLIPSOID -> new String[] { "Radius X", "Radius Y", "Radius Z" }[slider];
            case CYLINDER -> new String[] { "Radius X", "Radius Z", "Height" }[slider];
            default -> "";
        };
    }

    private int sliders() {
        return switch (state.solidMode) {
            case SPHERE -> 1;
            case ELLIPSOID, CYLINDER -> 3;
            case CONVEX, CHUNK -> 0;
        };
    }

    int contentHeight() {
        return 164;
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect action) {
        visible = shown;
        bounds = new Rect(x, y + 30, width, contentHeight() - 30);
        int third = (width - 8) / 3;
        int half = (width - 4) / 2;
        for (int i = 0; i < modes.length; i++) {
            modes[i].bounds = i < 3 ? new Rect(x + i * (third + 4), y + 30, third, 23)
                : new Rect(x + (i - 3) * (half + 4), y + 56, half, 23);
        }
        int count = sliders();
        boolean convex = state.solidMode == SolidMode.CONVEX;
        for (int i = 0; i < sliders.length; i++) {
            sliders[i].visible = i < count;
            sliders[i].bounds = new Rect(x + 60, y + 82 + i * 28, width - 60, 23);
        }
        cylinderHeight.visible = state.solidMode == SolidMode.CYLINDER;
        cylinderHeight.bounds = sliders[2].bounds;
        if (cylinderHeight.visible) sliders[2].visible = false;
        chunks.visible = state.solidMode == SolidMode.CHUNK;
        chunks.bounds = new Rect(x + 60, y + 82, width - 60, 23);
        undoPoint.visible = clearPoints.visible = convex;
        undoPoint.bounds = new Rect(x, y + 110, half, 26);
        clearPoints.bounds = new Rect(x + half + 4, y + 110, width - half - 4, 26);
        commit.visible = active && state.solidMode != SolidMode.CHUNK;
        commit.bounds = action;
        commit.icon = action.width >= 160 ? Icon.SHAPE : null;
    }

    String status(boolean guided) {
        if (state.needsSelection()) return SelectionToolInspector.missingSelection(state);
        if (state.solidMode == SolidMode.CHUNK) {
            int side = 2 * state.chunkRadius + 1;
            return side == 1 ? "Right-click · 1 full-height chunk" : "Right-click · " + side + " × " + side + " chunks";
        }
        String problem = problem();
        if (!problem.isEmpty())
            return guided && state.solidMode != SolidMode.CONVEX && state.solidCenter == null ? "" : problem;
        return SelectionToolInspector.preview(numbers, state.solidBoxes(builds.worldHeight()));
    }

    private String problem() {
        int height = builds.worldHeight();
        if (state.solidMode == SolidMode.CONVEX) {
            int points = state.polygon.size();
            if (points < 4) return "Pick at least 4 hull points";
            if (state.solidTooLarge(height)) return "Use closer points · hull bounds too large";
            if (state.solidBoxes(height)
                .isEmpty())
                return points == SelectionShapes.MAX_HULL_POINTS ? "Undo a point · pick outside the plane"
                    : "Pick a point outside the plane";
        } else {
            if (state.solidCenter == null) return "Right-click the center block";
            if (state.solidTooLarge(height))
                return "Reduce size · " + numbers.format(SelectionShapes.MAX_SOLID) + " block limit";
            if (state.solidBoxes(height)
                .isEmpty()) return "Pick a center within world height";
        }
        return "";
    }

    @Override
    protected void draw(Paint paint, Input input) {
        for (int i = 0; i < sliders.length; i++) {
            if (!sliders[i].visible && !(i == 2 && cylinderHeight.visible)) continue;
            paint.label(label(i), new Rect(bounds.x, sliders[i].bounds.y, 57, 23), Theme.MUTED, Face.SMALL, Align.LEFT);
        }
        if (chunks.visible) {
            paint.label("Radius", new Rect(bounds.x, chunks.bounds.y, 57, 23), Theme.MUTED, Face.SMALL, Align.LEFT);
        }
        if (state.solidMode == SolidMode.CONVEX) {
            paint.label(
                SelectionToolInspector.points(state.polygon.size(), SelectionShapes.MAX_HULL_POINTS),
                new Rect(bounds.x, bounds.y + 52, bounds.width, 25),
                Theme.MUTED,
                Face.MONO,
                Align.LEFT);
        }
    }
}
