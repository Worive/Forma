package com.worive.forma.client.ui.workspace;

import java.util.List;
import java.util.Locale;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Inspection;
import com.worive.forma.client.editor.EditorState.Target;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Measure;

/** Block details and pin measurements for Inspect. */
final class InspectInspector extends Widget {

    private static final int ROW = 20;
    private static final int LABEL = 78;
    private static final int MODES = 29;
    private static final int BLOCK_ROWS = 8;
    private static final int MAX_SEGMENTS = 6;

    private final EditorState state;
    private final NumberSlider clearance;
    private final Button copy, footprint, exclude;
    private final Button removePin;
    private final Button block;
    private final Button measure;

    InspectInspector(EditorState state, TextEdit.Clipboard clipboard, Widget actions) {
        this.state = state;
        copy = actions.add(
            new Button(
                "Copy block ID",
                Icon.COPY,
                () -> {
                    if (clipboard != null && hasPinnedTarget()) clipboard.write(state.inspection.target().registry);
                }));
        copy.centerLabel = true;
        copy.enabled = () -> !state.measuring && clipboard != null && hasPinnedTarget();
        copy.disabledHelp = () -> clipboard == null ? "Clipboard unavailable" : "Pin a block in a loaded chunk";
        copy.help = "Copy the pinned block's registry name";
        clearance = add(new NumberSlider(0, 16, () -> state.serviceClearance, n -> state.serviceClearance = n, false));
        clearance.help = "Service clearance in blocks on all four sides. Zero uses the exact machine bounds.";
        clearance.enabled = this::hasBounds;
        footprint = add(new Button("Select machine bounds", null, () -> state.editMachineSelection(false)));
        footprint.enabled = () -> state.machinePlan() != null;
        footprint.help = "Select expected bounds and clearance, including air. Does not check assembly.";
        footprint.disabledHelp = () -> "Plan outside world bounds";
        exclude = add(new Button("Exclude from selection", null, () -> {
            Cuboid plan = state.machinePlan();
            if (canExclude(plan)) state.editMachineSelection(true);
        }));
        exclude.enabled = () -> canExclude(state.machinePlan());
        exclude.help = "Cut only this selection. Select → Undo selection restores it. Use Mask → Reserve selection for ongoing protection.";
        exclude.disabledHelp = () -> state.machinePlan() == null ? "Plan outside world bounds"
            : "Select part of the plan and some blocks outside it";
        removePin = actions.add(new Button("Remove pin", null, state::removeMeasurePin));
        removePin.centerLabel = true;
        removePin.label = () -> state.measureFocus < 0 ? "Remove pin" : "Remove pin " + (state.measureFocus + 1);
        removePin.enabled = () -> state.measuring && state.measureFocus >= 0;
        removePin.help = "Pick an existing pin to focus it";
        removePin.disabledHelp = () -> "Place a pin first";
        block = add(new Button("Block", null, () -> {
            state.editPin = null;
            state.measuring = false;
        }));
        block.centerLabel = true;
        block.selectedColor = ToolStyle.color(Tool.INSPECT);
        block.help = "Right-click to pin block details";
        block.active = () -> !state.measuring;
        measure = add(new Button("Measure", null, state::startMeasuring));
        measure.centerLabel = true;
        measure.selectedColor = ToolStyle.color(Tool.INSPECT);
        measure.active = () -> state.measuring;
        measure.help = "Right-click to place pins · distances run between block centers";
    }

    private boolean hasBounds() {
        return !state.measuring && hasPinnedTarget() && state.inspection.machineBounds() != null;
    }

    private boolean canExclude(Cuboid plan) {
        if (plan == null) return false;
        long inside = state.selection.countInside(plan);
        return inside > 0 && inside < state.selection.count();
    }

    int contentHeight() {
        if (!state.measuring) return MODES + BLOCK_ROWS * ROW + (hasBounds() ? 2 * ROW + 58 : 0);
        int pins = state.measurePins.size();
        int summary = pins == 0 ? 0 : pins == 1 ? 1 : 5;
        int segments = pins < 3 ? 0 : Math.min(MAX_SEGMENTS + 1, pins - 1);
        return MODES + (summary + segments) * ROW;
    }

    String status(boolean guided) {
        if (!state.measuring) {
            if (state.inspectingSelection()) return "Selection only · No reservation added";
            if (state.editPin != null) return hasPinnedTarget() ? "" : "Pinned chunk is unavailable";
            if (state.inspection == null) return "Aim at a block";
            return guided ? "" : "Right-click to pin this block";
        }
        return switch (state.measurePins.size()) {
            case 0 -> guided ? "" : "Right-click the first block";
            case 1 -> "Pick a second block to measure";
            default -> "";
        };
    }

    void layout(Rect area, boolean shown, boolean active, Rect action) {
        bounds = area;
        visible = shown;
        removePin.bounds = action;
        removePin.visible = active && state.measuring;
        int top = area.y + MODES + BLOCK_ROWS * ROW;
        clearance.layout(new Rect(area.x + LABEL, top, area.width - LABEL, ROW), shown && hasBounds());
        footprint.bounds = new Rect(area.x, top + 2 * ROW, area.width, 25);
        footprint.visible = clearance.visible;
        exclude.bounds = new Rect(area.x, footprint.bounds.y + 29, area.width, 25);
        exclude.visible = footprint.visible;
        copy.bounds = action;
        copy.visible = active && !state.measuring && state.editPin != null;
        int half = (area.width - 3) / 2;
        block.bounds = new Rect(area.x, area.y, half, 25);
        measure.bounds = new Rect(area.x + half + 3, area.y, area.width - half - 3, 25);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (state.measuring) {
            drawMeasure(paint);
            return;
        }
        Inspection info = state.inspection;
        if (info == null || state.editPin != null && !hasPinnedTarget()) {
            if (state.editPin != null) row(paint, 1, "Position", state.editPin.toString(), Face.MONO);
            return;
        }
        Target target = info.target();
        BlockPos at = target.position;
        paint.label(
            target.name,
            new Rect(bounds.x, bounds.y + MODES, bounds.width, ROW),
            Theme.TEXT,
            Face.TITLE,
            Align.LEFT);
        row(paint, 1, "Position", at.toString(), Face.MONO);
        row(paint, 2, "Registry", target.registry, Face.MONO);
        row(paint, 3, "Metadata", Integer.toString(target.metadata), Face.MONO);
        row(paint, 4, "Chunk", (at.x >> 4) + ", " + (at.z >> 4) + " · dim " + info.dimension(), Face.MONO);
        row(paint, 5, "Biome", info.biome(), Face.BODY);
        row(paint, 6, "Light", info.blockLight() + " block · " + info.skyLight() + " sky", Face.MONO);
        row(paint, 7, "Block entity", blockEntityName(info.blockEntity()), Face.BODY);
        if (hasBounds()) {
            row(paint, BLOCK_ROWS, "Clearance", "", Face.MONO);
            Cuboid plan = state.machinePlan();
            row(paint, BLOCK_ROWS + 1, "Planned size", plan == null ? "Outside world" : plan.dimensions(), Face.MONO);
        }
    }

    private void drawMeasure(Paint paint) {
        List<BlockPos> pins = state.measurePins;
        if (!pins.isEmpty()) {
            row(
                paint,
                0,
                "Pin " + (state.measureFocus + 1) + " of " + pins.size(),
                state.focusedPin()
                    .toString(),
                Face.MONO);
        }
        if (pins.size() >= 2) {
            Cuboid box = Measure.bounds(pins);
            row(paint, 1, "Path length", Measure.blocks(Measure.length(pins)) + " blocks", Face.MONO);
            row(paint, 2, "First → last", delta(pins.get(0), pins.get(pins.size() - 1)), Face.MONO);
            row(paint, 3, "Bounds", box.dimensions(), Face.MONO);
            row(paint, 4, "Box volume", String.format(Locale.ROOT, "%,d blocks", box.volume()), Face.MONO);
        }
        if (pins.size() >= 3) {
            int shown = Math.min(pins.size() - 1, MAX_SEGMENTS);
            for (int i = 1; i <= shown; i++) {
                BlockPos a = pins.get(i - 1), b = pins.get(i);
                String distance = Measure.blocks(Measure.distance(a, b)) + " blocks";
                String detail = distance + "  ·  " + delta(a, b);
                row(
                    paint,
                    4 + i,
                    i + " → " + (i + 1),
                    paint.monoWidth(detail) <= bounds.width - LABEL ? detail : distance,
                    Face.MONO);
            }
            if (pins.size() - 1 > MAX_SEGMENTS)
                row(paint, 5 + MAX_SEGMENTS, "", "+" + (pins.size() - 1 - MAX_SEGMENTS) + " more", Face.SMALL);
        }
    }

    private static String delta(BlockPos a, BlockPos b) {
        return "X " + (b.x - a.x) + "  Y " + (b.y - a.y) + "  Z " + (b.z - a.z);
    }

    private boolean hasPinnedTarget() {
        return state.inspection != null && state.inspection.target().position.equals(state.editPin);
    }

    private static String blockEntityName(String name) {
        return name.isEmpty() ? "None" : name.substring(name.lastIndexOf('.') + 1);
    }

    private void row(Paint paint, int index, String label, String value, Face face) {
        int y = bounds.y + MODES + index * ROW;
        paint.label(label, new Rect(bounds.x, y, LABEL, ROW), Theme.MUTED, Face.SMALL, Align.LEFT);
        paint.label(value, new Rect(bounds.x + LABEL, y, bounds.width - LABEL, ROW), Theme.TEXT, face, Align.LEFT);
    }

    @Override
    public String tooltip(int x, int y) {
        if (state.measuring) {
            int top = bounds.y + MODES;
            if (y < top) return "";
            int index = (y - top) / ROW;
            List<BlockPos> pins = state.measurePins;
            if (index == 1) return "Total distance between consecutive block centers";
            if (index == 2 && pins.size() > 1) return delta(pins.get(0), pins.get(pins.size() - 1));
            if (index == 4) return "All cells inside the bounds, including air";
            int end = index - 4;
            if (end > 0 && end <= MAX_SEGMENTS && end < pins.size()) return delta(pins.get(end - 1), pins.get(end));
            return "";
        }
        Inspection info = state.inspection;
        if (info == null || state.editPin != null && !hasPinnedTarget() || x < bounds.x + LABEL || y < bounds.y + MODES)
            return "";
        int index = (y - bounds.y - MODES) / ROW;
        return switch (index) {
            case 2 -> info.target().registry;
            case 7 -> info.blockEntity();
            default -> "";
        };
    }
}
