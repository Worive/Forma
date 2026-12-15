package com.worive.forma.client.ui.widget;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;

public class TextField extends Widget {

    private final TextEdit edit;
    private final String hint;
    private final Icon icon;
    private final Consumer<String> change;
    private final Runnable commit;
    protected final Predicate<String> valid;
    public IntConsumer step;
    public int shiftStep = 1;
    public Runnable enter;
    public String help = "";
    /** A note drawn at the right edge when the text leaves room, such as what typed arithmetic evaluates to. */
    public Function<String, String> result = value -> "";
    private int offset;
    private Paint measurement;

    public TextField(TextEdit edit, String hint, Icon icon, Consumer<String> change, Runnable commit,
        Predicate<String> valid) {
        this.edit = edit;
        this.hint = hint;
        this.icon = icon;
        this.change = change;
        this.commit = commit;
        this.enter = commit;
        this.valid = valid;
    }

    public String value() {
        return edit.value();
    }

    public void set(String value) {
        edit.set(value);
        offset = 0;
    }

    private int textStart() {
        return bounds.x + (icon == null ? 8 : 29);
    }

    public void selectAll() {
        edit.select(0, false);
        edit.select(value().length(), true);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        measurement = paint;
        boolean focused = input.focused(this);
        String value = value();
        Theme.surface(paint, bounds, Theme.WELL, !valid.test(value) ? Theme.INVALID : Theme.LINE);
        if (icon != null) icon.draw(paint, bounds.x + 7, bounds.y + (bounds.height - 16) / 2, Theme.MUTED);
        int left = textStart();
        int y = bounds.y + (bounds.height - Paint.LABEL_HEIGHT) / 2 - 1;
        int available = Math.max(1, bounds.right() - 5 - left);
        int caret = paint.width(value.substring(0, edit.caret()), false);
        offset = focused ? Math.max(0, Math.min(caret, Math.max(offset, caret - available + 1))) : 0;
        paint.pushClip(new Rect(left, bounds.y + 1, available, bounds.height - 2));
        if (focused && edit.start() != edit.end()) {
            int first = paint.width(value.substring(0, edit.start()), false) - offset;
            int last = paint.width(value.substring(0, edit.end()), false) - offset;
            paint.fill(new Rect(left + first, y + 1, last - first, Paint.LABEL_HEIGHT - 2), Theme.ACTIVE);
        }
        paint.text(
            value.isEmpty() ? hint : value,
            left - offset + (value.isEmpty() && focused ? 3 : 0),
            y,
            value.isEmpty() ? Theme.MUTED : Theme.TEXT,
            false);
        if (focused && System.nanoTime() / 500_000_000L % 2 == 0) {
            paint.fill(new Rect(left + caret - offset, y + 1, 1, Paint.LABEL_HEIGHT - 2), Theme.TEXT);
        }
        paint.popClip();
        String note = result.apply(value);
        int noteWidth = note.isEmpty() ? 0 : paint.width(note, false);
        if (noteWidth > 0 && left - offset + paint.width(value, false) + 6 + noteWidth <= bounds.right() - 6) {
            paint.text(note, bounds.right() - 6 - noteWidth, y, Theme.MUTED, false);
        }
        if (focused && valid.test(value)) Theme.focus(paint, bounds);
    }

    @Override
    protected boolean focusable() {
        return true;
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0) return false;
        point(x, false);
        return true;
    }

    @Override
    protected void move(Input input, int x, int y) {
        point(x, true);
    }

    private void point(int x, boolean extend) {
        String value = value();
        int index = 0;
        if (measurement != null) {
            int previous = 0;
            while (index < value.length()) {
                int next = value.offsetByCodePoints(index, 1);
                int width = measurement.width(value.substring(0, next), false);
                if (x - textStart() + offset < (previous + width) / 2.0) break;
                index = next;
                previous = width;
            }
        }
        edit.select(index, extend);
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        if (key == UiKey.ENTER) {
            enter.run();
            return true;
        }
        if (step != null && (key == UiKey.UP || key == UiKey.DOWN)) {
            step.accept((key == UiKey.UP ? 1 : -1) * (shift ? shiftStep : 1));
            return true;
        }
        String before = value();
        edit.key(key, character, shift, control);
        if (!before.equals(value())) change.accept(value());
        return true;
    }

    @Override
    protected void lostFocus() {
        commit.run();
    }

    @Override
    public String tooltip(int x, int y) {
        return help;
    }
}
