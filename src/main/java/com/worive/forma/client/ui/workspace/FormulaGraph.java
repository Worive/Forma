package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;

/** A page of the expression, with the accumulated result flowing down and tests feeding in from the right. */
final class FormulaGraph extends Widget {

    private static final int PAGE = 3;
    private static final int FIRST_ROW = 70;
    private static final int STRIDE = 64;
    private static final int OP_WIDTH = 74;
    private final EditorState state;
    private final Button base;
    private final Button previous;
    private final Button next;
    private int first;
    private FormulaStack stack;

    FormulaGraph(EditorState state, Runnable editBase) {
        this.state = state;
        visible = false;
        base = add(new Button("", null, editBase));
        base.label = () -> "Base · " + stack.base();
        base.help = "Select the base in the expression to edit it";
        previous = add(new Button("", Icon.UP, () -> first -= PAGE));
        previous.label = () -> "Earlier operations · 1–" + first;
        next = add(new Button("", Icon.DOWN, () -> first += PAGE));
        next.label = () -> {
            int start = first + PAGE + 1;
            return start == count() ? "Later operation · " + start : "Later operations · " + start + "–" + count();
        };
        base.face = previous.face = next.face = Face.SMALL;
    }

    void reveal(int index) {
        first = index / PAGE * PAGE;
    }

    void read(FormulaStack stack) {
        this.stack = stack;
        if (first >= count()) reveal(Math.max(0, count() - 1));
    }

    private int count() {
        return stack.steps()
            .size();
    }

    boolean containsStep(int index) {
        return index >= first && index < first + PAGE;
    }

    String inputLabel(int index) {
        String test = stack.steps()
            .get(index)
            .test();
        for (int i = 0; i < index; i++) {
            if (test.equals(
                stack.steps()
                    .get(i)
                    .name()))
                return test + " · from " + (i + 1);
        }
        return test;
    }

    int height() {
        return FIRST_ROW + STRIDE * Math.min(PAGE, count() - first) + 25;
    }

    void layout(int x, int y, int width) {
        bounds = new Rect(x, y, width, height());
        base.visible = first == 0;
        previous.visible = !base.visible;
        previous.bounds = base.bounds = new Rect(x, y + 33, width, 25);
        next.visible = first + PAGE < count();
        next.bounds = new Rect(x, bounds.bottom() - 25, width, 25);
    }

    void layoutStep(int index, Button operation, Button test, Button toggle, Button up, Button down, Button remove) {
        int y = bounds.y + FIRST_ROW + (index - first) * STRIDE;
        operation.bounds = new Rect(bounds.x, y, OP_WIDTH, 25);
        test.bounds = new Rect(operation.bounds.right() + 16, y, bounds.width - OP_WIDTH - 16, 25);
        toggle.bounds = new Rect(bounds.x + 30, y + 28, bounds.width - 114, 25);
        up.bounds = new Rect(bounds.right() - 81, y + 28, 25, 25);
        down.bounds = new Rect(bounds.right() - 53, y + 28, 25, 25);
        remove.bounds = new Rect(bounds.right() - 25, y + 28, 25, 25);
    }

    @Override
    public String tooltip(int x, int y) {
        return y < bounds.y + 22 ? stack.prefix() : "";
    }

    @Override
    protected void draw(Paint paint, Input input) {
        String inputs = "Inputs · x, y, z";
        if (!stack.prefix()
            .isEmpty()) inputs += " · " + stack.prefix();
        terminal(paint, new Rect(bounds.x, bounds.y, bounds.width, 22), inputs, Theme.ACCENT);
        int rail = bounds.x + 14;
        connect(paint, rail, bounds.y + 22, base.bounds.y);
        int bottom = base.bounds.bottom();
        for (int i = first; i < count() && containsStep(i); i++) {
            int y = bounds.y + FIRST_ROW + (i - first) * STRIDE;
            connect(paint, rail, bottom, y);
            int color = stack.steps()
                .get(i)
                .enabled() ? Theme.PREVIEW : Theme.OUTLINE;
            int edge = bounds.x + OP_WIDTH;
            paint.fill(new Rect(edge, y + 11, 16, 2), color);
            paint.triangle(edge + 1, y + 12, edge + 7, y + 8, edge + 7, y + 16, color);
            bottom = y + 25;
        }
        connect(paint, rail, bottom, next.bounds.y);
        if (!next.visible) {
            String result = state.formulaBrush ? "Brush" : "Selection";
            terminal(paint, next.bounds, "Output · " + result + (state.generateHollow ? " · Hollow" : ""), Theme.READY);
        }
    }

    private static void connect(Paint paint, int x, int top, int bottom) {
        paint.fill(new Rect(x - 1, top, 2, bottom - top - 4), Theme.ACCENT);
        paint.triangle(x - 4, bottom - 6, x + 4, bottom - 6, x, bottom, Theme.ACCENT);
    }

    private static void terminal(Paint paint, Rect area, String label, int color) {
        Theme.surface(paint, area, Theme.tint(color), color);
        paint.label(label, new Rect(area.x + 8, area.y, area.width - 16, area.height), color, Face.SMALL, Align.LEFT);
    }
}
