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
    private final Button face, devices;
    private final Button anyNeighbor;
    private final TextField minY;
    private final TextField maxY;
    private final BlockChips[] chips = new BlockChips[1 + NEIGHBORS.length];
    private final Button clear;

    MaskPanel(EditorState state, TextEdit.Clipboard clipboard, MaterialPalette palette) {
        this.state = state;
        this.mask = state.globalMask;
        useMask = add(
            new Button(
                "",
                null,
                () -> { if (!state.unmasked.remove(state.maskTool())) state.unmasked.add(state.maskTool()); }));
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
        int height = (state.maskTool()
            .masked() ? 32 : 0) + statusHeight() + 5 * 28 + 6 + 6 + 25;
        for (int i = 0; i < chips.length; i++) height += (i == 0 ? 0 : HEADING) + chips[i].contentHeight() + 6;
        return height + (mask.combinesNeighbors() ? 28 : 0);
    }

    void layout(Rect area) {
        bounds = area;
        int x = area.x, w = area.width, y = area.y + statusHeight();
        useMask.visible = state.maskTool()
            .masked();
        useMask.bounds = new Rect(x, y, w, Theme.CONTROL_HEIGHT);
        if (useMask.visible) y += Theme.CONTROL_HEIGHT + Theme.GAP;
        int half = (w - 4) / 2;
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
        y += 90;
        anyNeighbor.visible = mask.combinesNeighbors();
        anyNeighbor.bounds = new Rect(x, y, w, 24);
        if (anyNeighbor.visible) y += 28;
        for (int i = 1; i < chips.length; i++) {
            y += HEADING;
            chips[i].layout(new Rect(x, y, w, chips[i].contentHeight()));
            y += chips[i].contentHeight() + 6;
        }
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
