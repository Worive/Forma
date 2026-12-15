package com.worive.forma.client.ui.workspace;

import java.util.function.Consumer;
import java.util.function.Predicate;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** The ends step by one or scrub horizontally. Focus gives the whole width to the expression. */
final class NumberField extends TextField {

    private int dragX;
    private boolean stepping;
    private boolean editing;
    private boolean plain;

    NumberField(TextEdit edit, String hint, Consumer<String> change, Runnable commit, Predicate<String> valid) {
        super(edit, hint, null, change, commit, valid);
        shiftStep = 10;
    }

    static int side(Rect area) {
        return Math.min(20, area.width / 4);
    }

    static int direction(Rect area, int x) {
        return x < area.x + side(area) ? -1 : x >= area.right() - side(area) ? 1 : 0;
    }

    static void display(Paint paint, Input input, Widget owner, Rect area, String value, boolean enabled) {
        boolean hover = enabled && input.hovered(owner, area);
        Theme.surface(paint, area, Theme.WELL, hover ? Theme.ACCENT : Theme.LINE);
        int width = side(area);
        int color = enabled ? Theme.MUTED : Theme.DISABLED;
        Rect minus = new Rect(area.x, area.y, width, area.height);
        Rect plus = new Rect(area.right() - width, area.y, width, area.height);
        if (hover) {
            Rect side = input.hovered(owner, minus) ? minus : input.hovered(owner, plus) ? plus : null;
            if (side != null) {
                paint.fill(new Rect(side.x + 1, side.y + 1, side.width - 2, side.height - 2), Theme.ACTIVE);
            }
        }
        paint.label("−", minus, color, Face.BODY, Align.CENTER);
        paint.label("+", plus, color, Face.BODY, Align.CENTER);
        paint.label(
            value,
            new Rect(area.x + width, area.y, area.width - 2 * width, area.height),
            enabled ? Theme.ACCENT : Theme.DISABLED,
            Face.MONO,
            Align.CENTER);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        editing = input.focused(this);
        // Preserve invalid feedback and the full digits of long world coordinates.
        plain = step == null || value().isEmpty()
            || !valid.test(value())
            || paint.monoWidth(value()) > bounds.width - 2 * side(bounds);
        if (editing || plain) super.draw(paint, input);
        else display(paint, input, this, bounds, value(), true);
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0) return false;
        int direction = direction(bounds, x);
        stepping = !editing && !plain && step != null && direction != 0 && !value().isEmpty();
        if (stepping) {
            dragX = x;
            step.accept(direction);
            input.focus(null);
            return true;
        }
        if (editing) return super.down(input, x, y, button);
        editing = true;
        selectAll();
        return false;
    }

    @Override
    protected void lostFocus() {
        editing = false;
        super.lostFocus();
    }

    @Override
    protected void move(Input input, int x, int y) {
        if (!stepping) {
            super.move(input, x, y);
            return;
        }
        int steps = (x - dragX) / 5;
        if (steps != 0) {
            step.accept(steps);
            dragX += steps * 5;
        }
    }

    @Override
    public String tooltip(int x, int y) {
        if (editing && step != null) return (help.isEmpty() ? "" : help + " · ") + "Shift + Up/Down steps by 10";
        if (editing || plain || direction(bounds, x) == 0 || value().isEmpty()) return help;
        return (help.isEmpty() ? "" : help + " · ") + "Click to step · Drag horizontally to adjust";
    }
}
