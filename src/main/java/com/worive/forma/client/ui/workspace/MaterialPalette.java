package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialColors;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.MaterialSets.Pattern;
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
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Fill;
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Expression;

final class MaterialPalette extends Widget {

    /** Where a saved set loads, what Save captures, and whether the field takes a weighted mix. */
    record SetTarget(Supplier<List<MaterialSets.Entry>> current, BiConsumer<List<MixEntry>, Pattern> load,
        boolean mixes, SelectionBlocks selection, Supplier<Pattern> pattern) {

        SetTarget(Supplier<List<MaterialSets.Entry>> current, Consumer<List<MixEntry>> load, boolean mixes) {
            this(current, (found, pattern) -> load.accept(found), mixes, null, () -> null);
        }
    }

    private static final int TILE = 26;
    private static final int DWELL_MS = 160;
    private static final int GAP_GRACE_MS = 60;

    private final EditorState state;
    private final Input input;
    private final NumberFormat numbers;
    private final MaterialSets sets;
    private final SelectionBlocks selection;
    private final Map<BlockVariant, Material> byVariant = new HashMap<>();
    private final java.util.Set<String> registries = new HashSet<>();
    private final TextField search;
    private final PaletteGrid grid;
    private final MaterialSetList setList;
    private final Button matchColor, sample;
    private final TextField color;
    private boolean colors;
    private final ColorFilters filters;
    private final MaterialColors.Filters generalFilters = new MaterialColors.Filters();
    final MaterialColors.Filters recolorFilters = new MaterialColors.Filters();
    final RecolorBrowser recolor;
    private final ColorControls controls;
    private final Button group;
    private final Button backToBlocks;
    private final Button savedSets;
    private final Runnable openPicker;
    private final Runnable onPick;
    private final List<Material> recent = new ArrayList<>();
    private final Button[] recentTiles = new Button[MaterialSets.RECENT];
    private String title;
    private Supplier<Material> current;
    private Consumer<Material> choose;
    private boolean showSets;
    private Browse browse;
    boolean adding;
    Consumer<List<Material>> selectionGradient;
    private boolean output;
    private final Button generate;

    MaterialPalette(EditorState state, Input input, TextEdit.Clipboard clipboard, List<Material> materials,
        NumberFormat numbers, MaterialSets sets, SelectionBlocks selection, Toasts toasts, Runnable openPicker,
        Runnable onPick) {
        this.selection = selection;
        this.state = state;
        this.input = input;
        this.numbers = numbers;
        this.sets = sets;
        this.openPicker = openPicker;
        this.onPick = onPick;
        for (Material material : materials) {
            byVariant.putIfAbsent(material.block(), material);
            registries.add(material.registry);
        }
        var variants = byVariant;
        var ids = registries;
        state.recolor.materials(b -> resolve(b, variants, ids), variants.values());
        grid = new PaletteGrid(materials, () -> current.get(), this::chosen);
        search = add(
            new TextField(
                new TextEdit("", 100, value -> true, clipboard),
                "Search name, mod, or registry ID",
                Icon.SEARCH,
                value -> {
                    grid.filter(value);
                    if (browse != null) browse.reset();
                },
                () -> {},
                value -> true));
        search.step = direction -> { if (grid.count() > 0) input.focus(grid); };
        search.enter = grid::activate;
        add(grid);
        group = add(grid.groupButton());
        setList = add(new MaterialSetList(sets, this::resolve, this::validDesignMaterial, clipboard, toasts, onPick));
        matchColor = add(new Button("Color", null, () -> {
            colors = true;
            showSets = false;
            sampleColor();
            input.focus(colorField());
        }));
        color = add(
            new TextField(
                new TextEdit("", 32, v -> true, clipboard),
                "#rrggbb, RGB or HSB",
                null,
                v -> readColor(),
                () -> {},
                v -> MaterialColors.parse(v) != null));
        color.help = "Try #cd8436, 205 132 54 or hsb 31 74 80";
        color.step = direction -> { if (grid.count() > 0) input.focus(grid); };
        color.enter = search.enter;
        sample = add(new Button("Sample", null, this::sampleColor));
        sample.help = "Use the current block's texture color";
        recolorFilters.sameShape = true;
        recolor = new RecolorBrowser(state, input, this, materials, clipboard);
        filters = add(new ColorFilters(generalFilters, () -> {
            refreshColors();
            if (recolor.visible) recolor.refresh();
        }));
        controls = new ColorControls(this, color, this::refreshColors);
        generate = add(new Button("Use gradient", null, () -> {
            Material source = current.get();
            List<Material> matches = new ArrayList<>();
            for (int shade : controls.shades()) {
                List<Material> ranked = MaterialColors
                    .search(byVariant.values(), this::validDesignMaterial, source.sample, shade, 8, filters.filters);
                if (!ranked.isEmpty() && !matches.contains(ranked.get(0))) matches.add(ranked.get(0));
            }
            if (matches.size() < 2) {
                toasts.push(Toasts.Kind.WARNING, "Need two distinct matches · Try a wider color range", null, null);
                return;
            }
            selectionGradient.accept(matches);
            onPick.run();
        }));
        generate.help = "Preview these shades along the selection's longest side · Replaces the weighted list";
        generate.face = Face.SMALL;
        generate.centerLabel = true;
        sample.centerLabel = true;
        sample.face = Face.SMALL;
        sample.padding = 3;
        backToBlocks = add(new Button("Blocks", Icon.CUBE, () -> {
            showSets = colors = false;
            grid.filter(search.value());
            focusSearch();
        }));
        savedSets = add(new Button("Sets", null, this::showSets));
        for (Button action : List.of(matchColor, savedSets, backToBlocks)) {
            action.centerLabel = true;
            action.padding = 4;
            action.face = Face.SMALL;
        }
        backToBlocks.quiet = true;
        matchColor.help = "Find blocks by color and pattern";
        backToBlocks.help = "Return to block search";
        savedSets.help = "Saved materials and weighted mixes";
        for (int i = 0; i < recentTiles.length; i++) {
            int index = i;
            Button tile = add(new Button("", null, () -> chosen(recent.get(index))));
            tile.image = () -> index < recent.size() ? recent.get(index).icon : null;
            tile.active = () -> index < recent.size() && current.get() != null
                && recent.get(index)
                    .block()
                    .equals(
                        current.get()
                            .block());
            tile.enabled = () -> index < recent.size() && grid.available.test(recent.get(index));
            tile.dragSource = () -> chip(recent.get(index));
            tile.disabledHelp = () -> "Already in this list";
            recentTiles[i] = tile;
        }
    }

    /** A listed variant, an unlisted variant of a block in this pack, or null when the block is missing. */
    Material resolve(BlockVariant block) {
        return resolve(block, byVariant, registries);
    }

    private static Material resolve(BlockVariant block, Map<BlockVariant, Material> byVariant,
        java.util.Set<String> registries) {
        Material listed = byVariant.get(block);
        if (listed != null || !registries.contains(block.registry())) return listed;
        Material variant = new Material(
            block.registry() + ":" + block.metadata(),
            block.registry(),
            block.metadata(),
            null);
        Material base = byVariant.get(new BlockVariant(block.registry(), 0));
        if (base != null) {
            variant.sample = base.sample;
            variant.blockEntity = base.blockEntity;
            variant.hasRecipe = base.hasRecipe;
        }
        return variant;
    }

    private void chosen(Material material) {
        used(material);
        choose.accept(material);
        if (adding && input.shiftClick()) {
            title = state.fillMix.size() + " blocks · Shift-click to add";
            return;
        }
        onPick.run();
    }

    List<BlockVariant> recentBlocks() {
        return sets.recent();
    }

    void used(Material material) {
        sets.used(material.block());
    }

    private int indexed, ticks;

    void updateIndex() {
        if (!colors || ++ticks % 5 != 0) return;
        int count = 0;
        for (Material m : byVariant.values()) if (m.sample != null) count++;
        if (count != indexed) {
            indexed = count;
            if (color.value()
                .isEmpty() && !input.focused(color)) sampleColor();
            else refreshColors();
        }
    }

    private TextField colorField() {
        return color;
    }

    private void sampleColor() {
        Material m = current.get();
        color.set(m != null && m.sample != null ? ColorMath.hex(m.sample.rgb()) : "");
        readColor();
    }

    private void readColor() {
        Material m = current.get();
        controls.read(color, m == null ? null : m.sample);
        refreshColors();
    }

    void refreshColors() {
        if (!colors) return;
        if (browse != null) browse.reset();
        Integer rgb = MaterialColors.parse(color.value());
        Material m = current.get();
        int target = controls.match(m == null ? null : m.sample, rgb);
        grid.ranked(
            rgb == null ? List.of()
                : MaterialColors.search(
                    byVariant.values(),
                    grid.available,
                    m == null ? null : m.sample,
                    target,
                    8,
                    filters.filters));
    }

    void layout(Rect area) {
        bounds = area;
        backToBlocks.visible = colors || showSets;
        matchColor.visible = savedSets.visible = !backToBlocks.visible;
        int right = area.right() - 30;
        boolean inline = area.width >= 460;
        int toolsRight = inline ? area.right() : right;
        int toolsY = inline ? area.y + 26 : area.y - 2;
        int toolsHeight = inline ? 30 : 24;
        savedSets.bounds = new Rect(toolsRight - 54, toolsY, 54, toolsHeight);
        matchColor.bounds = new Rect(toolsRight - 118, toolsY, 60, toolsHeight);
        backToBlocks.bounds = new Rect(right - 78, area.y - 2, 78, 24);

        boolean wide = colors && area.width >= 620;
        int panel = wide ? (area.width - 16) / 2 : area.width;
        int panelRight = area.x + panel;
        grid.visible = !showSets;
        search.visible = !showSets && !colors;
        color.visible = sample.visible = filters.visible = colors;
        color.bounds = new Rect(area.x + 30, area.y + 26, panel - 124, 30);
        sample.bounds = new Rect(panelRight - 90, area.y + 26, 90, 30);
        generate.visible = colors && output
            && state.tool == Tool.FILL
            && !state.fillingNearest()
            && state.selection.count() > 1
            && current.get() != null
            && current.get().sample != null
            && MaterialColors.parse(color.value()) != null
            && area.height >= 310;
        generate.bounds = new Rect(panelRight - 112, area.y + 26, 112, 30);
        if (generate.visible) {
            sample.bounds = new Rect(panelRight - 182, area.y + 26, 66, 30);
            color.bounds = new Rect(area.x + 30, area.y + 26, panel - 216, 30);
        }
        grid.colorTiles = colors;
        // Leave at least one row of matches below the controls when the window is shortened.
        int fullHeight = wide ? 310 : filters.expanded() ? 438 : 370;
        boolean compact = !colors || area.height < fullHeight;
        int start = controls.layout(area.x, area.y + 60, panel, compact) - area.y;
        setList.visible = showSets;
        group.visible = search.visible;
        int groupRight = inline ? matchColor.bounds.x - 4 : area.right();
        group.bounds = new Rect(groupRight - 60, area.y + 26, 60, 30);
        search.bounds = new Rect(area.x, area.y + 26, group.bounds.x - area.x - 4, 30);
        refreshRecent();
        int gridTop = !colors && browse != null && recent.isEmpty() ? 91 : 123;
        if (colors) {
            Material source = current.get();
            int filterX = wide ? panelRight + 16 : area.x;
            int filterTop = wide ? 26 : start;
            int filterBottom = filters.layout(
                filterX,
                area.y + filterTop,
                area.right() - filterX,
                area.height - filterTop - 80,
                source != null && source.sample != null,
                state.tool == Tool.RECOLOR);
            gridTop = Math.max(start, filterBottom - area.y) + 33;
        }
        grid.bounds = new Rect(area.x, area.y + gridTop, area.width, area.height - gridTop);
        setList.layout(new Rect(area.x, area.y + 28, area.width, Math.max(0, area.height - 28)));
        for (int i = 0; i < recentTiles.length; i++) {
            Button tile = recentTiles[i];
            tile.bounds = new Rect(area.x + 52 + i * (TILE + 2), area.y + 62, TILE, TILE);
            tile.visible = !colors && !showSets && i < recent.size() && tile.bounds.right() <= area.right();
            if (tile.visible) {
                Material block = recent.get(i);
                tile.help = grid.detailed == block ? "" : "Recent · " + block.name + "  ·  " + block.identity();
            }
        }
    }

    Rect titleBounds() {
        int end = backToBlocks.visible ? backToBlocks.bounds.x
            : matchColor.bounds.y < bounds.y ? matchColor.bounds.x : bounds.right() - 30;
        return new Rect(bounds.x, bounds.y - 2, end - bounds.x - 4, 24);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Rect header = titleBounds();
        Material preview = browse == null ? null : browse.shown;
        paint.label(
            preview == null ? title : "Preview",
            new Rect(header.x + 16, header.y, header.width - 16, header.height),
            Theme.TEXT,
            Face.DIALOG_TITLE,
            Align.LEFT);
        if (!grid.visible) return;
        if (colors) {
            controls.draw(paint, bounds.x);
            Integer rgb = MaterialColors.parse(color.value());
            paint.fill(new Rect(bounds.x, bounds.y + 28, 26, 26), rgb == null ? Theme.DISABLED : 0xff000000 | rgb);
        }
        if (!colors && (browse == null || !recent.isEmpty()))
            paint.label("Recent", new Rect(bounds.x, bounds.y + 62, 48, TILE), Theme.MUTED, Face.SMALL, Align.LEFT);
        if (!colors && browse == null && recent.isEmpty()) paint.label(
            "Blocks you choose appear here",
            new Rect(bounds.x + 52, bounds.y + 62, bounds.width - 52, TILE),
            Theme.DISABLED,
            Face.SMALL,
            Align.LEFT);
        int top = grid.bounds.y - 29;
        String unit = group.visible && group.active.getAsBoolean() ? "tile" : "block";
        String count = numbers.format(grid.count()) + " " + unit + (grid.count() == 1 ? "" : "s");
        int countX = bounds.right() - paint.monoWidth(count);
        paint.label(count, new Rect(countX, top, bounds.right() - countX, 22), Theme.MUTED, Face.MONO, Align.RIGHT);
        boolean suggesting = input.focused(grid) || input.focused(search);
        if (browse != null) suggesting = !browse.pointer && suggesting
            && !search.value()
                .isEmpty();
        Material selected = preview != null ? preview : suggesting ? grid.candidate() : current.get();
        grid.detailed = null;
        if (selected != null) {
            paint.image(selected.icon, new Rect(grid.bounds.x, top, 22, 22));
            int nameX = grid.bounds.x + 28;
            boolean nameFits = paint.label(
                selected.name,
                new Rect(nameX, top - 4, countX - nameX - 8, 17),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            boolean idFits = paint.label(
                selected.registry + ":" + selected.metadata,
                new Rect(nameX, top + 14, bounds.right() - nameX, 14),
                Theme.MUTED,
                Face.MONO,
                Align.LEFT);
            if (browse != null && nameFits && idFits) grid.detailed = selected;
        }
    }

    private void refreshRecent() {
        recent.clear();
        for (BlockVariant block : sets.recent()) {
            Material material = resolve(block);
            if (material != null) recent.add(material);
        }
    }

    boolean editingText() {
        return input.focused(color) || input.focused(search) || setList.editingText(input);
    }

    void focusSearch() {
        input.focus(search);
        search.selectAll();
    }

    Material targetMaterial() {
        if (state.target == null) return null;
        BlockVariant block = new BlockVariant(state.target.registry, state.target.metadata);
        if (state.tool == Tool.RECOLOR) return resolve(block);
        Material listed = byVariant.get(block);
        // Rotated or powered variants are not in the palette, but the exact metadata still places.
        return listed != null ? listed
            : new Material(state.target.name, state.target.registry, state.target.metadata, null);
    }

    void open(String title, Supplier<Material> current, Consumer<Material> choose, Predicate<Material> available) {
        open(title, current, choose, available, null);
    }

    /** A field without a custom set target saves and loads its single block. */
    void open(String title, Supplier<Material> current, Consumer<Material> choose, Predicate<Material> available,
        SetTarget sets) {
        browse = null;
        adding = output = false;
        grid.detailed = null;
        setList.target = sets != null ? sets
            : new SetTarget(() -> single(current.get()), found -> choose.accept(found.get(0).material), false);
        setList.available = available;
        setList.reset();
        colors = showSets = false;
        this.title = title;
        this.current = current;
        this.choose = choose;
        filters.filters = state.tool == Tool.RECOLOR ? recolorFilters : generalFilters;
        grid.available = available;
        grid.filter(search.value());
        openPicker.run();
    }

    private static List<MaterialSets.Entry> single(Material material) {
        return material == null ? List.of() : List.of(new MaterialSets.Entry(material.block(), 1));
    }

    boolean samplingSelection() {
        return showSets && setList.target.selection() != null && selection.hasSelection();
    }

    void showSets() {
        colors = false;
        if (browse != null) browse.reset();
        showSets = true;
        setList.reset();
        setList.focusName(input);
    }

    java.util.Collection<Material> catalog() {
        return byVariant.values();
    }

    String blockName(BlockVariant block) {
        Material found = resolve(block);
        return found == null ? block.registry() + ":" + block.metadata() : found.name;
    }

    void openSectionMaterial(BlockVariant source) {
        BuildSection section = state.section();
        open(
            blockName(source),
            () -> resolve(section.output(source)),
            value -> { if (state.section() == section) state.changeSectionMaterial(source, value.block()); },
            this::validDesignMaterial);
        if (canBrowse()) browse = new Browse(false, source);
    }

    BuildSection previewSection() {
        Material candidate = browse == null ? null : browse.shown;
        if (browse == null || browse.source == null || candidate == null || browse.section != state.section())
            return state.section();
        if (browse.preview == null || !browse.preview.output(browse.source)
            .equals(candidate.block())) browse.preview = browse.section.withMaterial(browse.source, candidate.block());
        return browse.preview;
    }

    void openTrim(String title) {
        open(title, () -> state.shapeTrim, value -> state.shapeTrim = value, this::validDesignMaterial);
        if (canBrowse()) browse = new Browse(true);
    }

    boolean validDesignMaterial(Material material) {
        return !material.blockEntity && !"minecraft:air".equals(material.registry)
            && material.metadata >= 0
            && material.metadata <= 15
            && byVariant.containsKey(material.block());
    }

    boolean browsingTrim() {
        return browse != null && browse.trim;
    }

    void openOutput() {
        boolean preview = canBrowse() && !state.targetPreviewIncomplete && (!state.generating() || usesOutputBlock());
        String title = state.tool == Tool.ERASE && state.eraseMode != Erase.Mode.REPLACE_NEAR ? "Choose block to match"
            : state.tool == Tool.SHAPE && state.pathMode && state.deck != null ? "Deck"
                : preview ? "Output" : "Choose output block";
        open(
            title,
            () -> state.material,
            this::chooseOutput,
            material -> !"minecraft:air".equals(material.registry) || state.supportsFillMix()
                || state.tool == Tool.ERASE && state.eraseMode == Erase.Mode.REPLACE_NEAR,
            state.supportsFillMix() ? outputSets() : null);
        output = true;
        if (preview) browse = new Browse(false);
    }

    private boolean canBrowse() {
        if (state.usesFillMix()) return false;
        return switch (state.tool) {
            case RECOLOR -> state.recolor.active() != null;
            case FILL -> !state.fillingNearest() && state.selection.count() > 0
                && state.first == null
                && (!state.replacing || !state.replaceSources.isEmpty());
            case FLOOD -> state.editPin != null;
            case ERASE -> state.eraseMode == Erase.Mode.REPLACE_NEAR && state.editPin != null
                && !state.replaceSources.isEmpty();
            case DEFORM -> state.generating() && !state.formulaBrush
                && state.selection.count() > 0
                && state.selection.count() <= Formula.MAX_VOLUME;
            case SHAPE -> state.shapeReady() && !state.mirroredShapeTooLarge
                && (!state.pathMode || !state.copyPath() && state.deck == null
                    && !state.path.stepped()
                    && state.pathPoints.stream()
                        .noneMatch(pin -> pin.material() != null));
            default -> false;
        };
    }

    private boolean usesOutputBlock() {
        try {
            return !Expression.compile(state.expression())
                .assignsBlock();
        } catch (Expression.SyntaxError invalid) {
            return false;
        }
    }

    boolean browsingOutput() {
        return browse != null;
    }

    Material preview(int x, int y, long now) {
        if (browse == null) return null;
        if (state.tool != browse.tool || !canBrowse()
            || state.section() != browse.section
            || state.selection.revision() != browse.selection
            || state.material != browse.original
            || state.generating() && !state.expression()
                .equals(browse.expression)
            || state.replacing != browse.replace
            || state.fillMode != browse.mode) {
            browse = null;
            return null;
        }
        if (showSets || !grid.visible
            || state.original
            || state.targetPreviewIncomplete
            || state.impact != null && !state.impact.complete()) {
            browse.reset();
            return null;
        }
        return browse.update(x, y, now);
    }

    /** Lives only for one single-block output picker. Merely opening it or filtering results is not a hover. */
    private final class Browse {

        private final Tool tool = state.tool;
        private final String expression = state.generating() ? state.expression() : null;
        private final long selection = state.selection.revision();
        private final Material original = state.material;
        private final boolean trim;
        private final Material listed;

        private final BlockVariant source;
        private final BuildSection section = state.section();
        private BuildSection preview;

        Browse(boolean trim) {
            this(trim, null);
        }

        Browse(boolean trim, BlockVariant source) {
            this.source = source;
            this.trim = trim;
            Material selected = trim || source != null || tool == Tool.RECOLOR ? current.get() : original;
            listed = selected == null ? null : byVariant.get(selected.block());
        }

        private final boolean replace = state.replacing;
        private final Fill.Mode mode = state.fillMode;
        private int lastX, lastY;
        private boolean positioned, pointer;
        private Material focused, pending, shown;
        private long since;

        void reset() {
            positioned = pointer = false;
            focused = pending = shown = null;
        }

        Material update(int x, int y, long now) {
            Material key = input.focusVisible(grid) ? grid.candidate() : null;
            Material hover = grid.at(x, y);
            for (int i = 0; i < recentTiles.length; i++) {
                Button tile = recentTiles[i];
                if (!tile.visible) continue;
                if (input.focusVisible(tile)) key = recent.get(i);
                if (tile.bounds.contains(x, y)) hover = recent.get(i);
            }
            if (key != focused) pointer = false;
            else if (positioned && (lastX != x || lastY != y)) pointer = true;
            positioned = true;
            lastX = x;
            lastY = y;
            focused = key;
            Material next = pointer ? hover : key;
            if ((trim || source != null) && next != null && !validDesignMaterial(next)) next = null;
            if (next != pending) {
                pending = next;
                since = now;
            }
            // Keep the last stable ghost across fast sweeps and the small gaps between tiles.
            if (pending == null) {
                if (!pointer || !grid.bounds.contains(x, y) || now - since >= GAP_GRACE_MS) shown = null;
            } else if (now - since >= DWELL_MS) {
                shown = pending == listed ? null : pending;
            }
            return shown;
        }
    }

    /** Capture the entire output or nothing, so an unfinished weight cannot truncate a saved mix. */
    SetTarget outputSets() {
        return new SetTarget(() -> {
            if (!state.usesFillMix()) return single(state.material);
            List<MaterialSets.Entry> entries = new ArrayList<>();
            for (MixEntry entry : state.fillMix) {
                if (entry.weight < 1 || entry.weight > OutputPattern.MAX_WEIGHT) return List.of();
                entries.add(new MaterialSets.Entry(entry.material.block(), entry.weight));
            }
            return entries;
        }, (found, pattern) -> {
            state.gradientPicking = 0;
            if (pattern != null && !state.pairOutputs()) pattern.restore(state);
            if (found.size() == 1) state.material = found.get(0).material;
            if (!state.pairOutputs() && pattern == null && found.size() == 1 && found.get(0).weight == 1) {
                state.weightedFill = false;
            } else {
                state.fillMix.clear();
                state.fillMix.addAll(found);
                state.fillMixStarted = true;
                state.weightedFill = true;
            }
        }, true, selection, () -> Pattern.capture(state));
    }

    void useOutput(Material material) {
        chooseOutput(material);
        used(material);
    }

    private void chooseOutput(Material material) {
        state.material = material;
        if (state.tool == Tool.FILL) state.original = false;
    }

    Button button() {
        return pickerButton(
            this::openOutput,
            () -> state.material,
            "Choose a block from the palette",
            material -> true,
            this::useOutput);
    }

    static Drag chip(Material material) {
        return new Drag(material, material.icon, material.name);
    }

    /** Lets the widget take a dragged block chip when {@code accepts} allows it. */
    static <T extends Widget> T accepting(T target, Predicate<Material> accepts, Consumer<Material> drop) {
        target.dropAccepts = drag -> drag.payload() instanceof Material material && accepts.test(material);
        target.dropped = drag -> drop.accept((Material) drag.payload());
        return target;
    }

    static Button pickerButton(Runnable open, Supplier<Material> current, String help, Predicate<Material> accepts,
        Consumer<Material> drop) {
        return accepting(pickerButton(open, current, help), accepts, drop);
    }

    static Button pickerButton(Runnable open, Supplier<Material> current, String help) {
        Button button = new Button("", null, open);
        button.dragSource = () -> current.get() == null ? null : chip(current.get());
        button.label = () -> current.get() == null ? "Choose block" : current.get().name;
        button.image = () -> current.get() == null ? null : current.get().icon;
        button.arrow = true;
        button.help = help;
        return button;
    }
}
