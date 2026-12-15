package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Reuses one set of mirror planes for shapes, paths, and paint. */
final class SymmetryInspector extends Widget {

    static final int HEIGHT = 32;
    private static final String[] AXES = { "X", "Y", "Z" };
    private final EditorState state;
    private final Widget menu = new Widget() {

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            for (int axis = 0; axis < AXES.length; axis++) {
                Widget row = childrenView().get(axis);
                if (paint.width(AXES[axis] + " plane" + coordinate(axis), false) + 60 <= row.bounds.width) {
                    drawMirror(paint, axis, row.bounds.right() - 17, row.bounds.y + 12);
                }
            }
        }
    };
    private final Button open;

    SymmetryInspector(EditorState state, Input input) {
        this.state = state;
        open = add(new Button("Symmetry", null, () -> input.openPopup(menu)));
        open.arrow = true;
        open.label = this::label;
        open.help = "Mirror shapes, paths and paint across selected planes";
        for (int i = 0; i < AXES.length; i++) {
            int axis = i;
            int plane = 1 << i;
            Button toggle = menu.add(new Button("", null, () -> {
                state.symmetry = state.symmetry.toggle(plane);
                state.mirroredShapeTooLarge = state.mirroredStrokeTooLarge = false;
            }));
            toggle.label = () -> AXES[axis] + " plane" + coordinate(axis);
            toggle.checkbox = true;
            toggle.active = () -> state.symmetry.mirrors(plane);
            toggle.enabled = () -> state.symmetry.sums() != null;
            toggle.disabledHelp = () -> "Pick a center before choosing planes";
        }
        menu.add(new Button("Pick block center", null, () -> {
            input.closePopup();
            input.focus(null);
            state.symmetryPicking = true;
        }));
        Button selectionCenter = menu.add(new Button("Use selection center", null, () -> {
            state.centerSymmetry(Cuboid.span(state.selection.outlines()));
            input.closePopup();
        }));
        selectionCenter.enabled = () -> state.selection.count() > 0;
        selectionCenter.disabledHelp = () -> "Select a region first";
    }

    void layout(Rect row, Rect viewport, boolean shown) {
        visible = shown;
        menu.visible = shown;
        bounds = row;
        open.bounds = new Rect(row.x, row.y, row.width, 25);
        int height = 5 * 27 + 6;
        int top = row.bottom() + 4;
        if (top + height > viewport.bottom() - 8) top = row.y - height - 4;
        top = Math.max(viewport.y + 8, top);
        menu.bounds = new Rect(row.x, top, row.width, height);
        int y = top + 3;
        for (Widget child : menu.childrenView()) {
            child.bounds = new Rect(row.x + 4, y, row.width - 8, 24);
            y += 27;
        }
    }

    private void drawMirror(Paint paint, int axis, int x, int y) {
        boolean active = state.symmetry.mirrors(1 << axis);
        int color = active ? Theme.ACCENT : state.symmetry.sums() == null ? Theme.LINE : Theme.OUTLINE;
        int dx = axis == 1 ? 0 : axis == 0 ? 8 : 6;
        int dy = axis == 0 ? 0 : axis == 1 ? 6 : 5;
        for (int d = -8; d <= 8; d += 4) {
            int px = x + (axis == 0 ? 0 : d);
            int py = y - (axis == 1 ? 0 : d);
            paint.fill(new Rect(px, py, 1, 1), Theme.MUTED);
        }
        block(paint, x - dx, y - dy, color);
        block(paint, x + dx, y + dy, active ? Theme.TEXT : color);
    }

    private static void block(Paint paint, int x, int y, int color) {
        paint.fill(new Rect(x - 4, y - 2, 8, 5), color);
        paint.fill(new Rect(x - 2, y - 3, 4, 7), color);
        paint.fill(new Rect(x - 4, y - 1, 2, 4), 0x45000000);
        paint.fill(new Rect(x - 2, y, 2, 4), 0x45000000);
        paint.fill(new Rect(x, y, 2, 4), 0x80000000);
        paint.fill(new Rect(x + 2, y - 1, 2, 4), 0x80000000);
    }

    private String label() {
        if (state.symmetryPicking) return "Right-click to set center";
        StringBuilder planes = new StringBuilder();
        for (int i = 0; i < AXES.length; i++) {
            if (state.symmetry.mirrors(1 << i)) planes.append(AXES[i]);
        }
        return "Symmetry · " + (planes.length() == 0 ? "Off" : planes.toString());
    }

    private String coordinate(int axis) {
        BlockPos sums = state.symmetry.sums();
        if (sums == null) return "";
        int position = 1 + switch (axis) {
            case 0 -> sums.x;
            case 1 -> sums.y;
            default -> sums.z;
        };
        return " at " + (position % 2 == 0 ? Integer.toString(position / 2) : Double.toString(position / 2.0));
    }
}
