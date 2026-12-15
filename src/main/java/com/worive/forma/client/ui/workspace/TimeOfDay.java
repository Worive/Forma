package com.worive.forma.client.ui.workspace;

import static com.worive.forma.common.api.WorldProperties.TICKS_PER_DAY;

import java.util.Locale;
import java.util.function.BooleanSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Paint.PixelArt;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.WorldControls;

/** Minecraft's day starts at 06:00. The same scale drives the clock, the sky and the preset marks. */
final class TimeOfDay extends Widget {

    static final int HEIGHT = 70;
    private static final String[] PERIODS = { "Dawn", "Morning", "Noon", "Afternoon", "Dusk", "Night", "Midnight",
        "Night", "Dawn" };
    private static final int INTERVAL = TICKS_PER_DAY / (PERIODS.length - 1);
    private static final PixelArt BAND = new PixelArt("weather/daylight");
    private static final PixelArt[] SKIES = new PixelArt[PERIODS.length];

    static {
        for (int i = 0; i < PERIODS.length; i++) {
            SKIES[i] = new PixelArt("weather/" + PERIODS[i].toLowerCase(Locale.ROOT));
        }
    }

    private final WorldControls actions;
    private final Button clock;
    private final TextField edit;
    private final Timeline timeline;
    private final Button[] labels = new Button[5];
    private int shownMinute = -1;
    private String time;

    TimeOfDay(WorldControls actions, Input input, BooleanSupplier enabled) {
        this.actions = actions;
        clock = add(new Button("", null, () -> openClock(input)));
        clock.label = this::clockText;
        clock.face = Face.MONO;
        clock.centerLabel = true;
        clock.enabled = enabled;
        clock.help = "Edit time as HH:MM or world ticks (0–23999)";
        edit = add(
            new TextField(
                new TextEdit("", 6, s -> s.matches("[0-9:tT]*"), input.clipboard),
                "HH:MM",
                null,
                s -> {},
                this::closeClock,
                s -> parse(s) >= 0));
        edit.visible = false;
        edit.enter = () -> {
            int ticks = parse(edit.value());
            if (ticks < 0 || !enabled.getAsBoolean()) return;
            actions.setTime(ticks);
            input.focus(null);
        };
        timeline = add(new Timeline(actions));
        timeline.enabled = enabled;
        for (int i = 0; i < labels.length; i++) {
            int ticks = i * 2 * INTERVAL % TICKS_PER_DAY;
            Button label = add(new Button(PERIODS[i * 2], null, () -> actions.setTime(ticks)));
            label.quiet = true;
            label.centerLabel = true;
            label.face = Face.SMALL;
            label.enabled = enabled;
            labels[i] = label;
        }
    }

    private void openClock(Input input) {
        edit.set(clockText());
        edit.selectAll();
        edit.visible = true;
        clock.visible = false;
        input.focus(edit);
    }

    private void closeClock() {
        edit.visible = false;
        clock.visible = true;
    }

    private String clockText() {
        int minute = (actions.displayedTime() * 60 / 1000 + 360) % 1440;
        if (shownMinute != minute) {
            shownMinute = minute;
            time = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
        }
        return time;
    }

    static int parse(String value) {
        if (value.matches("[0-9]{1,5}[tT]?")) {
            int ticks = Integer.parseInt(
                value.replace("t", "")
                    .replace("T", ""));
            return ticks < TICKS_PER_DAY ? ticks : -1;
        }
        if (!value.matches("[0-9]{1,2}:[0-5][0-9]")) return -1;
        int colon = value.indexOf(':');
        int hour = Integer.parseInt(value.substring(0, colon));
        if (hour >= 24) return -1;
        int minute = Integer.parseInt(value.substring(colon + 1));
        // Round up to the first tick in the requested minute so the display round-trips.
        return (hour + 18) % 24 * 1000 + (minute * 1000 + 59) / 60;
    }

    private static int period(int ticks) {
        return (ticks + INTERVAL / 2) / INTERVAL;
    }

    static PixelArt sky(int ticks) {
        return SKIES[period(ticks)];
    }

    void layout(Rect area) {
        bounds = area;
        clock.bounds = edit.bounds = new Rect(area.right() - 68, area.y, 68, 24);
        timeline.bounds = new Rect(area.x + 6, area.y + 26, area.width - 12, 22);
        for (int i = 0; i < labels.length; i++) {
            // Omit the repeated dawn label when the inspector is too narrow for both ends.
            labels[i].visible = i < labels.length - 1 || area.width >= 300;
            int width = i == 3 ? 68 : 46;
            int left = timeline.mark(i * 2) - width / 2;
            int minX = i == 0 ? area.x : labels[i - 1].bounds.right();
            int x = Math.max(minX, Math.min(left, area.right() - width));
            labels[i].bounds = new Rect(x, area.y + 48, width, 20);
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Rect row = new Rect(bounds.x, bounds.y, bounds.width - clock.bounds.width - 8, 24);
        paint.label("Time of day", row, Theme.TEXT, Face.TITLE, Align.LEFT);
        paint.label(PERIODS[period(actions.displayedTime())], row, Theme.MUTED, Face.SMALL, Align.RIGHT);
    }

    private static final class Timeline extends Slider {

        Timeline(WorldControls actions) {
            super(0, TICKS_PER_DAY - 1, actions::displayedTime, actions::setTime, true);
        }

        private int mark(int index) {
            return bounds.x + 6 + (bounds.width - 12) * index / (PERIODS.length - 1);
        }

        @Override
        protected void move(Input input, int x, int y) {
            for (int i = 0; i < PERIODS.length - 1; i++) {
                if (Math.abs(x - mark(i)) <= 5) {
                    set(i * INTERVAL);
                    return;
                }
            }
            super.move(input, x, y);
        }

        @Override
        public String tooltip(int x, int y) {
            for (int i = 0; i < PERIODS.length - 1; i++) {
                if (Math.abs(x - mark(i)) <= 5) return PERIODS[i] + " · " + i * INTERVAL + " ticks";
            }
            return "Drag to change time · Scroll to adjust by one tick";
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int y = bounds.y + bounds.height / 2;
            int width = bounds.width - 12;
            Rect band = new Rect(mark(0), y - 3, width, 7);
            paint.image(BAND, band);
            if (!enabled.getAsBoolean()) paint.fill(band, 0xA0212122);
            for (int i = 0; i < PERIODS.length; i++) {
                paint.roundedFill(new Rect(mark(i) - 2, y - 2, 4, 4), 2, i % 2 == 0 ? Theme.TEXT : Theme.PANEL);
            }
            int x = mark(0) + Math.round(current.getAsInt() * (float) width / limit);
            paint.roundedFill(new Rect(x - 6, y - 6, 12, 12), 6, Theme.TEXT);
            paint.roundedFill(new Rect(x - 4, y - 4, 8, 8), 4, Theme.PANEL);
            if (input.focusVisible(this)) Theme.focus(paint, bounds);
        }
    }
}
