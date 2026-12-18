package com.worive.forma.client.ui.workspace;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SharedSection;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.editor.ToolPreferences.ViewportPart;
import com.worive.forma.client.ui.core.Drag;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.ScrollBar;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Resource;
import com.worive.forma.common.api.BuildBackend.Progress;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.WorldControls;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;

public final class Workspace {

    public record Shortcut(String keys, String action) {}

    /**
     * A schematic file under the schematics folder, named by its path relative to it, or one that could not be read
     * when {@code error} is set. {@code missing} counts registry entries this game lacks; {@code mods} are the
     * registry namespaces of its blocks. {@code thumbnail} is an image handle for {@link Paint#image}, or null.
     */
    public record Schematic(String name, int width, int height, int length, long blocks, long modified, String error,
        Notes notes, List<String> mods, int missing, Object thumbnail, boolean favorite, boolean versioned) {

        public Schematic(String name, int width, int height, int length, long blocks, long modified, String error,
            Notes notes, List<String> mods, int missing, Object thumbnail) {
            this(name, width, height, length, blocks, modified, error, notes, mods, missing, thumbnail, false, false);
        }

        public String folder() {
            int slash = name.lastIndexOf('/');
            return slash < 0 ? "" : name.substring(0, slash);
        }

        public String title() {
            return name.substring(name.lastIndexOf('/') + 1);
        }

        public Schematic {
            mods = List.copyOf(mods);
        }

        public static Schematic unreadable(String name, long modified, String error) {
            return new Schematic(name, 0, 0, 0, 0, modified, error, Notes.NONE, List.of(), 0, null);
        }

        /** A plain file name without a folder or extension, so saves stay in the schematics folder. */
        public static boolean validName(String name) {
            return !name.isEmpty() && name.length() <= 64
                && name.equals(name.trim())
                && !name.startsWith(".")
                && !name.endsWith(".")
                && name.chars()
                    .noneMatch(c -> c < ' ' || "/\\:*?\"<>|".indexOf(c) >= 0);
        }

        /** A listed name: valid names joined by {@code /} for files in subfolders. */
        public static boolean validPath(String path) {
            if (path.isEmpty() || path.length() > 1024) return false;
            for (String part : path.split("/", -1)) if (!validName(part)) return false;
            return true;
        }
    }

    /** What the Forma sidecar of a schematic adds to the file: who made it, what it is, and how to find it. */
    public record Notes(String author, String description, List<String> tags) {

        public static final Notes NONE = new Notes("", "", List.of());

        public Notes {
            tags = List.copyOf(tags);
        }

        /** Tags from comma-separated text, trimmed, without blanks or case-insensitive repeats. */
        public static List<String> tags(String text) {
            List<String> tags = new ArrayList<>();
            for (String tag : text.split(",")) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty() && tags.stream()
                    .noneMatch(trimmed::equalsIgnoreCase)) tags.add(trimmed);
            }
            return tags;
        }

        public boolean empty() {
            return author.isEmpty() && description.isEmpty() && tags.isEmpty();
        }
    }

    /** The screen that embeds the workspace and owns the world view, camera, and placement gestures. */
    public interface Host {

        void frameSelection();

        void frameBox(Cuboid box);

        /** Moves the camera, and the player that follows it. Returns why it could not, or an empty string. */
        String navigate(Navigation.Move move);

        void exit();

        default Runnable gameMenu() {
            return null;
        }

        /** Whether a camera drag currently owns the pointer. */
        boolean cameraCaptured();

        void pasteClipboard();

        default boolean ordinaryBlock(BlockVariant variant) {
            return false;
        }

        /** Start aiming without confirming an existing pin. */
        default boolean resumePaste() {
            return false;
        }

        default void editCompleted() {}

        boolean pastePinned();

        void discardPaste();

        /** Empty unless a placement gesture needs to explain why it cannot be applied. */
        String placementStatus();

        /** Footer hints for the active tool and gesture. */
        List<Shortcut> contextualShortcuts();

        default String originalKey() {
            return "";
        }

        /** One line on how to use a tool, shown the first time it is selected. */
        default String toolHint(Tool tool) {
            return "";
        }

        String facing();

        default float cameraYaw() {
            return 0;
        }

        default float cameraPitch() {
            return 45;
        }

        /** Turns the camera to the given look direction. */
        default void lookAlong(float yaw, float pitch) {}

        default EditorState.CameraView saveView() {
            return null;
        }

        default void restoreView(EditorState.CameraView view) {}

        default int dimension() {
            return 0;
        }

        /** The block at a position, or null when its chunk is not available to the editor. */
        BlockVariant blockAt(BlockPos pos);

        default java.util.Set<BlockVariant> partsAt(BlockPos pos) {
            return null;
        }

        /** Whether the mask accepts the loaded block at a position. */
        default boolean maskAllows(BlockMask mask, BlockPos pos) {
            return true;
        }

        /** Which cells hold a placement up. Unloaded cells are not solid. */
        default Navigation.Space ground() {
            return (x, y, z) -> false;
        }

        /** Schematic files, newest first. */
        default Future<List<Schematic>> schematics(boolean namesOnly) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default void openHeightmapsFolder() throws IOException {
            throw new IOException("Heightmaps need an open world");
        }

        default void exportHeightmap(String name, Cuboid box) throws IOException {
            throw new IOException("Heightmaps need an open world");
        }

        default BlockClipboard importHeightmap(String name, int layers, BlockVariant block) throws IOException {
            throw new IOException("Heightmaps need an open world");
        }

        default void openSchematicsFolder() throws IOException {
            throw new IOException("Schematics need an open world");
        }

        /**
         * Saves the clipboard with its notes and a thumbnail. Returns a warning for partial success, otherwise an empty
         * string.
         */
        default String saveSchematic(String name, Notes notes, boolean overwrite) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        /** Reads a schematic and its missing registry entries before changing the clipboard. */
        default int machineId(BlockClipboard.Cell cell) {
            return 0;
        }

        default SchematicImport readSchematic(String name) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default void favoriteSchematic(String name, boolean favorite) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default List<Long> schematicVersions(String name) throws IOException {
            return List.of();
        }

        default SchematicImport readSchematicVersion(String name, long version) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default void restoreSchematic(String name, long version) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default boolean previewSchematic(BlockClipboard clipboard, Rect area, float yaw, float pitch, float zoom) {
            return false;
        }

        default void closeSchematicPreview() {}

        default Future<List<Schematic>> trashedSchematics() throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default void deleteSchematic(Schematic schematic) throws IOException {
            throw new IOException("Schematics need an open world");
        }

        default void recoverSchematic(Schematic schematic) throws IOException {
            throw new IOException("Schematics need an open world");
        }
    }

    private enum SettingsTab {

        INTERFACE("Interface"),
        VIEWPORT("Viewport"),
        KEYBINDINGS("Keybindings");

        final String title;

        SettingsTab(String title) {
            this.title = title;
        }
    }

    private enum BlockPick {
        NONE,
        SAMPLE,
        JUMP
    }

    private enum Panel {

        SELECTION,
        TOOL,
        MATERIAL,
        MASK,
        ADVANCED,
        BLOCKS,
        HISTORY;

        int headerHeight(int inspectorHeight) {
            return this == TOOL && inspectorHeight >= 400 ? 32 : Theme.CONTROL_HEIGHT;
        }
    }

    private static final int MIN_OPACITY = 25, MAX_OPACITY = 100;
    private static final long TOOLTIP_DELAY = 500;
    private static final int GAP = 6;
    private static final int BAR_HEIGHT = 29;
    private static final int TOP_HEIGHT = 34;
    private static final int GUIDE_HEIGHT = 42;
    private static final int HEADER_INSET = 8;
    private static final int COMMAND_GAP = 12;
    private static final int COMMAND_SIZE = 26;
    private static final int HISTORY_COMMANDS = 3;
    private static final int WORDMARK_X = 31;
    private static final int VERSION_X = 92;
    private static final double VERSION_CHARACTER_WIDTH = 6.6;
    private static final int VERSION_INSET = 7;
    private static final int SECTION_INSET = 10;
    private static final int SECTION_GRIP = 6;
    private static final int MIN_SECTION_BODY = 36;
    private static final int FOOTER_INSET = 9;
    private static final int FLIGHT_SPEED_WIDTH = 284;
    private static final int ACTION_HEIGHT = 66;
    private static final int MIN_INSPECTOR = 256;
    private static final int MIN_COLOR_BROWSER = 260;
    private static final int MIN_COLOR_INSPECTOR = 284;
    private static final int MIN_COLOR_WORLD = 330;
    private static final int INSPECTOR_SCROLL_GUTTER = 8;
    private static final int MIN_WORLD = 110;
    private static final int SPLIT = 5;
    private static final int[] SCALES = { 85, 100, 115, 130, 150 };
    private static final int MIN_WORKSPACE_WIDTH = 960;
    private static final int MIN_WORKSPACE_HEIGHT = 540;

    private final EditorState state;
    private final Widget root = new Widget() {

        @Override
        protected void draw(Paint paint, Input input) {
            drawChrome(paint);
        }
    };
    public final Input input;
    private final Widget world = root.add(new Widget());
    private final ViewportDimensions dimensions;
    private final Button before, after, undo, redo, undoWorld, redoWorld;
    private final RecolorArea recolorArea;
    private final RecolorBrowser colorBrowser;
    private final Widget colorDock = root.add(new Widget());
    public final ViewportTabs views = root.add(new ViewportTabs());
    private Drag worldDrag;
    private final Widget commands = root.add(new Widget());
    private final Widget versionBadge = commands.add(new Widget() {

        @Override
        protected void draw(Paint paint, Input input) {
            int width = Math.min(bounds.width, paint.measure(version, Face.KEYCAP) + 2 * VERSION_INSET);
            Rect badge = new Rect(bounds.x, bounds.y, width, bounds.height);
            Theme.surface(paint, badge, Theme.ACTIVE, Theme.LINE);
            paint.label(
                version,
                new Rect(badge.x + VERSION_INSET, badge.y, badge.width - 2 * VERSION_INSET, badge.height),
                Theme.ACCENT,
                Face.KEYCAP,
                Align.CENTER);
        }

        @Override
        public String tooltip(int x, int y) {
            return version;
        }
    });
    private final Widget utilities = root.add(new Widget());
    private final ToolPalette rail;
    private final MaterialColumn materialColumn;
    private final MaterialShelf shelf;
    private final List<Material> materials;
    private final ToolPreferences toolPreferences;
    private final Widget sidebar = root.add(new Widget());
    private final PanelHost inspectorContent = sidebar.add(new PanelHost() {

        @Override
        protected int scrollForFocus(int delta) {
            int before = inspectorScroll;
            inspectorScroll = clamp(before + delta, 0, inspectorOverflow);
            return inspectorScroll - before;
        }
    });
    private final ScrollBar inspectorBar;
    private final List<Button> commandButtons = new ArrayList<>();
    private final List<CommandMenu> menus = new ArrayList<>();
    private final List<Shortcut> allShortcuts;
    private final Widget inspectorActions = sidebar.add(new Widget());
    private final Map<Panel, Button> sections = new EnumMap<>(Panel.class);
    private final Map<Panel, SectionBody> sectionBodies = new EnumMap<>(Panel.class);
    private final EnumSet<Panel> expanded = EnumSet.of(Panel.SELECTION, Panel.TOOL, Panel.MATERIAL);
    private final SelectionList regionRows;
    private final Button closePicker;
    private final OutputPatternInspector output;
    private final SelectionBlocks selectionBlocks;
    private Rect blockRows = Rect.EMPTY;
    private final Widget pickerMenu = popup();
    private final PickerFrame pickerFrame;
    private final Button weatherButton;
    private final Button closeWorld;
    private final Toasts toasts = new Toasts();
    private final SchematicBrowser schematicBrowser;
    private boolean returnToSchematicAfterPicking;
    private final ViewCube cube;
    private int announced;
    private final Button stopJob;
    private final Button shortcutsButton;
    private final Button closeShortcuts;
    private final Slider speed;
    private final Button maskButton;
    private final MaskPanel maskPanel;
    private final SelectionModifierMenu selectionModifier;
    private final CameraViewsMenu cameraViews;
    private final HeightmapMenu heightmaps;
    private final SelectionLibrary library;
    private final SavedBuilds savedBuilds;
    private final SlotMenu toolPresets;
    private final SharedFormula sharedFormula;
    private final SlotMenu layoutSlots;
    private final WorkspaceDocks docks;
    private final CommandMenu view;
    private final HistoryList history;
    private final WorldPropertiesPanel worldProperties;
    private final MaterialPalette palette;
    private final ToolInspector inspector;
    private final Button brushOutput;
    private final Split inspectorSplit;
    private final Widget settings = popup();
    private final KeybindingsMenu keybindings;
    private final Widget shortcutsMenu = popup();
    private final Widget worldMenu = popup();
    private final ShortcutList shortcutsList;
    private final NumberFormat numbers = NumberFormat.getIntegerInstance(Locale.ROOT);
    private final BuildActions builds;
    private final Host host;
    private final String version;

    private Rect coordinates = Rect.EMPTY;
    private Rect hints = Rect.EMPTY;
    private Rect notice = Rect.EMPTY;
    private String tooltipText = "";
    private long tooltipSince;
    private Rect viewport = Rect.EMPTY;
    private int preferredInspector = 356;
    private int recolorWidth;
    private int inspectorWidth;
    private int maxInspector;
    private Panel resizedSection;
    private int sectionSpace;
    private int inspectorScroll, inspectorOverflow;
    private final Widget review = popup();
    private final Button confirmReview, cancelReview;
    private Runnable reviewedAction;
    private String reviewText = "";
    private boolean reviewingCleanup;
    private String fillReviewMask;
    private int openSectionCount;
    private int minSectionBody;
    private boolean showInspector = true;
    private boolean focusMode;
    private BlockPick blockPick = BlockPick.NONE;
    private boolean labeledCommands;
    private int scaleIndex = 1;
    private int scaleLimit = SCALES.length - 1;
    private boolean showShortcuts = true;
    private final List<Button> appearanceControls = new ArrayList<>();

    private enum Guide {
        NONE,
        FILL,
        ROAD
    }

    private Guide guide = Guide.NONE;
    private boolean guideComplete;
    private BuildRequest completedFill;
    private BlockMask completedMask;
    private int guideStartSerial;
    private Panel revealPanel;
    private final Button startGuide, guideAction, guideApply, endGuide;
    private final Button recovery;
    private final Button contextViews, isolate, presets, sets, changeOutput, handles, frameRegion, frameGroup;

    private record FillStart(BuildRequest.Fill.Mode mode, boolean weighted, boolean replacing) {}

    private FillStart pickingFromBox;
    private final Widget cutMenu = popup();
    private final Button cutaway, cutAxis, cutFlip, cutReset, cutSingle, cutBack, cutForward;
    private final TextField cutLayers;
    private final Widget recentHistory = popup();
    private final HistoryList recentRows;
    private final Button fullHistory;
    private SettingsTab settingsTab = SettingsTab.INTERFACE;
    private final EnumSet<ViewportPart> viewportParts = EnumSet.noneOf(ViewportPart.class);
    private final List<Button> viewportControls = new ArrayList<>();
    private final Button restoreHints;
    private final Button[] settingsTabs = new Button[SettingsTab.values().length];
    private final Button[] scaleButtons = new Button[SCALES.length];
    private Slider settingsSpeed;
    private final Slider opacity;
    private Button settingsClose;
    private Button settingsReset;
    private Button settingsDone;
    private Keybindings keybindingModel;
    private Tool hintTool;
    private long hintHistory;
    private long hintSelection;
    private final Button hintClose;

    public Workspace(Host host, EditorState state, BuildActions builds, WorldControls worldActions,
        List<Material> materials, ToolPreferences toolPreferences, List<Shortcut> allShortcuts,
        TextEdit.Clipboard clipboard, String version) {
        input = new Input(root, clipboard);
        this.host = host;
        cube = new ViewCube(host::cameraYaw, host::cameraPitch, host::lookAlong);
        this.version = version;
        this.state = state;
        this.builds = builds;
        announced = builds.resultSerial();
        this.materials = materials;
        this.toolPreferences = toolPreferences;
        state.recolor.library = toolPreferences.palettes;
        restoreInterface(toolPreferences.appearance);
        this.allShortcuts = allShortcuts;
        selectionBlocks = new SelectionBlocks(state.selection, host::blockAt, materials, numbers);
        rail = root.add(new ToolPalette(state, input, clipboard, this::selectTool, toolPreferences));
        palette = pickerMenu.add(
            new MaterialPalette(
                state,
                input,
                clipboard,
                materials,
                numbers,
                toolPreferences.materialSets,
                selectionBlocks,
                toasts,
                this::beginPickingBlock,
                () -> {
                    pickingFromBox = null;
                    finishPickingBlock();
                }));
        colorBrowser = colorDock.add(palette.recolor);
        world.dropAccepts = drag -> !state.recolor.limiting() && drag.payload() instanceof Material m
            && overSelection()
            && (state.tool == Tool.RECOLOR ? colorBrowser.accepts(m)
                : state.tool == Tool.FILL && !state.fillingNearest()
                    && !state.usesFillMix()
                    && drag != worldDrag
                    && builds.canCopy()
                    && host.placementStatus()
                        .isEmpty());
        world.dropped = drag -> {
            Material m = (Material) drag.payload();
            if (state.tool == Tool.RECOLOR) colorBrowser.put(m, true);
            else {
                pickingFromBox = null;
                state.material = m;
                state.original = false;
                palette.used(m);
                reveal(Panel.MATERIAL);
            }
        };
        recolorArea = root.add(
            new RecolorArea(
                state,
                palette,
                numbers,
                this::selectTool,
                () -> keys("Cancel or pause workspace"),
                text -> toasts.push(Toasts.Kind.INFO, text, null, null)));
        before = root.add(new Button("Before", null, () -> state.original = true));
        after = root.add(new Button("After", null, () -> {
            state.original = false;
            state.fillDifferences = false;
        }));
        before.active = () -> state.original;
        before.keycap = host::originalKey;
        after.active = () -> !state.original && !state.fillDifferences;
        before.centerLabel = after.centerLabel = true;
        before.help = "Show the original building. Hold the comparison key for a temporary look.";
        pickerFrame = new PickerFrame(pickerMenu);
        closePicker = action(pickerMenu, "", Icon.CLOSE, "Close block picker", input::closePopup);
        schematicBrowser = new SchematicBrowser(
            host,
            builds,
            input,
            clipboard,
            toasts,
            numbers,
            palette,
            () -> returnToSchematicAfterPicking = true);
        selectionModifier = new SelectionModifierMenu(builds, input, clipboard, host::maskAllows);
        library = new SelectionLibrary(state, input, clipboard);
        savedBuilds = new SavedBuilds(input, builds, state, materials, () -> selectTool(Tool.SHAPE), host);
        cameraViews = new CameraViewsMenu(state.cameraViews, host, input, clipboard);
        heightmaps = new HeightmapMenu(state, builds, host, input, clipboard, toasts);
        toolPresets = new SlotMenu(
            "Tool presets",
            "Save settings",
            "Load",
            ToolPreferences.PRESET_SLOTS,
            input,
            slot -> toolPreferences.presetTool(slot) == null ? ""
                : toolPreferences.presetTool(slot).title + keyHint("Recall tool preset " + (slot + 1)),
            slot -> toolPreferences.savePreset(slot, state),
            this::recallPreset,
            () -> ToolPreferences.canSavePreset(state));
        sharedFormula = new SharedFormula(state, input, toasts);
        toolPresets.footer(sharedFormula.actions);
        inspectorBar = inspectorContent.add(
            new ScrollBar(
                () -> inspectorScroll,
                () -> inspectorOverflow,
                value -> inspectorScroll = clamp(value, 0, inspectorOverflow),
                2,
                4,
                false));
        inspectorBar.keyboardStep = 32;
        section(Panel.SELECTION, () -> state.recolor.limiting() ? "Area" : "Selection", this::selectionLabel);
        section(Panel.TOOL, () -> state.tool.title, () -> {
            Cuboid pending = state.pending();
            return pending == null ? "" : "Preview · " + SelectionToolInspector.blocks(numbers, pending.volume());
        });
        output = new OutputPatternInspector(state, input, clipboard, palette);
        materialColumn = root.add(new MaterialColumn());
        shelf = materialColumn.add(new MaterialShelf(state, input, clipboard, palette, materials));
        brushOutput = inspectorActions.add(new Button("", null, output::browseBlocks));
        brushOutput.label = () -> state.usesFillMix() ? "Add output block" : "Choose output block";
        brushOutput.centerLabel = true;
        section(
            Panel.MATERIAL,
            () -> state.tool == Tool.SHAPE && state.pathMode && state.deck != null ? "Deck"
                : replacing() ? "To" : "Material",
            this::materialDetail);
        sectionBodies.get(Panel.MATERIAL)
            .add(output);
        section(
            Panel.MASK,
            () -> "Mask",
            () -> state.globalMask.active() ? (state.maskTool()
                .masked() || state.tool == Tool.BIOME && state.regenerate) && state.usesMask()
                    ? state.globalMask.label()
                    : state.maskTool()
                        .masked() && state.mask() != null ? "Reserves only" : "Ignored"
                : "");
        section(
            Panel.BLOCKS,
            () -> state.tool == Tool.INSPECT ? "Block distribution" : "Blocks",
            () -> showsSelectionBlocks() ? selectionBlocks.types() : "");
        section(
            Panel.ADVANCED,
            () -> "Advanced",
            () -> (state.settleEdits ? "Settle" : "")
                + (state.tool == Tool.FILL && state.replacing && state.replaceKeepOrientation ? " Keep facing" : ""));
        section(Panel.HISTORY, () -> "History", () -> {
            int count = builds.timeline().entries.size();
            return count == 0 ? "" : numbers.format(count);
        });
        regionRows = sectionBodies.get(Panel.SELECTION)
            .add(new SelectionList(state, numbers, host, toasts));
        confirmReview = action(review, "Confirm", null, "Apply the reviewed change", () -> {
            input.closePopup();
            reviewedAction.run();
        });
        confirmReview.danger = true;
        confirmReview.quiet = false;
        confirmReview.centerLabel = true;
        cancelReview = action(review, "Cancel", null, "Keep the world unchanged", input::closePopup);
        cancelReview.quiet = false;
        cancelReview.centerLabel = true;
        inspector = sectionBodies.get(Panel.TOOL)
            .add(
                new ToolInspector(
                    state,
                    input,
                    clipboard,
                    palette,
                    builds,
                    host::pasteClipboard,
                    host::pastePinned,
                    host::discardPaste,
                    host::placementStatus,
                    numbers,
                    inspectorActions,
                    this::selectTool,
                    (text, action) -> reviewEdit(text, action, state.tool == Tool.CLEANUP),
                    sectionBodies.get(Panel.ADVANCED),
                    host,
                    problem -> toasts.push(Toasts.Kind.WARNING, problem, null, null),
                    () -> schematicBrowser.open(true),
                    () -> schematicBrowser.open(false),
                    () -> schematicBrowser.pick((name, picked) -> {
                        if (state.scatterSources.size() < BuildRequest.ScatterSchematics.MAX_SOURCES)
                            state.scatterSources.add(new EditorState.ScatterSource(name, picked));
                    }),
                    () -> builds.linkStack(
                        materials,
                        () -> !closed && state.tool == Tool.STACK && previewProblem().isEmpty(),
                        () -> selectTool(Tool.SHAPE)),
                    this::sectionProblem,
                    this::fixFill,
                    () -> host.contextualShortcuts()
                        .stream()
                        .filter(
                            shortcut -> shortcut.action()
                                .equals(applyAction()))
                        .map(Shortcut::keys)
                        .findFirst()
                        .orElse(""),
                    this::applyFill,
                    () -> startGuide(Guide.FILL),
                    this::fillSelection,
                    this::repeatSelection));
        maskPanel = sectionBodies.get(Panel.MASK)
            .add(new MaskPanel(state, clipboard, palette));
        history = sectionBodies.get(Panel.HISTORY)
            .add(new HistoryList(builds, host::frameBox));

        recentRows = recentHistory.add(new HistoryList(builds, host::frameBox));
        fullHistory = action(recentHistory, "Open full history", Icon.DISCLOSE, "Review edits and recovery", () -> {
            input.closePopup();
            expanded.add(Panel.HISTORY);
            inspectorScroll = Integer.MAX_VALUE;
            focusMode = false;
            showInspector = true;
            history.focusCurrent(input);
        });
        fullHistory.centerLabel = true;
        recovery = action(recentHistory, "", Icon.UNDO, "Recover the last edit", () -> {
            input.closePopup();
            builds.recoverResult();
        });
        recovery.label = () -> builds.canRecoverResult()
            ? builds.recoveryLabel() + (historyOwner() != HistoryOwner.WORLD ? " world edit · " : " · ")
                + builds.resultMessage()
            : builds.resultMessage();
        recovery.enabled = builds::canRecoverResult;
        recovery.disabledHelp = builds::resultMessage;
        undo = command(Icon.UNDO, "Undo the last edit", () -> navigate(true));
        undo.enabled = () -> canNavigate(true);
        redo = command(Icon.REDO, "Redo the next edit", () -> navigate(false));
        redo.enabled = () -> canNavigate(false);
        command(Icon.CLOCK, "Recent edits and recovery", () -> input.openPopup(recentHistory));
        Button sample = command(Icon.SAMPLE, "Sample a block from the world", () -> {
            blockPick = sampling() ? BlockPick.NONE : BlockPick.SAMPLE;
            input.focus(null);
        });
        sample.active = this::sampling;
        Button copy = command(Icon.COPY, "Copy selected blocks", builds::copy);
        copy.enabled = () -> builds.canCopy() && host.placementStatus()
            .isEmpty();
        copy.disabledHelp = inspector::copyProblem;
        Button clear = command(Icon.CLEAR, "Clear selection", state::clearSelection);
        clear.enabled = () -> (state.selection.count() > 0 || state.first != null) && host.placementStatus()
            .isEmpty();
        Button frame = command(Icon.FRAME, "Frame selection", host::frameSelection);
        frame.enabled = () -> state.selection.count() > 0;

        weatherButton = action(utilities, "", Icon.WEATHER, "World properties", this::openWorldProperties);
        weatherButton.active = () -> input.popupOpen(worldMenu);
        Button toggleInspector = action(utilities, "", Icon.RIGHT_PANEL, "Toggle inspector", () -> {
            showInspector = focusMode || !showInspector;
            focusMode = false;
        });
        toggleInspector.active = () -> sidebar.visible;
        shortcutsButton = action(
            utilities,
            "Shortcuts",
            Icon.KEYS,
            "Show and rebind workspace shortcuts",
            this::toggleShortcuts);
        shortcutsButton.face = Face.TITLE;
        shortcutsButton.iconPixels = 15;
        shortcutsButton.padding = 5;
        shortcutsButton.label = () -> shortcutsButton.bounds.width < 136 ? "" : "Shortcuts";
        shortcutsButton.keycap = () -> shortcutsButton.bounds.width < 136 ? "" : "?";
        Button openSettings = action(
            utilities,
            "",
            Icon.SETTINGS,
            "Workspace settings",
            () -> input.openPopup(settings));
        Button closeWorkspace = action(utilities, "", Icon.CLOSE, "Close workspace", host::exit);

        updateHistoryHelp();
        sample.help += keyHint("Sample block");
        copy.help += keyHint("Copy selection");
        frame.help += keyHint("Frame selection");

        handles = action(
            root,
            "Handles",
            null,
            "Cycle visible transform handles" + keyHint("Cycle transform handles")
                + "\nResize by dragging a face or edge. Turn rings around the chosen pivot.",
            state::cycleHandles);
        handles.quiet = false;
        handles.label = () -> (state.frame.local ? "Local · " : "Handles · ") + switch (state.handles) {
            case ALL -> "All";
            case MOVE -> "Move";
            case RESIZE -> "Resize";
            case ROTATE -> "Rotate";
        };
        contextViews = action(root, "Views", Icon.FRAME, "Saved camera views", cameraViews::open);
        isolate = action(
            root,
            "Isolate",
            null,
            "Show and pick only selected blocks across tools. Placement tools can still extend outside the selection.",
            () -> {
                if (state.isolated) {
                    if (state.recolor.task() == RecolorSession.Task.ISOLATE) state.recolor.restore(state.selection);
                    state.isolated = false;
                } else {
                    state.guides.cutaway.reset(Cuboid.span(state.selection.outlines()));
                    state.isolationLoading = true;
                    state.isolated = true;
                }
            });
        var cut = state.guides.cutaway;
        cutaway = action(
            root,
            "Cutaway",
            null,
            "Hide outer layers without changing the selection",
            () -> input.openPopup(cutMenu));
        cutaway.quiet = false;
        cutaway.centerLabel = true;
        cutaway.active = () -> cut.layers() > 0 || cut.single();
        cutAxis = action(cutMenu, "", null, "Cycle the cut axis", cut::nextAxis);
        cutAxis.label = () -> "Hide " + cut.label();
        cutFlip = action(cutMenu, "Flip", null, "Cut from the opposite side", cut::flip);
        cutReset = action(cutMenu, "Reset", null, "Show every selected layer", () -> {
            cut.layers(0);
            cut.single(false);
        });
        cutSingle = action(
            cutMenu,
            "Single layer",
            null,
            "Show only the layer at the cut. The selection stays intact.",
            () -> cut.single(!cut.single()));
        cutSingle.label = cut::layerLabel;
        cutSingle.active = cut::single;
        cutBack = action(cutMenu, "−", null, "Hide one fewer layer", () -> cut.layers(cut.layers() - 1));
        cutForward = action(cutMenu, "+", null, "Hide one more layer", () -> cut.layers(cut.layers() + 1));
        cutBack.enabled = () -> cut.layers() > 0;
        cutForward.enabled = () -> cut.layers() < cut.limit();
        cutLayers = cutMenu.add(NumberText.field(cut::layers, cut::layers, 0, cut::limit, input, clipboard));
        cutLayers.help = "Layers to hide from this side";
        isolate.quiet = contextViews.quiet = false;
        isolate.centerLabel = true;
        isolate.active = () -> state.isolated;
        isolate.label = () -> state.isolated ? "Show world" : "Isolate";
        isolate.enabled = () -> state.isolated || isolationProblem().isEmpty();
        isolate.disabledHelp = this::isolationProblem;
        frameGroup = action(
            root,
            "Frame group",
            Icon.FRAME,
            "Fit the entire repeated build in view",
            () -> host.frameBox(state.shapeBounds(state.shapePin)));
        frameRegion = action(inspectorContent, "", Icon.FRAME, "Frame selected region", host::frameSelection);
        frameRegion.centerLabel = true;
        presets = action(
            inspectorContent,
            "Presets",
            null,
            "Save or load brush, shape or formula settings in three slots",
            () -> input.openPopup(toolPresets));
        changeOutput = action(
            inspectorContent,
            "Change output",
            null,
            "Choose the replacement block",
            palette::openOutput);
        changeOutput.face = Face.SMALL;
        changeOutput.centerLabel = true;
        changeOutput.padding = 3;
        sets = action(inspectorContent, "Sets", null, "Saved material sets", output::openSets);
        presets.quiet = sets.quiet = false;
        presets.centerLabel = sets.centerLabel = true;
        presets.face = sets.face = Face.SMALL;
        CommandMenu file = new CommandMenu("File", 40);
        file.item("World properties", Icon.WEATHER, weatherButton);
        file.item("Workspace settings", Icon.SETTINGS, openSettings);
        startGuide = inspector.startGuide;
        startGuide.enabled = () -> guideProblem().isEmpty();
        startGuide.disabledHelp = this::guideProblem;
        startGuide.quiet = false;
        startGuide.primary = true;
        startGuide.centerLabel = true;
        guideApply = root.add(inspector.fillAction(inspector::applyRegionTool));
        guideApply.label = () -> filled() ? "Filled" : inspector.fillLabel();
        guideApply.enabled = () -> reviewingFill() && inspector.canApplyFill();
        guideApply.disabledHelp = () -> filled() ? "Fill complete" : inspector.fillHelp();
        guideApply.primary = true;
        guideApply.quiet = false;
        guideApply.centerLabel = true;
        guideAction = action(root, "", null, "", this::advanceGuide);
        guideAction.label = this::guideActionLabel;
        guideAction.enabled = () -> !builds.busy() && (!guideComplete || canUndoGuide());
        guideAction.quiet = false;
        guideAction.centerLabel = true;
        endGuide = action(root, "End guide", null, "Leave the world and selection as they are", () -> endGuide(false));
        endGuide.label = () -> guideComplete ? "Done" : "End guide";
        endGuide.quiet = false;
        endGuide.centerLabel = true;
        Button firstEdit = file.item("Guide first edit", Icon.FILL, () -> {
            if (guiding()) endGuide(false);
            else startGuide(Guide.FILL);
        });
        firstEdit.label = () -> guiding() ? "End guide" : "Guide first edit";
        firstEdit.enabled = () -> guiding() || guideProblem().isEmpty();
        firstEdit.disabledHelp = this::guideProblem;
        Button road = file.item("Road guide", Icon.SHAPE, () -> startGuide(Guide.ROAD));
        road.enabled = () -> !guiding() && shapeProblem().isEmpty();
        road.disabledHelp = () -> guiding() ? "End the current guide first" : shapeProblem();
        file.separator();
        Runnable gameMenu = host.gameMenu();
        if (gameMenu != null)
            file.item("Game menu", Icon.CLOCK, gameMenu).keycap = () -> keys("Cancel or pause workspace");
        file.item("Close workspace", Icon.CLOSE, closeWorkspace);
        CommandMenu edit = new CommandMenu("Edit", 42);
        edit.popupWidth = () -> historyOwner() != HistoryOwner.WORLD ? 260 : 228;
        Button recent = edit.item("Review recent edits", Icon.CLOCK, () -> input.openPopup(recentHistory));
        recent.label = () -> historyOwner() != HistoryOwner.WORLD ? "World edit history" : "Review recent edits";
        Button undoItem = edit.item("Undo", Icon.UNDO, undo);
        undoItem.keycap = () -> keys("Undo");
        undoItem.label = () -> historyOwner().label(true);
        Button redoItem = edit.item("Redo", Icon.REDO, redo);
        redoItem.keycap = () -> keys("Redo");
        redoItem.label = () -> historyOwner().label(false);
        undoWorld = edit.item("Undo world edit", Icon.UNDO, builds::undo);
        undoWorld.enabled = () -> canNavigateWorld(true);
        redoWorld = edit.item("Redo world edit", Icon.REDO, builds::redo);
        redoWorld.enabled = () -> canNavigateWorld(false);
        undoItem.disabledHelp = undo.disabledHelp = () -> historyOwner().disabledHelp(true);
        redoItem.disabledHelp = redo.disabledHelp = () -> historyOwner().disabledHelp(false);
        Button revise = edit.item("Revise last shape or path", Icon.SHAPE, () -> {
            selectTool(Tool.SHAPE);
            builds.reopenShape();
        });
        revise.help = "Edit the pins or dimensions. The world stays unchanged until you apply.";
        revise.disabledHelp = () -> shapeProblem().isEmpty() ? builds.revisionProblem() : shapeProblem();
        revise.enabled = () -> revise.disabledHelp.get()
            .isEmpty();
        Button saved = edit.item("Saved builds…", Icon.SHAPE, savedBuilds::open);
        saved.help = "Reopen or copy a shape or path in this dimension.";
        saved.disabledHelp = this::shapeProblem;
        saved.enabled = () -> shapeProblem().isEmpty();
        Button clearHistory = edit.item("Clear history", Icon.CLOSE, () -> {
            int count = builds.timeline().entries.size();
            reviewEdit(
                "Remove " + count
                    + (count == 1 ? " edit" : " edits")
                    + " from Undo and Redo? The world stays unchanged.",
                builds::clearHistory,
                false);
        });
        clearHistory.enabled = builds::canClearHistory;
        edit.separator();
        Button copySelection = edit.item("Copy selection", Icon.COPY, copy);
        copySelection.keycap = () -> keys("Copy selection");
        copySelection.disabledHelp = copy.disabledHelp;
        Button repeat = edit.item("Repeat selection…", Icon.SHAPE, this::repeatSelection);
        repeat.enabled = () -> sectionProblem().isEmpty();
        repeat.disabledHelp = this::sectionProblem;
        Button paste = edit.item("Paste clipboard", Icon.CLIPBOARD, host::pasteClipboard);
        paste.disabledHelp = inspector::pasteProblem;
        paste.enabled = () -> builds.canPaste() && host.placementStatus()
            .isEmpty();
        paste.keycap = () -> keys("Preview clipboard");
        edit.separator();
        edit.item("Sample block", Icon.SAMPLE, sample).keycap = () -> keys("Sample block");
        Button cycle = edit.item("Cycle aimed block metadata", Icon.SAMPLE, builds::cycleBlock);
        cycle.enabled = builds::canCycleBlock;
        cycle.keycap = () -> keys("Cycle aimed block metadata");
        CommandMenu select = new CommandMenu("Select", 54);
        select.item("Named selections…", Icon.BOX, library::open);
        select.item("Select", Icon.BOX, () -> selectTool(Tool.BOX)).keycap = () -> keys("Select tool");
        select.item(Tool.POLYGON.title, Icon.POLYGON, () -> selectTool(Tool.POLYGON));
        select.item(Tool.WAND.title, Icon.WAND, () -> selectTool(Tool.WAND));
        select.item(Tool.SHAPE_SELECT.title, Icon.SHAPE_SELECT, () -> selectTool(Tool.SHAPE_SELECT));
        select.separator();
        select.item(
            "Undo selection",
            Icon.UNDO,
            inspector.undoSelection).disabledHelp = inspector.undoSelection.disabledHelp;
        Button redoSelection = select.item("Redo selection", Icon.REDO, state.selection::redo);
        redoSelection.enabled = () -> state.selection.canRedo() && builds.canNavigateSelection()
            && host.placementStatus()
                .isEmpty();
        select.item("Frame selection", Icon.FRAME, frame).keycap = () -> keys("Frame selection");
        select.item("Clear selection", Icon.CLEAR, clear);
        select.item("Modify selection…", Icon.BOX, () -> input.openPopup(selectionModifier)).enabled = () -> builds
            .canModifySelection()
            && host.placementStatus()
                .isEmpty();
        select.separator();
        select.item("Settle loose blocks", Icon.SCULPT, builds::settle).enabled = () -> builds.canSettle()
            && host.placementStatus()
                .isEmpty();
        Button unsupported = select.item("Remove unsupported blocks", Icon.ERASE, builds::removeUnsupported);
        unsupported.enabled = () -> builds.canSettle() && host.placementStatus()
            .isEmpty();
        unsupported.help = "Undoably removes unsupported vanilla signs, ladders, and torches in the selection";
        CommandMenu schematics = new CommandMenu("Schematics", 88);
        Button saveSchematic = schematics.item("Save as schematic…", Icon.COPY, () -> schematicBrowser.open(true));
        saveSchematic.enabled = () -> builds.clipboard() != null;
        saveSchematic.disabledHelp = () -> ToolInspector.NEED_CLIPBOARD;
        Button browse = schematics.item("Browse schematics…", Icon.SEARCH, () -> schematicBrowser.open(false));
        Button architecture = schematics.item("Architecture only", Icon.CLIPBOARD, () -> {
            BlockClipboard before = builds.clipboard();
            if (!builds.toggleArchitecture(host::ordinaryBlock)) {
                toasts.push(Toasts.Kind.WARNING, "No architecture left. Clipboard unchanged.", null, null);
                return;
            }
            // Filtering preserves the source bounds and transform, so the pin remains valid.
            if (state.pasteAnchor == null || !placingPaste()) host.discardPaste();
            String summary = builds.architectureOnly()
                ? "Devices protected · " + (before.cells.size() - builds.clipboard().cells.size())
                    + " blocks skipped"
                    + (before.entities.isEmpty() ? "" : " · " + before.entities.size() + " entities skipped")
                : "Original clipboard restored";
            toasts.push(Toasts.Kind.INFO, summary, null, null);
        });
        architecture.label = () -> builds.canRestoreOriginal() ? "Restore original clipboard"
            : builds.architectureOnly() ? "Saved shell · Devices protected" : "Architecture only";
        architecture.enabled = () -> builds.clipboard() != null && !builds.busy()
            && !state.movePending()
            && (!builds.architectureOnly() || builds.canRestoreOriginal());
        architecture.disabledHelp = () -> builds.architectureOnly() && !builds.canRestoreOriginal()
            ? "Devices protected. The original clipboard is unavailable in this file."
            : builds.clipboard() == null ? ToolInspector.NEED_CLIPBOARD : "Finish the edit first";
        architecture.help = "Switch the clipboard for Paste and Save. Omit block entities, GT machines and entities. "
            + "Paste protects existing devices, even when pasting air. "
            + "Restore before copying or loading another build.";
        Button shareSection = schematics.item("Copy section code", Icon.COPY, this::copySectionCode);
        shareSection.enabled = () -> input.clipboard != null && state.editingSection() && !state.detaching();
        shareSection.disabledHelp = () -> "Open an editable section with Repeat selection or Saved builds";
        shareSection.help = "Copy the section, material roles and spacing as text without world coordinates";
        Button receiveSection = schematics.item("Preview section code", Icon.SHAPE, this::pasteSectionCode);
        receiveSection.enabled = () -> input.clipboard != null && sectionProblem().isEmpty()
            && state.selection.activeBox() != null;
        receiveSection.disabledHelp = this::sectionProblem;
        receiveSection.help = "Start an independent editable group at the minimum corner of your active selection";
        Button heightmap = schematics.item("Heightmap…", Icon.FRAME, heightmaps::open);
        heightmap.enabled = () -> guideProblem().isEmpty();
        heightmap.disabledHelp = this::guideProblem;
        heightmap.help = "Save a box as a PNG or preview terrain from an image";
        schematics.separator();
        schematics.item("Open Clipboard tool", Icon.CLIPBOARD, () -> selectTool(Tool.CLIPBOARD));
        CommandMenu navigate = new CommandMenu("Navigate", 74);
        navigate.item("Camera views…", Icon.CAMERA, cameraViews::open);
        navigate.separator();
        for (Navigation.Move move : Navigation.Move.values()) {
            Icon icon = switch (move) {
                case JUMP -> Icon.FRAME;
                case THRU -> Icon.THROUGH;
                case ASCEND -> Icon.UP;
                case DESCEND -> Icon.DOWN;
                case CEIL -> Icon.CEILING;
                case UNSTUCK -> Icon.UNSTUCK;
            };
            Button destination = move == Navigation.Move.JUMP
                ? navigate.item("Jump to block…", icon, () -> blockPick = BlockPick.JUMP)
                : navigate.item(move.label, icon, () -> navigate(move));
            destination.keycap = () -> keys(move.label);
        }
        view = new CommandMenu("View", 48);
        Button ortho = view.item("Orthographic", null, () -> state.guides.orthographic = !state.guides.orthographic);
        ortho.checkbox = true;
        ortho.active = () -> state.guides.orthographic;
        ortho.help = "Keep parallel edges parallel · scroll to zoom";
        view.separator();
        Button focus = view.item("Focus mode", null, this::toggleFocusMode);
        focus.checkbox = true;
        focus.active = () -> focusMode;
        focus.keycap = () -> keys("Focus mode");
        focus.enabled = () -> !guiding();
        focus.disabledHelp = () -> "Finish the guide first";
        Button multiple = view.item("Multiple viewports", null, () -> togglePart(ViewportPart.TABS));
        multiple.checkbox = true;
        multiple.enabled = () -> !focusMode;
        multiple.disabledHelp = () -> "Leave focus mode first";
        multiple.active = () -> viewportParts.contains(ViewportPart.TABS);
        Button differences = view.popup.add(new Button("Preview differences", null, () -> {
            input.closePopup();
            state.fillDifferences = !state.fillDifferences;
        }) {

            @Override
            public String tooltip(int x, int y) {
                String hold = keys("Hold for preview differences");
                String original = host.originalKey();
                return (hold.isEmpty() ? "" : "Hold for differences\t" + hold + "\n")
                    + (original.isEmpty() ? "" : "Hold for original\t" + original + "\n")
                    + help;
            }
        });
        differences.quiet = true;
        differences.iconPixels = 20;
        differences.checkbox = true;
        differences.active = () -> state.fillDifferences;
        differences.keycap = () -> keys("Toggle preview differences");
        differences.help = "Complete target previews only\n+ Add     ⇄ Replace     − Remove";
        // Keep the label intact when the toggle is rebound to a longer chord.
        view.popupWidth = () -> Math.max(
            272,
            228 + 7 * differences.keycap.get()
                .length());
        view.separator();
        view.item("Toggle inspector", Icon.RIGHT_PANEL, toggleInspector);
        Button railToggle = view.item("", Icon.PREVIOUS, rail.collapse::press);
        railToggle.label = () -> rail.collapse.help;
        railToggle.enabled = () -> rail.visible && rail.collapse.visible;
        layoutSlots = new SlotMenu(
            "Workspace layouts",
            "Save this layout",
            "Load",
            ToolPreferences.LAYOUT_SLOTS,
            input,
            this::layoutLabel,
            slot -> saveLayout(slot + 1),
            slot -> loadLayout(slot + 1),
            () -> true);
        addLayoutChoices();

        CommandMenu guides = new CommandMenu("Guides", 60);
        Button align = guides.item("Snap to edges", null, () -> state.guides.snap = !state.guides.snap);
        align.checkbox = true;
        align.active = () -> state.guides.snap;
        align.help = "Align edges and centers with a selection or the blocks under the pointer.";
        Button step = guides.setting("Drag step", Icon.STEP, state.guides::cycleDragStep);
        step.label = () -> "Drag step · " + state.guides.dragStep()
            + (state.guides.dragStep() == 1 ? " block" : " blocks");
        step.help = "Cycle handle movement by 1, 2, 4, 8 or 16 blocks from the grab point.";
        Button grid = guides.setting("World grid", null, () -> {
            state.guides.worldGrid = !state.guides.worldGrid;
            if (state.guides.worldGrid && state.guides.dragStep() == 1) state.guides.cycleDragStep();
        });
        grid.help = "Align handles to world multiples of the drag step";
        grid.checkbox = true;
        grid.active = () -> state.guides.worldGrid;
        Button borders = guides.setting("Chunk borders", null, state.guides::toggleBorders);
        borders.checkbox = true;
        borders.active = () -> state.guides.chunkBorders;
        borders.help = "Show the 16-block grid at the selection floor or the targeted block";
        Button chunkSnap = guides.setting("Snap resize to chunks", null, state.guides::toggleChunkSnap);
        chunkSnap.checkbox = true;
        chunkSnap.active = () -> state.guides.chunkSnap;
        chunkSnap.help = "Snap horizontal resize handles to chunk boundaries. Height keeps the normal drag step.";
        Button plane = guides.item("Construction plane", null, state.guides::togglePlane);
        plane.checkbox = true;
        plane.active = () -> state.guides.pickingPlane || state.guides.plane != null;
        plane.help = "Choose a face, then aim anywhere on its plane. Choose again to clear.";

        inspectorSplit = root.add(new Split());

        closeWorld = action(worldMenu, "", Icon.CLOSE, "Close world properties", input::closePopup);
        worldProperties = worldMenu.add(new WorldPropertiesPanel(worldActions, input));
        closeShortcuts = action(shortcutsMenu, "", Icon.CLOSE, "Close shortcuts", input::closePopup);
        shortcutsList = shortcutsMenu.add(new ShortcutList(allShortcuts));
        hintClose = action(root, "", Icon.CLOSE, "Dismiss hint", this::dismissHint);
        showHint(state.tool);
        stopJob = action(root, "Stop Job", Icon.STOP, "Stop after the current server tick", builds::stop);
        stopJob.help = "Stop after this tick. Completed writes stay in History for Undo.";
        stopJob.enabled = builds::canStop;
        stopJob.danger = true;
        dimensions = root.add(new ViewportDimensions(state, input, builds::worldHeight));
        root.add(cube);

        speed = root.add(flightSpeedSlider());
        maskButton = action(root, "", null, "Filter destination blocks", () -> {
            if (state.ignoresReservations()) state.globalMask.overrideOnce = false;
            else reveal(Panel.MASK);
        });
        maskButton.label = () -> state.ignoresReservations() ? "Protect"
            : state.globalMask.active() ? "Edit mask" : "Mask";
        maskButton.active = () -> state.mask() != null;
        maskButton.centerLabel = true;
        keybindings = new KeybindingsMenu(input, clipboard, () -> input.popupOpen(settings));
        settings.add(keybindings);
        appearance("High contrast", () -> Theme.highContrast, () -> Theme.contrast(!Theme.highContrast));
        appearance("Reduce motion", () -> state.reducedMotion, () -> state.reducedMotion = !state.reducedMotion);
        appearance("Show tool tips and shortcuts", () -> showShortcuts, () -> showShortcuts = !showShortcuts);
        viewportOption("Multiple viewports", ViewportPart.TABS);
        viewportOption("3D view cube", ViewportPart.CUBE);
        viewportOption("Tool and selection label", ViewportPart.TOOL_LABEL);
        viewportOption("Transform handles button", ViewportPart.HANDLES);
        viewportOption("Isolate button", ViewportPart.ISOLATE);
        viewportOption("Saved camera views button", ViewportPart.CAMERA_VIEWS);
        opacity = settings.add(
            new NumberSlider(
                MIN_OPACITY,
                MAX_OPACITY,
                () -> state.previewOpacity,
                value -> state.previewOpacity = value,
                false).format(1, "%"));
        for (SettingsTab choice : SettingsTab.values()) {
            Button tab = action(settings, choice.title, null, "", () -> {
                keybindings.stopCapture();
                settingsTab = choice;
            });
            tab.quiet = false;
            tab.tool = true;
            tab.active = () -> settingsTab == choice;
            settingsTabs[choice.ordinal()] = tab;
        }
        settingsSpeed = settings.add(flightSpeedSlider());
        for (int i = 0; i < SCALES.length; i++) {
            int choice = i;
            Button option = action(settings, SCALES[i] + "%", null, "", () -> scaleIndex = choice);
            option.centerLabel = true;
            option.active = () -> scaleIndex == choice;
            scaleButtons[i] = option;
        }
        restoreHints = action(settings, "Restore hints", null, "Show first-use tips for every tool again", () -> {
            showShortcuts = true;
            toolPreferences.hints.reset();
            showHint(state.tool);
            input.closePopup();
        });
        docks = new WorkspaceDocks(
            root,
            shelf,
            maskPanel,
            history,
            new ClipboardPanel(host, state, builds::clipboard, paste, saveSchematic, browse, architecture),
            new WorkspaceLayout(Panel.values().length));
        root.add(toasts);
        loadLayout(0);
        settingsReset = action(settings, "Reset to defaults", null, "", () -> {
            resetLayout();
            restoreInterface(ToolPreferences.Interface.DEFAULT);
        });
        settingsDone = settings.add(new Button("Done", null, input::closePopup));
        settingsDone.primary = true;
        settingsDone.centerLabel = true;
        settingsClose = action(settings, "", Icon.CLOSE, "Close settings", input::closePopup);
    }

    /** Lets the player rebind actions; without it Shortcuts falls back to the read-only list. */
    public void keybindings(Keybindings model) {
        keybindingModel = model;
        keybindings.model(model);
    }

    public boolean capturingKey() {
        return keybindings.capturing();
    }

    public void cancelCapture() {
        keybindings.stopCapture();
    }

    public void captureKey(int code, boolean control, boolean shift, boolean alt) {
        keybindings.capture(code, (control ? 1 : 0) | (shift ? 2 : 0) | (alt ? 4 : 0));
    }

    public void navigate(Navigation.Move move) {
        blockPick = BlockPick.NONE;
        String problem = host.navigate(move);
        if (!problem.isEmpty()) toasts.push(Toasts.Kind.INFO, problem, null, null);
    }

    /** The first chord bound to a workspace action, or nothing when it is unbound. */
    private String keys(String action) {
        for (Shortcut shortcut : allShortcuts) {
            if (!shortcut.action()
                .equals(action)) continue;
            String first = shortcut.keys()
                .split(" / ")[0];
            return first.equals("Unbound") ? "" : first;
        }
        return "";
    }

    private String keyHint(String action) {
        String keys = keys(action);
        return keys.isEmpty() ? "" : " (" + keys + ")";
    }

    private void openWorldProperties() {
        worldProperties.resetDraft();
        input.openPopup(worldMenu);
    }

    private void beginPickingBlock() {
        input.openPopup(pickerMenu);
        palette.focusSearch();
    }

    private void finishPickingBlock() {
        if (input.popupOpen(pickerMenu)) input.closePopup();
    }

    public BuildSection sectionPreview() {
        return input.popupOpen(pickerMenu) ? palette.previewSection() : state.section();
    }

    public boolean previewingTrim() {
        return input.popupOpen(pickerMenu) && palette.browsingTrim();
    }

    /** A frame-local override. Closing or replacing the popup immediately restores the committed request. */
    public Material materialPreview(int x, int y, long nowMillis) {
        if (input.popupOpen(pickerMenu)) return palette.preview(x, y, nowMillis);
        return colorBrowser.preview(x, y, nowMillis);
    }

    private void section(Panel panel, Supplier<String> title, Supplier<String> detail) {
        Button header = new Button("", null, () -> toggleSection(panel)) {

            @Override
            protected void draw(Paint paint, Input input) {
                int x = bounds.x;
                int y = bounds.y;
                boolean tool = panel == Panel.TOOL;
                int accent = ToolStyle.color(state.tool);
                int surface = tool ? Theme.CHROME : Theme.SECTION;
                paint.fill(bounds, input.hovered(this) ? Theme.HOVER : surface);
                if (tool) paint.fill(new Rect(x, y, 3, bounds.height), accent);
                paint.fill(new Rect(x, bounds.bottom() - 1, bounds.width, 1), Theme.LINE);
                Icon arrow = expanded.contains(panel) ? Icon.CHEVRON : Icon.DISCLOSE;
                arrow.draw(paint, x + SECTION_INSET, y + (bounds.height - 12) / 2, 12, Theme.MUTED);
                String value = detail.get();
                int detailWidth = Math.min(bounds.width / 2, paint.monoWidth(value));
                int end = bounds.right() - SECTION_INSET
                    - (panel == Panel.MATERIAL && sets.visible ? changeOutput.visible ? 170 : 60
                        : panel == Panel.SELECTION && frameRegion.visible ? 32
                            : panel == Panel.TOOL && presets.visible ? 80 : 0);
                int left = x + SECTION_INSET + 17;
                if (tool) {
                    ToolStyle.icon(state.tool)
                        .draw(paint, left, y + (bounds.height - 20) / 2, 20, accent);
                    left += 26;
                }
                paint.label(
                    title.get(),
                    new Rect(left, y, end - left - detailWidth - 8, bounds.height),
                    Theme.TEXT,
                    panel == Panel.TOOL ? Face.TOOL_TITLE : Face.TITLE,
                    Align.LEFT);
                paint.label(
                    value,
                    new Rect(end - detailWidth, y, detailWidth, bounds.height),
                    Theme.MUTED,
                    Face.MONO,
                    Align.RIGHT);
                if (input.focusVisible(this)) Theme.focus(paint, bounds);
            }

            @Override
            public String tooltip(int x, int y) {
                return (expanded.contains(panel) ? "Collapse " : "Expand ") + title.get();
            }
        };
        SectionBody body = new SectionBody(panel, title);
        if (panel == Panel.HISTORY) inspectorContent.add(body.grip);
        sections.put(panel, inspectorContent.add(header));
        sectionBodies.put(panel, inspectorContent.add(body));
        if (panel != Panel.HISTORY) inspectorContent.add(body.grip);
    }

    private String materialDetail() {
        if (changeOutput.visible) return "";
        if (!expanded.contains(Panel.MATERIAL)) return output.summary();
        // Keep the destination visible when only the section heading fits above the pinned action.
        if (replacing() && output.bounds.bottom() > inspectorContent.bounds.bottom()) return output.summary();
        return "";
    }

    private void fixFill(ToolInspector.FillFix fix) {
        switch (fix) {
            case SELECT -> selectTool(Tool.BOX);
            case SOURCE, TARGET -> reveal(Panel.TOOL);
            case MASK -> reveal(Panel.MASK);
            case OUTPUT -> {
                if (state.usesFillMix()) reveal(Panel.MATERIAL);
                else palette.openOutput();
            }
        }
    }

    private void reveal(Panel panel) {
        focusMode = false;
        showInspector = true;
        expanded.add(panel);
        sectionBodies.get(panel).scroll = 0;
        revealPanel = panel;
    }

    private void toggleSection(Panel panel) {
        if (expanded.remove(panel)) return;
        expanded.add(panel);
        // Opening a heading at the bottom of a scrolled inspector should expose its controls.
        if (inspectorContent.bounds.bottom() - sections.get(panel).bounds.bottom() < MIN_SECTION_BODY) {
            revealPanel = panel;
        }
    }

    private Button command(Icon icon, String help, Runnable run) {
        Button button = action(commands, "", icon, help, run);

        button.centerLabel = true;
        commandButtons.add(button);
        return button;
    }

    private static Button action(Widget parent, String label, Icon icon, String help, Runnable run) {
        Button button = parent.add(new Button(label, icon, run));
        button.quiet = true;
        button.help = help;
        return button;
    }

    static Widget popup() {
        return new Widget() {

            @Override
            protected void draw(Paint paint, Input input) {
                Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
            }
        };
    }

    private String isolationProblem() {
        return state.selection.count() == 0 ? "Select a region first" : previewProblem();
    }

    private boolean closed;

    public void close() {
        closed = true;
        state.globalMask.inspecting = state.globalMask.overrideOnce = false;
    }

    private void copySectionCode() {
        String code = SharedSection.copy(state);
        if (code.isEmpty()) {
            toasts.push(Toasts.Kind.WARNING, "Section too complex to share", null, null);
            return;
        }
        try {
            input.clipboard.write(code);
            if (code.equals(input.clipboard.read())) {
                toasts.push(Toasts.Kind.SUCCESS, "Section code copied · Send the text to another builder", null, null);
                return;
            }
        } catch (RuntimeException unavailable) {
            // Minecraft can also silently ignore writes. Both failures need the same feedback.
        }
        toasts.push(Toasts.Kind.WARNING, "Clipboard unavailable · Section code not copied", null, null);
    }

    private void pasteSectionCode() {
        String text;
        try {
            text = input.clipboard.read();
        } catch (RuntimeException unavailable) {
            toasts.push(Toasts.Kind.WARNING, "Clipboard unavailable", null, null);
            return;
        }
        try {
            SharedSection.preview(
                text,
                state.selection.activeBox().min,
                materials,
                builds.worldHeight(),
                state,
                () -> selectTool(Tool.SHAPE));
            host.frameBox(state.shapeBounds(state.shapePin));
        } catch (IllegalArgumentException invalid) {
            toasts.push(Toasts.Kind.ERROR, invalid.getMessage(), null, null);
        }
    }

    private void repeatSelection() {
        Tool from = state.tool;
        builds.repeatSelection(
            materials,
            () -> !closed && state.tool == from
                && previewProblem().isEmpty()
                && !state.symmetry.active()
                && !state.globalMask.active()
                && !state.settleEdits,
            () -> selectTool(Tool.SHAPE),
            host::frameBox);
    }

    private String sectionProblem() {
        return builds.canCopy() ? buildProblem() : "Select a region first";
    }

    private String buildProblem() {
        if (!builds.canWrite()) return "Finish the current edit first";
        if (state.globalMask.active() || state.settleEdits || state.symmetry.active())
            return "Turn off masks, settling and symmetry first";
        return shapeProblem();
    }

    private String shapeProblem() {
        return state.pausedBuild() ? "Return to Shape & Path to place or clear the draft first" : guideProblem();
    }

    private String guideProblem() {
        return builds.busy() ? "Wait for the current edit" : previewProblem();
    }

    private String previewProblem() {
        if (state.first != null || state.editPin != null
            || state.movePending()
            || state.shapePinned()
            || !state.polygon.isEmpty()
            || state.solidCenter != null
            || state.stackPivot != null
            || state.gradientPicking != 0
            || state.symmetryPicking
            || !host.placementStatus()
                .isEmpty())
            return "Finish or cancel the current preview first";
        return "";
    }

    private boolean guiding() {
        return guide != Guide.NONE;
    }

    private void startGuide(Guide next) {
        focusMode = false;
        guide = next;
        guideStartSerial = builds.resultSerial();
        guideComplete = false;
        if (next == Guide.ROAD) {
            selectTool(Tool.SHAPE);
            state.setPathStyle(EditorState.PathStyle.ROAD);
            expanded.add(Panel.MATERIAL);
        } else selectTool(Tool.BOX);
        dismissHint();
    }

    private boolean canUndoGuide() {
        return guiding() && builds.resultSerial() != guideStartSerial
            && builds.canRecoverResult()
            && (guide == Guide.ROAD ? builds.completedRoad() : builds.completedFill());
    }

    private String guideActionLabel() {
        if (guide == Guide.ROAD) {
            if (guideComplete) return "Undo road";
            return state.material == null ? "Choose block" : "Change block";
        }
        if (guideComplete) return "Undo first edit";
        if (state.selection.count() == 0) return "Return to Select";
        return reviewingFill() ? "Change block" : "Choose fill block";
    }

    private boolean filled() {
        return guide == Guide.FILL && guideComplete;
    }

    private boolean reviewingFill() {
        return guide == Guide.FILL && !guideComplete
            && pickingFromBox == null
            && state.selection.count() > 0
            && state.first == null
            && state.tool == Tool.FILL
            && !state.replacing
            && !state.weightedFill
            && state.fillMode == BuildRequest.Fill.Mode.VOLUME;
    }

    private void endGuide(boolean undone) {
        boolean finished = filled();
        guide = Guide.NONE;
        if (finished && state.tool == Tool.FILL) {
            selectTool(Tool.BOX);
            inspector.afterFirstEdit(undone);
        }
    }

    private void advanceGuide() {
        if (guideComplete) builds.recoverResult();
        else if (guide == Guide.ROAD || reviewingFill()) palette.openOutput();
        else if (state.selection.count() == 0 || state.first != null) selectTool(Tool.BOX);
        else fillSelection(false);
    }

    private void fillSelection(boolean replace) {
        FillStart previous = new FillStart(state.fillMode, state.weightedFill, state.replacing);
        selectTool(Tool.FILL);
        state.replacing = replace;
        state.original = false;
        expanded.add(Panel.MATERIAL);
        if (replace && !state.replaceSources.isEmpty()) return;
        pickingFromBox = previous;
        if (replace) inspector.chooseSource();
        else {
            state.fillMode = BuildRequest.Fill.Mode.VOLUME;
            state.weightedFill = false;
            palette.openOutput();
        }
    }

    // The popup closes at the start of a drag. Wait for the drop before treating it as cancellation.
    private void restoreCancelledFill() {
        if (pickingFromBox == null || input.popupOpen(pickerMenu) || input.dragging() != null) return;
        state.fillMode = pickingFromBox.mode();
        state.weightedFill = pickingFromBox.weighted();
        state.replacing = pickingFromBox.replacing();
        pickingFromBox = null;
        if (state.tool == Tool.FILL) selectTool(Tool.BOX);
    }

    public void recallPreset(int slot) {
        int previousSize = state.brushSize;
        Tool tool = toolPreferences.loadPreset(slot, state, materials);
        if (tool != null) {
            // Presets decode before switching tools. Keep the outgoing brush width in its own slot.
            int presetSize = state.brushSize;
            state.brushSize = previousSize;
            selectTool(tool);
            if (tool != Tool.SHAPE && (tool != Tool.DEFORM || state.formulaBrush)) state.brushSize = presetSize;
        } else toasts.push(Toasts.Kind.ERROR, "Preset " + (slot + 1) + " is empty or unavailable", null, null);
    }

    public void editBuildAt(BlockPos at) {
        String problem = at == null ? "Point at a block in your saved build" : buildProblem();
        if (!problem.isEmpty()) {
            toasts.push(Toasts.Kind.WARNING, problem, null, null);
            return;
        }
        Tool from = state.tool;
        long revision = state.selection.revision();
        builds.openAt(
            at,
            materials,
            () -> !closed && state.tool == from
                && state.selection.revision() == revision
                && previewProblem().isEmpty()
                && !state.pausedBuild()
                && !state.globalMask.active()
                && !state.settleEdits
                && !state.symmetry.active(),
            () -> selectTool(Tool.SHAPE));
    }

    public void previewCopies(String problem) {
        if (problem.isEmpty()) selectTool(Tool.STACK);
        else toasts.push(Toasts.Kind.WARNING, problem, null, null);
    }

    private enum HistoryOwner {

        WORLD(""),
        RESERVATIONS("reservation view"),
        PASTE("paste adjustment"),
        POINTS("point edit"),
        AREA("area change"),
        SELECTION("selection change"),
        MATERIAL("material change"),
        PIN("pin edit"),
        COLOR("color change"),
        FORMULA("formula edit");

        final String edit;

        HistoryOwner(String edit) {
            this.edit = edit;
        }

        String label(boolean back) {
            String verb = back ? "Undo" : "Redo";
            return this == WORLD ? verb : verb + " " + edit;
        }

        String disabledHelp(boolean back) {
            if (this == WORLD) return "";
            String reason = this == COLOR ? "No color changes left" : "No " + edit + "s to " + (back ? "undo" : "redo");
            return reason + ". Use Edit → " + (back ? "Undo" : "Redo") + " world edit.";
        }
    }

    private HistoryOwner historyOwner() {
        if (state.globalMask.inspecting) return HistoryOwner.RESERVATIONS;
        if (placingPaste() && !builds.canRestorePaste()) return HistoryOwner.PASTE;
        if (state.pointHistory()) return HistoryOwner.POINTS;
        if (state.recolor.limiting()) return HistoryOwner.AREA;
        if (state.inspectingSelection()) return HistoryOwner.SELECTION;
        if (state.tool == Tool.SHAPE && state.editingSection()) return HistoryOwner.MATERIAL;
        if (state.editingPins()) return HistoryOwner.PIN;
        if ((state.tool == Tool.RECOLOR || state.generating()) && builds.canRestorePreview()) return HistoryOwner.WORLD;
        if (state.tool == Tool.RECOLOR) return HistoryOwner.COLOR;
        if (state.generating()) return HistoryOwner.FORMULA;
        return HistoryOwner.WORLD;
    }

    private boolean canNavigateWorld(boolean back) {
        var timeline = builds.timeline();
        return builds.canNavigate(back ? timeline.undoTarget() : timeline.redoTarget());
    }

    private boolean canNavigate(boolean back) {
        return switch (historyOwner()) {
            case RESERVATIONS -> back;
            case POINTS -> !builds.busy() && state.canNavigatePoints(back);
            case PASTE -> state.pasteHistory.canNavigate(back);
            case AREA, SELECTION -> builds.canNavigateSelection()
                && (back ? state.selection.canUndo() : state.selection.canRedo());
            case MATERIAL -> !builds.busy() && state.canNavigateMaterials(back);
            case PIN -> !builds.busy() && (back ? state.canUndoPin() : state.canRedoPin());
            case COLOR -> !builds.busy() && (back ? state.recolor.canUndoColor() : state.recolor.canRedoColor());
            case FORMULA -> inspector.formula.canNavigate(back);
            case WORLD -> canNavigateWorld(back);
        };
    }

    private void navigate(boolean back) {
        switch (historyOwner()) {
            case RESERVATIONS -> state.globalMask.inspecting = false;
            case POINTS -> state.navigatePoints(back);
            case PASTE -> state.pasteHistory.navigate(back);
            case AREA, SELECTION -> {
                if (back) state.selection.undo();
                else state.selection.redo();
            }
            case MATERIAL -> state.navigateMaterials(back);
            case PIN -> state.navigatePins(back);
            case COLOR -> colorBrowser.navigateHistory(back);
            case FORMULA -> inspector.formula.navigate(back);
            case WORLD -> {
                if (back) builds.undo();
                else builds.redo();
            }
        }
    }

    private boolean placingPaste() {
        return !host.placementStatus()
            .isEmpty();
    }

    private void updateHistoryHelp() {
        HistoryOwner owner = historyOwner();
        undo.help = (owner == HistoryOwner.WORLD ? "Undo the last edit" : owner.label(true)) + keyHint("Undo");
        redo.help = (owner == HistoryOwner.WORLD ? "Redo the next edit" : owner.label(false)) + keyHint("Redo");
    }

    public void undo() {
        navigateHistory(undo);
    }

    public void redo() {
        navigateHistory(redo);
    }

    private void navigateHistory(Button command) {
        if (command.press()) return;
        String hint = command.disabledHelp.get();
        if (!hint.isEmpty() && !toasts.texts()
            .contains(hint)) toasts.push(Toasts.Kind.INFO, hint, null, null);
    }

    public boolean cancelRecolorArea() {
        if (!state.recolor.limiting()) return false;
        selectTool(Tool.RECOLOR);
        return true;
    }

    public void selectTool(Tool tool) {
        if (!tool.available) {
            if (tool != Tool.NONE) rail.inspect(tool);
            return;
        }
        if (palette.browsingOutput()) finishPickingBlock();
        if (input.popupOpen(colorBrowser)) input.closePopup();
        if (tool != Tool.RECOLOR && !state.recolor.limiting()) state.recolor.appendMode(false);
        input.focus(null);
        if (tool != Tool.CLIPBOARD) {
            if (placingPaste()) {
                state.pausePaste(builds.clipboard());
                toasts.push(Toasts.Kind.INFO, "Paste paused · Return to Paste to resume", null, null);
            }
            host.discardPaste();
        }
        inspectorScroll = 0;
        int kept = state.editingPins() && tool != Tool.SHAPE ? state.pathPoints.size() : 0;
        boolean section = state.editingSection() && tool != Tool.SHAPE;
        state.tool(tool);
        if (!state.pausedBuild()) toasts.dismissDraft();
        else if (section) {
            toasts.draft("Section paused", () -> { if (state.pausedBuild()) selectTool(Tool.SHAPE); });
        }
        if (state.ignoresReservations()) toasts.dismissSuccess();
        if (tool == Tool.CLIPBOARD && state.hasPasteDraft(builds.clipboard()) && host.resumePaste())
            state.resumePaste(builds.clipboard());
        if (kept > 0) {
            String name = state.deck == null ? "Path" : "Road";
            toasts.draft(name + " draft · " + kept + (kept == 1 ? " pin" : " pins"), () -> {
                if (!state.pausedBuild()) return;
                selectTool(Tool.SHAPE);
                state.setPathMode(true);
            });
        }
        updateHistoryHelp();
        blockPick = BlockPick.NONE;
        sectionBodies.get(Panel.TOOL).scroll = 0;
        if (!focusMode) showInspector = true;
        expanded.add(Panel.TOOL);
        if (tool == Tool.INSPECT && !state.measuring) expanded.add(Panel.BLOCKS);
        showHint(tool);
    }

    /** The first-use hint in the footer, or empty when none is showing. */
    public String activeHint() {
        return hintTool == null ? "" : host.toolHint(hintTool);
    }

    private void showHint(Tool tool) {
        boolean show = toolPreferences.hints.pending(tool) && !host.toolHint(tool)
            .isEmpty();
        hintTool = show ? tool : null;
        hintClose.visible = show;
        hintHistory = builds.timeline().entries.size();
        hintSelection = state.selection.revision();
    }

    private void dismissHint() {
        if (hintTool != null) toolPreferences.hints.dismiss(hintTool);
        hintTool = null;
        hintClose.visible = false;
        startGuide.visible = false;
    }

    /** Temporary layout override. Leave saved panel sizes, visibility and camera tabs intact. */
    public void toggleFocusMode() {
        if (guiding()) return;
        views.cancelRename();
        input.focus(null);
        focusMode = !focusMode;
    }

    public boolean leaveFocusMode() {
        if (!focusMode) return false;
        focusMode = false;
        return true;
    }

    public boolean openToolCatalog() {
        if (rail.catalogOpen()) {
            input.closePopup();
            return true;
        }
        if (input.popupOpen() || editingText()) return false;
        rail.open();
        return true;
    }

    public void toggleShortcuts() {
        Widget target = keybindingModel != null ? settings : shortcutsMenu;
        if (input.popupOpen(target)) input.closePopup();
        else if (!input.popupOpen()) {
            keybindings.stopCapture();
            if (keybindingModel != null) settingsTab = SettingsTab.KEYBINDINGS;
            input.openPopup(target);
            if (keybindingModel != null) keybindings.focusSearch();
        }
    }

    private void appearance(String title, java.util.function.BooleanSupplier value, Runnable toggle) {
        Button option = settings.add(new Button(title, null, toggle));
        option.checkbox = true;
        option.active = value;
        appearanceControls.add(option);
    }

    private void viewportOption(String title, ViewportPart part) {
        Button option = settings.add(new Button(title, null, () -> togglePart(part)));
        option.checkbox = true;
        option.active = () -> viewportParts.contains(part);
        viewportControls.add(option);
    }

    private void togglePart(ViewportPart part) {
        if (!viewportParts.remove(part)) viewportParts.add(part);
    }

    public void restoreInterface(ToolPreferences.Interface prefs) {
        scaleIndex = clamp(prefs.scale(), 0, SCALES.length - 1);
        preferredInspector = Math.max(MIN_INSPECTOR, prefs.width());
        expanded.clear();
        for (Panel panel : Panel.values()) if ((prefs.sections() & (1 << panel.ordinal())) != 0) expanded.add(panel);
        Theme.contrast(prefs.highContrast());
        state.reducedMotion = prefs.reducedMotion();
        state.cameraSpeedSteps = clamp(prefs.cameraSpeedSteps(), 2, 100);
        state.previewOpacity = clamp(prefs.opacity(), MIN_OPACITY, MAX_OPACITY);
        showShortcuts = prefs.shortcuts();
        viewportParts.clear();
        viewportParts.addAll(prefs.viewport());
    }

    private void addLayoutChoices() {
        view.separator();
        for (Resource key : Resource.values()) {
            Button pin = view.setting("Pin " + key.title, null, () -> {
                focusMode = false;
                if (!docks.layout.visible.remove(key)) docks.layout.visible.add(key);
            });
            pin.label = () -> !focusMode && docks.waitingForSpace(key) ? key.title + " · needs space"
                : "Pin " + key.title;
            pin.checkbox = true;
            pin.active = () -> docks.layout.visible.contains(key);
            pin.help = "Drag the title to dock, split or float · Drag edges to resize";
        }
        view.separator();
        for (String mode : WorkspaceLayout.MODES) {
            String name = mode.charAt(0) + mode.substring(1)
                .toLowerCase(Locale.ROOT);
            Button choice = view.setting("Tool sidebar · " + name, null, () -> rail.layoutMode(mode));
            choice.checkbox = true;
            choice.active = () -> rail.layoutMode()
                .equals(mode);
        }
        view.separator();
        view.item("Workspace layouts…", null, () -> input.openPopup(layoutSlots));
        view.item("Reset workspace layout", null, this::resetLayout).help = "Keep your saved layouts";
    }

    private String layoutLabel(int slot) {
        WorkspaceLayout saved = WorkspaceLayout.decode(toolPreferences.layout(slot + 1), Panel.values().length);
        if (saved == null) return "";
        return saved.mode + " · " + saved.visible.size() + " pinned";
    }

    private void saveLayout(int slot) {
        WorkspaceLayout current = docks.layout;
        current.mode = rail.layoutMode();
        current.collapsed = rail.collapsed();
        current.inspector = preferredInspector;
        current.recolorWidth = recolorWidth;
        current.resized = resizedSection == null ? -1 : resizedSection.ordinal();
        current.showInspector = showInspector;
        current.sections = 0;
        for (Panel panel : Panel.values()) {
            if (expanded.contains(panel)) current.sections |= 1 << panel.ordinal();
            current.heights[panel.ordinal()] = sectionBodies.get(panel).manualHeight;
        }
        toolPreferences.saveLayout(slot, current.encode());
    }

    private void loadLayout(int slot) {
        WorkspaceLayout saved = WorkspaceLayout.decode(toolPreferences.layout(slot), Panel.values().length);
        if (saved != null) applyLayout(saved);
    }

    private void resetLayout() {
        applyLayout(new WorkspaceLayout(Panel.values().length));
    }

    private void applyLayout(WorkspaceLayout saved) {
        docks.layout = saved;
        rail.layoutMode(saved.mode);
        rail.collapsed(saved.collapsed);
        preferredInspector = saved.inspector;
        showInspector = saved.showInspector;
        focusMode = false;
        recolorWidth = saved.recolorWidth;
        inspectorScroll = 0;
        resizedSection = saved.resized < 0 ? null : Panel.values()[saved.resized];
        revealPanel = null;
        expanded.clear();
        for (Panel panel : Panel.values()) {
            if ((saved.sections & (1 << panel.ordinal())) != 0) expanded.add(panel);
            SectionBody body = sectionBodies.get(panel);
            body.manualHeight = saved.heights[panel.ordinal()];
            body.scroll = 0;
        }
    }

    public void saveInterface() {
        saveLayout(0);
        int sections = 0;
        for (Panel panel : expanded) sections |= 1 << panel.ordinal();
        ToolPreferences.Interface value = new ToolPreferences.Interface(
            scaleIndex,
            preferredInspector,
            sections,
            Theme.highContrast,
            state.reducedMotion,
            state.previewOpacity,
            state.cameraSpeedSteps,
            showShortcuts,
            viewportParts);
        if (!value.equals(toolPreferences.appearance)) {
            toolPreferences.appearance = value;
            toolPreferences.saveInterface.accept(value);
        }
    }

    public double scale(int pixelsWide, int pixelsHigh) {
        // Keep the preferred step for larger windows. Recolor needs room for both panels and the world.
        scaleLimit = SCALES.length - 1;
        while (scaleLimit > 0 && (pixelsWide * 100 < MIN_WORKSPACE_WIDTH * SCALES[scaleLimit]
            || pixelsHigh * 100 < MIN_WORKSPACE_HEIGHT * SCALES[scaleLimit])) scaleLimit--;
        return SCALES[Math.min(scaleIndex, scaleLimit)] / 100.0;
    }

    String scaleNotice() {
        return scaleIndex > scaleLimit ? "Using " + SCALES[scaleLimit] + "% to fit this window" : "";
    }

    public TextField toolFilter() {
        return rail.search();
    }

    /** The text of every toast on screen. */
    public List<String> toastTexts() {
        return toasts.texts();
    }

    private NumberSlider flightSpeedSlider() {
        return new NumberSlider(2, 100, () -> state.cameraSpeedSteps, steps -> state.cameraSpeedSteps = steps, true)
            .format(4, "×");
    }

    public Slider flightSpeed() {
        return speed;
    }

    public Rect viewport() {
        return viewport;
    }

    public Rect activeViewport() {
        return views.pane(views.active());
    }

    public boolean pointsAtWorld(int x, int y) {
        return views.at(x, y) >= 0 && !docks.contains(x, y)
            && !notice.contains(x, y)
            && !toasts.bounds.contains(x, y)
            && !cube.bounds.contains(x, y)
            && !dimensions.bounds.contains(x, y)
            && !(frameGroup.visible && frameGroup.bounds.contains(x, y))
            && !(handles.visible && handles.bounds.contains(x, y))
            && !(contextViews.visible && contextViews.bounds.contains(x, y))
            && !(cutaway.visible && cutaway.bounds.contains(x, y))
            && !(isolate.visible && isolate.bounds.contains(x, y))
            && !(recolorArea.visible && recolorArea.bounds.contains(x, y))
            && !(before.visible && before.bounds.contains(x, y))
            && !(after.visible && after.bounds.contains(x, y))
            && !input.popupOpen()
            && !input.hasCapture()
            && !host.cameraCaptured();
    }

    public boolean applyRegionTool() {
        return pickingFromBox == null && !input.popupOpen() && !filled() && inspector.applyRegionTool();
    }

    public boolean sampling() {
        return blockPick == BlockPick.SAMPLE;
    }

    public boolean pickingJump() {
        return blockPick == BlockPick.JUMP;
    }

    private boolean overSelection() {
        if (state.target == null || state.selection.count() == 0) return false;
        BlockPos at = state.target.position;
        return state.selection.allows(at.x, at.y, at.z);
    }

    public void pickMaterial() {
        Material picked = palette.targetMaterial();
        if (picked != null) {
            palette.used(picked);
            if (state.usesFillMix()) output.addMaterial(picked);
            else state.material = picked;
        }
        blockPick = BlockPick.NONE;
    }

    /** Starts dragging the block under the cursor; releasing without a drag samples it as a click does. */
    public boolean beginWorldDrag(int button) {
        Material picked = palette.targetMaterial();
        if (picked == null) return false;
        worldDrag = new Drag(picked, picked.icon, picked.name, () -> {
            if (state.tool == Tool.RECOLOR) colorBrowser.put(picked, state.recolor.appending());
            else pickMaterial();
        });
        input.beginDrag(worldDrag, button);
        return true;
    }

    public boolean editingText() {
        return input.focusedWidget() instanceof TextField || input.popupOpen(library)
            || palette.editingText()
            || keybindings.editingText()
            || inspector.editingText()
            || output.editingText()
            || rail.editingText()
            || docks.editingText()
            || schematicBrowser.editingText()
            || heightmaps.editingText()
            || maskPanel.editingText(input)
            || selectionModifier.editingText();
    }

    public boolean cameraSpeedFocused() {
        return input.focused(speed);
    }

    public boolean dismissInput() {
        if (input.cancelDrag()) return true;
        if (input.popupOpen(schematicBrowser) && schematicBrowser.cancelDelete()) return true;
        if (input.closePopup()) {
            restoreCancelledFill();
            return true;
        }
        if (blockPick != BlockPick.NONE) {
            blockPick = BlockPick.NONE;
            return true;
        }
        if (!input.hasFocus() && !input.hasCapture()) return false;
        views.cancelRename();
        input.reset();
        return true;
    }

    public void scaleStep(int delta) {
        scaleIndex = clamp(scaleIndex + delta, 0, SCALES.length - 1);
    }

    private static int clamp(int n, int lo, int hi) {
        return Math.max(lo, Math.min(hi, n));
    }

    public void layout(int width, int height) {
        toasts.placement(placingPaste(), state.pasteReview != null);
        restoreCancelledFill();
        root.bounds = new Rect(0, 0, width, height);
        undoWorld.visible = redoWorld.visible = historyOwner() != HistoryOwner.WORLD;
        updateHistoryHelp();
        if (guide == Guide.ROAD && (state.tool != Tool.SHAPE || !state.pathMode || state.deck == null))
            guide = Guide.NONE;
        if (filled() && (state.tool != Tool.FILL || !java.util.Objects.equals(completedFill, builds.fillRequest())
            || !java.util.Objects.equals(completedMask, state.mask()))) guide = Guide.NONE;
        layoutHeader(width);
        layoutGuide(width);
        int top = TOP_HEIGHT + (guiding() ? GUIDE_HEIGHT : 0);
        int bottom = height - BAR_HEIGHT;
        rail.visible = !focusMode;
        boolean colors = !focusMode && showInspector
            && (state.recolor.limiting()
                || state.tool == Tool.RECOLOR && state.recolor.task() == null && state.selection.count() > 0)
            && width >= ToolPalette.ICON_WIDTH + MIN_COLOR_BROWSER + MIN_COLOR_INSPECTOR + MIN_COLOR_WORLD
            && bottom - top >= 454;
        if (rail.visible) rail.layout(width, 0, top, bottom, colors);
        else rail.bounds = Rect.EMPTY;
        materialColumn.placeOutput(rail.visible ? rail.materialArea() : Rect.EMPTY);
        recolorArea.layout(Rect.EMPTY);
        layoutInspector(width, top, bottom, colors);
        int right = sidebar.visible ? sidebar.bounds.x : width;
        int left = rail.bounds.right();
        int browserWidth = Math.min(colorBrowserWidth(width), right - left - MIN_COLOR_WORLD);
        colorDock.visible = colors && sidebar.visible && browserWidth >= MIN_COLOR_BROWSER;
        if (colorDock.visible) {
            if (input.popupOpen(colorBrowser)) input.closePopup();
            colorDock.bounds = new Rect(left, top, browserWidth, bottom - top);
            if (state.recolor.limiting()) {
                colorBrowser.layout(Rect.EMPTY);
                recolorArea.layout(colorDock.bounds);
            } else colorBrowser.layout(colorDock.bounds);
            left += browserWidth;
        } else if (input.popupOpen(colorBrowser) && state.tool == Tool.RECOLOR) {
            // At narrow widths the same browser floats instead of squeezing the viewport.
            int size = Math.min(368, width - 2 * GAP);
            colorBrowser.layout(new Rect(GAP, top, size, bottom - top));
        } else colorBrowser.layout(Rect.EMPTY);
        Rect available = new Rect(left, top, right - left, bottom - top);
        viewport = docks.arrange(available, focusMode ? width : dockWorldWidth(colors, available.width));
        materialColumn.placeShelf();
        sectionBodies.get(Panel.MASK)
            .dock(Resource.MASK, maskPanel);
        sectionBodies.get(Panel.HISTORY)
            .dock(Resource.HISTORY, history);
        world.bounds = views.layout(viewport, !focusMode && viewportParts.contains(ViewportPart.TABS));
        layoutViewControls();
        if (state.selection.count() == 0) state.isolated = false;
        rail.layoutCatalog(viewport.width >= 525 ? viewport : new Rect(0, top, width, bottom - top));
        layoutFooter(width, bottom);
        layoutPopovers(width, height, GAP);
        input.reconcileLayout();
        if (returnToSchematicAfterPicking && !input.popupOpen(pickerMenu)) {
            returnToSchematicAfterPicking = false;
            schematicBrowser.resumeReview();
        } else if (!input.popupOpen()) schematicBrowser.discardReview();
    }

    private void layoutViewControls() {
        Rect viewport = activeViewport();
        cube.visible = !focusMode && viewportParts.contains(ViewportPart.CUBE)
            && !rail.catalogOpen()
            && viewport.width >= 360
            && viewport.height >= 150;
        cube.bounds = cube.visible
            ? new Rect(viewport.right() - GAP - ViewCube.SIZE, viewport.y + GAP, ViewCube.SIZE, ViewCube.SIZE)
            : Rect.EMPTY;
        int right = cube.visible ? cube.bounds.x - GAP : viewport.right() - GAP;
        int y = viewport.y + 8;
        // Always leave a way back to the world when isolation is active.
        isolate.visible = state.isolated || (!focusMode && !state.recolor.limiting()
            && viewportParts.contains(ViewportPart.ISOLATE)
            && viewport.width > 360);
        contextViews.visible = !focusMode && viewportParts.contains(ViewportPart.CAMERA_VIEWS) && viewport.width > 620;
        handles.visible = !(state.editingSection() || state.detaching()) && !focusMode
            && viewportParts.contains(ViewportPart.HANDLES)
            && viewport.width >= 880
            && (state.tool == Tool.BOX || state.tool == Tool.MOVE
                || state.tool == Tool.SHAPE
                || state.tool == Tool.CLIPBOARD);
        right = placeViewButton(isolate, right, y, 96);
        cutaway.visible = state.isolated;
        right = placeViewButton(cutaway, right, y, 88);
        int left = Math.max(4, cutaway.bounds.right() - 280);
        cutMenu.bounds = new Rect(left, y + 32, 280, 110);
        cutAxis.bounds = new Rect(left + 6, y + 38, 90, 28);
        cutFlip.bounds = new Rect(left + 98, y + 38, 80, 28);
        cutReset.bounds = new Rect(left + 180, y + 38, 94, 28);
        cutLayers.bounds = new Rect(left + 6, y + 72, 268, 28);
        cutBack.bounds = new Rect(left + 6, y + 106, 40, 28);
        cutSingle.bounds = new Rect(left + 50, y + 106, 180, 28);
        cutForward.bounds = new Rect(left + 234, y + 106, 40, 28);
        if (input.popupOpen(cutMenu) && !input.focused(cutLayers)) {
            String layers = Integer.toString(state.guides.cutaway.layers());
            if (!layers.equals(cutLayers.value())) cutLayers.set(layers);
        }
        right = placeViewButton(contextViews, right, y, 78);
        right = placeViewButton(handles, right, y, 148);
        frameGroup.visible = state.tool == Tool.SHAPE && state.shapePin != null
            && state.groupingShape()
            && !focusMode
            && right - viewport.x > 142;
        right = placeViewButton(frameGroup, right, y, 136);
        boolean compare = (state.recolor.limiting() || state.tool == Tool.RECOLOR && state.recolor.task() == null)
            && state.recolor.active() != null
            && !rail.catalogOpen()
            && !focusMode;
        boolean fillPreview = builds.canCompareFill() && !rail.catalogOpen() && !focusMode && !filled();
        after.help = "Show the current palette without changing the world";
        before.visible = after.visible = compare && right - viewport.x >= 188;

        before.bounds = new Rect(viewport.x + 8, y, 100, 28);
        after.bounds = new Rect(viewport.x + 111, y, 72, 28);
        before.primary = state.original;
        after.primary = !state.original && !state.fillDifferences;
        dimensions.layout(
            viewport.x + 8,
            y,
            right - viewport.x - 8,
            !compare && !fillPreview
                && !guiding()
                && !state.isolated
                && !pickingJump()
                && !rail.catalogOpen()
                && host.placementStatus()
                    .isEmpty()
                && (focusMode || viewportParts.contains(ViewportPart.TOOL_LABEL)));
    }

    private static int placeViewButton(Button button, int right, int y, int width) {
        button.bounds = button.visible ? new Rect(right - width, y, width, 28) : Rect.EMPTY;
        return button.visible ? button.bounds.x - 4 : right;
    }

    private void layoutGuide(int width) {
        int y = TOP_HEIGHT + (GUIDE_HEIGHT - Theme.CONTROL_HEIGHT) / 2;
        int right = (width + Math.min(width - 24, 900)) / 2;
        endGuide.visible = guiding();
        endGuide.bounds = new Rect(right - 88, y, 88, Theme.CONTROL_HEIGHT);
        endGuide.primary = guideComplete;
        guideApply.visible = reviewingFill() || filled();
        if (guideApply.visible) guideApply.help = filled() ? "Fill complete" : inspector.fillHelp();
        guideApply.bounds = new Rect(endGuide.bounds.x - 112, y, 106, Theme.CONTROL_HEIGHT);
        guideAction.help = guideComplete ? "Restore the blocks changed by this edit"
            : guide == Guide.ROAD ? "Choose the road surface" : "Continue the first edit";
        guideAction.visible = guiding() && (guide == Guide.ROAD || guideComplete
            || state.first == null && (state.selection.count() > 0 || state.tool != Tool.BOX));
        guideAction.primary = !guideComplete && (guide == Guide.ROAD ? state.material == null : !guideApply.visible);
        // Choosing a block and committing an edit must never share a click target.
        int actionRight = guide == Guide.FILL && state.selection.count() > 0 ? guideApply.bounds.x : endGuide.bounds.x;
        guideAction.bounds = new Rect(actionRight - 154, y, 148, Theme.CONTROL_HEIGHT);
    }

    private void layoutHeader(int width) {
        int utilityButtonWidth = 27;
        int utilityGap = 3;
        int shortcutsWidth = width < 840 ? utilityButtonWidth : 136;
        int utilityWidth = shortcutsWidth + (utilities.childrenView()
            .size() - 1) * (utilityButtonWidth + utilityGap);
        utilities.bounds = new Rect(width - HEADER_INSET - utilityWidth, 0, utilityWidth, TOP_HEIGHT);
        int menuGap = 2;
        int menuWidth = menus.stream()
            .mapToInt(menu -> menu.width)
            .sum() + (menus.size() - 1) * menuGap;
        int available = utilities.bounds.x - GAP - VERSION_X - HEADER_INSET;
        int badgeWidth = Math.min(180, (int) Math.ceil(version.length() * VERSION_CHARACTER_WIDTH) + 2 * VERSION_INSET);
        labeledCommands = menuWidth <= available;
        int buttonsWidth = commandButtons.size() * COMMAND_SIZE;
        int toolbarWidth = buttonsWidth + 2 * COMMAND_GAP;
        boolean toolbar = available >= menuWidth + toolbarWidth;
        boolean compactView = !labeledCommands && available >= buttonsWidth + view.width;
        int commandWidth = labeledCommands ? menuWidth + (toolbar ? toolbarWidth : 0)
            : buttonsWidth + (compactView ? view.width : 0);
        if (badgeWidth > available - commandWidth) badgeWidth = 0;
        versionBadge.visible = badgeWidth > 2 * VERSION_INSET;
        versionBadge.bounds = new Rect(VERSION_X, 7, badgeWidth, 19);
        int brandWidth = versionBadge.bounds.right() + HEADER_INSET;
        int menuX = brandWidth;
        for (CommandMenu menu : menus) {
            menu.layout(menuX);
            menuX += menu.width + menuGap;
        }
        int commandX = toolbar ? brandWidth + menuWidth + COMMAND_GAP : brandWidth;
        int historyX = Math.min(commandX, width - 336 - HEADER_INSET);
        recovery.visible = !builds.resultMessage()
            .isEmpty() && !builds.busy();
        recovery.help = builds.resultMessage();
        int summary = recovery.visible ? 32 : 0;
        recovery.bounds = new Rect(historyX + 4, TOP_HEIGHT + 4, 328, 28);
        recentHistory.bounds = new Rect(historyX, TOP_HEIGHT, 336, 8 + 7 * HistoryList.ROW + 36 + summary);
        recentRows.bounds = new Rect(historyX + 4, TOP_HEIGHT + 4 + summary, 328, 7 * HistoryList.ROW);
        fullHistory.bounds = new Rect(historyX + 4, recentRows.bounds.bottom() + 4, 328, 28);
        for (int i = 0; i < commandButtons.size(); i++) {
            if (i == HISTORY_COMMANDS && toolbar) commandX += COMMAND_GAP;
            Button button = commandButtons.get(i);
            button.visible = toolbar || !labeledCommands;
            button.bounds = new Rect(commandX, 4, COMMAND_SIZE, COMMAND_SIZE);
            commandX += COMMAND_SIZE;
        }
        if (compactView) {
            view.layout(commandX);
            view.trigger.visible = true;
        }
        commands.bounds = new Rect(0, 0, brandWidth + commandWidth, TOP_HEIGHT);
        int x = utilities.bounds.x;
        for (Widget button : utilities.childrenView()) {
            int w = button == shortcutsButton ? shortcutsWidth : utilityButtonWidth;
            button.bounds = new Rect(x, 4, w, 26);
            x += w + utilityGap;
        }
    }

    private static int colorBrowserWidth(int width) {
        return clamp(width / 5, MIN_COLOR_BROWSER, 368);
    }

    private int dockWorldWidth(boolean colors, int available) {
        if (colors) return MIN_COLOR_WORLD;
        int full = Toasts.WIDTH + 2 * GAP;
        return guiding() ? full : clamp(available - WorkspaceLayout.MIN_WIDTH, MIN_WORLD, full);
    }

    private static class PanelHost extends Widget {

        void moveTo(Widget child, Widget destination) {
            remove(child);
            destination.add(child);
        }
    }

    /** The same fields follow the available width. Keep mixed outputs in the wider inspector. */
    private final class MaterialColumn extends Widget {

        private static final int PAD = 8, HEADER = 29, GAP = 7, MIN_SHELF = 104;
        final PanelHost controls = add(new PanelHost());

        MaterialColumn() {
            controls.visible = false;
        }

        void placeOutput(Rect area) {
            bounds = area;
            int width = area.width - 2 * PAD;
            boolean fits = width >= 196 && area.height >= HEADER + MIN_SHELF + GAP;
            int height = fits && !state.usesFillMix() ? output.leftHeight(width) : 0;
            boolean left = height > 0 && HEADER + height + 4 + MIN_SHELF <= area.height;
            if (left != controls.visible) {
                SectionBody body = sectionBodies.get(Panel.MATERIAL);
                if (left) {
                    inspectorContent.moveTo(sets, controls);
                    body.moveTo(output, controls);
                } else {
                    controls.moveTo(sets, inspectorContent);
                    controls.moveTo(output, body);
                }
                controls.visible = left;
            }
            controls.bounds = new Rect(area.x, area.y, area.width, HEADER + height);
            visible = fits;
            if (!left) return;
            sets.visible = state.tool != Tool.FLOOD;
            sets.bounds = new Rect(area.right() - PAD - 48, area.y + (HEADER - 22) / 2, 48, 22);
            output.layoutLeft(new Rect(area.x + PAD, area.y + HEADER, width, height));
        }

        void placeShelf() {
            docks.attach(Resource.MATERIALS, shelf, this, () -> remove(shelf));
            boolean pinned = docks.shown(Resource.MATERIALS);
            shelf.visible = pinned || visible;
            if (pinned || !visible) {
                visible = controls.visible;
                return;
            }
            int top = controls.visible ? output.bounds.bottom() : bounds.y + HEADER;
            int gap = Math.min(GAP, (bounds.bottom() - top - MIN_SHELF) / 2);
            if (controls.visible) top += gap;
            shelf.layoutEmbedded(new Rect(bounds.x + PAD, top, bounds.width - 2 * PAD, bounds.bottom() - top - gap));
        }

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, 0, Theme.PANEL, Theme.LINE);
            String title = !controls.visible ? "Blocks"
                : state.tool == Tool.SHAPE && state.pathMode && state.deck != null ? "Deck"
                    : replacing() ? "Replace output" : "Material";
            paint.label(
                title,
                new Rect(bounds.x + PAD, bounds.y, bounds.width - 2 * PAD, HEADER),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            if (controls.visible && !docks.shown(Resource.MATERIALS)) {
                int divider = (output.bounds.bottom() + shelf.bounds.y) / 2;
                paint.fill(new Rect(bounds.x + PAD, divider, bounds.width - 2 * PAD, 1), Theme.LINE);
            }
        }
    }

    private void layoutInspector(int width, int top, int bottom, boolean colors) {
        // Keep the result and its Undo control inside the world even with a wide saved inspector.
        int minWorld = guiding() ? Toasts.WIDTH + 2 * GAP : MIN_WORLD;
        if (colors) minWorld = MIN_COLOR_BROWSER + MIN_COLOR_WORLD;
        maxInspector = width - rail.bounds.right() - minWorld;
        int dockSpace = maxInspector - WorkspaceLayout.MIN_WIDTH;
        if (!docks.layout.visible.isEmpty() && dockSpace >= MIN_INSPECTOR && !colors) maxInspector = dockSpace;
        int preferred = preferredInspector;
        if (state.previewingRecolor()) {
            preferred = Math.max(preferred, Math.min(484, width / 3));
            // Fit both panels around half a window of world space when possible. Keep explicit resizing available.
            if (colors) {
                int space = width / 2 - rail.bounds.right() - colorBrowserWidth(width);
                preferred = Math.min(preferred, Math.max(MIN_COLOR_INSPECTOR, space));
            }
            if (recolorWidth > 0) preferred = recolorWidth;
        }
        inspectorWidth = clamp(preferred, MIN_INSPECTOR, maxInspector);
        int x = width - inspectorWidth;
        if (state.recolor.limiting() && !focusMode
            && showInspector
            && (!colors || x - rail.bounds.right() < MIN_COLOR_BROWSER + MIN_COLOR_WORLD)) {
            recolorArea.layout(new Rect(x, top, inspectorWidth, RecolorArea.COMPACT_HEIGHT));
            top += RecolorArea.COMPACT_HEIGHT;
        }
        int height = bottom - top;
        int outputHeight = (state.editingSection() || state.detaching()) || materialColumn.controls.visible ? 0
            : output.contentHeight();
        boolean showBlockRows = showsSelectionBlocks();
        EnumSet<Panel> shown = EnumSet.allOf(Panel.class);
        int browser = colors ? Math.min(colorBrowserWidth(width), x - rail.bounds.right() - MIN_COLOR_WORLD) : 0;
        int available = x - rail.bounds.right() - browser;
        if (docks.layout.fits(available, height, dockWorldWidth(colors, available))) {
            if (docks.layout.visible.contains(Resource.MASK)) shown.remove(Panel.MASK);
            if (docks.layout.visible.contains(Resource.HISTORY)) shown.remove(Panel.HISTORY);
        }
        if (state.selection.count() == 0) shown.remove(Panel.SELECTION);
        if (outputHeight == 0) shown.remove(Panel.MATERIAL);
        if (!showBlockRows) shown.remove(Panel.BLOCKS);
        if (inspector.advancedHeight() == 0) shown.remove(Panel.ADVANCED);
        EnumSet<Panel> openPanels = expanded.clone();
        openPanels.retainAll(shown);
        int actionHeight = filled() && worldProperties.physicsStatus()
            .isEmpty() ? 0 : inspector.statusOnly() || guideApply.visible ? 30 : ACTION_HEIGHT;
        int headers = 0;
        for (Panel panel : shown) headers += panel.headerHeight(height);
        int fixedHeight = actionHeight + headers + openPanels.size() * SECTION_GRIP;
        int minHeight = actionHeight + headers + shown.size() * (SECTION_GRIP + 1);
        sidebar.visible = !focusMode && showInspector
            && maxInspector >= MIN_INSPECTOR
            && (guiding() || height >= minHeight);
        inspectorSplit.visible = sidebar.visible;
        if (!sidebar.visible) {
            sidebar.bounds = Rect.EMPTY;
            return;
        }
        sidebar.bounds = new Rect(x, top, inspectorWidth, height);
        inspectorSplit.bounds = new Rect(x, top, SPLIT, height);
        inspectorActions.bounds = new Rect(x, bottom - actionHeight, inspectorWidth, actionHeight);
        inspectorContent.bounds = new Rect(x, top, inspectorWidth, height - actionHeight);
        inspectorBar.bounds = new Rect(
            width - INSPECTOR_SCROLL_GUTTER,
            top,
            INSPECTOR_SCROLL_GUTTER,
            inspectorContent.bounds.height);

        int rows = state.selection.parts()
            .size();
        int historyRows = builds.timeline().entries.size() + 1;
        // Keep controls aligned when switching between tools with and without overflow.
        int sectionWidth = inspectorWidth - INSPECTOR_SCROLL_GUTTER;
        int innerWidth = sectionWidth - 2 * Theme.INSET;
        int blocksHeight = selectionBlocks.height();
        sectionBodies.get(Panel.SELECTION).naturalHeight = Math.min(state.tool == Tool.BOX ? 4 : 3, rows)
            * SelectionList.ROW + 8;
        sectionBodies.get(Panel.MATERIAL).naturalHeight = outputHeight + 12;
        int maskHeight = maskPanel.contentHeight() + 12;
        sectionBodies.get(Panel.MASK).naturalHeight = maskHeight;
        sectionBodies.get(Panel.ADVANCED).naturalHeight = inspector.advancedHeight() + 12;
        sectionBodies.get(Panel.BLOCKS).naturalHeight = blocksHeight;
        sectionBodies.get(Panel.HISTORY).naturalHeight = Math.min(7, historyRows) * HistoryList.ROW + 8;
        int natural = 0;
        for (Panel panel : openPanels) if (panel != Panel.TOOL) natural += sectionBodies.get(panel)
            .preferredHeight();
        SectionBody tool = sectionBodies.get(Panel.TOOL);
        int room = tool.manualHeight > 0 ? tool.manualHeight : height - fixedHeight - natural;
        startGuide.visible = showShortcuts && !guiding()
            && hintTool == Tool.BOX
            && state.tool == Tool.BOX
            && state.first == null
            && state.selection.count() == 0
            && !rail.catalogOpen();
        inspector.guiding = guiding();
        int toolHeight = inspector.bodyHeight(innerWidth, room - 12);
        tool.naturalHeight = toolHeight + 12;
        if (openPanels.contains(Panel.TOOL)) natural += tool.preferredHeight();
        // Leave five rows for the tool after the other open sections take their minimums.
        int otherBodies = Math.max(0, openPanels.size() - 1);
        int minimum = 5 * Theme.CONTROL_HEIGHT + otherBodies * MIN_SECTION_BODY;
        boolean scrollDocument = guiding() || height >= 800 || height - fixedHeight < minimum;
        inspectorOverflow = scrollDocument ? Math.max(0, natural + fixedHeight - height) : 0;
        inspectorBar.visible = inspectorOverflow > 0;
        inspectorScroll = clamp(inspectorScroll, 0, inspectorOverflow);
        allocateSectionHeights(
            scrollDocument ? Math.max(natural, height - fixedHeight) : height - fixedHeight,
            openPanels);

        if (revealPanel != null) {
            int offset = 0;
            for (Panel panel : Panel.values()) {
                if (panel == revealPanel) break;
                if (shown.contains(panel)) offset += panel.headerHeight(height);
                if (openPanels.contains(panel)) offset += sectionBodies.get(panel).height + SECTION_GRIP;
            }
            inspectorScroll = Math.min(offset, inspectorOverflow);
            revealPanel = null;
        }
        frameRegion.visible = state.selection.count() > 0;
        presets.visible = !(state.editingSection() || state.detaching()) && ToolPreferences.canSavePreset(state.tool);
        if (!materialColumn.controls.visible) sets.visible = shown.contains(Panel.MATERIAL) && state.tool != Tool.FLOOD;
        changeOutput.visible = shown.contains(Panel.MATERIAL) && replacing() && !state.usesFillMix();
        int innerX = x + Theme.INSET;
        int y = top - inspectorScroll;
        blockRows = Rect.EMPTY;
        for (Panel panel : Panel.values()) {
            SectionBody body = sectionBodies.get(panel);
            Button header = sections.get(panel);
            header.visible = shown.contains(panel);
            if (!header.visible) {
                body.visible = body.grip.visible = false;
                body.bounds = Rect.EMPTY;
                continue;
            }
            boolean open = openPanels.contains(panel);
            int bodyHeight = open ? body.height : 0;
            int gripHeight = open ? SECTION_GRIP : 0;
            int headerHeight = panel.headerHeight(height);
            boolean anchored = panel == Panel.HISTORY;
            if (anchored) y = Math.max(y, inspectorContent.bounds.bottom() - headerHeight - bodyHeight - gripHeight);
            body.grip.bounds = new Rect(x, anchored ? y : y + headerHeight + bodyHeight, sectionWidth, gripHeight);
            body.grip.visible = open;
            if (anchored) y += gripHeight;
            header.bounds = new Rect(x, y, sectionWidth, headerHeight);
            if (panel == Panel.SELECTION) frameRegion.bounds = new Rect(x + sectionWidth - 36, y, 32, headerHeight);
            if (panel == Panel.TOOL)
                presets.bounds = new Rect(x + sectionWidth - 80, y + (headerHeight - 24) / 2, 68, 24);
            if (panel == Panel.MATERIAL) {
                sets.bounds = new Rect(x + sectionWidth - 60, y + (headerHeight - 22) / 2, 48, 22);
                changeOutput.bounds = new Rect(sets.bounds.x - 110, sets.bounds.y, 106, 22);
            }
            y += headerHeight;
            int listHeight = switch (panel) {
                case SELECTION -> listHeight(bodyHeight, rows, SelectionList.ROW);
                case HISTORY -> listHeight(bodyHeight, historyRows, HistoryList.ROW);
                default -> 0;
            };
            int contentHeight = switch (panel) {
                case SELECTION -> listHeight + 8;
                case TOOL -> toolHeight + 12;
                case MATERIAL -> outputHeight + 12;
                case MASK -> maskHeight;
                case ADVANCED -> inspector.advancedHeight() + 12;
                case BLOCKS -> blocksHeight;
                case HISTORY -> listHeight + 8;
            };
            body.layout(new Rect(x, y, sectionWidth, bodyHeight), contentHeight, open);
            int contentY = y - body.scroll;
            switch (panel) {
                case SELECTION -> {
                    regionRows.visible = open;
                    regionRows.layout(new Rect(innerX, contentY + 4, innerWidth, listHeight));
                }
                case TOOL -> inspector.layout(
                    new Rect(innerX, contentY + 6, innerWidth, toolHeight),
                    open,
                    root.bounds,
                    inspectorActions.bounds,
                    guideApply.visible,
                    filled());
                case MATERIAL -> {
                    if (open) output.layout(new Rect(innerX, contentY + 6, innerWidth, outputHeight));
                }
                case ADVANCED -> inspector
                    .advanced(new Rect(innerX, contentY + 6, innerWidth, inspector.advancedHeight()));
                case MASK -> {
                    maskPanel.visible = open;
                    maskPanel.layout(new Rect(innerX, contentY + 6, innerWidth, maskHeight - 12));
                }
                case BLOCKS -> {
                    if (open) blockRows = new Rect(innerX, contentY + 4, innerWidth, blocksHeight - 8);
                }
                case HISTORY -> history.bounds = new Rect(innerX, contentY + 4, innerWidth, listHeight);
            }
            y += bodyHeight + gripHeight;
        }
        brushOutput.visible = needsBrushOutput();
        brushOutput.bounds = new Rect(innerX, inspectorActions.bounds.y + 2, 166, 23);
    }

    private boolean needsBrushOutput() {
        if (materialColumn.controls.visible) return false;
        if (state.tool != Tool.PAINT && !state.generating()) return false;
        if (state.usesFillMix() ? !state.fillMix.isEmpty() : state.material != null) return false;
        if (state.symmetryPicking || !status().isEmpty() || inspector.placing()) return false;
        if (state.generating() && (builds.formulaError() != null || !state.formulaBrush
            && (state.selection.count() == 0 || state.selection.count() > BuildRequest.Formula.MAX_VOLUME)))
            return false;
        return !expanded.contains(Panel.MATERIAL) || output.bounds.y < inspectorContent.bounds.y
            || output.bounds.bottom() > inspectorContent.bounds.bottom();
    }

    private static int listHeight(int viewportHeight, int rows, int rowHeight) {
        return Math.min(rows, Math.max(1, (viewportHeight - 8) / rowHeight)) * rowHeight;
    }

    private void allocateSectionHeights(int space, EnumSet<Panel> openPanels) {
        sectionSpace = space;
        int count = openSectionCount = openPanels.size();
        if (count == 0) return;
        minSectionBody = Math.min(MIN_SECTION_BODY, space / count);
        int available = space - minSectionBody * count;
        int wanted = 0;
        for (Panel panel : openPanels) {
            SectionBody body = sectionBodies.get(panel);
            int extra = Math.max(0, body.preferredHeight() - minSectionBody);
            if (panel == resizedSection) {
                int granted = Math.min(available, extra);
                body.height = minSectionBody + granted;
                available -= granted;
            } else {
                wanted += extra;
            }
        }
        // Share a shortage across the remaining panes, keeping all their headers and minimum bodies visible.
        for (Panel panel : openPanels) {
            if (panel == resizedSection) continue;
            SectionBody body = sectionBodies.get(panel);
            int extra = Math.max(0, body.preferredHeight() - minSectionBody);
            int granted = wanted <= available ? extra : (int) ((long) available * extra / wanted);
            body.height = minSectionBody + granted;
            available -= granted;
            wanted -= extra;
        }
    }

    private void layoutFooter(int width, int y) {
        boolean compact = width < 900;
        int speedWidth = compact ? 210 : FLIGHT_SPEED_WIDTH;
        int speedLabel = compact ? 48 : 80;
        int speedX = width - FOOTER_INSET - speedWidth;
        speed.bounds = new Rect(speedX + speedLabel, y + 3, speedWidth - speedLabel, BAR_HEIGHT - 6);
        maskButton.visible = !sidebar.visible || !inspector.offersMaskFix();
        int maskWidth = !maskButton.visible ? 0 : compact ? 80 : 96;
        int maskX = Math.max(0, speedX - maskWidth - 8);
        int coordWidth = Math.min(maskX, compact ? 176 : Math.min(310, width / 3));
        coordinates = new Rect(0, y, coordWidth, BAR_HEIGHT);
        hints = new Rect(coordWidth, y, maskX - coordWidth, BAR_HEIGHT);
        hintClose.visible = showShortcuts && !guiding()
            && hintTool != null
            && !state.frame.picking
            && state.handles != EditorState.Handles.RESIZE
            && !(state.tool == Tool.SHAPE && !state.pathMode && state.shapePinned())
            && !(state.tool == Tool.MOVE && state.selection.count() > 0)
            && state.stroke == EditorState.Stroke.IDLE
            && !(state.tool == Tool.FILL && sidebar.visible && state.selection.count() > 0)
            && !(state.tool == Tool.SHAPE_SELECT
                && (state.solidMode == EditorState.SolidMode.CHUNK || state.solidCenter != null))
            && state.polygon.isEmpty()
            && !inspector.regionErase()
            && !(sidebar.visible && inspector.targeted())
            && state.editPin == null
            && !inspector.placing()
            && !rail.catalogOpen();
        hintClose.bounds = new Rect(maskX - FOOTER_INSET - 20, y + (BAR_HEIGHT - 20) / 2, 20, 20);
        maskButton.bounds = new Rect(maskX, y + 3, maskWidth, BAR_HEIGHT - 6);
        maskButton.help = maskHelp();
        int noticeWidth = Math.min(viewport.width - 2 * GAP, Toasts.WIDTH);
        boolean showStatus = !rail.catalogOpen() && !sampling();
        boolean running = showStatus && builds.busy() && !builds.loadingHistory();
        stopJob.visible = running && builds.canStop();
        int noticeHeight = stopJob.visible ? 65 : 37;
        notice = running
            ? new Rect(viewport.right() - GAP - noticeWidth, y - noticeHeight - 8, noticeWidth, noticeHeight)
            : Rect.EMPTY;
        // A running job sits at the bottom of the toast stack, so results pile up above it.
        int bottom = !sidebar.visible && !status().isEmpty() ? y - 40 : y - 8;
        toasts.reducedMotion = state.reducedMotion;
        toasts.anchor(viewport.right() - GAP, running ? notice.y - 6 : bottom);
        stopJob.bounds = new Rect(notice.right() - 106, notice.bottom() - 32, 98, 25);
    }

    private String maskHelp() {
        if (state.ignoresReservations()) return "Restore reserved areas for " + state.maskTool().title;
        if (!state.globalMask.active()) return "Open the Mask panel: which existing blocks edits may change";
        return "Mask: " + state.globalMask.label()
            + (state.usesMask() ? ""
                : "\n" + state.maskTool().title
                    + (state.mask() != null ? " keeps reserved areas protected" : " ignores the mask"));
    }

    private void applyFill() {
        if (state.original) {
            state.original = false;
            return;
        }
        EditorState.Impact preview = builds.impact();
        if (preview == null || preview.unloaded()) return;
        if (preview.complete()) {
            builds.fill();
            return;
        }
        String verb = state.replacing ? "Replace" : "Fill";
        String reason = "Over 262,144 preview limit";
        reviewEdit(reason + " · " + numbers.format(state.selection.count()) + " selected · Changes unknown", () -> {
            if (state.tool == Tool.FILL && preview.equals(builds.impact()) && inspector.canApplyFill()) builds.fill();
            else toasts.push(Toasts.Kind.WARNING, "Preview changed. Review the selection again.", null, null);
        }, false);
        fillReviewMask = preview.mask() == null ? "No mask" : "Mask · " + state.globalMask.label();
        confirmReview.label = () -> verb + " anyway";
    }

    private void reviewEdit(String text, Runnable action, boolean cleanup) {
        fillReviewMask = null;
        confirmReview.label = () -> "Confirm";
        reviewingCleanup = cleanup;
        reviewedAction = action;
        reviewText = text;
        input.openPopup(review);
        input.focus(cancelReview);
    }

    private void layoutPopovers(int width, int height, int margin) {
        Rect view = activeViewport();
        int reviewHeight = fillReviewMask == null ? 160 : 184;
        review.bounds = new Rect((width - 500) / 2, (height - reviewHeight) / 2, 500, reviewHeight);
        confirmReview.bounds = new Rect(review.bounds.right() - 132, review.bounds.bottom() - 44, 120, 32);
        cancelReview.bounds = new Rect(confirmReview.bounds.x - 108, confirmReview.bounds.y, 100, 32);
        int below = utilities.bounds.bottom() + GAP;
        int pickerWidth = Math.min(clamp(width * 4 / 5, 560, 960), width - 2 * margin);
        int pickerHeight = Math.min(680, height - 2 * below);
        int pickerX = (width - pickerWidth) / 2;
        int pickerY = (height - pickerHeight) / 2;
        boolean browsing = input.popupOpen(pickerMenu) && palette.browsingOutput();
        if (browsing) {
            // Cover the committed action and count while the world shows a provisional material.
            int space = width < 900 && sidebar.visible ? sidebar.bounds.width - 2 * margin
                : width - margin - (view.x + view.width * 3 / 4);
            pickerWidth = Math.min(pickerWidth, clamp(space, 306, 444));
            pickerHeight = Math.min(pickerHeight, viewport.height - 2 * margin);
            pickerX = width - margin - pickerWidth;
            pickerY = height - BAR_HEIGHT - GAP - pickerHeight;
        }
        Rect initial = new Rect(pickerX, pickerY, pickerWidth, pickerHeight);
        pickerMenu.bounds = pickerFrame.layout(docks.layout, root.bounds, initial, browsing);
        Rect picker = pickerMenu.bounds;
        closePicker.bounds = new Rect(picker.right() - 34, picker.y + 8, 26, 24);
        palette.layout(new Rect(picker.x + 12, picker.y + 12, picker.width - 24, picker.height - 24));
        pickerFrame.title(palette.titleBounds());
        int worldWidth = sidebar.visible ? sidebar.bounds.width : Math.min(356, width - 2 * margin);
        int available = sidebar.visible ? sidebar.bounds.height : height - below - margin;
        int worldHeight = worldProperties.contentHeight(worldWidth - 24, available - 45);
        worldMenu.bounds = sidebar.visible ? sidebar.bounds
            : new Rect(width - margin - worldWidth, below, worldWidth, worldHeight + 45);
        Rect world = worldMenu.bounds;
        closeWorld.bounds = new Rect(world.right() - 34, world.y + 5, 28, 26);
        worldProperties.layout(new Rect(world.x + 12, world.y + 35, world.width - 24, worldHeight));
        weatherButton.icon = worldProperties.statusIcon();

        int shortcutWidth = Math.min(442, width - 2 * margin);
        int shortcutHeight = Math.min(420, height - below - margin);
        shortcutsMenu.bounds = new Rect(width - margin - shortcutWidth, below, shortcutWidth, shortcutHeight);
        Rect keys = shortcutsMenu.bounds;
        closeShortcuts.bounds = new Rect(keys.right() - 34, keys.y + 5, 28, 28);
        shortcutsList.layout(new Rect(keys.x + 10, keys.y + 37, keys.width - 20, keys.height - 47));

        int schematicWidth = Math.min(560, width - 2 * margin);
        int schematicHeight = Math.min(520, height - 2 * margin);
        schematicBrowser.layout(
            new Rect((width - schematicWidth) / 2, (height - schematicHeight) / 2, schematicWidth, schematicHeight));
        int selectionWidth = Math.min(338, width - 2 * margin);
        selectionModifier.layout(
            new Rect(
                (width - selectionWidth) / 2,
                (height - selectionModifier.height()) / 2,
                selectionWidth,
                selectionModifier.height()));
        cameraViews.layout(width, height);
        heightmaps.layout(width, height);
        library.layout(width, height);
        savedBuilds.layout(width, height);
        sharedFormula.actions.visible = state.tool == Tool.DEFORM;
        toolPresets.layout(width, height);
        sharedFormula.layout(width, height);
        layoutSlots.layout(width, height);

        layoutSettings();
    }

    /** Sidebar tabs, then the sections of the chosen tab, then the footer. */
    private void layoutSettings() {
        int width = Math.min(720, root.bounds.width - 16);
        int height = Math.min(460, root.bounds.height - 16);
        settings.bounds = new Rect((root.bounds.width - width) / 2, (root.bounds.height - height) / 2, width, height);
        Rect b = settings.bounds;
        keybindings.layout(new Rect(b.x + 148, b.y + 40, b.width - 148 - 16, b.height - 48));
        keybindings.visible = settingsTab == SettingsTab.KEYBINDINGS;
        settingsClose.bounds = new Rect(b.right() - 34, b.y + 3, 28, 28);
        for (int i = 0; i < settingsTabs.length; i++) {
            settingsTabs[i].bounds = new Rect(b.x + 6, b.y + 40 + i * 30, 128, 28);
        }
        int x = b.x + 148;
        int right = b.right() - 16;
        settingsSpeed.bounds = new Rect(x + 112, b.y + 70, right - x - 112, 24);
        int step = (right - x - 112) / SCALES.length;
        for (int i = 0; i < SCALES.length; i++) {
            scaleButtons[i].bounds = new Rect(x + 112 + step * i, b.y + 104, step - 3, 24);
        }
        for (int i = 0; i < appearanceControls.size(); i++) {
            Button option = appearanceControls.get(i);
            option.visible = settingsTab == SettingsTab.INTERFACE;
            option.bounds = new Rect(x, b.y + 148 + i * 34, right - x, 28);
        }
        for (int i = 0; i < viewportControls.size(); i++) {
            Button option = viewportControls.get(i);
            option.visible = settingsTab == SettingsTab.VIEWPORT;
            option.bounds = new Rect(x, b.y + 70 + i * 34, right - x, 28);
        }
        restoreHints.visible = settingsTab == SettingsTab.INTERFACE;
        restoreHints.bounds = new Rect(b.x + 6, b.bottom() - 64, 128, 26);
        settingsReset.bounds = new Rect(b.x + 6, b.bottom() - 34, 128, 26);
        settingsDone.bounds = new Rect(b.right() - 16 - 72, b.bottom() - 34, 72, 26);
        settingsReset.visible = settingsDone.visible = settingsTab != SettingsTab.KEYBINDINGS;
        opacity.bounds = new Rect(x + 112, b.y + 148 + appearanceControls.size() * 34, right - x - 112, 26);
        opacity.visible = settingsTab == SettingsTab.INTERFACE;
        settingsSpeed.visible = settingsTab == SettingsTab.INTERFACE;
        for (Button option : scaleButtons) option.visible = settingsTab == SettingsTab.INTERFACE;
    }

    public boolean scrollPreviewOpacity(int steps) {
        if (input.popupOpen() || input.hasCapture() || editingText() || !inspector.overPreviewControl(input))
            return false;
        state.previewOpacity = clamp(state.previewOpacity + steps * 5, MIN_OPACITY, MAX_OPACITY);
        // Keep the percentage visible between wheel events without waiting for the hover delay again.
        tooltipText = input.tooltip();
        tooltipSince = 0;
        return true;
    }

    public void scroll(int x, int y, int steps) {
        if (sidebar.visible && inspectorOverflow > 0
            && inspectorContent.bounds.contains(x, y)
            && !input.popupOpen()
            && !input.hasCapture()) {
            int next = clamp(inspectorScroll - steps * inspectorBar.keyboardStep, 0, inspectorOverflow);
            if (next != inspectorScroll) {
                inspectorScroll = next;
                return;
            }
        }
        if (!input.popupOpen() && !input.hasCapture() && docks.contains(x, y)) {
            docks.scroll(input, x, y, steps);
            return;
        }
        if (input.wheel(x, y, steps)) return;
        if (materialColumn.visible && materialColumn.bounds.contains(x, y) && !input.popupOpen()) {
            shelf.scroll(x, y, steps);
            return;
        }
        if ((rail.visible || rail.catalogOpen()) && rail.scroll(x, y, steps)) return;
        if (!sidebar.visible || input.popupOpen() || input.hasCapture()) return;
        for (SectionBody body : sectionBodies.values()) {
            if (body.bounds.contains(x, y)) {
                body.wheel(x, y, steps);
                return;
            }
        }
    }

    private boolean showsSelectionBlocks() {
        return state.tool == Tool.FILL || state.tool == Tool.INSPECT && !state.measuring;
    }

    private boolean replacing() {
        return state.tool == Tool.FILL && state.replacing;
    }

    public void tick() {
        announceResult();
        if (!toasts.showingBay()) state.releasedBay = null;
        if (state.inspectingSelection()) toasts.dismissSuccess();
        worldProperties.refresh();
        if (!state.pausedBuild()) toasts.dismissDraft();
        boolean inspecting = showsSelectionBlocks() && expanded.contains(Panel.BLOCKS);
        boolean sampling = input.popupOpen(pickerMenu) && palette.samplingSelection();
        if (!builds.busy() && state.tool == Tool.RECOLOR) {
            var draft = state.recolor.reference() == null ? state.recolor : state.recolor.reference();
            draft.tick(state.selection, host::blockAt, palette::blockName, host::partsAt);
        }
        if (colorBrowser.visible) colorBrowser.tick();
        if (input.popupOpen(pickerMenu)) palette.updateIndex();
        selectionBlocks.tick(!builds.busy() && (inspecting || sampling));
    }

    public void draw(Paint paint, int pointerX, int pointerY) {
        draw(paint, pointerX, pointerY, "");
    }

    public void draw(Paint paint, int pointerX, int pointerY, String reference) {
        if (hintTool != null
            && (builds.timeline().entries.size() > hintHistory || state.selection.revision() > hintSelection))
            dismissHint();
        state.sectionHighlight = null;
        input.draw(paint);
        if (!input.popupOpen()) docks.drawTargets(paint);
        drawPopoverLabels(paint);
        if (!input.popupOpen() && !builds.busy() && state.previewTooLarge) {
            Rect area = activeViewport();
            int w = Math.min(370, area.width);
            Rect warning = new Rect(area.x + (area.width - w) / 2, area.y + 8, w, 28);
            Theme.island(paint, warning, Theme.CORNER);
            paint.label(
                "Too large for full preview · Reduce the area",
                warning,
                Theme.INVALID,
                Face.SMALL,
                Align.CENTER);
        }
        drawDrag(paint, pointerX, pointerY);
        if (!state.copyDragHint.isEmpty()) {
            String target = state.canCommitDrag ? keys("Set corner / pin preview") : "";
            drawGestureHint(paint, state.copyDragHint + (target.isEmpty() ? "" : " · " + target + " to apply"));
            tooltipText = "";
            return;
        }
        if (state.tool == Tool.PAINT && state.stroke == EditorState.Stroke.ACTIVE && !host.cameraCaptured()) {
            drawGestureHint(paint, "Release to paint · Esc cancels");
            tooltipText = "";
            return;
        }
        if (state.wand != null || host.cameraCaptured()) {
            if (state.wand != null) drawWandPreview(paint);
            tooltipText = "";
            return;
        }
        String tooltip = input.tooltip();
        if (tooltip.isEmpty()) tooltip = reference;
        long now = System.currentTimeMillis();
        if (!tooltip.equals(tooltipText)) {
            tooltipText = tooltip;
            tooltipSince = now;
        }
        if (tooltip.isEmpty() || now - tooltipSince < TOOLTIP_DELAY) return;
        drawTooltip(paint, tooltip, pointerX, pointerY);
    }

    private void drawDrag(Paint paint, int pointerX, int pointerY) {
        Drag drag = input.dragging();
        if (drag == null) return;
        for (Rect area : input.dropAreas()) {
            boolean over = area.contains(pointerX, pointerY);
            paint.border(area, Theme.ACCENT);
            if (over) paint.border(new Rect(area.x + 1, area.y + 1, area.width - 2, area.height - 2), Theme.ACCENT);
        }
        String label = drag.label();
        if (state.tool == Tool.FILL && drag != worldDrag && pointsAtWorld(pointerX, pointerY)) {
            label = world.dropAccepts.test(drag) ? (state.replacing ? "Preview Replace · " : "Preview Fill · ") + label
                : "Release to cancel";
        }
        int width = Math.min(260, paint.measure(label, Face.BODY) + 42);
        Rect screen = root.bounds;
        Rect ghost = new Rect(
            clamp(pointerX + 12, 0, screen.width - width),
            clamp(pointerY + 12, 0, screen.height - 28),
            width,
            28);
        Theme.surface(paint, ghost, Theme.ACTIVE, Theme.ACCENT);
        if (drag.icon() != null) paint.image(drag.icon(), new Rect(ghost.x + 5, ghost.y + 4, 20, 20));
        paint
            .label(label, new Rect(ghost.x + 31, ghost.y, width - 36, ghost.height), Theme.TEXT, Face.BODY, Align.LEFT);
    }

    private void drawGestureHint(Paint paint, String label) {
        Rect view = activeViewport();
        int width = Math.min(view.width - 16, paint.measure(label, Face.BODY) + 24);
        if (width < 64) return;
        Rect area = new Rect(view.x + (view.width - width) / 2, view.bottom() - 42, width, 30);
        Theme.island(paint, area, Theme.CORNER);
        paint.label(label, area, Theme.TEXT, Face.BODY, Align.CENTER);
    }

    private void drawWandPreview(Paint paint) {
        var wand = state.wand;
        Rect view = activeViewport();
        int accent = ToolStyle.color(Tool.WAND);
        String title = (state.recolor.limiting() ? "Release to set area" : "Release to select") + " · "
            + numbers.format(
                state.visibleSelection()
                    .count())
            + " blocks";
        if (wand.matches() >= state.wandLimit) title += " · Limit reached";
        var materials = wand.materials(host::blockAt);
        String detail = ToolInspector.operationLabel(wand.operation()) + " · "
            + materials.size()
            + (materials.size() == 1 ? " material" : " materials")
            + "     Gap "
            + wand.gap()
            + " (wheel) · Esc cancels";
        int width = Math
            .min(view.width - 16, 44 + Math.max(paint.measure(title, Face.TITLE), paint.measure(detail, Face.SMALL)));
        if (width < 64) return;
        int icons = Math.min(Math.min(materials.size(), 6), (view.width - 16 - width) / 28);
        int total = width + icons * 28;
        Rect area = new Rect(view.x + (view.width - total) / 2, view.bottom() - 60, total, 48);
        Theme.island(paint, area, Theme.CORNER);
        Icon.WAND.draw(paint, area.x + 8, area.y + 14, 20, accent);
        for (int i = 0; i < icons; i++) {
            var material = palette.resolve(materials.get(i));
            if (material != null) paint.image(material.icon, new Rect(area.x + width + i * 28, area.y + 11, 26, 26));
        }
        paint.label(title, new Rect(area.x + 34, area.y + 3, width - 40, 21), Theme.TEXT, Face.TITLE, Align.LEFT);
        paint.label(detail, new Rect(area.x + 34, area.y + 24, width - 40, 20), Theme.MUTED, Face.SMALL, Align.LEFT);
    }

    /** Plain text, or "Title\tKey\nDescription" for a titled tooltip with a keycap. */
    private void drawTooltip(Paint paint, String tooltip, int pointerX, int pointerY) {
        Rect screen = root.bounds;
        int split = tooltip.indexOf('\n');
        String head = split < 0 ? tooltip : tooltip.substring(0, split);
        String body = split < 0 ? "" : tooltip.substring(split + 1);
        int tab = head.indexOf('\t');
        String key = tab < 0 ? "" : head.substring(tab + 1);
        String title = tab < 0 ? head : head.substring(0, tab);
        int keyWidth = key.isEmpty() ? 0 : paint.measure(key, Face.KEYCAP) + 10;
        boolean rich = !body.isEmpty();
        int headWidth = paint.measure(title, rich ? Face.TITLE : Face.BODY) + (keyWidth > 0 ? keyWidth + 12 : 0);
        String[] lines = rich ? body.split("\n") : new String[0];
        int rows = Math.min(lines.length, Math.max(0, (screen.height - 42) / 18));
        int widest = headWidth;
        for (int i = 0; i < rows; i++) widest = Math.max(widest, paint.measure(lines[i], Face.SMALL));
        int w = Math.min(screen.width - 16, widest + 18);
        int h = 26 + 18 * rows;
        int x = clamp(pointerX + 12, 8, screen.width - w - 8);
        int y = clamp(pointerY + h + 14 < screen.height ? pointerY + 13 : pointerY - h - 3, 8, screen.height - h - 8);
        Rect area = new Rect(x, y, w, h);
        Theme.island(paint, area, Theme.CORNER);
        Rect line = new Rect(x + 9, y + 2, w - 18 - (keyWidth > 0 ? keyWidth + 6 : 0), 22);
        paint.label(title, line, Theme.TEXT, rich ? Face.TITLE : Face.BODY, Align.LEFT);
        if (keyWidth > 0) {
            Rect keyArea = new Rect(area.right() - 9 - keyWidth, y + 5, keyWidth, 17);
            Theme.surface(paint, keyArea, 4, Theme.WELL, Theme.LINE);
            paint.label(key, keyArea, Theme.TEXT, Face.KEYCAP, Align.CENTER);
        }
        for (int i = 0; i < rows; i++) {
            paint.label(lines[i], new Rect(x + 9, y + 22 + i * 18, w - 18, 18), Theme.MUTED, Face.SMALL, Align.LEFT);
        }
    }

    private void drawChrome(Paint paint) {
        int headerHeight = viewport.y;
        paint.fill(new Rect(0, 0, root.bounds.width, headerHeight), Theme.CHROME);
        paint.fill(new Rect(0, headerHeight - 1, root.bounds.width, 1), Theme.LINE);
        paint.icon("revolve", new Rect(6, (TOP_HEIGHT - 20) / 2, 20, 20), 0xFFFFFFFF);
        paint.label(
            "FORMA",
            new Rect(WORDMARK_X, 0, VERSION_X - WORDMARK_X - GAP, TOP_HEIGHT),
            Theme.TEXT,
            Face.BRAND,
            Align.LEFT);
        if (labeledCommands && commandButtons.get(0).visible) {
            int history = commandButtons.get(0).bounds.x;
            int editing = commandButtons.get(HISTORY_COMMANDS).bounds.x;
            paint.fill(new Rect(history - COMMAND_GAP / 2, 9, 1, 16), Theme.LINE);
            paint.fill(new Rect(editing - COMMAND_GAP / 2, 9, 1, 16), Theme.LINE);
        }
        views.drawBorders(paint);
        if (sidebar.visible) drawInspector(paint);
        if (rail.catalogOpen() || input.popupOpen(settings) || input.popupOpen(schematicBrowser)) {
            paint.fill(viewport, 0x9E101010);
        } else if (!guiding()) drawViewportLabel(paint);
        if (guiding()) drawGuide(paint);
        drawFooter(paint);
    }

    // The three colors of the Forma mark.
    private static final int[] GUIDE_COLORS = { Theme.ACCENT, 0xFFFE8C87, 0xFFA1F4AF };

    private void drawGuide(Paint paint) {
        int step = guideComplete || guideApply.visible ? 3
            : guide == Guide.ROAD ? Math.min(3, state.pathPoints.size() + 1)
                : state.first != null || state.selection.count() == 0 ? 1 : 2;
        Tool tool = guide == Guide.ROAD ? Tool.SHAPE : step == 1 ? Tool.BOX : Tool.FILL;
        int color = guideComplete ? Theme.READY : ToolStyle.color(tool);
        int x = root.bounds.width - endGuide.bounds.right();
        int y = TOP_HEIGHT;
        paint.fill(new Rect(0, y, root.bounds.width, GUIDE_HEIGHT - 1), Theme.PANEL);
        paint.fill(new Rect(0, y, root.bounds.width, 1), Theme.LINE);
        ToolStyle.icon(tool)
            .draw(paint, x, y + 13, 16, color);
        paint.label(step + " / 3", new Rect(x + 24, y + 2, 48, 23), color, Face.BODY, Align.CENTER);
        for (int i = 0; i < 3; i++)
            paint.fill(new Rect(x + 24 + i * 17, y + 28, 14, 3), i < step ? GUIDE_COLORS[i] : Theme.LINE);
        int right = guideAction.visible ? guideAction.bounds.x : endGuide.bounds.x;
        paint.label(guideLabel(), new Rect(x + 84, y, right - x - 92, GUIDE_HEIGHT), Theme.TEXT, Face.BODY, Align.LEFT);
    }

    private String guideLabel() {
        if (guide == Guide.ROAD) {
            if (guideComplete) return "Road complete";
            if (!state.shapeReady()) return (state.shapePinned() ? "Pin the other end" : "Pin the start of the road")
                + keyHint("Set corner / pin preview");
            if (!builds.canPlaceShape()) return inspector.actionStatus(true, true);
            return "Drag pins to adjust, then place" + keyHint("Apply or place");
        }
        if (guideComplete) return "Review the result";
        if (state.first != null) return "Set Corner B to finish the selection" + keyHint("Set corner / pin preview");
        if (state.selection.count() == 0)
            return state.tool == Tool.BOX ? "Set Corner A" + keyHint("Set corner / pin preview")
                : "Return to Select to choose two corners";
        if (!guideApply.visible) return "Choose a fill block";
        return sidebar.visible ? "Review fill" : inspector.actionStatus(true, true);
    }

    private void drawViewportLabel(Paint paint) {
        if (dimensions.visible || before.visible) return;
        if ((focusMode || !viewportParts.contains(ViewportPart.TOOL_LABEL)) && !pickingJump()
            && !state.isolated
            && state.editPin == null) return;
        Rect viewport = activeViewport();
        String tool = state.tool == Tool.INSPECT && state.measuring ? "Measure" : state.tool.title;
        String label = state.isolated ? tool + " · Isolated selection" : tool;
        Cuboid region = state.first != null ? state.pending() : state.selection.activeBox();
        if (region != null && state.first != null) label += "  ·  Preview " + region.dimensions();
        else if (region != null && state.editPin == null && !showsSelectionDimensions() && !inspector.targeted())
            label += "  ·  " + region.dimensions();
        if (state.isolated && state.isolationLoading) label += "  ·  Loading…";
        if (state.editPin != null) label += "  ·  Pinned";
        else if (state.hoveringTarget() && !sidebar.visible && !hintClose.visible)
            label += "  ·  Pin preview" + keyHint("Set corner / pin preview");
        if (pickingJump()) label = status();
        else if (label.equals(tool) && sidebar.visible && inInspector(sections.get(Panel.TOOL).bounds)) return;
        int right = handles.visible ? handles.bounds.x
            : contextViews.visible ? contextViews.bounds.x
                : cutaway.visible ? cutaway.bounds.x
                    : isolate.visible ? isolate.bounds.x : cube.visible ? cube.bounds.x : viewport.right();
        int width = Math.min(right - viewport.x - 16, paint.measure(label, Face.TITLE) + 46);
        if (width < 64) return;
        Rect badge = new Rect(viewport.x + 8, viewport.y + 8, width, 28);
        int accent = ToolStyle.color(state.tool);
        Theme.surface(paint, badge, Theme.ISLAND_CORNER, Theme.CHROME, Theme.LINE);
        paint.roundedFill(new Rect(badge.x + 3, badge.y + 3, 24, 22), Theme.CORNER, Theme.tint(accent));
        ToolStyle.icon(state.tool)
            .draw(paint, badge.x + 5, badge.y + 4, 20, accent);
        paint.label(
            label,
            new Rect(badge.x + 34, badge.y, width - 40, badge.height),
            Theme.TEXT,
            Face.TITLE,
            Align.LEFT);
    }

    private void drawInspector(Paint paint) {
        paint.fill(sidebar.bounds, Theme.PANEL);
        paint.fill(new Rect(sidebar.bounds.x, sidebar.bounds.y, 1, sidebar.bounds.height), Theme.LINE);
        Rect actions = inspectorActions.bounds;
        if (actions.height == 0) return;
        paint.fill(actions, Theme.CHROME);
        paint.fill(new Rect(actions.x, actions.y, actions.width, 1), Theme.LINE);
        Rect statusArea = new Rect(actions.x + Theme.INSET, actions.y + 3, actions.width - 2 * Theme.INSET, 22);
        String status = status();
        if (status.isEmpty() && !brushOutput.visible) {
            Rect mask = sections.get(Panel.MASK).bounds;
            boolean maskOffscreen = sections.get(Panel.MASK).visible
                && (mask.y < inspectorContent.bounds.y || mask.bottom() > inspectorContent.bounds.bottom());
            status = inspector.actionStatus(!footerHint(paint).isEmpty() || guiding(), maskOffscreen);
            if (guide == Guide.ROAD && (guideComplete || !state.shapeReady() || !builds.canPlaceShape())) status = "";
        }
        if (filled()) status = "";
        if (!builds.busy() && placingPaste() && state.pasteAnchor != null && !state.pasteTotals.isEmpty())
            status = state.pasteTotals;
        if (state.pasteReview != null && !builds.busy()) status = "Review changed block · " + state.pasteReview;
        boolean ignored = state.ignoresReservations() && !builds.busy();
        if (ignored) status = "Next edit ignores all reserves";
        else if (state.globalMask.inspecting) status = "Reserved areas · Undo to hide";
        if (reviewingFill())
            statusArea = new Rect(statusArea.x, statusArea.y, statusArea.width - 110, statusArea.height);
        int reserve = worldProperties.physicsStatus()
            .isEmpty() ? 0 : paint.smallWidth(worldProperties.physicsStatus()) + 8;
        if (!status.isEmpty()) {
            paint.roundedFill(
                new Rect(statusArea.x, statusArea.y + 8, 6, 6),
                3,
                ignored ? Theme.INVALID : ToolStyle.color(state.tool));
        }
        paint.label(
            status,
            new Rect(statusArea.x + 12, statusArea.y, statusArea.width - reserve - 12, statusArea.height),
            ignored ? Theme.INVALID : Theme.TEXT,
            Face.SMALL,
            Align.LEFT);
        // Frozen physics changes how edits behave, so it stays visible beside every tool status.
        String physics = worldProperties.physicsStatus();
        if (!physics.isEmpty()) paint.label(physics, statusArea, Theme.ACCENT, Face.SMALL, Align.RIGHT);
    }

    private void drawPopoverLabels(Paint paint) {
        if (input.popupOpen(review)) {
            title(paint, review, "Review change");
            paint.label(
                reviewText,
                new Rect(review.bounds.x + 12, review.bounds.y + 40, 476, 24),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            paint.label(
                fillReviewMask != null ? fillReviewMask
                    : reviewingCleanup ? "Undo can restore removed entities." : "This action cannot be undone.",
                new Rect(review.bounds.x + 12, review.bounds.y + 68, 476, 24),
                reviewingCleanup || fillReviewMask != null ? Theme.MUTED : Theme.INVALID,
                Face.BODY,
                Align.LEFT);
            if (fillReviewMask != null) paint.label(
                "Large edits may only be undoable until you leave the world.",
                new Rect(review.bounds.x + 12, review.bounds.y + 96, 476, 24),
                Theme.PREVIEW,
                Face.BODY,
                Align.LEFT);
        }
        if (input.popupOpen(worldMenu)) title(paint, worldMenu, "World properties");
        if (input.popupOpen(settings)) {
            title(paint, settings, "Workspace settings");
            layoutSettings();
            Rect area = settings.bounds;
            int x = area.x + 148;
            if (settingsTab == SettingsTab.KEYBINDINGS) return;
            if (settingsTab == SettingsTab.VIEWPORT) {
                paint.smallText("Show in the viewport", x, area.y + 48, Theme.MUTED);
                return;
            }
            paint.smallText("Camera and workspace", x, area.y + 48, Theme.MUTED);
            paint.smallText("Flight speed", x, area.y + 78, Theme.TEXT);
            paint.smallText("Preview opacity", x, opacity.bounds.y + 8, Theme.TEXT);
            paint.smallText("Interface scale", x, area.y + 112, Theme.TEXT);
            paint.smallText(scaleNotice(), x + 112, area.y + 132, Theme.PREVIEW);
        }
        if (input.popupOpen(shortcutsMenu)) title(paint, shortcutsMenu, "Workspace shortcuts");
    }

    private static void title(Paint paint, Widget popup, String name) {
        paint.label(
            name,
            new Rect(popup.bounds.x + 12, popup.bounds.y, popup.bounds.width - 56, 34),
            Theme.TEXT,
            Face.DIALOG_TITLE,
            Align.LEFT);
    }

    private boolean showsSelectionDimensions() {
        if (!sidebar.visible || state.first != null
            || state.selection.parts()
                .size() != 1)
            return false;
        return inInspector(regionRows.visible ? regionRows.bounds : sections.get(Panel.SELECTION).bounds);
    }

    private boolean inInspector(Rect bounds) {
        return bounds.y >= inspectorContent.bounds.y && bounds.bottom() <= inspectorContent.bounds.bottom();
    }

    private String selectionLabel() {
        if (state.selection.count() == 0) return "";
        if (state.wand != null) return "Before · " + SelectionToolInspector.blocks(numbers, state.selection.count());
        int regions = state.selection.parts()
            .size();
        // Regenerate keeps the target count beside its action even when the selection panel scrolls away.
        boolean counted = state.tool == Tool.BIOME && state.regenerate && status().isEmpty();
        String blocks = SelectionToolInspector.blocks(numbers, state.selection.count());
        Cuboid active = state.selection.activeBox();
        if (regions == 1 && regionRows.visible) return counted ? "" : blocks;
        if (regions == 1 && active != null) return counted ? active.dimensions()
            : active.dimensions() + " (" + numbers.format(state.selection.count()) + ")";
        String parts = regions + (regions == 1 ? " region" : " regions");
        return counted ? parts : parts + "  ·  " + blocks;
    }

    private String status() {
        if (pickingJump()) return "Click a block to jump · Esc to cancel";
        if (sampling()) return "Click a block to sample its material";
        if (host.cameraCaptured()) return "Release the mouse button to stop moving the camera";
        String placement = host.placementStatus();
        if (!placement.isEmpty() && !builds.busy()) return placement;
        return builds.status(false);
    }

    private void drawFooter(Paint paint) {
        paint.fill(new Rect(0, coordinates.y, root.bounds.width, coordinates.height), Theme.CHROME);
        paint.fill(new Rect(0, coordinates.y, root.bounds.width, 1), Theme.LINE);
        paint.fill(new Rect(coordinates.right(), coordinates.y + 6, 1, BAR_HEIGHT - 12), Theme.LINE);
        paint.fill(new Rect(maskButton.bounds.x - 4, coordinates.y + 6, 1, BAR_HEIGHT - 12), Theme.LINE);
        int coordinateTextX = coordinates.x + FOOTER_INSET + 15 + 7;
        Icon.FRAME.draw(paint, coordinates.x + FOOTER_INSET, coordinates.y + (BAR_HEIGHT - 15) / 2, 15, Theme.ACCENT);
        BlockPos point = state.guides.hover != null ? state.guides.hover.pin()
            : state.target == null ? null : state.target.position;
        String position = point == null ? "X: —  Y: —  Z: —" : "X: " + point.x + "  Y: " + point.y + "  Z: " + point.z;
        int coordSpace = coordinates.right() - coordinateTextX - FOOTER_INSET;
        String heading = host.facing();
        if (!heading.isEmpty()) {
            String full = position + " · Facing " + heading;
            if (paint.monoWidth(full) <= coordSpace) position = full;
            else {
                String compact = position + " · " + heading.charAt(0);
                if (paint.monoWidth(compact) <= coordSpace) position = compact;
            }
        }
        if (paint.monoWidth(position) > coordSpace && point != null) {
            position = point.x + "  " + point.y + "  " + point.z;
        }
        paint.label(
            position,
            new Rect(coordinateTextX, coordinates.y, coordSpace, coordinates.height),
            point == null ? Theme.MUTED : Theme.TEXT,
            Face.MONO,
            Align.LEFT);

        if (showShortcuts && hints.width > 0) drawShortcuts(paint);
        paint.label(
            root.bounds.width < 900 ? "Speed" : "Flight speed",
            new Rect(
                maskButton.bounds.right() + 8,
                coordinates.y,
                speed.bounds.x - maskButton.bounds.right() - 8,
                BAR_HEIGHT),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (!sidebar.visible && !status().isEmpty() && notice.width == 0) {
            Rect statusArea = new Rect(viewport.x + 8, viewport.bottom() - 34, viewport.width - 16, 26);
            Theme.island(paint, statusArea, Theme.CORNER);
            paint.label(
                status(),
                new Rect(statusArea.x + 8, statusArea.y, statusArea.width - 16, statusArea.height),
                Theme.TEXT,
                Face.SMALL,
                Align.LEFT);
        }

        if (notice.width > 0) drawNotice(paint);
    }

    private void announceResult() {
        if (announced == builds.resultSerial()) return;
        announced = builds.resultSerial();
        if (builds.terrainChanged()) host.editCompleted();
        String text = builds.resultMessage();
        if (text.isEmpty()) {
            toasts.result(Toasts.Kind.INFO, text, null, null);
            return;
        }
        if (guiding()) {
            if (guideComplete && builds.terrainChanged()) endGuide(true);
            guideComplete = canUndoGuide();
            if (filled()) {
                completedFill = builds.fillRequest();
                completedMask = state.mask();
            }
        }
        boolean recover = builds.canRecoverResult() && !(guiding() && guideComplete);
        String label = recover ? builds.recoveryLabel() : null;
        if (historyOwner() != HistoryOwner.WORLD && "Undo".equals(label)) label = "Undo world edit";
        // An older receipt can still be visible when the user starts adjusting a paste.
        Runnable run = "Undo".equals(label) ? () -> {
            if (placingPaste()) undo();
            else builds.recoverResult();
        } : builds::recoverResult;
        switch (builds.outcome()) {
            case COMPLETED -> {
                if (state.releasedBay != null) {
                    Cuboid bay = state.releasedBay;
                    toasts.result(Toasts.Kind.SUCCESS, "Bay detached", "Select detached bay", () -> {
                        if (state.releasedBay != bay) return;
                        selectTool(Tool.BOX);
                        state.selection.commit(bay, false);
                        state.releasedBay = null;
                        host.frameBox(bay);
                    });
                    toasts.bayResult();
                } else if (builds.copied()) {
                    toasts
                        .result(Toasts.Kind.INFO, text, "Paste", () -> { if (!placingPaste()) host.pasteClipboard(); });
                    toasts.copyResult();
                } else toasts.result(Toasts.Kind.SUCCESS, text, label, run);
            }
            case UNCHANGED -> toasts.result(Toasts.Kind.INFO, text, label, run);
            case BLOCKED -> {
                BlockPos conflict = builds.conflict();
                if (conflict == null) toasts.result(Toasts.Kind.ERROR, text, label, run);
                else {
                    String key = host.originalKey();
                    String hint = state.revisingShape && text.contains("Block changed") ? " · Keep edits? Use Replace"
                        : state.revisingShape && !key.isEmpty() ? " · Hold " + key + " for original" : "";
                    toasts.result(
                        Toasts.Kind.ERROR,
                        text + hint,
                        "Show block",
                        () -> host.frameBox(new Cuboid(conflict, conflict)));
                    if (state.pasteReview != null) toasts.reviewResult();
                }
            }
            case PARTIAL, STOPPED -> toasts.result(Toasts.Kind.WARNING, text, label, run);
        }
    }

    private void drawNotice(Paint paint) {
        drawProgress(paint);
    }

    private void drawProgress(Paint paint) {
        Theme.surface(paint, notice, 4, Theme.PANEL, Theme.LINE);
        paint.roundedFill(new Rect(notice.x, notice.y, 4, notice.height), 0, Theme.PRIMARY);
        Icon.CLOCK.draw(paint, notice.x + 12, notice.y + 7, Theme.ACCENT);
        Progress progress = builds.progress();
        int right = notice.right() - 8;
        if (progress != null) {
            String count = numbers.format(progress.visited()) + " / " + numbers.format(progress.total());
            int countWidth = paint.monoWidth(count);
            paint.label(
                count,
                new Rect(right - countWidth, notice.y + 2, countWidth, 24),
                Theme.ACCENT,
                Face.MONO,
                Align.RIGHT);
            right -= countWidth + 8;
            Rect track = new Rect(notice.x + 12, notice.y + 24, notice.width - 20, 6);
            paint.roundedFill(track, 1, Theme.WELL);
            int length = (int) (track.width * progress.visited() / progress.total());
            paint.roundedFill(new Rect(track.x, track.y, length, track.height), 1, Theme.ACCENT);
        }
        paint.label(
            builds.status(),
            new Rect(notice.x + 34, notice.y + 2, right - notice.x - 34, 24),
            Theme.TEXT,
            Face.BODY,
            Align.LEFT);
    }

    private String applyAction() {
        return switch (state.tool) {
            case POLYGON -> "Select polygon";
            case SHAPE_SELECT -> "Select shape";
            default -> "Apply";
        };
    }

    private String footerHint(Paint paint) {
        if (!hintClose.visible) return "";
        String hint = activeHint();
        int right = hintClose.bounds.x;
        int available = right - hints.x - 12;
        if (paint.measure(hint, Face.BODY) <= available) return hint;
        // First-use tips put the first gesture before the comma. Keep it intact on narrow displays.
        int split = hint.indexOf(',');
        if (split < 0) return "";
        String first = hint.substring(0, split);
        return paint.measure(first, Face.BODY) <= available ? first : "";
    }

    private void drawShortcuts(Paint paint) {
        if (input.popupOpen(pickerMenu) && palette.browsingOutput()) return;
        String hintText = footerHint(paint);
        if (!hintText.isEmpty()) {
            int right = hintClose.bounds.x;
            paint.label(
                hintText,
                new Rect(hints.x + 6, hints.y, right - hints.x - 12, hints.height),
                ToolStyle.color(state.tool),
                Face.BODY,
                Align.RIGHT);
            return;
        }
        List<Shortcut> entries = new ArrayList<>();
        if (rail.catalogOpen()) {
            entries.add(new Shortcut("Esc", "Close"));
        } else {
            if (!rail.showsCatalogKey()) entries.add(new Shortcut("Ctrl+Tab", "All Tools"));
            entries.addAll(0, host.contextualShortcuts());
            if (sidebar.visible && (state.tool == Tool.POLYGON || state.tool == Tool.SHAPE_SELECT)
                && !inspector.needsSelectionShortcut())
                entries.removeIf(
                    shortcut -> shortcut.action()
                        .equals(applyAction()));
            if (state.tool == Tool.FILL && sidebar.visible && (!inspector.canApplyFill() || inspector.showsFillKey()))
                entries.removeIf(
                    shortcut -> shortcut.action()
                        .equals(state.original ? "Show result" : "Apply"));
        }
        int end = hintClose.visible ? hintClose.bounds.x - GAP : hints.right() - FOOTER_INSET;
        int available = end - hints.x - 11;
        int gap = 13;
        int rowWidth = 0;
        List<Shortcut> visible = new ArrayList<>();
        for (Shortcut hint : entries) {
            if (hint.keys()
                .isEmpty()) continue;
            int width = shortcutWidth(paint, hint);
            int nextWidth = rowWidth + (visible.isEmpty() ? 0 : gap) + width;
            if (nextWidth > available) continue;
            visible.add(hint);
            rowWidth = nextWidth;
        }
        int x = end - rowWidth;
        for (Shortcut hint : visible) {
            shortcut(paint, x, hints.y + (BAR_HEIGHT - 20 + 1) / 2, hint);
            x += shortcutWidth(paint, hint) + gap;
        }
    }

    private static int shortcutWidth(Paint paint, Shortcut hint) {
        return shortcutKeyWidth(paint, hint) + 5 + paint.width(hint.action(), false);
    }

    private static int shortcutKeyWidth(Paint paint, Shortcut hint) {
        return Math.max(19, paint.monoWidth(hint.keys()) + 14);
    }

    private static void shortcut(Paint paint, int x, int y, Shortcut hint) {
        int keyWidth = shortcutKeyWidth(paint, hint);
        int labelX = x + keyWidth + 5;
        Theme.surface(paint, new Rect(x, y, keyWidth, 20), 4, Theme.WELL, Theme.LINE);
        paint.label(hint.keys(), new Rect(x, y, keyWidth, 20), Theme.TEXT, Face.MONO, Align.CENTER);
        paint.label(
            hint.action(),
            new Rect(labelX, y, paint.width(hint.action(), false), 20),
            Theme.MUTED,
            Face.BODY,
            Align.LEFT);
    }

    private final class CommandMenu {

        IntSupplier popupWidth = () -> 228;
        final Widget popup = popup();
        final Button trigger;
        final int width;

        CommandMenu(String title, int width) {
            this.width = width;
            trigger = action(commands, title, null, "", () -> input.openPopup(popup));
            trigger.active = () -> input.popupOpen(popup);
            trigger.centerLabel = true;
            menus.add(this);
        }

        Button item(String label, Icon icon, Runnable run) {
            return setting(label, icon, () -> {
                input.closePopup();
                run.run();
            });
        }

        /** Keep the menu open for repeated adjustments. */
        Button setting(String label, Icon icon, Runnable run) {
            Button item = action(popup, label, icon, "", run);
            item.iconPixels = 20;
            return item;
        }

        /** Mirrors a toolbar button, including when it is enabled. */
        Button item(String label, Icon icon, Button action) {
            Button item = item(label, icon, action::press);
            item.enabled = action.enabled;
            return item;
        }

        void separator() {
            popup.add(new Widget() {

                @Override
                protected void draw(Paint paint, Input input) {
                    paint.fill(new Rect(bounds.x + 4, bounds.y + bounds.height / 2, bounds.width - 8, 1), Theme.LINE);
                }
            });
        }

        void layout(int x) {
            trigger.visible = labeledCommands;
            trigger.bounds = new Rect(x, 4, width, 26);
            int panelWidth = popupWidth.getAsInt();
            int popupX = Math.min(x, root.bounds.right() - HEADER_INSET - panelWidth);
            int y = TOP_HEIGHT + 4;
            int space = root.bounds.height - y - 4;
            int buttons = 0, items = 0;
            for (Widget item : popup.childrenView()) {
                if (!item.visible) continue;
                items++;
                if (item instanceof Button) buttons++;
                else space -= 9;
            }
            int columns = space < buttons * 20 && panelWidth * 2 + 8 <= root.bounds.width ? 2 : 1;
            int firstColumn = (items + columns - 1) / columns;
            popupX = Math.max(4, Math.min(popupX, root.bounds.right() - 4 - panelWidth * columns));
            int row = Math.min(27, space * columns / Math.max(1, buttons + columns - 1));
            int index = 0, bottom = y;
            for (Widget item : popup.childrenView()) {
                if (!item.visible) continue;
                int column = index++ / firstColumn;
                if (column == 1 && index == firstColumn + 1) y = TOP_HEIGHT + 4;
                int height = item instanceof Button ? row : 9;
                item.bounds = new Rect(popupX + column * panelWidth + 4, y, panelWidth - 8, height);
                y += height;
                bottom = Math.max(bottom, y);
            }
            popup.bounds = labeledCommands || this == view
                ? new Rect(popupX, TOP_HEIGHT, panelWidth * columns, bottom + 4 - TOP_HEIGHT)
                : Rect.EMPTY;
        }
    }

    private final class SectionBody extends PanelHost {

        private final Panel panel;
        private final SectionGrip grip;
        private int naturalHeight;
        private int manualHeight;
        private int height;
        private int scroll;
        private int overflow;

        SectionBody(Panel panel, Supplier<String> title) {
            this.panel = panel;
            grip = new SectionGrip(this, title);
        }

        void dock(Resource resource, Widget child) {
            docks.attach(resource, child, this, () -> remove(child));
        }

        int preferredHeight() {
            return manualHeight > 0 ? manualHeight : naturalHeight;
        }

        void layout(Rect area, int contentHeight, boolean open) {
            bounds = area;
            visible = open;
            if (!open) return;
            overflow = Math.max(0, contentHeight - area.height);
            scrollBy(0);
        }

        @Override
        protected int scrollForFocus(int delta) {
            int before = scroll;
            scrollBy(delta);
            return scroll - before;
        }

        void scrollBy(int delta) {
            scroll = clamp(scroll + delta, 0, overflow);
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            if (overflow > 0) {
                scrollBy(-steps * 28);
                return true;
            }
            if (panel == Panel.HISTORY) return history.wheel(x, y, steps);
            return panel == Panel.SELECTION && regionRows.visible && regionRows.wheel(x, y, steps);
        }

        @Override
        protected boolean focusable() {
            return overflow > 0;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (overflow == 0) return false;
            switch (key) {
                case UP -> scrollBy(-28);
                case DOWN -> scrollBy(28);
                case HOME -> scroll = 0;
                case END -> scroll = overflow;
                default -> {
                    return false;
                }
            }
            return true;
        }

        @Override
        protected void draw(Paint paint, Input input) {
            if (panel == Panel.ADVANCED) inspector.drawAdvanced(paint, bounds);
            if (panel == Panel.BLOCKS && blockRows.height > 0) {
                selectionBlocks.draw(
                    paint,
                    blockRows,
                    bounds,
                    replacing() ? EditorState.MatchEntry.entries(state.replaceSources) : Collections.emptyList(),
                    state.tool == Tool.INSPECT);
            }
            if (overflow > 0) {
                int thumb = clamp(bounds.height * bounds.height / (bounds.height + overflow), 12, bounds.height);
                int y = bounds.y + (bounds.height - thumb) * scroll / overflow;
                paint.fill(new Rect(bounds.right() - 4, y, 3, thumb), Theme.OUTLINE);
            }
            if (input.focused(this)) Theme.focus(paint, bounds);
        }

        @Override
        public String tooltip(int x, int y) {
            return panel == Panel.BLOCKS && blockRows.contains(x, y) ? selectionBlocks.tooltip(y - blockRows.y) : "";
        }
    }

    private final class SectionGrip extends Widget {

        private final SectionBody body;
        private final Supplier<String> title;
        private int origin;
        private int start;
        private boolean dragging;

        SectionGrip(SectionBody body, Supplier<String> title) {
            this.body = body;
            this.title = title;
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int center = bounds.x + bounds.width / 2;
            int y = bounds.y + bounds.height / 2;
            paint.fill(new Rect(bounds.x, y, bounds.width, 1), Theme.LINE);
            boolean active = dragging || input.hovered(this) || input.focusVisible(this);
            paint.fill(new Rect(center - 16, y - 1, 32, 2), active ? Theme.ACCENT : Theme.MUTED);
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            origin = y;
            start = body.height;
            dragging = true;
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            resize(start, y - origin);
        }

        @Override
        protected void up(Input input, int x, int y) {
            cancelCapture();
        }

        @Override
        protected void cancelCapture() {
            dragging = false;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (key != UiKey.UP && key != UiKey.DOWN) return false;
            resize(body.height, key == UiKey.UP ? -12 : 12);
            return true;
        }

        private void resize(int from, int delta) {
            int max = sectionSpace - (openSectionCount - 1) * minSectionBody;
            int height = clamp(from + (body.panel == Panel.HISTORY ? -delta : delta), minSectionBody, max);
            if (height == body.height) return;
            body.manualHeight = height;
            resizedSection = body.panel;
        }

        @Override
        public String tooltip(int x, int y) {
            return "Drag to resize " + title.get();
        }
    }

    private final class Split extends Widget {

        private int origin;
        private int start;

        @Override
        protected void draw(Paint paint, Input input) {
            if (input.hovered(this) || input.focused(this)) {
                paint.roundedFill(new Rect(bounds.x + 2, bounds.y, 3, bounds.height), 1, Theme.ACCENT);
            }
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            origin = x;
            start = inspectorWidth;
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            resize(start + origin - x);
        }

        private void resize(int next) {
            int width = clamp(next, MIN_INSPECTOR, maxInspector);
            if (state.previewingRecolor()) recolorWidth = width;
            else preferredInspector = width;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (key != UiKey.LEFT && key != UiKey.RIGHT) return false;
            resize(inspectorWidth + (key == UiKey.LEFT ? 12 : -12));
            return true;
        }

        @Override
        public String tooltip(int x, int y) {
            return "Drag to resize inspector";
        }
    }
}
