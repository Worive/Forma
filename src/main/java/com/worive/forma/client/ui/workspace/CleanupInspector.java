package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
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
import com.worive.forma.common.api.BuildRequest.Cleanup;
import com.worive.forma.common.api.BuildRequest.Cleanup.Kind;

/** Chooses which loaded entities to remove, inside the committed selection or a radius around a pinned block. */
final class CleanupInspector extends Widget {

    private final EditorState state;
    private final Button selection;
    private final Button radiusMode;
    private final Slider radius;
    private final List<Button> kinds = new ArrayList<>();
    private final Button clean;

    CleanupInspector(EditorState state, BuildActions builds, Widget actions, Supplier<String> placement,
        java.util.function.BiConsumer<String, Runnable> review) {
        this.state = state;
        selection = add(new Button("Selection", null, () -> setRadiusMode(false)));
        selection.centerLabel = true;
        selection.face = Face.SMALL;
        selection.active = () -> !state.cleanupRadiusMode;
        radiusMode = add(new Button("Radius", null, () -> setRadiusMode(true)));
        radiusMode.centerLabel = true;
        radiusMode.face = Face.SMALL;
        selection.selectedColor = radiusMode.selectedColor = ToolStyle.color(Tool.CLEANUP);
        radiusMode.active = () -> state.cleanupRadiusMode;
        radiusMode.help = "Right-click to pin the center · Click Radius again to use the camera";
        radius = add(
            new NumberSlider(Cleanup.MAX_RADIUS, () -> state.cleanupRadius, value -> state.cleanupRadius = value));
        radius.help = "Distance from the center in both directions on each axis";
        for (Kind kind : Kind.values()) {
            Button button = add(
                new Button(
                    kind.label,
                    null,
                    () -> { if (!state.cleanupKinds.remove(kind)) state.cleanupKinds.add(kind); }));
            button.checkbox = true;
            button.face = Face.SMALL;
            button.active = () -> state.cleanupKinds.contains(kind);
            button.help = switch (kind) {
                case ITEMS -> "Ordinary item drops. Named items stay in place.";
                case PETS, NAMED, VILLAGERS, GOLEMS -> "Protected unless checked";
                default -> "Remove loaded " + kind.label.toLowerCase(Locale.ROOT);
            };
            kinds.add(button);
        }
        clean = actions
            .add(new Button("Remove entities…", Icon.CLEAR, () -> review.accept(question(), builds::cleanup)));
        clean.primary = true;
        clean.centerLabel = true;
        clean.enabled = () -> builds.canCleanup() && placement.get()
            .isEmpty();
        clean.disabledHelp = () -> ToolInspector.disabledReason(builds, placement, this::status);
        clean.help = "Review removal of the checked types · Players and mounted entities stay";
    }

    private String question() {
        if (!state.cleanupRadiusMode) return "Remove matching loaded entities inside the selection?";
        return "Remove matching loaded entities around the " + (state.editPin == null ? "camera" : "pin")
            + " (±"
            + state.cleanupRadius
            + (state.cleanupRadius == 1 ? " block)?" : " blocks)?");
    }

    private void setRadiusMode(boolean on) {
        state.cleanupRadiusMode = on;
        state.editPin = null;
    }

    int contentHeight() {
        return 59 + (kinds.size() + 1) / 2 * 29;
    }

    String status() {
        if (state.cleanupKinds.isEmpty()) return "Choose an entity type to remove";
        if (state.cleanupRadiusMode) {
            if (state.editPin != null) return "Loaded only · Pin at " + state.editPin;
            if (state.viewer == null) return "Right-click to pin a center";
            return "Loaded near camera · Right-click to pin";
        }
        if (state.selection.count() == 0) return "Select a region or choose Radius";
        int types = state.cleanupKinds.size();
        return types == 1 ? "1 type selected" : types + " types selected";
    }

    boolean apply() {
        return clean.press();
    }

    void layout(Rect area, boolean shown, boolean active, Rect action) {
        bounds = area;
        visible = shown;
        int half = (area.width - 3) / 2;
        selection.bounds = new Rect(area.x, area.y, half, 26);
        radiusMode.bounds = new Rect(area.x + half + 3, area.y, area.width - half - 3, 26);
        int y = area.y + 29;
        radius.visible = state.cleanupRadiusMode;
        radius.bounds = new Rect(area.x + 128, y, area.width - 128, 24);
        y += 30;
        for (int i = 0; i < kinds.size(); i++) {
            int left = i % 2 == 0 ? 0 : half + 3;
            kinds
                .get(i).bounds = new Rect(area.x + left, y + i / 2 * 29, i % 2 == 0 ? half : area.width - half - 3, 25);
        }
        clean.bounds = action;
        clean.visible = active;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.label(
            radius.visible ? "Cube radius (blocks)" : "Loaded entities inside the selection",
            new Rect(bounds.x, radius.bounds.y, radius.visible ? 125 : bounds.width, 24),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }
}
