package com.worive.forma.client.ui.workspace;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** A quick range beside a stepper. Clicking the value opens a full-width arithmetic editor. */
class NumberSlider extends Slider {

    private TextField exact;
    private Input input;
    private int dragX;
    private boolean stepping;
    private int units = 1;
    private String suffix = "";

    NumberSlider(int max, IntSupplier current, IntConsumer change) {
        this(1, max, current, change, false);
    }

    NumberSlider(int min, int max, IntSupplier current, IntConsumer change, boolean scrollable) {
        super(min, max, current, change, scrollable);
    }

    NumberSlider(int sliderMax, int max, IntSupplier current, IntConsumer change) {
        this(sliderMax, current, change);
        limit = max;
    }

    void rangeTo(int value) {
        maximum(value);
    }

    NumberSlider format(int units, String suffix) {
        this.units = units;
        this.suffix = suffix;
        return this;
    }

    private String display(int value) {
        return units == 1 ? Integer.toString(value) : Double.toString((double) value / units);
    }

    private Integer parsed(String text) {
        return NumberText.value(units == 1 ? text : "(" + text + ")*" + units);
    }

    private boolean valid(String text) {
        Integer value = parsed(text);
        return value != null && value >= min && value <= limit;
    }

    private void edit() {
        if (exact == null) {
            exact = add(
                new TextField(
                    NumberText.edit(0, input.clipboard),
                    "",
                    null,
                    value -> {},
                    () -> exact.visible = false,
                    this::valid));
            exact.result = text -> {
                Integer value = parsed(text);
                return value == null || text.equals(display(value)) ? "" : "= " + display(value);
            };
            exact.enter = () -> {
                if (!valid(exact.value())) return;
                set(parsed(exact.value()));
                input.focus(null);
            };
            exact.shiftStep = 10;
            exact.step = delta -> {
                int base = valid(exact.value()) ? parsed(exact.value()) : current.getAsInt();
                exact.set(display(Math.max(min, Math.min(limit, base + delta))));
            };
        }
        exact.bounds = bounds;
        exact.set(display(current.getAsInt()));
        exact.selectAll();
        exact.visible = true;
        input.focus(exact);
    }

    boolean editing() {
        return visible && exact != null && exact.visible;
    }

    boolean dismissingEdit() {
        return exact != null && input.blurredByPress(exact);
    }

    void layout(Rect area, boolean shown) {
        if (exact != null) exact.bounds = area;
        bounds = area;
        visible = shown;
    }

    private Rect valueBox() {
        int width = units > 1 || limit > 999 ? 96 : 78;
        // A missing track must not leave an invisible drag target beside the stepper.
        if (bounds.width - width < 16) return bounds;
        return new Rect(bounds.right() - width, bounds.y, width, bounds.height);
    }

    @Override
    protected Rect track() {
        return new Rect(bounds.x, bounds.y, valueBox().x - bounds.x - 4, bounds.height);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        this.input = input;
        if (editing()) {
            exact.bounds = bounds;
            return;
        }
        NumberField
            .display(paint, input, this, valueBox(), display(current.getAsInt()) + suffix, enabled.getAsBoolean());
        if (track().width >= 12) super.draw(paint, input);
        else if (input.focusVisible(this)) Theme.focus(paint, bounds);
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0 || !enabled.getAsBoolean()) return false;
        this.input = input;
        stepping = false;
        if (!input.controlClick() && x < valueBox().x) return super.down(input, x, y, button);
        int delta = NumberField.direction(valueBox(), x);
        if (input.controlClick() || delta == 0) {
            edit();
            return false;
        }
        stepping = true;
        dragX = x;
        set(current.getAsInt() + delta);
        return true;
    }

    @Override
    protected void move(Input input, int x, int y) {
        if (!stepping) {
            super.move(input, x, y);
            return;
        }
        int steps = (x - dragX) / 5;
        if (steps != 0) {
            set(current.getAsInt() + steps);
            dragX += steps * 5;
        }
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        if (key == UiKey.ENTER && input != null && enabled.getAsBoolean()) {
            edit();
            return true;
        }
        return super.key(key, character, shift, control);
    }

    @Override
    public String tooltip(int x, int y) {
        String hint = x < valueBox().x ? "Drag to adjust · Ctrl-click to type"
            : NumberField.direction(valueBox(), x) == 0
                ? "Click to type " + display(min) + " to " + display(limit) + " · Arithmetic supported"
                : "Click to step · Drag horizontally to adjust";
        return help.isEmpty() ? hint : help + " · " + hint;
    }
}
