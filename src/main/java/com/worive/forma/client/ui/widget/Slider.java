package com.worive.forma.client.ui.widget;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;

public class Slider extends Widget {

    @FunctionalInterface
    public interface Track {

        void draw(Paint paint, int x, int centerY, int width, int filled, int color);
    }

    protected final int min;
    private int max;
    protected int limit;
    protected final IntSupplier current;
    private final IntConsumer change;
    private final boolean scrollable;
    public BooleanSupplier enabled = () -> true;
    public String help = "";
    public Track rail = Slider::plainTrack;

    protected final void maximum(int value) {
        if (value <= min) throw new IllegalArgumentException("Empty slider range");
        max = limit = value;
    }

    public Slider(int max, IntSupplier current, IntConsumer change) {
        this(1, max, current, change, false);
    }

    public Slider(int min, int max, IntSupplier current, IntConsumer change, boolean scrollable) {
        this.min = min;
        this.max = limit = max;
        this.current = current;
        this.change = change;
        this.scrollable = scrollable;
    }

    protected Rect track() {
        return bounds;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Rect area = track();
        int x = area.x + 6;
        int y = area.y + area.height / 2;
        int width = Math.max(1, area.width - 12);
        int knob = (Math.max(min, Math.min(max, current.getAsInt())) - min) * width / (max - min);
        int color = enabled.getAsBoolean() ? Theme.ACCENT : Theme.DISABLED;
        rail.draw(paint, x, y, width, knob, color);
        paint.roundedFill(
            new Rect(x + knob - 5, y - 5, 10, 10),
            5,
            input.hovered(this, area) && enabled.getAsBoolean() ? Theme.TEXT : color);
        if (input.focusVisible(this)) Theme.focus(paint, bounds);
    }

    public static void plainTrack(Paint paint, int x, int y, int width, int filled, int color) {
        paint.roundedFill(new Rect(x, y - 2, width, 4), 2, Theme.LINE);
        paint.roundedFill(new Rect(x, y - 2, filled, 4), 2, color);
    }

    @Override
    protected boolean focusable() {
        return enabled.getAsBoolean();
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0 || !enabled.getAsBoolean()) return false;
        move(input, x, y);
        return true;
    }

    @Override
    protected void move(Input input, int x, int y) {
        double t = (double) (x - track().x - 6) / Math.max(1, track().width - 12);
        set(min + (int) Math.round(Math.max(0, Math.min(1, t)) * (max - min)));
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        if (!scrollable || !enabled.getAsBoolean()) return false;
        set(current.getAsInt() + steps);
        return true;
    }

    @Override
    protected boolean key(UiKey key, char character, boolean shift, boolean control) {
        switch (key) {
            case LEFT, DOWN -> set(current.getAsInt() - 1);
            case RIGHT, UP -> set(current.getAsInt() + 1);
            case HOME -> set(min);
            case END -> set(limit);
            default -> {
                return false;
            }
        }
        return true;
    }

    protected void set(int size) {
        int next = Math.max(min, Math.min(limit, size));
        if (enabled.getAsBoolean() && next != current.getAsInt()) change.accept(next);
    }

    @Override
    public String tooltip(int x, int y) {
        return help;
    }
}
