package com.worive.forma.client.ui.workspace;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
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
import com.worive.forma.common.api.BuildRequest.ScatterSchematics;
import com.worive.forma.common.api.BuildRequest.Vegetation.Plant;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Scatter;

final class VegetationInspector extends Widget {

    private static final int ROW = Theme.CONTROL_HEIGHT + Theme.GAP;
    private static final int[] PLANT_ROWS = { 3, 3, 2, 2, 3, 2 };
    private final EditorState state;
    private final BuildActions builds;
    private final Button planting;
    private final Button[] plants = new Button[Plant.values().length];
    private final Button schematics;
    private final Slider density;
    private final Button apply;
    private final Button removeFloating;
    private final Slider spacing;
    private final Button[] options = new Button[3];
    private final Button clipboard;
    private final Button pin;
    private final Button addSchematic;
    private final Button[] removeSource = new Button[ScatterSchematics.MAX_SOURCES];
    private final Button reseed;

    VegetationInspector(EditorState state, BuildActions builds, Widget actions, Supplier<String> placement,
        Runnable pickSchematic) {
        this.state = state;
        this.builds = builds;
        planting = add(new Button("Plants", null, () -> state.scatter = false));
        planting.centerLabel = true;
        planting.active = () -> !state.scatter;
        schematics = add(new Button("Scatter", null, () -> {
            if (!state.scatter) state.scatterScanning = true;
            state.scatter = true;
        }));
        schematics.centerLabel = true;
        planting.selectedColor = schematics.selectedColor = ToolStyle.color(Tool.VEGETATION);
        schematics.active = () -> state.scatter;
        schematics.help = "Scatter copies of schematics or the clipboard over the ground";
        density = add(
            new NumberSlider(100, () -> state.vegetationDensity, value -> state.vegetationDensity = value)
                .format(1, "%"));
        density.rail = VegetationInspector::drawDensity;
        density.help = "Chance of trying each ground column";
        for (Plant plant : Plant.values()) {
            Button button = add(new Button(plant.title, null, () -> state.vegetation = plant));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.selectedColor = ToolStyle.color(Tool.VEGETATION);
            button.active = () -> !state.scatter && state.vegetation == plant;
            if (plant == Plant.WOODS) button.help = "Group oak, spruce and birch in patches of varying density";
            if (plant == Plant.MEADOW) button.help = "Grow patches of flowers and tall grass";
            plants[plant.ordinal()] = button;
        }
        removeFloating = add(new Button("Remove floating trees", Icon.ERASE, builds::removeFloatingTrees));
        removeFloating.centerLabel = true;
        removeFloating.enabled = () -> builds.canRemoveFloatingTrees() && placement.get()
            .isEmpty();
        removeFloating.disabledHelp = () -> ToolInspector
            .disabledReason(builds, placement, () -> "Select the floating trees");
        removeFloating.help = "Remove log and leaf clusters in the selection that rest on no ground · One undo step";
        spacing = add(
            new NumberSlider(
                0,
                Scatter.MAX_SPACING,
                () -> state.scatterSpacing,
                value -> state.scatterSpacing = value,
                false));
        spacing.help = "Minimum distance between copy centers in blocks";
        options[0] = option("Turn", "Turn each copy a random quarter turn", () -> state.scatterTurn ^= true);
        options[0].active = () -> state.scatterTurn;
        options[1] = option("Mirror", "Mirror half the copies at random", () -> state.scatterMirror ^= true);
        options[1].active = () -> state.scatterMirror;
        options[2] = option(
            "Foundation",
            "Extend each copy's bottom layer down to the ground",
            () -> state.scatterFoundation ^= true);
        options[2].active = () -> state.scatterFoundation;
        clipboard = option("Clipboard", "Scatter the clipboard too", () -> state.scatterClipboard ^= true);
        clipboard.active = () -> state.scatterClipboard && hasClipboard();
        clipboard.enabled = () -> hasClipboard() && (state.scatterClipboard || roomForSource() && !alreadyAdded());
        clipboard.disabledHelp = this::clipboardProblem;
        pin = add(new Button("Pin clipboard", null, this::pinClipboard));
        pin.centerLabel = true;
        pin.face = Face.SMALL;
        pin.help = "Keep this copy as a source when you copy other blocks";
        pin.enabled = () -> hasClipboard() && !alreadyAdded()
            && state.scatterSources.size() < ScatterSchematics.MAX_SOURCES;
        pin.disabledHelp = this::clipboardProblem;
        addSchematic = add(new Button("Add schematic…", Icon.SEARCH, pickSchematic));
        addSchematic.centerLabel = true;
        addSchematic.enabled = this::roomForSource;
        addSchematic.disabledHelp = () -> "Remove a source first · Limit " + ScatterSchematics.MAX_SOURCES;
        for (int i = 0; i < removeSource.length; i++) {
            int index = i;
            Button remove = add(new Button("", Icon.CLOSE, () -> state.scatterSources.remove(index)));
            remove.quiet = true;
            remove.help = "Stop scattering this source";
            removeSource[i] = remove;
        }
        reseed = add(
            new Button(
                "New layout",
                null,
                () -> state.vegetationSeed = ThreadLocalRandom.current()
                    .nextLong()));
        reseed.centerLabel = true;
        reseed.help = "Preview a different distribution · Scatter keeps its seed after Apply";
        apply = actions.add(new Button("", Icon.VEGETATION, builds::plant));
        apply.label = () -> state.scatter ? "Scatter schematics"
            : "Plant " + state.vegetation.title.toLowerCase(Locale.ROOT);
        apply.disabledHelp = () -> ToolInspector.disabledReason(builds, placement, this::status);
        apply.enabled = () -> builds.canPlant() && placement.get()
            .isEmpty();
        apply.primary = true;
        apply.centerLabel = true;
    }

    private Button option(String label, String help, Runnable toggle) {
        Button button = add(new Button(label, null, toggle));
        button.checkbox = true;
        button.face = Face.SMALL;
        button.help = help;
        return button;
    }

    boolean apply() {
        return apply.press();
    }

    private boolean hasClipboard() {
        return builds.clipboard() != null && !builds.clipboard().cells.isEmpty();
    }

    private boolean alreadyAdded() {
        return state.scatterSources.stream()
            .anyMatch(source -> source.clipboard() == builds.clipboard());
    }

    private String clipboardProblem() {
        if (!hasClipboard()) return "Copy blocks first";
        return alreadyAdded() ? "Already added · Copy different blocks" : "Remove a source first";
    }

    private void pinClipboard() {
        BlockClipboard copy = builds.clipboard();
        String name = "Clipboard · " + copy.span(new BlockPos(0, 0, 0))
            .dimensions() + " · " + copy.cells.size() + (copy.cells.size() == 1 ? " block" : " blocks");
        // The live clipboard comes first in the seeded draw. Pinning must preserve its index.
        state.scatterSources.add(0, new EditorState.ScatterSource(name, copy));
        state.scatterClipboard = false;
    }

    private boolean roomForSource() {
        return builds.scatterSourceCount() < ScatterSchematics.MAX_SOURCES;
    }

    String status() {
        if (state.scatter) {
            if (builds.scatterSourceCount() > ScatterSchematics.MAX_SOURCES)
                return "Remove a source or uncheck Clipboard";
            if (builds.scatterSourceCount() == 0)
                return hasClipboard() ? "Check Clipboard or add a schematic" : "Add a schematic or copy blocks";
            if (state.selection.count() == 0) return "Select air above the ground";
            if (state.scatterTooLarge) return "Selection too large to preview";
            if (state.scatterScanning) return "Calculating preview…";
            if (state.scatterCopies == 0) return "No copies in preview";
            return state.scatterCopies == 1 ? "1 copy in preview" : state.scatterCopies + " copies in preview";
        }
        if (state.selection.count() == 0) return "Select air above grass or dirt";
        return state.vegetation.tree() ? "Whole plant must fit in the selection" : "Needs exposed grass or dirt";
    }

    private static void drawDensity(Paint paint, int x, int y, int width, int filled, int color) {
        int accent = Theme.highContrast ? color : Theme.READY;
        Slider.plainTrack(paint, x, y, width, filled, accent);
        for (int i = 0; i < width; i += Math.max(4, 13 - i * 10 / width)) {
            int ink = i <= filled ? accent : Theme.OUTLINE;
            paint.fill(new Rect(x + i, y - 6, 2, 2), ink);
            if (i > width / 3) paint.fill(new Rect(x + i + 1, y + 4, 2, 2), ink);
        }
    }

    int contentHeight() {
        return (state.scatter ? 7 + state.scatterSources.size() : 3 + PLANT_ROWS.length) * ROW;
    }

    void layout(Rect area, boolean shown, boolean active, Rect action) {
        bounds = area;
        visible = shown;
        apply.visible = active;
        apply.bounds = action;
        planting.bounds = Theme.property(area, area.y, 0, 0, 2);
        schematics.bounds = Theme.property(area, area.y, 0, 1, 2);
        density.bounds = new Rect(area.x + 60, area.y + ROW, area.width - 60, 24);
        boolean scatter = state.scatter;
        int y = area.y + 2 * ROW;
        // Two wide rows keep both mushroom names readable at minimum width.
        int index = 0;
        int top = y;
        for (int columns : PLANT_ROWS) {
            for (int i = 0; i < columns; i++) {
                Button button = plants[index++];
                button.visible = !scatter;
                button.bounds = Theme.property(area, top, 0, i, columns);
            }
            top += ROW;
        }
        removeFloating.visible = !scatter;
        int refreshWidth = Math.min(110, area.width / 3);
        removeFloating.bounds = new Rect(area.x, top, area.width - refreshWidth - Theme.GAP, 25);
        removeFloating.face = Face.SMALL;
        removeFloating.icon = area.width >= 290 ? Icon.ERASE : null;
        spacing.visible = clipboard.visible = pin.visible = addSchematic.visible = scatter;
        spacing.bounds = new Rect(area.x + 102, y, area.width - 102, 24);
        int third = (area.width - 30) / 3;
        for (int i = 0; i < options.length; i++) {
            options[i].visible = scatter;
            options[i].bounds = new Rect(area.x + i * third, y + ROW, i == 2 ? area.width - 2 * third : third, 25);
        }
        clipboard.bounds = Theme.property(area, y + 2 * ROW, 0, 0, 2);
        pin.bounds = Theme.property(area, y + 2 * ROW, 0, 1, 2);
        addSchematic.bounds = new Rect(area.x, y + 3 * ROW, area.width, 25);
        addSchematic.icon = area.width >= 300 ? Icon.SEARCH : null;
        addSchematic.face = Face.SMALL;
        reseed.face = scatter ? Face.BODY : Face.SMALL;
        reseed.bounds = scatter ? new Rect(area.x, y + 4 * ROW, area.width, 25)
            : new Rect(area.right() - refreshWidth, top, refreshWidth, 25);
        for (int i = 0; i < removeSource.length; i++) {
            removeSource[i].visible = scatter && i < state.scatterSources.size();
            removeSource[i].bounds = new Rect(area.right() - 25, y + (5 + i) * ROW, 25, 24);
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.label("Density", new Rect(bounds.x, density.bounds.y, 56, 24), Theme.MUTED, Face.SMALL, Align.LEFT);
        if (state.scatter) {
            paint.label(
                "Spacing (blocks)",
                new Rect(bounds.x, spacing.bounds.y, 100, 24),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            for (int i = 0; i < state.scatterSources.size(); i++) {
                Rect row = removeSource[i].bounds;
                paint.label(
                    state.scatterSources.get(i)
                        .name(),
                    new Rect(bounds.x, row.y, bounds.width - 30, 24),
                    Theme.TEXT,
                    Face.SMALL,
                    Align.LEFT);
            }
        }
    }
}
