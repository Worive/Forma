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
    private List<Tool> favorites;
    private final Consumer<List<Tool>> saveFavorites;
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
        int opacity, boolean shortcuts, Set<ViewportPart> viewport) {

        public static final Interface DEFAULT = new Interface(
            1,
            356,
            7,
            false,
            false,
            75,
            true,
            Set.of(ViewportPart.CUBE, ViewportPart.TOOL_LABEL, ViewportPart.HANDLES, ViewportPart.ISOLATE));

        public Interface {
            viewport = Set.copyOf(viewport);
        }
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
        this.hints = hints;
        this.favorites = favorites.stream()
            .filter(CATALOG::contains)
            .distinct()
            .collect(Collectors.toUnmodifiableList());
        this.saveFavorites = saveFavorites;
        this.savePresetSlots = savePresetSlots;
        System.arraycopy(presets, 0, this.presets, 0, Math.min(this.presets.length, presets.length));
    }

    /** In pin order, independent of the catalog's search ranking. */
    public List<Tool> favorites() {
        return favorites;
    }

    public void toggleFavorite(Tool tool) {
        if (!CATALOG.contains(tool)) return;
        List<Tool> updated = new ArrayList<>(favorites);
        if (!updated.remove(tool)) updated.add(tool);
        favorites = List.copyOf(updated);
        saveFavorites.accept(favorites);
    }

    public static boolean canSavePreset(Tool tool) {
        return tool == Tool.SHAPE || tool == Tool.PAINT || tool == Tool.SMOOTH || tool == Tool.SCULPT;
    }

    public static boolean canSavePreset(EditorState state) {
        if (!canSavePreset(state.tool)) return false;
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
