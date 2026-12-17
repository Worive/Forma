package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.worive.forma.common.api.OutputPattern;

/** Workspace appearance, favorite tools, tool hints and saved brush and shape presets. */
public final class ToolPreferences {

    public static final List<Tool> CATALOG = Collections.unmodifiableList(
        Arrays.stream(Tool.values())
            .filter(tool -> tool != Tool.NONE)
            .collect(Collectors.toList()));
    public static final int PRESET_SLOTS = 3;

    private final String[] presets = { "", "", "" };
    private final Consumer<String[]> savePresetSlots;
    private List<String> favoriteIds;
    private final Consumer<String[]> saveFavorites;
    /** Recent block variants and saved material sets, kept in their own config file. */
    public RecolorLibrary palettes = new RecolorLibrary(new String[0], lines -> {});
    public MaterialSets materialSets = MaterialSets.inMemory();
    public final ToolHints hints;

    public enum ViewportPart {
        TABS,
        CUBE,
        TOOL_LABEL,
        HANDLES,
        ISOLATE,
        CAMERA_VIEWS
    }

    public record Interface(int scale, int width, int sections, boolean highContrast, boolean reducedMotion,
        int opacity, int cameraSpeedSteps, boolean shortcuts, Set<ViewportPart> viewport) {

        public static final Interface DEFAULT = new Interface(
            1,
            356,
            7,
            false,
            false,
            75,
            4,
            true,
            Set.of(ViewportPart.CUBE, ViewportPart.TOOL_LABEL, ViewportPart.HANDLES, ViewportPart.ISOLATE));

        public Interface {
            viewport = Set.copyOf(viewport);
        }
    }

    public static final int LAYOUT_SLOTS = 3;
    // The first entry tracks the current workspace independently of the three explicit saves.
    private final String[] layouts = { "-", "-", "-", "-" };
    private Consumer<String[]> saveLayouts = values -> {};

    public void layouts(String[] saved, Consumer<String[]> save) {
        Arrays.fill(layouts, "-");
        System.arraycopy(saved, 0, layouts, 0, Math.min(saved.length, layouts.length));
        saveLayouts = save;
    }

    public String layout(int slot) {
        return layouts[slot];
    }

    public void saveLayout(int slot, String encoded) {
        if (encoded.equals(layout(slot))) return;
        layouts[slot] = encoded;
        saveLayouts.accept(layouts.clone());
    }

    public Interface appearance = Interface.DEFAULT;
    public Consumer<Interface> saveInterface = value -> {};

    public ToolPreferences() {
        this(new String[0], slots -> {});
    }

    public ToolPreferences(String[] presets, Consumer<String[]> savePresetSlots) {
        this(presets, savePresetSlots, new ToolHints(List.of(), seen -> {}), List.of(), tools -> {});
    }

    public ToolPreferences(String[] presets, Consumer<String[]> savePresetSlots, ToolHints hints, List<Tool> favorites,
        Consumer<List<Tool>> saveFavorites) {
        this(
            presets,
            savePresetSlots,
            hints,
            favorites.stream()
                .map(Tool::name)
                .toArray(String[]::new),
            ids -> saveFavorites.accept(favoriteTools(Arrays.asList(ids))));
    }

    public ToolPreferences(String[] presets, Consumer<String[]> savePresetSlots, ToolHints hints, String[] ids,
        Consumer<String[]> saveFavorites) {
        this.hints = hints;
        this.favoriteIds = Arrays.stream(ids)
            .filter(id -> favoriteTool(id) != null)
            .distinct()
            .collect(Collectors.toUnmodifiableList());
        this.saveFavorites = saveFavorites;
        this.savePresetSlots = savePresetSlots;
        System.arraycopy(presets, 0, this.presets, 0, Math.min(this.presets.length, presets.length));
    }

    /** Plain tool names remain valid. A suffix identifies an operation independently of its display label. */
    public List<String> favoriteIds() {
        return favoriteIds;
    }

    private static Tool favoriteTool(String id) {
        int split = id.indexOf('.');
        String name = split < 0 ? id : id.substring(0, split);
        for (Tool tool : CATALOG) if (tool.name()
            .equals(name)) return tool;
        return null;
    }

    private static List<Tool> favoriteTools(List<String> ids) {
        return ids.stream()
            .map(ToolPreferences::favoriteTool)
            .distinct()
            .collect(Collectors.toUnmodifiableList());
    }

    public List<Tool> favorites() {
        return favoriteTools(favoriteIds);
    }

    public void toggleFavorite(Tool tool) {
        toggleFavorite(tool.name());
    }

    public void toggleFavorite(String id) {
        if (favoriteTool(id) == null) return;
        List<String> updated = new ArrayList<>(favoriteIds);
        if (!updated.remove(id)) updated.add(id);
        favoriteIds = List.copyOf(updated);
        saveFavorites.accept(favoriteIds.toArray(String[]::new));
    }

    public static boolean canSavePreset(Tool tool) {
        return tool == Tool.SHAPE || tool == Tool.PAINT
            || tool == Tool.SMOOTH
            || tool == Tool.SCULPT
            || tool == Tool.DEFORM;
    }

    public static boolean canSavePreset(EditorState state) {
        if (state.detaching() || state.editingSection() || !canSavePreset(state.tool)) return false;
        if (state.tool == Tool.DEFORM) return FormulaPreset.valid(state);
        if (state.tool != Tool.PAINT) return true;
        if (!state.weightedFill) return state.material != null;
        for (EditorState.MixEntry entry : state.fillMix) {
            if (entry.weight < 1 || entry.weight > OutputPattern.MAX_WEIGHT) return false;
        }
        return !state.fillMix.isEmpty();
    }

    public Tool presetTool(int slot) {
        return ToolPreset.tool(presets[slot]);
    }

    public void savePreset(int slot, EditorState state) {
        if (!canSavePreset(state)) return;
        presets[slot] = ToolPreset.capture(state);
        savePresetSlots.accept(presets.clone());
    }

    public Tool loadPreset(int slot, EditorState state, List<Material> materials) {
        return ToolPreset.apply(presets[slot], state, materials);
    }
}
