package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.IntBinaryOperator;
import java.util.function.Supplier;

import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;

/** Bind existing children once. Only layout publishes geometry to the widgets and the next paint. */
final class InspectorForm {

    private final List<Row> rows = new ArrayList<>();

    Row row(String label, Widget control) {
        return add(26, 34, control).label(() -> label, 96, 92, Face.BODY);
    }

    Row choice(String label, Button... buttons) {
        return add(26, 32, buttons).label(() -> label, 96, 92, Face.BODY);
    }

    Row note(String text) {
        return add(22, 24).label(() -> text, 0, 0, Face.SMALL);
    }

    Row slider(Supplier<String> label, int inset, NumberSlider control) {
        return add(25, 30, control).label(label, inset, 60, Face.SMALL);
    }

    Row options(Button... buttons) {
        return add(Theme.CONTROL_HEIGHT, 30, buttons);
    }

    Row options(String label, int inset, Button... buttons) {
        Row row = options(buttons).label(() -> label, inset, inset, Face.SMALL);
        row.labelHeight = 25;
        return row;
    }

    Row button(Button button) {
        return add(25, 30, button);
    }

    /** The column count for a line can depend on width and the first item on that line. */
    Row grid(Button[] buttons, IntBinaryOperator columns) {
        Row row = add(22, 25, buttons);
        row.columns = columns;
        return row;
    }

    private Row add(int height, int advance, Widget... controls) {
        Row row = new Row(height, advance, controls);
        rows.add(row);
        return row;
    }

    int height(int width) {
        return arrange(0, 0, width, false, true);
    }

    int layout(int x, int y, int width, boolean shown) {
        return arrange(x, y, width, true, shown);
    }

    private int arrange(int x, int y, int width, boolean layout, boolean shown) {
        int top = y;
        for (Row row : rows) {
            boolean included = row.condition.getAsBoolean();
            if (layout) {
                row.caption = null;
                for (Widget control : row.controls) control.visible = shown && included;
            }
            if (!included) continue;
            boolean place = layout && shown;
            if (place && row.label != null) {
                row.caption = row.label.get();
                int labelWidth = row.controls.length == 0 ? width : row.labelWidth;
                row.area = new Rect(x, y, labelWidth, row.labelHeight);
            }
            if (row.columns == null) {
                if (place) row.place(x, y, width, 0, row.controls.length, Theme.GAP);
            } else {
                for (int first = 0; first < row.controls.length;) {
                    int columns = Math.max(1, row.columns.applyAsInt(width, first));
                    int count = Math.min(row.controls.length - first, columns);
                    if (first > 0) y += row.height + 2;
                    if (place) row.place(x, y, width, first, count, 3);
                    first += count;
                }
            }
            y += row.advance;
        }
        return y - top;
    }

    boolean editing() {
        for (Row row : rows) {
            for (Widget control : row.controls) {
                if (control instanceof NumberSlider slider && slider.editing()) return true;
            }
        }
        return false;
    }

    void draw(Paint paint) {
        for (Row row : rows) {
            if (row.caption == null) continue;
            paint.label(row.caption, row.area, Theme.MUTED, row.face, Align.LEFT);
            if (row.decoration != null) row.decoration.accept(paint, row.area);
        }
    }

    static final class Row {

        private final Widget[] controls;
        private final int height;
        private int advance;
        private BooleanSupplier condition = () -> true;
        private IntBinaryOperator columns;
        private int inset, labelWidth, labelHeight;
        private Face face;
        private Supplier<String> label;
        private BiConsumer<Paint, Rect> decoration;
        private String caption;
        private Rect area;

        private Row(int height, int advance, Widget[] controls) {
            this.height = labelHeight = height;
            this.advance = advance;
            this.controls = controls;
        }

        private Row label(Supplier<String> text, int inset, int width, Face face) {
            label = text;
            this.inset = inset;
            labelWidth = width;
            this.face = face;
            return this;
        }

        Row gapAfter(int gap) {
            advance = height + gap;
            return this;
        }

        Row when(BooleanSupplier condition) {
            this.condition = condition;
            return this;
        }

        Row decorate(BiConsumer<Paint, Rect> decoration) {
            this.decoration = decoration;
            return this;
        }

        private void place(int x, int y, int width, int first, int count, int gap) {
            for (int i = 0; i < count; i++) {
                Rect box = Theme.cell(x + inset, y, width - inset, height, gap, i, count);
                Widget control = controls[first + i];
                if (control instanceof NumberSlider slider) slider.layout(box, true);
                else control.bounds = box;
            }
        }
    }
}
