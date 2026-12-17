package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Drag;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

final class OutputPatternInspector extends Widget {

    private static final int ROW_HEIGHT = 28;
    private static final int CONTROLS_WIDTH = 146;
    private static final int WEIGHT_WIDTH = 72;
    private static final int SHARE_WIDTH = 45;
    private static final int LABEL_WIDTH = 62;
    private static final int MODE_COLUMNS = 3;
    private static final int MODE_ROWS = (PatternMode.values().length + MODE_COLUMNS - 1) / MODE_COLUMNS;
    private static final int CONTROL_ROW = 29;
    private static final int LEFT_PICKER = 34;
    private static final int LEFT_RECENTS = 30;
    private static final int SWATCH_INSET = 74;
    private static final int SWATCH_HEIGHT = 52;

    private final EditorState state;
    private final Input input;
    private final TextEdit.Clipboard clipboard;
    private final MaterialPalette palette;
    private final Button singleMode;
    private final Button mixMode;
    private final Button pairMode;
    private final Button single;
    private final Recent[] recent = new Recent[6];
    private final Button addBlock;
    private final Button[] patternModes = new Button[PatternMode.values().length];
    private final Slider clusterScale;
    private final Slider strength;
    private final Button[] gradientPins = new Button[2];
    private final Button[] gradientShapes = new Button[2];
    private final Slider dither;
    private final Button swatchAction;
    private Drag rowDrag;
    private MixEntry draggedEntry;
    private int patternTop;
    private int controlsTop;
    private Rect swatch = new Rect(0, 0, 0, 0);
    private final List<Row> rows = new ArrayList<>();
    private final NumberFormat shares = NumberFormat.getPercentInstance();
    private long totalWeight;

    OutputPatternInspector(EditorState state, Input input, TextEdit.Clipboard clipboard, MaterialPalette palette) {
        this.state = state;
        this.input = input;
        this.clipboard = clipboard;
        this.palette = palette;
        palette.selectionGradient = materials -> {
            state.fillMix.clear();
            for (Material material : materials) state.fillMix.add(new MixEntry(material));
            state.fillMixStarted = state.weightedFill = true;
            state.replacePaired = state.gradientSpherical = state.original = false;
            state.gradientPicking = state.gradientDither = 0;
            state.gradientFrom = state.gradientTo = null;
            choosePattern(PatternMode.GRADIENT);
        };
        shares.setMaximumFractionDigits(1);
        singleMode = add(new Button("Single", null, () -> {
            state.weightedFill = false;
            state.replacePaired = false;
            state.gradientPicking = 0;
        }));
        singleMode.active = () -> !state.weightedFill;
        singleMode.centerLabel = true;
        mixMode = add(new Button("Weighted", null, () -> {
            state.replacePaired = false;
            if (!state.fillMixStarted && rows.isEmpty() && state.material != null) addMaterial(state.material);
            state.fillMixStarted = true;
            state.weightedFill = true;
        }));
        mixMode.active = () -> state.weightedFill && !state.pairOutputs();
        mixMode.centerLabel = true;
        pairMode = add(new Button("Pairs", null, () -> {
            state.replacePaired = true;
            state.weightedFill = true;
            state.fillMixStarted = true;
            state.gradientPicking = 0;
        }));
        pairMode.active = state::pairOutputs;
        pairMode.centerLabel = true;
        pairMode.help = "Replace each exact source with its output row · Drag outputs to reorder";
        single = add(palette.button());
        for (int i = 0; i < recent.length; i++) recent[i] = add(new Recent(i));
        for (MixEntry entry : state.fillMix) rows.add(add(new Row(entry)));
        addBlock = add(
            MaterialPalette.accepting(
                new Button("Add block", null, this::browseBlocks),
                material -> available(state, material, null),
                this::addMaterial));
        addBlock.help = "Shift-click blocks to keep adding to the mix";
        for (PatternMode mode : PatternMode.values()) {
            Button button = add(new Button(mode.label, null, () -> choosePattern(mode)));
            button.active = () -> state.patternMode == mode;
            button.centerLabel = true;
            button.face = Face.SMALL;
            patternModes[mode.ordinal()] = button;
        }
        patternModes[PatternMode.RANDOM.ordinal()].help = "Each block draws a row by weight";
        patternModes[PatternMode.CLUSTERED.ordinal()].help = "Rows form patches · Weights set their area shares";
        patternModes[PatternMode.GRADIENT.ordinal()].help = "Rows follow each other in order between two pins";
        patternModes[PatternMode.DEPTH.ordinal()].help = "First row on top, last row deeper in the existing surface";
        patternModes[PatternMode.WEAR.ordinal()].help = "Weather existing edges and corners with later rows";
        patternModes[PatternMode.DAMP.ordinal()].help = "Later rows climb walls from nearby ground";
        patternModes[PatternMode.SHADE.ordinal()].help = "Light from above and northwest · Later rows on darker faces";
        patternModes[PatternMode.OCCLUSION.ordinal()].help = "Later rows in creases and recessed corners";
        strength = add(new NumberSlider(0, 100, state::patternStrength, state::patternStrength, false).format(1, "%"));
        clusterScale = add(
            new NumberSlider(
                1,
                OutputPattern.MAX_SCALE,
                () -> state.clusterScale,
                scale -> state.clusterScale = scale,
                false));
        for (int i = 0; i < 2; i++) {
            int pin = i + 1;
            Button button = add(
                new Button("", null, () -> state.gradientPicking = state.gradientPicking == pin ? 0 : pin));
            button.label = () -> pinLabel(pin);
            button.active = () -> state.gradientPicking == pin;
            button.face = Face.SMALL;
            button.help = "Then right-click a block to pin the gradient's " + (pin == 1 ? "first" : "last") + " row";
            gradientPins[i] = button;
            boolean spherical = i == 1;
            Button shape = add(
                new Button(spherical ? "Spherical" : "Planar", null, () -> state.gradientSpherical = spherical));
            shape.active = () -> state.gradientSpherical == spherical;
            shape.centerLabel = true;
            shape.face = Face.SMALL;
            shape.help = spherical ? "Rows ring outward from the start pin" : "Rows run in layers along start to end";
            gradientShapes[i] = shape;
        }
        dither = add(
            new NumberSlider(
                0,
                OutputPattern.MAX_DITHER,
                () -> state.gradientDither,
                width -> state.gradientDither = width,
                false));
        dither.help = "Blend width in blocks where rows meet · 0 for hard bands";
        swatchAction = add(new Button("", null, () -> {
            if (reverseRows()) Collections.reverse(state.fillMix);
            else state.patternSeed = ThreadLocalRandom.current()
                .nextLong();
        }));
        swatchAction.label = () -> reverseRows() ? "Reverse" : "Reseed";
        swatchAction.enabled = () -> state.fillMix.size() > 1;
        swatchAction.centerLabel = true;
        swatchAction.quiet = true;
        swatchAction.face = Face.SMALL;
    }

    private boolean reverseRows() {
        return (state.patternMode == PatternMode.SHADE || state.patternMode == PatternMode.OCCLUSION)
            && (state.patternStrength() == 100 || state.patternStrength() == 0)
            || state.patternMode == PatternMode.DEPTH
            || state.patternMode == PatternMode.GRADIENT && state.gradientDither == 0;
    }

    private void choosePattern(PatternMode mode) {
        state.patternMode = mode;
        if (mode != PatternMode.GRADIENT) state.gradientPicking = 0;
        else if (state.gradientFrom == null && state.gradientTo == null && state.selection.count() > 0) {
            // Default to a ramp along the selection's longest side, upward on a tie: a wall or pillar's usual case.
            Cuboid span = Cuboid.span(state.selection.outlines());
            int x = span.max.x - span.min.x, y = span.max.y - span.min.y, z = span.max.z - span.min.z;
            if (Math.max(x, Math.max(y, z)) == 0) return;
            int axis = y >= x && y >= z ? 1 : x >= z ? 0 : 2;
            BlockPos center = new BlockPos(
                (span.min.x + span.max.x) / 2,
                (span.min.y + span.max.y) / 2,
                (span.min.z + span.max.z) / 2);
            state.gradientFrom = along(center, axis, span.min);
            state.gradientTo = along(center, axis, span.max);
        }
    }

    private static BlockPos along(BlockPos center, int axis, BlockPos end) {
        return new BlockPos(axis == 0 ? end.x : center.x, axis == 1 ? end.y : center.y, axis == 2 ? end.z : center.z);
    }

    private String pinLabel(int pin) {
        if (state.gradientPicking == pin) return "Right-click…";
        BlockPos pos = pin == 1 ? state.gradientFrom : state.gradientTo;
        return (pin == 1 ? "Start" : "End") + (pos == null ? " · Pick" : " · " + pos.x + " " + pos.y + " " + pos.z);
    }

    private int mixHeight() {
        int count = state.fillMix.size();
        return count == 0 ? 56 : 76 + count * ROW_HEIGHT;
    }

    private int controlRows() {
        return switch (state.patternMode) {
            case RANDOM -> 0;
            case CLUSTERED, DEPTH, WEAR, SHADE, OCCLUSION -> 1;
            case DAMP -> 2;
            case GRADIENT -> 3;
        };
    }

    private boolean supportsMix() {
        return state.supportsFillMix() && !state.fillingNearest();
    }

    int contentHeight() {
        if (!supportsMix()) return switch (state.tool) {
            case SHAPE, FLOOD -> 25;
            case HOLLOW -> state.hollowWithAir ? 0 : 25;
            case ERASE -> state.eraseMode == Erase.Mode.REPLACE_NEAR ? 25 : 0;
            default -> 0;
        };
        if (!state.weightedFill) return 54;
        if (state.pairOutputs()) return mixHeight();
        return mixHeight() + 2 + CONTROL_ROW * (MODE_ROWS + controlRows()) + SWATCH_HEIGHT;
    }

    String summary() {
        if (state.pairOutputs()) return "Pairs · " + state.fillMix.size();
        if (supportsMix() && state.weightedFill) return state.patternMode.label + " · " + state.fillMix.size();
        return state.material == null ? "" : state.material.name;
    }

    boolean editingText() {
        for (Row row : rows) if (input.focused(row.weight)) return true;
        return false;
    }

    void openSets() {
        browseBlocks();
        palette.showSets();
    }

    void browseBlocks() {
        if (state.usesFillMix()) {
            palette.open(
                "Shift-click to keep adding",
                () -> state.fillMix.isEmpty() ? null : state.fillMix.get(state.fillMix.size() - 1).material,
                this::addMaterial,
                material -> available(state, material, null),
                palette.outputSets());
            palette.adding = true;
        } else {
            palette.openOutput();
        }
    }

    void addMaterial(Material material) {
        if (!available(state, material, null)) return;
        MixEntry entry = new MixEntry(material);
        state.fillMix.add(entry);
        rows.add(add(new Row(entry)));
    }

    static boolean available(EditorState state, Material material, MixEntry editing) {
        for (MixEntry entry : state.fillMix) {
            if (entry != editing && entry.material.metadata == material.metadata
                && entry.material.registry.equals(material.registry)) return false;
        }
        return true;
    }

    private void removeRow(Row row) {
        if (input.focused(row.remove)) input.focus(addBlock);
        rows.remove(row);
        state.fillMix.remove(row.entry);
        remove(row);
    }

    private final class Recent extends Button {

        private Material material;

        Recent(int index) {
            super("", null, () -> palette.useOutput(recent[index].material));
            enabled = () -> visible && !state.usesFillMix();
            image = () -> material == null ? null : material.icon;
            label = () -> material != null && material.icon == null ? Integer.toString(material.metadata) : "";
            dragSource = () -> material == null ? null : MaterialPalette.chip(material);
            active = () -> material != null && state.material != null
                && state.material.block()
                    .equals(material.block());
            face = Face.SMALL;
            centerLabel = true;
            visible = false;
        }
    }

    private int leftRecentLimit(int width) {
        return Math.min(recent.length, (width + 4) / 30);
    }

    int leftHeight(int width) {
        if (state.usesFillMix() || state.tool == Tool.SHAPE && state.copyPath() || contentHeight() == 0) return 0;
        int height = LEFT_PICKER + (supportsMix() ? CONTROL_ROW : 0);
        if (leftRecentLimit(width) > 0) {
            for (var block : palette.recentBlocks()) if (palette.resolve(block) != null) return height + LEFT_RECENTS;
        }
        return height;
    }

    private int layoutRecents(int width, int y, boolean left) {
        int count = 0;
        for (Recent tile : recent) tile.visible = false;
        if (!single.visible) return 0;
        int limit = left ? leftRecentLimit(width) : Math.min(recent.length, Math.max(0, (width - 100) / 27));
        for (var block : palette.recentBlocks()) {
            if (count == limit) break;
            Material material = palette.resolve(block);
            if (material == null) continue;
            Recent tile = recent[count++];
            tile.material = material;
            tile.visible = true;
            tile.help = "Recent · " + material.name + " · " + material.identity();
        }
        if (left) {
            for (int i = 0; i < count; i++) {
                int x = bounds.x + i * (width + 4) / limit;
                int right = bounds.x + (i + 1) * (width + 4) / limit - 4;
                recent[i].bounds = new Rect(x, y + LEFT_PICKER + 4, right - x, LEFT_RECENTS - 4);
            }
            return 0;
        }
        for (int i = 0; i < count; i++) {
            recent[i].bounds = new Rect(bounds.right() - 27 * (count - i) + 2, y, 25, 25);
        }
        return count * 27;
    }

    void layoutLeft(Rect area) {
        layout(area, true);
    }

    void layout(Rect area) {
        layout(area, false);
    }

    private void layout(Rect area, boolean leftColumn) {
        bounds = area;
        boolean stale = rows.size() != state.fillMix.size();
        for (int i = 0; !stale && i < rows.size(); i++) stale = rows.get(i).entry != state.fillMix.get(i);
        if (stale) {
            for (Row row : rows) remove(row);
            rows.clear();
            for (MixEntry entry : state.fillMix) rows.add(add(new Row(entry)));
        }
        boolean patterned = supportsMix();
        boolean weighted = patterned && state.weightedFill;
        singleMode.visible = mixMode.visible = patterned;
        pairMode.visible = patterned && state.tool == Tool.FILL && state.replacing;
        for (Button mode : List.of(singleMode, mixMode, pairMode)) {
            mode.face = leftColumn && pairMode.visible ? Face.SMALL : Face.BODY;
            mode.padding = leftColumn && pairMode.visible ? 2 : 9;
        }
        int modeWidth = pairMode.visible ? (area.width - 4) / 3 : (area.width - 2) / 2;
        singleMode.bounds = new Rect(area.x, area.y, modeWidth, 24);
        mixMode.bounds = new Rect(
            singleMode.bounds.right() + 2,
            area.y,
            pairMode.visible ? modeWidth : area.right() - singleMode.bounds.right() - 2,
            24);
        pairMode.bounds = new Rect(mixMode.bounds.right() + 2, area.y, area.right() - mixMode.bounds.right() - 2, 24);
        single.visible = !weighted;
        int singleY = area.y + (patterned ? CONTROL_ROW : 0);
        int inset = layoutRecents(area.width, singleY, leftColumn);
        single.bounds = new Rect(area.x, singleY, area.width - inset, leftColumn ? LEFT_PICKER : 25);
        addBlock.visible = weighted;
        addBlock.bounds = new Rect(
            area.x,
            area.y + (rows.isEmpty() ? 29 : 48 + rows.size() * ROW_HEIGHT),
            area.width,
            25);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            row.visible = weighted;
            row.layout(new Rect(area.x, area.y + 47 + i * ROW_HEIGHT, area.width, 24));
        }
        boolean showPattern = weighted && !state.pairOutputs();
        patternTop = area.y + mixHeight() + 2;
        for (int i = 0; i < patternModes.length; i++) {
            int columns = MODE_COLUMNS;
            int column = i % columns;
            int left = (area.width - LABEL_WIDTH + 2) * column / columns;
            int right = (area.width - LABEL_WIDTH + 2) * (column + 1) / columns;
            int y = patternTop + (i / columns) * CONTROL_ROW;
            patternModes[i].visible = showPattern;
            patternModes[i].bounds = new Rect(area.x + LABEL_WIDTH + left, y, right - left - 2, 24);
        }
        controlsTop = patternTop + MODE_ROWS * CONTROL_ROW;
        Rect slider = new Rect(area.x + LABEL_WIDTH, controlsTop, area.width - LABEL_WIDTH, 25);
        boolean damp = state.patternMode == PatternMode.DAMP;
        strength.visible = showPattern && state.patternMode.hasStrength();
        strength.help = damp ? "Chance of dampness per wall column · 0% keeps the first row"
            : "Chance per block to apply shading · 0% keeps the first row";
        strength.bounds = damp ? new Rect(slider.x, controlsTop + CONTROL_ROW, slider.width, 25) : slider;
        clusterScale.visible = showPattern && (damp || controlRows() == 1 && !strength.visible);
        clusterScale.help = state.patternMode == PatternMode.DEPTH ? "Blocks from surface to last row"
            : strength.visible ? "Height of the damp band above ground in blocks" : "Patch size in blocks";
        clusterScale.bounds = slider;
        boolean gradient = showPattern && state.patternMode == PatternMode.GRADIENT;
        int half = (area.width - LABEL_WIDTH) / 2;
        for (int i = 0; i < 2; i++) {
            gradientPins[i].visible = gradient;
            gradientPins[i].bounds = new Rect(area.x + LABEL_WIDTH + i * half, controlsTop, half - 2, 25);
            gradientShapes[i].visible = gradient;
            gradientShapes[i].bounds = new Rect(
                area.x + LABEL_WIDTH + i * half,
                controlsTop + CONTROL_ROW,
                half - 2,
                24);
        }
        dither.visible = gradient;
        dither.bounds = new Rect(slider.x, controlsTop + 2 * CONTROL_ROW, slider.width, 25);
        swatch = new Rect(
            area.x + SWATCH_INSET,
            controlsTop + CONTROL_ROW * controlRows(),
            area.width - SWATCH_INSET,
            SWATCH_HEIGHT);
        swatchAction.visible = showPattern;
        swatchAction.bounds = new Rect(area.x, swatch.y + (SWATCH_HEIGHT - 24) / 2, SWATCH_INSET - 4, 24);
        swatchAction.help = state.patternMode == PatternMode.WEAR ? "Reseed wear · Swatch samples an exposed edge"
            : damp ? "Reseed damp columns · Swatch shows a wall from top to base"
                : strength.visible && !reverseRows() ? "Reseed coverage · Swatch runs from light to dark"
                    : reverseRows() ? "Reverse the rows and their weights"
                        : "Shuffle the pattern · The preview shows what Apply places";
        totalWeight = 0;
        for (MixEntry entry : state.fillMix) {
            if (entry.weight < 1) {
                totalWeight = 0;
                break;
            }
            totalWeight += entry.weight;
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (!addBlock.visible) return;
        if (state.pairOutputs()) {
            if (rows.isEmpty()) return;
            int split = bounds.width - CONTROLS_WIDTH;
            paint.label("Output", new Rect(bounds.x, bounds.y + 28, split, 18), Theme.MUTED, Face.SMALL, Align.LEFT);
            paint.label(
                "From",
                new Rect(bounds.x + split, bounds.y + 28, CONTROLS_WIDTH - 26, 18),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            return;
        }
        paint.label("Pattern", new Rect(bounds.x, patternTop, 60, 24), Theme.MUTED, Face.SMALL, Align.LEFT);
        if (strength.visible) sliderLabel(paint, "Strength", strength);
        if (clusterScale.visible) sliderLabel(
            paint,
            state.patternMode == PatternMode.DEPTH ? "Depth" : strength.visible ? "Height" : "Scale",
            clusterScale);
        if (dither.visible) {
            paint.label("Pins", new Rect(bounds.x, controlsTop, 60, 25), Theme.MUTED, Face.SMALL, Align.LEFT);
            paint.label(
                "Shape",
                new Rect(bounds.x, controlsTop + CONTROL_ROW, 60, 24),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            sliderLabel(paint, "Dither", dither);
        }
        drawSwatch(paint);
        if (rows.isEmpty()) return;
        int weightX = bounds.right() - CONTROLS_WIDTH;
        paint.label(
            "Block",
            new Rect(bounds.x, bounds.y + 28, weightX - bounds.x, 18),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        paint
            .label("Weight", new Rect(weightX, bounds.y + 28, WEIGHT_WIDTH, 18), Theme.MUTED, Face.SMALL, Align.CENTER);
        paint.label(
            state.patternMode == PatternMode.RANDOM ? "Chance" : "Share",
            new Rect(weightX + WEIGHT_WIDTH + 2, bounds.y + 28, SHARE_WIDTH, 18),
            Theme.MUTED,
            Face.SMALL,
            Align.CENTER);
    }

    private void sliderLabel(Paint paint, String label, Slider slider) {
        paint.label(label, new Rect(bounds.x, slider.bounds.y, 60, 25), Theme.MUTED, Face.SMALL, Align.LEFT);
    }

    /**
     * Samples a horizontal slice at the selection corner or the line between the gradient pins.
     * Depth and Wear illustrate the full depth range and a typical edge, respectively.
     */
    private void drawSwatch(Paint paint) {
        paint.roundedFill(swatch, Theme.CORNER, Theme.WELL);
        OutputPattern pattern = state.outputPattern();
        if (pattern == null || totalWeight == 0) {
            paint.label("Complete the pattern to preview it", swatch, Theme.MUTED, Face.SMALL, Align.CENTER);
            return;
        }
        int cell = (swatch.height - 4) / 2;
        int width = swatch.width - 4;
        int columns = Math.max(1, (width + cell / 2) / cell);
        for (int column = 0; column < columns; column++) {
            int left = column * width / columns;
            int right = (column + 1) * width / columns;
            for (int line = 0; line < 2; line++) {
                int index = pattern.index(sample(pattern.layout(), column, line, columns, 2));
                Rect tile = new Rect(swatch.x + 2 + left, swatch.y + 2 + line * cell, right - left, cell);
                paint.materialFace(icon(state.fillMix.get(index).material), tile);
            }
        }
    }

    private Object icon(Material material) {
        if (material.icon == null) material = palette.resolve(material.block());
        return material == null ? null : material.icon;
    }

    private BlockPos sample(OutputPattern.Layout layout, int column, int line, int columns, int lines) {
        if (layout instanceof OutputPattern.Shade || layout instanceof OutputPattern.Occlusion)
            return new BlockPos(column * 100 / Math.max(1, columns - 1), line, 0);
        if (layout instanceof OutputPattern.Damp damp) return new BlockPos(column, line == 0 ? damp.height() : 0, 0);
        if (layout instanceof OutputPattern.Depth depth) {
            return new BlockPos((int) Math.round((double) column * depth.scale() / Math.max(1, columns - 1)), 0, 0);
        }
        if (layout instanceof OutputPattern.Gradient gradient) {
            BlockPos from = gradient.from(), to = gradient.to();
            double t = columns == 1 ? 0 : (double) column / (columns - 1);
            int dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
            int offset = line - lines / 2;
            // Spread the rows along the axis the gradient changes least on.
            int ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
            int across = ax <= ay && ax <= az ? 0 : ay <= az ? 1 : 2;
            return new BlockPos(
                from.x + (int) Math.round(dx * t) + (across == 0 ? offset : 0),
                from.y + (int) Math.round(dy * t) + (across == 1 ? offset : 0),
                from.z + (int) Math.round(dz * t) + (across == 2 ? offset : 0));
        }
        BlockPos corner = state.selection.count() > 0 ? Cuboid.span(state.selection.outlines()).min
            : state.viewer == null ? new BlockPos(0, 64, 0) : state.viewer;
        return new BlockPos(corner.x + column, corner.y, corner.z + line);
    }

    private final class Row extends Widget {

        private final MixEntry entry;
        private final Button block;
        private final TextField weight;
        private final Button remove;
        private Rect share;

        Row(MixEntry entry) {
            this.entry = entry;
            block = add(
                MaterialPalette.pickerButton(
                    () -> palette.open(
                        "Change output block",
                        () -> entry.material,
                        material -> entry.material = material,
                        material -> available(state, material, entry)),
                    () -> entry.material,
                    "Change this block variant and keep its weight",
                    material -> available(state, material, entry),
                    material -> entry.material = material));
            // Keep the material payload for drops outside the mix. Only a drag from this list moves a row.
            block.dragSource = () -> {
                draggedEntry = entry;
                rowDrag = MaterialPalette.chip(entry.material);
                return rowDrag;
            };
            dropAccepts = drag -> drag == rowDrag && draggedEntry != entry;
            dropped = drag -> {
                int to = state.fillMix.indexOf(entry);
                if (to >= 0 && state.fillMix.remove(draggedEntry)) state.fillMix.add(to, draggedEntry);
            };
            weight = add(
                NumberText.showResult(
                    new NumberField(
                        NumberText.edit(entry.weight, clipboard),
                        "",
                        value -> entry.weight = NumberText.inRange(value, 1, OutputPattern.MAX_WEIGHT)
                            ? NumberText.value(value)
                            : 0,
                        () -> {},
                        value -> entry.weight > 0)));
            weight.step = amount -> {
                entry.weight = Math.max(1, Math.min(OutputPattern.MAX_WEIGHT, entry.weight + amount));
                weight.set(Integer.toString(entry.weight));
            };
            weight.help = "Relative weight · 1–" + OutputPattern.MAX_WEIGHT;
            weight.enter = () -> { if (entry.weight > 0) input.focus(null); };
            remove = add(new Button("", Icon.CLOSE, () -> removeRow(this)));
            remove.quiet = true;
        }

        void layout(Rect area) {
            bounds = area;
            int weightX = area.right() - CONTROLS_WIDTH;
            block.bounds = new Rect(area.x + 10, area.y, weightX - area.x - 14, area.height);
            weight.visible = !state.pairOutputs();
            weight.bounds = new Rect(weightX, area.y, WEIGHT_WIDTH, area.height);
            share = new Rect(weight.bounds.right() + 2, area.y, SHARE_WIDTH, area.height);
            remove.bounds = new Rect(area.right() - 24, area.y, 24, area.height);
            remove.help = "Remove " + entry.material.name + " from the mix";
        }

        @Override
        protected void draw(Paint paint, Input input) {
            paint.roundedFill(
                new Rect(bounds.x + 1, bounds.y + 5, 6, bounds.height - 10),
                2,
                paint.materialColor(icon(entry.material)));
            if (state.pairOutputs()) {
                Rect source = new Rect(weight.bounds.x, bounds.y, share.right() - weight.bounds.x, bounds.height);
                paint.label(sourceName(), source, Theme.TEXT, Face.SMALL, Align.LEFT);
                return;
            }
            String chance = "—";
            if (totalWeight > 0) {
                double fraction = (double) entry.weight / totalWeight;
                chance = fraction < 0.001 ? "<" + shares.format(0.001)
                    : fraction > 0.999 && fraction < 1.0 ? ">" + shares.format(0.999) : shares.format(fraction);
            }
            paint.label(chance, share, Theme.TEXT, Face.MONO, Align.CENTER);
        }

        private String sourceName() {
            int index = rows.indexOf(this);
            return index < 0 || index >= state.replaceSources.size() ? "No source"
                : state.replaceSources.get(index).material.name;
        }

        @Override
        public String tooltip(int x, int y) {
            if (state.pairOutputs()) return sourceName() + " → " + entry.material.name;
            if (!share.contains(x, y)) return "";
            return switch (state.patternMode) {
                case RANDOM -> "Chance per block · Weight divided by total weight";
                case CLUSTERED -> "Expected share of the area";
                case DEPTH -> "Share of the surface depth";
                case SHADE, OCCLUSION -> "Share of the shading range · Darkest row last";
                case DAMP -> "Share of the damp band · Last row at ground level";
                case WEAR -> "Share of the wear range · Later rows favor corners";
                case GRADIENT -> "Share of the distance between pins";
            };
        }
    }
}
