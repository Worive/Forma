package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.SurfaceMode;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Flood;
import com.worive.forma.common.core.LiquidColumn;

final class BlockOperationInspector extends Widget {

    private final EditorState state;
    private final BuildActions builds;
    private final BlockChips sources;
    private final Button swapMatch;
    private final List<Button> eraseModes = new ArrayList<>();
    private final List<Button> floodModes = new ArrayList<>();
    private final List<Button> surfaceModes = new ArrayList<>();
    private final List<Button> treatments = new ArrayList<>();
    private final List<Button> liquids = new ArrayList<>();
    private final Button removeFlowing;
    private final NumberSlider eraseRadius;
    private final NumberSlider eraseHeight;
    private final NumberSlider floodRadius;
    private final NumberSlider depth;
    private final NumberSlider waterfallLength;
    private final Button match;
    private final Button matchMaterial;
    private final Button apply;

    BlockOperationInspector(EditorState state, BuildActions builds, MaterialPalette palette, Button apply,
        Supplier<String> placementStatus) {
        this.state = state;
        this.builds = builds;
        for (Erase.Mode mode : Erase.Mode.values()) {
            String title = switch (mode) {
                case REGION -> "Region";
                case SINGLE -> "Single";
                case RADIUS -> "Radius";
                case CONNECTED -> "Connected";
                case ABOVE -> "Above";
                case BELOW -> "Below";
                case REPLACE_NEAR -> "Replace";
            };
            Button button = add(new Button(title, null, () -> {
                state.eraseMode = mode;
                state.editPin = null;
            }));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.active = () -> state.eraseMode == mode;
            button.help = switch (mode) {
                case REGION -> "Erase inside every selected region";
                case SINGLE -> "Erase just the pinned block";
                case RADIUS -> "Erase a cylinder centered on the pin";
                case CONNECTED -> "Follow touching faces of the same block variant within the radius";
                case ABOVE -> "Erase a square column starting one block above the pin";
                case BELOW -> "Erase a square column starting one block below the pin";
                case REPLACE_NEAR -> "Replace matching blocks in a cube centered on the pin";
            };
            eraseModes.add(button);
        }
        for (Flood.Mode mode : Flood.Mode.values()) {
            String title = switch (mode) {
                case DOWNWARD -> "Downward";
                case RECURSIVE -> "Recursive";
                case MATCHING -> "Matching";
            };
            Button button = add(new Button(title, null, () -> {
                state.floodMode = mode;
                state.editPin = null;
            }));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.active = () -> state.floodMode == mode;
            button.help = switch (mode) {
                case DOWNWARD -> "Fill adjacent air sideways and down";
                case RECURSIVE -> "Follow connected air back up to the pin's level";
                case MATCHING -> "Replace face-connected blocks of the pinned variant, above and below";
            };
            floodModes.add(button);
        }
        for (SurfaceMode mode : SurfaceMode.values()) {
            String title = switch (mode) {
                case FILL -> "Fill";
                case STILL -> "Still";
                case SNOW -> "Snow";
                case GREEN -> "Grass";
                case EXTINGUISH -> "Fire";
                case NATURALIZE -> "Soil";
                default -> mode.title;
            };
            Button button = add(new Button(title, null, () -> state.surfaceMode = mode));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.active = () -> state.surfaceMode == mode;
            button.help = switch (mode) {
                case FILL -> "Fill air sideways and down from the pinned level";
                case DRAIN -> "Remove connected liquid of the same kind as the pin";
                case STILL -> "Stop water and lava flow in the selection or around the pin";
                case WATERFALL -> "Pour a single column down through air until blocked";
                case SNOW -> "Add snow and freeze exposed water sources";
                case THAW -> "Remove snow layers and melt ice";
                case GREEN -> "Grow grass on dirt with air above";
                case EXTINGUISH -> "Put out fire";
                case NATURALIZE -> "Restore grass, dirt and stone layers on natural ground";
            };
            (mode.terrain == null ? surfaceModes : treatments).add(button);
        }
        for (boolean lava : new boolean[] { false, true }) {
            Button button = add(new Button(lava ? "Lava" : "Water", null, () -> state.surfaceLava = lava));
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.active = () -> state.surfaceLava == lava;
            button.selectedColor = ToolStyle.color(Tool.SURFACE);
            liquids.add(button);
        }
        removeFlowing = add(
            new Button("Remove flowing blocks", null, () -> state.removeFlowing = !state.removeFlowing));
        removeFlowing.checkbox = true;
        removeFlowing.active = () -> state.removeFlowing;
        removeFlowing.help = "Remove non-source water and lava blocks · Keep sources";
        eraseRadius = add(
            new NumberSlider(Erase.MAX_RADIUS, () -> state.eraseRadius, value -> state.eraseRadius = value));
        eraseHeight = add(
            new NumberSlider(Erase.MAX_HEIGHT, () -> state.eraseHeight, value -> state.eraseHeight = value));
        floodRadius = add(
            new NumberSlider(Flood.MAX_RANGE, () -> state.floodRadius, value -> state.floodRadius = value));
        depth = add(new NumberSlider(Flood.MAX_RANGE, () -> state.floodDepth, value -> state.floodDepth = value));
        waterfallLength = add(
            new NumberSlider(
                LiquidColumn.MAX_LENGTH,
                () -> state.waterfallLength,
                value -> state.waterfallLength = value));
        eraseHeight.help = "Layers to erase, excluding the pin's layer";
        floodRadius.help = "Horizontal distance from the pin in blocks";
        waterfallLength.help = "Maximum blocks including the pin · Stops at the first occupied block";
        match = add(new Button("Match exact variant", null, () -> state.eraseMatch = !state.eraseMatch));
        match.checkbox = true;
        match.active = () -> state.eraseMatch;
        match.help = "Restrict erasing to the chosen block and its metadata";
        matchMaterial = add(palette.button());
        swapMatch = add(BlockChips.swapButton(state, builds));
        sources = add(new BlockChips(state.replaceSources, palette, "Choose block to match", () -> {}));
        this.apply = apply;
        apply.label = this::actionLabel;
        apply.centerLabel = true;
        apply.primary = true;
        apply.enabled = () -> builds.canEditTarget() && placementStatus.get()
            .isEmpty();
        apply.disabledHelp = () -> {
            String placement = placementStatus.get();
            if (!placement.isEmpty()) return placement;
            String blocked = builds.status(false);
            return blocked.isEmpty() ? status() : blocked;
        };
    }

    private String actionLabel() {
        if (state.tool == Tool.SURFACE) return switch (state.surfaceMode) {
            case FILL -> state.surfaceLava ? "Fill with lava" : "Fill with water";
            case DRAIN -> "Drain liquid";
            case STILL -> state.removeFlowing ? "Remove flow" : "Make still";
            case WATERFALL -> state.surfaceLava ? "Pour lava" : "Pour water";
            case GREEN -> "Grow grass";
            case EXTINGUISH -> "Extinguish fire";
            case NATURALIZE -> "Naturalize soil";
            default -> state.surfaceMode.title;
        };
        if (state.tool == Tool.FLOOD) return state.floodMode == Flood.Mode.MATCHING ? "Replace connected" : "Fill air";
        return switch (state.eraseMode) {
            case REGION -> state.eraseMatch ? "Erase matches" : "Erase selection";
            case SINGLE -> "Erase block";
            case RADIUS -> "Erase cylinder";
            case CONNECTED -> "Erase connected";
            case ABOVE -> "Erase above";
            case BELOW -> "Erase below";
            case REPLACE_NEAR -> "Replace nearby";
        };
    }

    boolean regionErase() {
        return state.tool == Tool.ERASE && state.eraseMode == Erase.Mode.REGION;
    }

    private boolean radiusErase() {
        return state.eraseMode != Erase.Mode.REGION && state.eraseMode != Erase.Mode.SINGLE;
    }

    private boolean heightErase() {
        return state.eraseMode == Erase.Mode.ABOVE || state.eraseMode == Erase.Mode.BELOW;
    }

    private boolean replaceNear() {
        return state.eraseMode == Erase.Mode.REPLACE_NEAR;
    }

    int contentHeight() {
        if (state.tool == Tool.SURFACE) {
            int height = usesSelection() ? 86 : state.surfaceMode == SurfaceMode.WATERFALL ? 114 : 142;
            return height + (showsLiquidOptions() ? 29 : 0);
        }
        if (state.tool == Tool.FLOOD) return 115;
        if (replaceNear()) return 143 + sources.contentHeight();
        return (regionErase() ? 84 : 113) + (radiusErase() ? 28 : 0)
            + (heightErase() ? 28 : 0)
            + (state.eraseMatch ? 29 : 0);
    }

    String status() {
        if (state.tool == Tool.ERASE) {
            if (regionErase() && state.selection.count() == 0) return "Select a region to erase";
            if (replaceNear()) {
                if (state.replaceSources.isEmpty()) return "Add a block to match";
                if (state.material == null) return builds.fillOutputProblem();
            } else if (state.eraseMatch && state.material == null) return "Choose a variant to erase";
        }
        if (state.tool == Tool.FLOOD && state.material == null) return "Choose a fill material";
        if (!pinned() && !usesSelection() && !regionErase()) {
            if (state.tool == Tool.SURFACE) {
                if (state.surfaceMode == SurfaceMode.WATERFALL) return "Right-click to pin air";
                if (state.surfaceMode == SurfaceMode.FILL) return "Right-click the basin floor";
                if (state.surfaceMode == SurfaceMode.DRAIN) return "Right-click under the liquid";
                return "Select a region or right-click to pin";
            }
            if (state.tool == Tool.FLOOD) return state.floodMode == Flood.Mode.MATCHING ? "Right-click a block to match"
                : "Right-click to pin adjacent air";
            return "Right-click a block to pin it";
        }
        if (state.tool == Tool.SURFACE && !choosesLiquid()) {
            if (state.surfaceMode == SurfaceMode.DRAIN) return "Drain connected water or lava";
            String scope = usesSelection() ? "Selection" : "Around pin";
            return state.surfaceMode == SurfaceMode.STILL ? scope + " · Water and lava" : scope;
        }
        return state.targetPreviewStatus.isEmpty() ? "Preview unavailable" : state.targetPreviewStatus;
    }

    private String target() {
        if (usesSelection()) return "Right-click to pin instead";
        if (pinned()) return "X " + state.editPin.x + "   Y " + state.editPin.y + "   Z " + state.editPin.z;
        if (!state.targetPreviewStatus.isEmpty()) return "Hover · " + state.targetPreviewStatus;
        if (state.tool == Tool.ERASE) return switch (state.eraseMode) {
            case ABOVE, BELOW -> "Square column";
            case REPLACE_NEAR -> "Cube around the pin";
            case CONNECTED -> "Face-connected blocks of one variant";
            case RADIUS -> "Cylinder centered on the pin";
            default -> "Single block";
        };
        if (state.tool == Tool.FLOOD) return switch (state.floodMode) {
            case DOWNWARD -> "Air · sideways and down";
            case RECURSIVE -> "Air · up to the pin's level";
            case MATCHING -> "Connected blocks of the pinned variant";
        };
        return switch (state.surfaceMode) {
            case FILL -> "Air · sideways and down";
            case WATERFALL -> "One column · stops at obstacles";
            case DRAIN -> "Connected water or lava";
            case STILL -> "Water and lava";
            case SNOW -> "Exposed ground and water sources";
            case GREEN -> "Dirt with air above";
            case THAW -> "Snow layers and ice";
            case EXTINGUISH -> "Fire blocks";
            case NATURALIZE -> "Grass, dirt and stone";
        };
    }

    boolean editingText() {
        return visible && (eraseRadius.editing() || eraseHeight.editing()
            || floodRadius.editing()
            || depth.editing()
            || waterfallLength.editing());
    }

    boolean pinned() {
        return state.editPin != null && !regionErase();
    }

    boolean canUseSelection() {
        return state.tool == Tool.SURFACE && state.selection.count() > 0
            && (state.surfaceMode == SurfaceMode.STILL || state.surfaceMode.terrain != null);
    }

    private boolean usesSelection() {
        return state.editPin == null && canUseSelection();
    }

    private boolean bothDirections() {
        return state.tool == Tool.FLOOD ? state.floodMode == Flood.Mode.MATCHING
            : state.surfaceMode != SurfaceMode.FILL;
    }

    private boolean showsLiquidOptions() {
        return choosesLiquid() || state.surfaceMode == SurfaceMode.STILL;
    }

    private boolean choosesLiquid() {
        return state.surfaceMode == SurfaceMode.FILL || state.surfaceMode == SurfaceMode.WATERFALL;
    }

    void layout(Rect area, boolean shown, boolean active, Rect action) {
        bounds = area;
        visible = shown;
        apply.visible = active;
        apply.bounds = action;
        apply.icon = ToolStyle.icon(state.tool);
        boolean erase = state.tool == Tool.ERASE;
        boolean surface = state.tool == Tool.SURFACE;
        layoutModes(eraseModes, erase, area.y, 4);
        layoutModes(floodModes, state.tool == Tool.FLOOD, area.y, floodModes.size());
        layoutModes(surfaceModes, surface, area.y, surfaceModes.size());
        layoutModes(treatments, surface, area.y + 29, treatments.size());
        int y = area.y + (regionErase() ? 59 : 88);
        eraseRadius.layout(slider(y), erase && radiusErase());
        eraseRadius.help = switch (state.eraseMode) {
            case ABOVE, BELOW -> "Blocks from the pin to each side of the square";
            case REPLACE_NEAR -> "Blocks from the pin to each face of the cube";
            default -> "Horizontal radius and reach above and below the pin, in blocks";
        };
        if (eraseRadius.visible) y += 28;
        eraseHeight.layout(slider(y), erase && heightErase());
        if (eraseHeight.visible) y += 28;
        match.visible = erase && !replaceNear();
        match.bounds = new Rect(area.x, y, area.width, 25);
        sources.visible = erase && replaceNear();
        swapMatch.visible = sources.visible;
        swapMatch.bounds = new Rect(area.right() - 54, y, 54, 24);
        if (sources.visible) sources.layout(new Rect(area.x, y + 27, area.width, sources.contentHeight()));
        if (active) apply.help = surface ? "" : "Undo restores replaced block entities";
        boolean waterfall = surface && state.surfaceMode == SurfaceMode.WATERFALL;
        boolean areaRange = state.tool == Tool.FLOOD || surface && !usesSelection() && !waterfall;
        int liquidY = area.y + 86;
        int rangeY = surface ? liquidY + (showsLiquidOptions() ? 29 : 0) : area.y + 59;
        floodRadius.layout(slider(rangeY), areaRange);
        depth.layout(slider(rangeY + 28), areaRange);
        depth.help = bothDirections() ? "Blocks above and below the pin in each direction" : "Blocks below the pin";
        waterfallLength.layout(slider(rangeY), waterfall);
        matchMaterial.visible = erase && state.eraseMatch && !replaceNear();
        matchMaterial.bounds = new Rect(area.x + 63, y + 28, area.width - 63, 26);
        for (int i = 0; i < liquids.size(); i++) {
            Button liquid = liquids.get(i);
            liquid.visible = surface && choosesLiquid();
            int left = (area.width - 63 + 3) * i / liquids.size();
            int right = (area.width - 63 + 3) * (i + 1) / liquids.size();
            liquid.bounds = new Rect(area.x + 63 + left, liquidY, right - left - 3, 26);
        }
        removeFlowing.visible = surface && state.surfaceMode == SurfaceMode.STILL;
        removeFlowing.bounds = new Rect(area.x, liquidY, area.width, 25);
    }

    private Rect slider(int y) {
        return new Rect(bounds.x + 60, y, bounds.width - 60, 23);
    }

    private void layoutModes(List<Button> modes, boolean shown, int y, int columns) {
        for (int i = 0; i < modes.size(); i++) {
            Button button = modes.get(i);
            button.visible = shown;
            if (shown) button.selectedColor = ToolStyle.color(state.tool);
            int row = i / columns;
            int count = Math.min(columns, modes.size() - row * columns);
            // Give Connected and Waterfall room at the minimum inspector width.
            int extra = row == 0 && (modes == eraseModes || modes == surfaceModes) ? 24 : 0;
            int left = (bounds.width + 3 - extra) * (i % columns) / count;
            int right = i % columns == count - 1 ? bounds.width + 3
                : (bounds.width + 3 - extra) * (i % columns + 1) / count;
            button.bounds = new Rect(bounds.x + left, y + row * 29, right - left - 3, 26);
            // Centered buttons reserve six pixels per side. Tight rows need that space for the label.
            boolean tight = bounds.width < 260
                && (modes == treatments || modes == floodModes || modes == eraseModes && row == 0);
            button.centerLabel = !tight;
            button.padding = tight ? 3 : 6;
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (!regionErase()) drawTarget(paint);
        if (sources.visible) paint.label(
            "From · shared with Replace",
            new Rect(bounds.x, sources.bounds.y - 27, bounds.width - 58, 24),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (eraseRadius.visible) drawRange(paint, "Radius", eraseRadius);
        if (eraseHeight.visible) drawRange(paint, "Height", eraseHeight);
        if (floodRadius.visible) drawRange(paint, "Radius", floodRadius);
        if (depth.visible) drawRange(paint, bothDirections() ? "Up/down" : "Depth", depth);
        if (waterfallLength.visible) drawRange(paint, "Length", waterfallLength);
        if (matchMaterial.visible || liquids.get(0).visible) {
            paint.label(
                matchMaterial.visible ? "Match" : "Liquid",
                new Rect(bounds.x, matchMaterial.visible ? matchMaterial.bounds.y : liquids.get(0).bounds.y, 61, 26),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
    }

    private void drawTarget(Paint paint) {
        Rect line = new Rect(bounds.x, bounds.y + (state.tool == Tool.FLOOD ? 29 : 58), bounds.width, 25);
        String target = target();
        paint.label(
            target,
            line,
            pinned() || usesSelection() ? ToolStyle.color(state.tool) : Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (eraseHeight.visible) {
            int side = 2 * state.eraseRadius + 1;
            String footprint = side + " × " + side;
            String detail = footprint + " · skips pin layer";
            int space = line.width - paint.smallWidth(target) - 8;
            if (paint.smallWidth(footprint) <= space) paint.label(
                paint.smallWidth(detail) <= space ? detail : footprint,
                line,
                Theme.MUTED,
                Face.SMALL,
                Align.RIGHT);
        }
    }

    private void drawRange(Paint paint, String label, Widget slider) {
        paint.label(label, new Rect(bounds.x, slider.bounds.y, 57, 23), Theme.MUTED, Face.SMALL, Align.LEFT);
    }
}
