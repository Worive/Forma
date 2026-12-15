package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.Theme;

/** Clockwise, with a full turn at twelve o'clock. Only pointer input snaps. */
final class SweepDial extends Slider {

    SweepDial(EditorState state) {
        super(360, () -> state.revolveDegrees, degrees -> state.revolveDegrees = degrees);
        help = "Drag to set the sweep. Snaps to quarter turns. Use the slider or arrows for fine adjustments.";
    }

    @Override
    protected void move(Input input, int x, int y) {
        int dx = x - (bounds.x + bounds.width / 2);
        int dy = y - (bounds.y + bounds.height / 2);
        if (Math.hypot(dx, dy) < 3) return;
        int degrees = (int) Math.round(Math.toDegrees(Math.atan2(dx, -dy)));
        int quarter = (int) Math.round(degrees / 90.0) * 90;
        if (Math.abs(degrees - quarter) <= 6) degrees = quarter;
        set(degrees > 0 ? degrees : degrees + 360);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        int x = bounds.x + bounds.width / 2, y = bounds.y + bounds.height / 2;
        paint.roundedFill(bounds, 12, input.hovered(this) ? Theme.MUTED : Theme.LINE);
        paint.roundedFill(new Rect(x - 11, y - 11, 23, 23), 11, Theme.WELL);
        for (int sign = -1; sign <= 1; sign += 2) {
            paint.fill(new Rect(x + sign * 10 - 1, y, 3, 1), Theme.MUTED);
            paint.fill(new Rect(x, y + sign * 10 - 1, 1, 3), Theme.MUTED);
        }
        double angle = Math.toRadians(current.getAsInt());
        int tipX = x + (int) Math.round(8 * Math.sin(angle));
        int tipY = y - (int) Math.round(8 * Math.cos(angle));
        paint.line(x, y, tipX, tipY, Theme.ACCENT);
        paint.roundedFill(new Rect(tipX - 2, tipY - 2, 5, 5), 2, Theme.ACCENT);
        paint.fill(new Rect(x - 1, y - 1, 3, 3), Theme.TEXT);
        if (input.focusVisible(this)) Theme.focus(paint, bounds);
    }
}
