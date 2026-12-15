package com.worive.forma.client.ui.workspace;

import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.LightMode;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.Relight;
import com.worive.forma.common.api.BuildRequest.Relight.Channel;

final class LightingInspector extends Widget {

    private static final int[] BLOCK = { 0xFF484052, 0xFF604456, 0xFF7C4853, 0xFF974F4B, 0xFFAF5841, 0xFFC66539,
        0xFFDB7535, 0xFFEA873A, 0xFFF49A43, 0xFFFFAF50, 0xFFFFC363, 0xFFFFD477, 0xFFFFE08D, 0xFFFFEBA6, 0xFFFFF3C1,
        0xFFFFFADE };
    private static final int[] SKY = { 0xFF373C5D, 0xFF414D78, 0xFF475D96, 0xFF4A6FB0, 0xFF4A7FC4, 0xFF4F8ED7,
        0xFF569DE6, 0xFF63AAF0, 0xFF70B7F8, 0xFF83C5FF, 0xFF96D2FF, 0xFFA9DDFF, 0xFFBDE7FF, 0xFFD1F0FF, 0xFFE2F6FF,
        0xFFF2FBFF };

    private final EditorState state;
    private final Button[] modes = new Button[LightMode.values().length];
    private final Slider level;
    private final Button[] channels = new Button[Channel.values().length];
    private final Button apply;

    LightingInspector(EditorState state, BuildActions builds, Widget actions, Supplier<String> placement,
        java.util.function.BiConsumer<String, Runnable> review) {
        this.state = state;
        for (Channel channel : Channel.values()) {
            Button button = add(new Button(channel.title, null, () -> state.lightChannel = channel));
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.LIGHTING);
            button.active = () -> state.lightChannel == channel;
            button.help = switch (channel) {
                case BOTH -> "Block light and sky light where available";
                case BLOCK -> "Light from torches and other blocks";
                case SKY -> "Only in dimensions with skylight";
            };
            channels[channel.ordinal()] = button;
        }
        for (LightMode mode : LightMode.values()) {
            Button button = add(new Button(mode.title, null, () -> state.lightMode = mode));
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.LIGHTING);
            button.active = () -> state.lightMode == mode;
            button.help = switch (mode) {
                case RECALCULATE -> "Rebuild lighting from the current blocks";
                case CLEAR -> "Write light level 0";
                case SET -> "Write a light level from 0 to 15";
            };
            modes[mode.ordinal()] = button;
        }
        level = add(
            new NumberSlider(0, Relight.MAX_LEVEL, () -> state.lightLevel, value -> state.lightLevel = value, false));
        level.rail = this::drawLevels;
        apply = actions.add(new Button("", Icon.LIGHTING, () -> {
            long count = state.selection.count();
            review.accept(
                action() + " for " + count + (count == 1 ? " selected block?" : " selected blocks?"),
                builds::relight);
        }));
        apply.label = this::action;
        apply.disabledHelp = () -> ToolInspector.disabledReason(builds, placement, this::status);
        apply.enabled = () -> builds.canRelight() && placement.get()
            .isEmpty();
        apply.primary = true;
        apply.centerLabel = true;
    }

    private void drawLevels(Paint paint, int x, int y, int width, int filled, int color) {
        int[] ramp = state.lightChannel == Channel.SKY ? SKY : BLOCK;
        int halfStep = Math.min(5, width / (2 * Relight.MAX_LEVEL));
        for (int i = 0; i <= Relight.MAX_LEVEL; i++) {
            int left = i == 0 ? x - halfStep : x + (2 * i - 1) * width / (2 * Relight.MAX_LEVEL);
            int right = i == Relight.MAX_LEVEL ? x + width + halfStep
                : x + (2 * i + 1) * width / (2 * Relight.MAX_LEVEL);
            paint.fill(new Rect(left, y - 4, Math.max(1, right - left - 1), 8), ramp[i]);
        }
        paint.roundedFill(new Rect(x + filled - 6, y - 6, 12, 12), 6, Theme.WELL);
    }

    boolean apply() {
        return apply.press();
    }

    private String action() {
        String channel = switch (state.lightChannel) {
            case BOTH -> "both channels";
            case BLOCK -> "block light";
            case SKY -> "sky light";
        };
        return switch (state.lightMode) {
            case RECALCULATE -> "Recalculate " + channel;
            case CLEAR -> "Clear " + channel;
            case SET -> "Set " + channel + " to " + state.lightLevel;
        };
    }

    int contentHeight() {
        return state.lightMode == LightMode.SET ? 119 : 90;
    }

    String status() {
        if (state.selection.count() == 0) return "Select a region to relight";
        return "Lighting changes cannot be undone";
    }

    void layout(Rect area, boolean shown, boolean active, Rect action) {
        bounds = area;
        visible = shown;
        apply.visible = active;
        apply.bounds = action;
        Theme.row(modes, area, area.y, 0, true);
        Theme.row(channels, area, area.y + 32, 61, true);
        level.visible = state.lightMode == LightMode.SET;
        level.bounds = new Rect(area.x + 60, area.y + 64, area.width - 60, 23);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.label("Channel", new Rect(bounds.x, bounds.y + 32, 56, 28), Theme.MUTED, Face.SMALL, Align.LEFT);
        if (level.visible) {
            paint.label("Level", new Rect(bounds.x, level.bounds.y, 57, 23), Theme.MUTED, Face.SMALL, Align.LEFT);
        }
        paint.label(
            state.lightMode == LightMode.RECALCULATE ? "Light can spread outside the selection"
                : "Block updates can change this level",
            new Rect(bounds.x, bounds.y + contentHeight() - 24, bounds.width, 22),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }
}
