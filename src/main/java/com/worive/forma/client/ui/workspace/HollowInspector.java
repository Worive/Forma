package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.Hollow;
import com.worive.forma.common.core.Cuboid;

final class HollowInspector extends Widget {

    private final EditorState state;
    private final BuildActions builds;
    private final NumberFormat numbers;
    private final NumberSlider thickness;
    private final Button air;
    private final Button material;
    private final Button hollow;
    private boolean editingThickness;

    HollowInspector(EditorState state, BuildActions builds, Supplier<String> placementStatus, NumberFormat numbers,
        Widget actions) {
        this.state = state;
        this.builds = builds;
        this.numbers = numbers;
        thickness = add(
            new NumberSlider(Hollow.MAX_THICKNESS, () -> state.shellThickness, value -> state.shellThickness = value));
        thickness.help = "Keep this many layers along every exposed face";
        air = interior("Air", true);
        material = interior("Block", false);
        hollow = actions.add(new Button("", Icon.HOLLOW, builds::hollow));
        hollow.label = () -> state.hollowWithAir ? "Clear interior" : "Fill interior";
        hollow.primary = true;
        hollow.centerLabel = true;
        hollow.enabled = () -> !editingThickness && builds.canHollow()
            && placementStatus.get()
                .isEmpty();
        hollow.disabledHelp = () -> {
            String status = builds.status(false);
            return status.isEmpty() ? actionStatus() : status;
        };
    }

    private Button interior(String label, boolean withAir) {
        Button button = add(new Button(label, null, () -> state.hollowWithAir = withAir));
        button.active = () -> state.hollowWithAir == withAir;
        button.selectedColor = ToolStyle.color(Tool.HOLLOW);
        button.centerLabel = true;
        button.face = Face.SMALL;
        return button;
    }

    int contentHeight() {
        return 90;
    }

    boolean apply() {
        return hollow.press();
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect actions) {
        visible = shown;
        bounds = new Rect(x, y, width, contentHeight());
        int left = x + 96;
        int controls = width - 96;
        int half = (controls - 4) / 2;
        thickness.bounds = new Rect(left, y, controls, 26);
        air.bounds = new Rect(left, y + 34, half, 26);
        material.bounds = new Rect(left + half + 4, y + 34, controls - half - 4, 26);
        // Typing into a NumberSlider commits on Enter. Don't apply the previous thickness on blur.
        editingThickness = shown && thickness.editing();
        hollow.bounds = actions;
        hollow.visible = active;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x;
        int y = bounds.y;
        paint.label("Shell (blocks)", new Rect(x, y, 92, 26), Theme.MUTED, Face.BODY, Align.LEFT);
        paint.label("Interior", new Rect(x, y + 34, 92, 26), Theme.MUTED, Face.BODY, Align.LEFT);
        paint.label(
            "Can replace chests and signs",
            new Rect(x, y + 66, bounds.width, 22),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }

    String actionStatus() {
        if (editingThickness) return "Type 1–" + Hollow.MAX_THICKNESS + " blocks and press Enter";
        long selected = state.selection.count();
        if (selected == 0) return "Select a region to hollow";
        long interior = builds.hollowInteriorCount();
        if (interior == 0) return shellProblem();
        if (!state.hollowWithAir && state.material == null) return "Choose an interior block or switch to Air";
        if (interior < 0) return "Interior checked on apply";
        if (state.mask() != null) return numbers.format(interior)
            + (interior == 1 ? " interior block before masking" : " interior blocks before masking");
        return numbers.format(interior) + " interior · " + numbers.format(selected - interior) + " shell blocks";
    }

    private String shellProblem() {
        if (state.selection.outlines()
            .size() != 1)
            return state.shellThickness == 1 ? "No interior · Enlarge the selection"
                : "Thin the shell or enlarge the selection";
        Cuboid box = state.selection.activeBox();
        int max = Math.min(box.max.x - box.min.x, Math.min(box.max.y - box.min.y, box.max.z - box.min.z)) / 2;
        if (max == 0) return "Select at least 3 blocks on each axis";
        return max == 1 ? "Use a 1-block shell to leave an interior"
            : "Reduce shell thickness to " + max + " blocks or less";
    }
}
