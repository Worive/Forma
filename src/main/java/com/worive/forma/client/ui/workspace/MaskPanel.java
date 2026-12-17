package com.worive.forma.client.ui.workspace;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.MatchEntry;
import com.worive.forma.client.editor.MaskSettings;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockMask;

/** The Mask sidebar section: which existing blocks the edits of every tool that uses the mask may change. */
final class MaskPanel extends Widget {

    private static final int HEADING = 20;
    private static final int STATUS = 22;
    private static final String[] NEIGHBORS = { "Block above is", "Block below is", "Touching" };

    private final EditorState state;
    private final Button useMask;
    private final MaskSettings mask;
    private final Button only;
    private final Button except;
    private final Button air;
    private final Button solid;
    private final Button surface;
    private final Button sky;
    private final Button face, devices, slope, proximity, radius;
    private final BlockChips nearby;
    private final Button anyNeighbor;
    private final TextField minY;
    private final TextField maxY;
    private final BlockChips[] chips = new BlockChips[1 + NEIGHBORS.length];
    private final Button reserve, showReserved, clearReserved, override;
    private final Button clear;

    MaskPanel(EditorState state, TextEdit.Clipboard clipboard, MaterialPalette palette) {
        this.state = state;
        this.mask = state.globalMask;
        useMask = add(new Button("", null, () -> {
            mask.overrideOnce = false;
            if (!state.unmasked.remove(state.maskTool())) state.unmasked.add(state.maskTool());
        }));
        useMask.label = () -> "Use mask for " + state.maskTool().title;
        useMask.checkbox = true;
        useMask.active = state::usesMask;
        useMask.help = "Limit this tool's edits to blocks the Mask panel allows";
        only = add(new Button("Only", null, () -> mask.except = false));
        only.active = () -> !mask.except;
        only.help = "Change only the listed blocks";
        except = add(new Button("Except", null, () -> mask.except = true));
        except.active = () -> mask.except;
        except.help = "Change every block but the listed ones";
        air = toggle("Air", () -> mask.air = !mask.air, () -> mask.air);
        solid = toggle("Solid", () -> mask.solid = !mask.solid, () -> mask.solid);
        surface = toggle("Surface", () -> mask.surface = !mask.surface, () -> mask.surface);
        surface.help = "Require a face beside air or liquid";
        sky = toggle("Open to sky", () -> mask.sky = !mask.sky, () -> mask.sky);
        sky.help = "Require nothing opaque above";
        face = add(new Button("Any face", null, () -> {
            BlockMask.Face[] choices = BlockMask.Face.values();
            mask.face = choices[(mask.face.ordinal() + 1) % choices.length];
        }));
        face.centerLabel = true;
        face.label = () -> mask.face.label;
        face.active = () -> mask.face != BlockMask.Face.ANY;
        face.help = "Cycle solid surfaces beside air or liquid · Top, Sides or Rim (both). Any face clears this rule.";
        devices = toggle("Skip devices", () -> mask.skipDevices = !mask.skipDevices, () -> mask.skipDevices);
        devices.help = "Skip destination blocks that declare block entities, including chests and GT machines.";
        slope = add(new Button("", null, () -> {
            BlockMask.Slope[] choices = BlockMask.Slope.values();
            mask.slope = choices[(mask.slope.ordinal() + 1) % choices.length];
        }));
        slope.centerLabel = true;
        slope.label = () -> mask.slope == BlockMask.Slope.ANY ? mask.slope.label : "Slope · " + mask.slope.label;
        slope.active = () -> mask.slope != BlockMask.Slope.ANY;
        slope.help = "Ground or the cell above it · Largest step to four sides · Flat, One step or Steep (2+)";
        surface.enabled = () -> mask.face == BlockMask.Face.ANY;
        surface.disabledHelp = () -> "Choose Any face to edit the general Surface rule";
        anyNeighbor = toggle(
            "Match any neighbor rule",
            () -> mask.anyNeighbor = !mask.anyNeighbor,
            () -> mask.anyNeighbor);
        anyNeighbor.help = "Match any one of the rules below · Other filters still apply";
        minY = add(heightField("Min Y", "Lowest editable Y, inclusive", clipboard, value -> mask.minY = value));
        maxY = add(heightField("Max Y", "Highest editable Y, inclusive", clipboard, value -> mask.maxY = value));
        List<List<MatchEntry>> lists = List.of(mask.blocks, mask.above, mask.below, mask.touching);
        for (int i = 0; i < chips.length; i++) {
            chips[i] = add(
                new BlockChips(
                    lists.get(i),
                    palette,
                    i == 0 ? "Match a destination block" : "Match a neighboring block",
                    () -> {}));
        }
        proximity = add(new Button("", null, () -> mask.avoid = !mask.avoid));
        proximity.centerLabel = true;
        proximity.label = () -> mask.avoid ? "Avoid" : "Near";
        proximity.active = () -> !mask.nearby.isEmpty();
        proximity.help = "Avoid protects listed blocks and their surroundings · Near edits only within that distance";
        radius = add(new Button("", null, () -> mask.radius = mask.radius % BlockMask.Proximity.MAX_RADIUS + 1));
        radius.centerLabel = true;
        radius.label = () -> "Radius " + mask.radius;
        radius.help = "Cycle distance in blocks · Includes the destination and all directions";
        nearby = add(new BlockChips(mask.nearby, palette, "Match a block within the radius", () -> {}));
        reserve = add(new Button("Reserve selection", null, () -> mask.reserve(state.selection, true)));
        reserve.centerLabel = true;
        reserve.enabled = () -> mask.reserve(state.selection, false) == null;
        reserve.disabledHelp = () -> mask.reserve(state.selection, false);
        reserve.help = "Keep masked tools out of these boxes, including air, even after changing selection";
        showReserved = add(new Button("", null, () -> mask.inspecting = !mask.inspecting));
        showReserved.label = () -> mask.inspecting ? "Hide" : "Show (" + mask.reservedCount() + ")";
        showReserved.centerLabel = true;
        showReserved.enabled = () -> mask.reservedCount() > 0;
        showReserved.help = "Outline reserved boxes without changing selection · Undo hides them";
        override = add(new Button("Ignore reserves once", null, () -> mask.overrideOnce = !mask.overrideOnce));
        override.checkbox = true;
        override.active = () -> mask.overrideOnce;
        override.help = "Allow the next edit with this tool inside ALL reserved boxes, including empty space";
        clearReserved = add(new Button("Clear reserved", null, mask::clearReserved));
        clearReserved.centerLabel = true;
        clearReserved.enabled = showReserved.enabled;
        clear = add(new Button("Clear mask", null, () -> {
            mask.clear();
            minY.set("");
            maxY.set("");
        }));
        clear.centerLabel = true;
        clear.enabled = mask::active;
    }

    private Button toggle(String label, Runnable toggle, BooleanSupplier enabled) {
        Button button = add(new Button(label, null, toggle));
        button.active = enabled;
        button.checkbox = true;
        return button;
    }

    private static TextField heightField(String hint, String help, TextEdit.Clipboard clipboard,
        Consumer<Integer> set) {
        TextEdit edit = NumberText.edit(0, clipboard);
        edit.set("");
        TextField field = NumberText.showResult(
            new NumberField(
                edit,
                hint,
                value -> {
                    if (value.isBlank() || NumberText.inRange(value, 0, 4095)) set.accept(NumberText.value(value));
                },
                () -> {},
                value -> value.isBlank() || NumberText.inRange(value, 0, 4095)));
        field.step = delta -> {
            Integer base = NumberText.value(field.value());
            int next = Math.max(0, Math.min(4095, (base == null ? 0 : base) + delta));
            field.set(Integer.toString(next));
            set.accept(next);
        };
        field.help = help;
        return field;
    }

    boolean editingText(Input input) {
        return input.focused(minY) || input.focused(maxY);
    }

    private int statusHeight() {
        return state.tool == Tool.FILL && !mask.inverted() ? 0 : STATUS;
    }

    int contentHeight() {
        int height = (offerOverride() ? 28 : 0) + (state.maskTool()
            .masked() ? 32 : 0) + statusHeight() + (mask.reservedCount() == 0 ? 7 : 8) * 28 + 6 + 6 + 25;
        for (int i = 0; i < chips.length; i++) height += (i == 0 ? 0 : HEADING) + chips[i].contentHeight() + 6;
        return height + (mask.combinesNeighbors() ? 28 : 0) + HEADING + 28 + nearby.contentHeight() + 6;
    }

    private boolean offerOverride() {
        return mask.reservedCount() > 0 && state.maskTool()
            .masked() && !state.usesMask();
    }

    void layout(Rect area) {
        bounds = area;
        int x = area.x, w = area.width, y = area.y + statusHeight();
        useMask.visible = state.maskTool()
            .masked();
        useMask.bounds = new Rect(x, y, w, Theme.CONTROL_HEIGHT);
        if (useMask.visible) y += Theme.CONTROL_HEIGHT + Theme.GAP;
        int half = (w - 4) / 2;
        showReserved.visible = clearReserved.visible = mask.reservedCount() > 0;
        reserve.bounds = new Rect(x, y, w, 24);
        showReserved.bounds = new Rect(x, y + 28, half, 24);
        clearReserved.bounds = new Rect(x + half + 4, y + 28, w - half - 4, 24);
        y += showReserved.visible ? 56 : 28;
        override.visible = offerOverride();
        override.bounds = new Rect(x, y, w, 24);
        if (override.visible) y += 28;
        only.bounds = new Rect(x, y, half, 24);
        except.bounds = new Rect(x + half + 4, y, w - half - 4, 24);
        air.bounds = new Rect(x, y + 28, half, 24);
        solid.bounds = new Rect(x + half + 4, y + 28, w - half - 4, 24);
        y += 56;
        chips[0].layout(new Rect(x, y, w, chips[0].contentHeight()));
        y += chips[0].contentHeight() + 6;
        minY.bounds = new Rect(x, y, half, 24);
        maxY.bounds = new Rect(x + half + 4, y, w - half - 4, 24);
        surface.bounds = new Rect(x, y + 28, half, 24);
        sky.bounds = new Rect(x + half + 4, y + 28, w - half - 4, 24);
        face.bounds = new Rect(x, y + 56, half, 24);
        devices.bounds = new Rect(x + half + 4, y + 56, w - half - 4, 24);
        slope.bounds = new Rect(x, y + 84, w, 24);
        y += 4 * 28 + 6;
        anyNeighbor.visible = mask.combinesNeighbors();
        anyNeighbor.bounds = new Rect(x, y, w, 24);
        if (anyNeighbor.visible) y += 28;
        for (int i = 1; i < chips.length; i++) {
            y += HEADING;
            chips[i].layout(new Rect(x, y, w, chips[i].contentHeight()));
            y += chips[i].contentHeight() + 6;
        }
        y += HEADING;
        proximity.bounds = new Rect(x, y, half, 24);
        radius.bounds = new Rect(x + half + 4, y, w - half - 4, 24);
        y += 28;
        nearby.layout(new Rect(x, y, w, nearby.contentHeight()));
        y += nearby.contentHeight() + 6;
        clear.bounds = new Rect(x, y, w, 25);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        boolean inverted = mask.inverted();
        if (statusHeight() > 0) paint.label(
            inverted ? "Min Y exceeds max Y" : "Limits which existing blocks edits change",
            new Rect(bounds.x, bounds.y, bounds.width, STATUS - 4),
            inverted ? Theme.INVALID : Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        paint.label(
            "Nearby blocks",
            new Rect(bounds.x, proximity.bounds.y - HEADING, bounds.width, HEADING - 2),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        for (int i = 1; i < chips.length; i++) {
            paint.label(
                NEIGHBORS[i - 1],
                new Rect(bounds.x, chips[i].bounds.y - HEADING, bounds.width, HEADING - 2),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
    }
}
