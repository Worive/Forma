package com.worive.forma.client.ui.workspace;

import java.util.function.IntSupplier;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

/** The viewport size badge doubles as a numeric editor. Keep corner A or the shape's pin fixed. */
final class ViewportDimensions extends Widget {

    private final EditorState state;
    private final Input input;
    private final IntSupplier height;
    private final TextField[] fields = new TextField[3];
    private Cuboid box;
    private boolean shape;

    ViewportDimensions(EditorState state, Input input, IntSupplier height) {
        this.state = state;
        this.input = input;
        this.height = height;
        visible = false;
        for (int i = 0; i < fields.length; i++) {
            int axis = i;
            TextField field = add(
                NumberText.showResult(
                    new NumberField(
                        NumberText.edit(1, input.clipboard),
                        "",
                        value -> {},
                        () -> commit(axis),
                        value -> valid(axis, value))));
            fields[i] = field;
            field.enter = () -> { if (valid(axis, field.value())) input.focus(null); };
            field.step = amount -> {
                int current = valid(axis, field.value()) ? NumberText.value(field.value()) : size(axis);
                resize(axis, Math.max(minimum(axis), Math.min(maximum(axis), current + amount)));
            };
        }
    }

    private boolean linked(int axis) {
        return shape && axis != 1 && !state.separateShapeXZ;
    }

    private int size(int axis) {
        if (shape) return ShapeInspector.size(state.shape, axis);
        return Math.abs(coordinate(box.cornerB, axis) - coordinate(box.cornerA, axis)) + 1;
    }

    private int minimum(int axis) {
        return shape ? ShapeInspector.minimum(state.shape, axis) : 1;
    }

    private int maximum(int axis) {
        if (shape) return Shape.MAX_SIZE;
        int start = coordinate(box.cornerA, axis);
        boolean reverse = coordinate(box.cornerB, axis) < start;
        if (axis == 1) return reverse ? start + 1 : height.getAsInt() - start;
        return reverse ? start + 30_000_001 : 30_000_000 - start;
    }

    private boolean valid(int axis, String value) {
        return visible && NumberText.inRange(value, minimum(axis), maximum(axis));
    }

    private void commit(int axis) {
        String value = fields[axis].value();
        if (valid(axis, value)) resize(axis, NumberText.value(value));
    }

    private void resize(int axis, int value) {
        if (value != size(axis)) {
            if (shape) {
                if (state.tool != Tool.SHAPE || state.shapePin == null || state.pathMode) return;
                ShapeInspector.resize(state, axis, value);
            } else {
                if (state.tool != Tool.BOX || box != state.selection.activeBox()) return;
                int start = coordinate(box.cornerA, axis);
                BlockPos end = box.cornerB;
                int position = start + (coordinate(end, axis) < start ? 1 - value : value - 1);
                box = new Cuboid(
                    box.cornerA,
                    new BlockPos(
                        axis == 0 ? position : end.x,
                        axis == 1 ? position : end.y,
                        axis == 2 ? position : end.z));
                state.selection.resizeActive(box);
            }
        }
        fields[axis].set(Integer.toString(value));
    }

    private static int coordinate(BlockPos point, int axis) {
        return axis == 0 ? point.x : axis == 1 ? point.y : point.z;
    }

    void layout(int x, int y, int width, boolean show) {
        shape = state.tool == Tool.SHAPE && !state.editingSection() && !state.pathMode && state.shapePin != null;
        box = state.tool == Tool.BOX && state.first == null ? state.selection.activeBox() : null;
        int left = x + 30;
        for (int i = 0; i < fields.length; i++) {
            TextField field = fields[i];
            field.visible = shape ? i == 0 || (i == 1 ? !state.shape.type()
                .isFlat() : !linked(i)) : box != null;
            if (!field.visible) continue;
            left += linked(i) ? 26 : 16;
            field.bounds = new Rect(left, y + 2, 60, 24);
            left += 62;
            String value = Integer.toString(size(i));
            if (!input.focused(field) && !field.value()
                .equals(value)) field.set(value);
            field.help = (shape ? "Shape " : "Selection ") + axisName(i)
                + " · Type a size or drag −/+ to resize\n"
                + (shape ? "Keeps the pin fixed" : "Keeps corner A fixed");
        }
        visible = show && (shape || box != null) && left - x <= width;
        bounds = visible ? new Rect(x, y, left - x, 28) : Rect.EMPTY;
    }

    private String axisName(int axis) {
        return linked(axis) ? "XZ" : "XYZ".substring(axis, axis + 1);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.CHROME, Theme.LINE);
        ToolStyle.icon(state.tool)
            .draw(paint, bounds.x + 5, bounds.y + 4, 20, ToolStyle.color(state.tool));
        for (int i = 0; i < fields.length; i++) {
            if (!fields[i].visible) continue;
            int width = linked(i) ? 26 : 16;
            Rect label = new Rect(fields[i].bounds.x - width, bounds.y, width, bounds.height);
            paint.label(axisName(i), label, Theme.MUTED, Face.SMALL, Align.CENTER);
        }
    }
}
