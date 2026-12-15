package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Paint.PixelArt;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.WorldControls;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.api.WorldProperties.Weather;

public final class WorldPropertiesPanel extends Widget {

    private static final PixelArt RAIN = new PixelArt("weather/rain");
    private static final PixelArt STORM = new PixelArt("weather/storm");
    private static final int WEATHER_HEIGHT = 36;
    private static final int COMPACT_WIDTH = 320;
    private static final int HEADER = Paint.LABEL_HEIGHT + Theme.GAP;
    private static final int CHECK_HEIGHT = 22;
    private static final int SECTION_GAP = 16;

    private final WorldControls actions;
    private final TimeOfDay time;
    private final Button[] weather;
    private final Button resumeWeather;
    private final Button freeze;
    private final Button disable;
    private final Button gravity;
    private final Button flow;
    private final Button fire;
    private final Slider randomTicks;
    private final Button applyRandomTicks;
    private Rect scene = Rect.EMPTY;
    private int randomTickDraft = -1;

    WorldPropertiesPanel(WorldControls actions, Input input) {
        this.actions = actions;
        weather = new Button[] { weatherButton("Sunny", "sunny", Weather.CLEAR, Theme.PREVIEW),
            weatherButton("Rain", "showers", Weather.RAIN, Theme.ACCENT),
            weatherButton("Storm", "thunder", Weather.STORM, Theme.WORLD) };
        resumeWeather = add(new Button("Resume weather", null, actions::toggleWeather));
        resumeWeather.centerLabel = true;
        resumeWeather.enabled = actions::ready;
        time = add(new TimeOfDay(actions, input, this::timeEnabled));
        freeze = add(new Button("Freeze time", null, actions::toggleDaylight));
        freeze.checkbox = true;
        freeze.active = () -> actions.properties() != null && actions.properties()
            .frozen();
        freeze.enabled = () -> actions.ready() && !disabled();
        disable = add(new Button("Disable time & weather", null, actions::toggleEnvironment));
        disable.checkbox = true;
        disable.active = this::disabled;
        disable.enabled = actions::ready;
        disable.help = "Freeze the clock and keep the weather clear";
        gravity = add(new Button("Block gravity", null, actions::toggleGravity));
        gravity.checkbox = true;
        gravity.active = () -> actions.properties() != null && !actions.properties()
            .gravityStopped();
        gravity.enabled = actions::ready;
        gravity.help = "Let sand and gravel fall. Off keeps them floating where they are";
        flow = add(new Button("Liquid flow", null, actions::toggleFlow));
        flow.checkbox = true;
        flow.active = () -> actions.properties() != null && !actions.properties()
            .flowStopped();
        flow.enabled = actions::ready;
        flow.help = "Let water and lava spread. Off keeps liquids where they are";
        fire = add(new Button("Fire spread", null, actions::toggleFire));
        fire.checkbox = true;
        fire.enabled = actions::ready;
        fire.active = () -> actions.properties() != null && !actions.properties()
            .fireStopped();
        fire.help = "Use Minecraft's fire tick rule to control whether fire spreads";
        randomTicks = add(
            new NumberSlider(
                0,
                WorldProperties.MAX_RANDOM_TICKS,
                this::shownRandomTicks,
                value -> randomTickDraft = value,
                false));
        randomTicks.enabled = actions::ready;
        randomTicks.rail = (paint, x, y, width, filled, color) -> {
            Slider.plainTrack(paint, x, y, width, filled, color);
            int marker = x + width * WorldProperties.DEFAULT_RANDOM_TICKS / WorldProperties.MAX_RANDOM_TICKS;
            paint.triangle(marker - 3, y - 10, marker + 3, y - 10, marker, y - 6, Theme.MUTED);
        };
        randomTicks.help = "Triangle marks the default of " + WorldProperties.DEFAULT_RANDOM_TICKS;
        applyRandomTicks = add(new Button("Apply", null, () -> actions.setRandomTickSpeed(shownRandomTicks())));
        applyRandomTicks.centerLabel = true;
        applyRandomTicks.enabled = () -> actions.ready() && shownRandomTicks() != actions.properties()
            .randomTickSpeed();
        applyRandomTicks.help = "Attempts per active chunk section · 0 pauses · Default 3";
    }

    private int shownRandomTicks() {
        return randomTickDraft >= 0 ? randomTickDraft
            : actions.properties() != null ? actions.properties()
                .randomTickSpeed() : WorldProperties.DEFAULT_RANDOM_TICKS;
    }

    /** A short note when world physics differs from its defaults. */
    String physicsStatus() {
        WorldProperties properties = actions.properties();
        if (properties == null) return "";
        int frozen = (properties.gravityStopped() ? 1 : 0) + (properties.flowStopped() ? 1 : 0)
            + (properties.fireStopped() ? 1 : 0);
        boolean customSpeed = properties.randomTickSpeed() != WorldProperties.DEFAULT_RANDOM_TICKS;
        if (frozen > 1 || frozen > 0 && customSpeed) return "Physics adjusted";
        if (properties.gravityStopped()) return "Gravity off";
        if (properties.flowStopped()) return "Flow off";
        if (properties.fireStopped()) return "Fire spread off";
        if (properties.randomTickSpeed() == 0) return "Random ticks paused";
        return customSpeed ? "Random ticks " + properties.randomTickSpeed() : "";
    }

    private Button weatherButton(String label, String icon, Weather value, int color) {
        PixelArt art = new PixelArt("weather/" + icon);
        Button button = add(new Button(label, null, () -> actions.setWeather(value)));
        button.image = () -> art;
        button.centerLabel = true;
        button.selectedColor = color;
        button.active = () -> actions.properties() != null && actions.properties()
            .weather() == value;
        button.enabled = () -> actions.ready() && !actions.properties()
            .weatherStopped();
        return button;
    }

    private boolean disabled() {
        return actions.properties() != null && actions.properties()
            .environmentDisabled();
    }

    private boolean timeEnabled() {
        return actions.properties() != null && !disabled()
            && actions.unavailable()
                .isEmpty();
    }

    void resetDraft() {
        randomTickDraft = -1;
    }

    Icon statusIcon() {
        if (actions.properties() == null) return Icon.WEATHER;
        if (disabled()) return Icon.CLOCK;
        return switch (actions.properties()
            .weather()) {
            case CLEAR -> Icon.WEATHER;
            case RAIN -> Icon.RAIN;
            case STORM -> Icon.STORM;
        };
    }

    private int controlsHeight(int width) {
        int errorHeight = actions.propertiesError()
            .isEmpty() ? 0 : HEADER;
        int extra = width < COMPACT_WIDTH ? 2 * CHECK_HEIGHT : 0;
        return WEATHER_HEIGHT + 2 * SECTION_GAP
            + TimeOfDay.HEIGHT
            + 2 * CHECK_HEIGHT
            + HEADER
            + Theme.GAP
            + Theme.CONTROL_HEIGHT
            + extra
            + errorHeight;
    }

    int contentHeight(int width, int available) {
        int controls = controlsHeight(width);
        int expanded = controls + width * 48 / 180 + 2 * Theme.GAP;
        return expanded <= available ? expanded : controls;
    }

    void layout(Rect area) {
        bounds = area;
        int x = area.x;
        int w = area.width;
        int weatherY = area.bottom() - controlsHeight(w);
        scene = new Rect(x, area.y, w, weatherY - area.y - 2 * Theme.GAP);
        resumeWeather.bounds = new Rect(x, weatherY, w, WEATHER_HEIGHT);
        for (int i = 0; i < weather.length; i++) {
            Rect cell = Theme.property(area, weatherY, 0, i, weather.length);
            weather[i].face = w < COMPACT_WIDTH ? Face.SMALL : Face.BODY;
            weather[i].bounds = new Rect(cell.x, cell.y, cell.width, WEATHER_HEIGHT);
        }

        time.layout(new Rect(x, resumeWeather.bounds.bottom() + SECTION_GAP, w, TimeOfDay.HEIGHT));
        int togglesY = time.bounds.bottom();
        boolean compact = w < COMPACT_WIDTH;
        int split = compact ? w : Math.min(w / 2, w - 184);
        freeze.bounds = new Rect(x, togglesY, split, CHECK_HEIGHT);
        disable.bounds = compact ? new Rect(x, freeze.bounds.bottom(), w, CHECK_HEIGHT)
            : new Rect(x + split, togglesY, w - split, CHECK_HEIGHT);

        int physicsY = disable.bounds.bottom() + SECTION_GAP + HEADER;
        int column = w / (compact ? 2 : 3);
        gravity.bounds = new Rect(x, physicsY, column, CHECK_HEIGHT);
        flow.bounds = new Rect(x + column, physicsY, column, CHECK_HEIGHT);
        fire.bounds = compact ? new Rect(x, gravity.bounds.bottom(), w, CHECK_HEIGHT)
            : new Rect(x + column * 2, physicsY, w - column * 2, CHECK_HEIGHT);
        int ticksY = fire.bounds.bottom() + Theme.GAP;
        applyRandomTicks.bounds = new Rect(area.right() - 56, ticksY, 56, Theme.CONTROL_HEIGHT);
        int sliderX = x + (compact ? 88 : 120);
        randomTicks.bounds = new Rect(
            sliderX,
            ticksY,
            applyRandomTicks.bounds.x - Theme.GAP - sliderX,
            Theme.CONTROL_HEIGHT);

        boolean loaded = actions.properties() != null && actions.unavailable()
            .isEmpty();
        for (Widget child : childrenView()) child.visible = loaded;
        boolean stoppedSeparately = loaded && actions.properties()
            .weatherStopped() && !disabled();
        for (Button button : weather) button.visible = loaded && !stoppedSeparately;
        resumeWeather.visible = stoppedSeparately;
    }

    void refresh() {
        actions.refreshProperties();
    }

    @Override
    protected void draw(Paint paint, Input input) {
        String unavailable = actions.unavailable();
        String error = actions.propertiesError();
        if (!unavailable.isEmpty() || actions.properties() == null) {
            paint.fit(
                !unavailable.isEmpty() ? unavailable : error.isEmpty() ? "Reading world properties…" : error,
                new Rect(bounds.x, bounds.y, bounds.width, Paint.LABEL_HEIGHT),
                Theme.MUTED,
                false);
            return;
        }

        int ticks = actions.displayedTime();
        if (scene.height > 0) {
            Weather conditions = actions.properties()
                .weather();
            PixelArt landscape = switch (conditions) {
                case CLEAR -> TimeOfDay.sky(ticks);
                case RAIN -> RAIN;
                case STORM -> STORM;
            };
            paint.image(landscape, scene);
            if (conditions != Weather.CLEAR && ticks > 12_000) {
                double night = Math.sin(Math.PI * (ticks - 12_000) / 12_000);
                paint.fill(scene, (int) (night * 96) << 24 | 0x090D38);
            }
        }
        divider(paint, time.bounds.y);
        int physicsY = gravity.bounds.y - HEADER;
        divider(paint, physicsY);
        paint.label("Physics", header(physicsY), Theme.TEXT, Face.TITLE, Align.LEFT);
        String physics = physicsStatus();
        paint.label(
            physics.isEmpty() ? "Live" : physics,
            header(physicsY),
            physics.isEmpty() ? Theme.MUTED : Theme.ACCENT,
            Face.SMALL,
            Align.RIGHT);
        sliderLabel(paint, bounds.width < COMPACT_WIDTH ? "Random ticks" : "Random tick speed", randomTicks.bounds);
        if (!error.isEmpty()) {
            paint.fit(
                error,
                new Rect(bounds.x, bounds.bottom() - Paint.LABEL_HEIGHT, bounds.width, Paint.LABEL_HEIGHT),
                Theme.INVALID,
                false);
        }
    }

    private Rect header(int y) {
        return new Rect(bounds.x, y, bounds.width, Paint.LABEL_HEIGHT);
    }

    private void divider(Paint paint, int y) {
        paint.fill(new Rect(bounds.x, y - SECTION_GAP / 2, bounds.width, 1), Theme.LINE);
    }

    private void sliderLabel(Paint paint, String label, Rect slider) {
        Rect area = new Rect(bounds.x, slider.y, slider.x - bounds.x - Theme.GAP, slider.height);
        paint.label(label, area, Theme.MUTED, Face.SMALL, Align.LEFT);
    }
}
