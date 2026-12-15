package com.worive.forma.client.ui.workspace;

import java.util.function.BiPredicate;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.BuildActions.Modifier;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Selection.Arrange;
import com.worive.forma.common.core.SelectionShapes;

final class SelectionModifierMenu extends Widget {

    private static final String[] FACES = { "All faces", "East", "West", "Up", "Down", "South", "North" };
    private static final BlockPos[] DIRECTIONS = { null, new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0),
        new BlockPos(0, 1, 0), new BlockPos(0, -1, 0), new BlockPos(0, 0, 1), new BlockPos(0, 0, -1) };
    private static final int MAX_AMOUNT = 1024;
    private int axis;
    private final Button axisButton;
    private final Button[] arrange = new Button[Arrange.values().length];

    private final Button inset, bevel;

    int height() {
        return builds.multipleParts() || builds.singleBox() ? 271 : 241;
    }

    private final BuildActions builds;
    private final Input input;
    private final Button[] modes = new Button[Modifier.values().length];
    private final Button[] faces = new Button[FACES.length];
    private final TextField amount;
    private final Button apply;
    private final Button align;
    private final Button height;
    private final Button keepMasked;
    private Modifier mode = Modifier.EXPAND;
    private int face;

    SelectionModifierMenu(BuildActions builds, Input input, TextEdit.Clipboard clipboard,
        BiPredicate<BlockMask, BlockPos> maskAllows) {
        this.builds = builds;
        this.input = input;
        axisButton = add(new Button("", null, () -> axis = (axis + 1) % 3));
        axisButton.label = () -> "Axis " + "XYZ".charAt(axis);
        axisButton.centerLabel = true;
        axisButton.help = "Cycle alignment axis · moves selection outlines only";
        String[] labels = { "Min", "Center", "Max", "Space" };
        String[] hints = { "Align low faces", "Align centers", "Align high faces", "Even gaps between parts" };
        for (Arrange operation : Arrange.values()) {
            int index = operation.ordinal();
            Button button = arrange[index] = add(new Button(labels[index], null, () -> {
                builds.arrangeParts(axis, operation);
                input.closePopup();
            }));
            button.centerLabel = true;
            button.help = hints[index] + " · keeps blocks in place";
            if (operation == Arrange.SPACE) {
                button.enabled = () -> builds.canSpaceParts(axis);
                button.disabledHelp = () -> "Select at least three parts with room between them on this axis";
            }
        }
        for (Modifier modifier : Modifier.values()) {
            Button button = add(new Button(modifier.title, null, () -> {
                mode = modifier;
                if (mode == Modifier.SHIFT && face == 0) face = 1;
            }));
            button.active = () -> mode == modifier;
            button.centerLabel = true;
            modes[modifier.ordinal()] = button;
        }
        for (int i = 0; i < faces.length; i++) {
            int direction = i;
            Button button = add(new Button(FACES[i], null, () -> face = direction));
            button.active = () -> face == direction;
            button.enabled = () -> direction != 0 || mode != Modifier.SHIFT;
            button.centerLabel = true;
            faces[i] = button;
        }
        faces[0].help = "Move every face: Expand is //outset, Contract is //inset";
        amount = add(
            NumberText
                .showResult(new NumberField(NumberText.edit(1, clipboard), "", value -> {}, () -> {}, this::valid)));
        amount.step = delta -> {
            int base = valid(amount.value()) ? NumberText.value(amount.value()) : 1;
            amount.set(Integer.toString(Math.max(1, Math.min(MAX_AMOUNT, base + delta))));
        };
        amount.help = "Distance in blocks · 1–" + MAX_AMOUNT;
        amount.enter = this::apply;
        apply = add(new Button("", null, this::apply));
        apply.label = () -> mode.title;
        apply.primary = true;
        apply.centerLabel = true;
        apply.enabled = () -> builds.canModifySelection() && valid(amount.value());
        align = add(new Button("Align to chunks", null, () -> {
            builds.alignSelectionToChunks();
            input.closePopup();
        }));
        height = add(new Button("Full world height", null, () -> {
            builds.selectFullHeight();
            input.closePopup();
        }));
        align.enabled = height.enabled = builds::canModifySelection;
        keepMasked = add(new Button("Keep masked", null, () -> {
            builds.keepMasked(maskAllows);
            input.closePopup();
        }));
        inset = detail("Inset face", false, "Select a face inside a border of the given width");
        bevel = detail("Bevel", true, "Taper the box toward this face, one block per layer");
        keepMasked.enabled = builds::canKeepMasked;
        keepMasked.help = "Keep only the selected blocks the mask accepts · up to "
            + String.format("%,d", SelectionShapes.MAX_MASKED)
            + " blocks";
    }

    private Button detail(String label, boolean taper, String hint) {
        Button button = add(
            new Button(
                label,
                null,
                () -> {
                    if (builds.detailFace(DIRECTIONS[face], NumberText.value(amount.value()), taper))
                        input.closePopup();
                }));
        button.enabled = () -> face != 0 && valid(amount.value())
            && builds.canDetailFace(DIRECTIONS[face], NumberText.value(amount.value()), taper);
        button.disabledHelp = () -> face == 0 ? "Choose one face above" : "Reduce the distance or enlarge the box";
        button.help = hint + " · selection only";
        return button;
    }

    private boolean valid(String text) {
        return NumberText.inRange(text, 1, MAX_AMOUNT);
    }

    private void apply() {
        if (!apply.enabled.getAsBoolean()) return;
        builds.modifySelection(mode, NumberText.value(amount.value()), DIRECTIONS[face]);
        input.closePopup();
    }

    boolean editingText() {
        return input.focused(amount);
    }

    void layout(Rect area) {
        bounds = area;
        int x = area.x + 12, y = area.y + 38, width = area.width - 24;
        int third = (width - 8) / 3;
        for (int i = 0; i < modes.length; i++) modes[i].bounds = new Rect(x + i * (third + 4), y, third, 24);
        int quarter = (width - 12) / 4;
        for (int i = 0; i < faces.length; i++) {
            faces[i].bounds = new Rect(x + i % 4 * (quarter + 4), y + 32 + i / 4 * 28, quarter, 24);
        }
        int half = (width - 4) / 2;
        amount.bounds = new Rect(x + 54, y + 96, half - 54, 25);
        apply.bounds = new Rect(x + half + 4, y + 96, width - half - 4, 25);
        align.bounds = new Rect(x, y + 137, half, 25);
        height.bounds = new Rect(x + half + 4, y + 137, width - half - 4, 25);
        keepMasked.bounds = new Rect(x, y + 166, width, 25);
        inset.visible = bevel.visible = builds.singleBox();
        inset.bounds = new Rect(x, y + 196, half, 25);
        bevel.bounds = new Rect(x + half + 4, y + 196, half, 25);
        axisButton.visible = builds.multipleParts();
        axisButton.bounds = new Rect(x, y + 196, 56, 25);
        int step = (width - 56) / 4;
        for (int i = 0; i < arrange.length; i++) {
            arrange[i].visible = axisButton.visible;
            arrange[i].bounds = new Rect(x + 60 + i * step, y + 196, step - 4, 25);
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        paint.text("Modify selection", bounds.x + 12, bounds.y + 12, Theme.TEXT, true);
        paint.label(
            "Blocks",
            new Rect(bounds.x + 12, amount.bounds.y, 52, 25),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
