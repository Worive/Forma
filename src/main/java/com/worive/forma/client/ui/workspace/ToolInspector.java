package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Operation;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Brush.Footprint;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Terrain;

/** Owns the controls and presentation for the active editing tool. */
final class ToolInspector extends Widget {

    static final String NEED_CLIPBOARD = "Copy a selection or load a schematic";
    private static final Paint.PixelArt EMPTY_CLIPBOARD = new Paint.PixelArt("empty/clipboard");

    private static final Terrain.Mode[] SCULPT_MODES = { Terrain.Mode.RAISE, Terrain.Mode.LOWER, Terrain.Mode.FLATTEN,
        Terrain.Mode.TERRACE, Terrain.Mode.TALUS, Terrain.Mode.ROUGHEN, Terrain.Mode.BLEND, Terrain.Mode.RIVERBED,
        Terrain.Mode.GRAVITY, Terrain.Mode.NATURALIZE };

    private final EditorState state;
    private final BuildActions builds;
    private final TextEdit.Clipboard clipboard;
    private final Consumer<String> notice;

    private final NumberFormat numbers;
    private static final String[] OPERATION_LABELS = { "Replace", "Add", "Subtract", "Intersect" };

    private static final String[] OPERATION_HELP = { "The next box replaces the current selection",
        "Keep both regions, counting overlap once", "Remove the overlap from the selection",
        "Keep only the overlap with the selection" };
    final Button undoSelection;
    final Button startGuide;
    boolean guiding;
    private final Button[] nextActions;
    private final Button repeatBox;
    private final Button back, anotherArea, anotherBlock;
    private long firstEditRevision = -1;
    private final Button[] modes = new Button[Operation.values().length];
    private final Button fill;
    private final Button volume, compare, fixFill;
    private FillFix offeredFix;
    private final Button resetMatch, swapMatch;
    private final Button[] fillModes = new Button[Mode.values().length + 1];
    private final Button keepOrientation;
    private final Button copy;
    private final Button paste;
    private final Button saveSchematic;
    private final Button browseSchematics;
    private final Button discard;
    private final Supplier<String> placementStatus;
    private final BrushProfile brushProfile = new BrushProfile();
    private final NumberSlider brushSize;
    private final Button[] brushFootprints = new Button[Footprint.values().length];
    private final Button paintBuried, paintVolume, sphere;
    private final NumberSlider smoothPasses;
    private static final int INTENT_ROW = 38;
    private final Button[] smoothIntents = new Button[Terrain.Intent.values().length];
    private static final int WIDE_SCULPT = 316;
    private final Button[] sculptModes = new Button[SCULPT_MODES.length];
    private final NumberSlider sculptStrength;
    private final NumberSlider sculptTaper;
    private final NumberSlider terraceStep;
    private final Button[] falloffs = new Button[Terrain.Falloff.values().length];
    private final Button naturalTerrain;
    private final Button smoothSelection;
    private final BlockChips match;
    private final Button clear;
    private final ShapeInspector shape;
    private final SymmetryInspector symmetry;
    private final TransformInspector transform;
    private final RecolorInspector recolor;
    private final HollowInspector hollow;
    private final BlockOperationInspector blockOperation;
    private final SelectionToolInspector selectionTool;
    private final SolidSelectionInspector solidSelection;
    final FormulaInspector formula;
    private final BiomeInspector biome;
    private final VegetationInspector vegetation;
    private final LightingInspector lighting;
    private final InspectInspector inspect;
    private final CleanupInspector cleanup;
    private final Button[] physics = new Button[2];
    private int top;

    ToolInspector(EditorState state, Input input, TextEdit.Clipboard clipboard, MaterialPalette palette,
        BuildActions builds, Runnable pasteAction, BooleanSupplier pastePinned, Runnable discardPaste,
        Supplier<String> placementStatus, NumberFormat numbers, Widget actions, Consumer<Tool> selectTool,
        java.util.function.BiConsumer<String, Runnable> review, Widget advanced, Workspace.Host host,
        Consumer<String> notice, Runnable saveSchematicAction, Runnable browseSchematicsAction,
        Runnable pickScatterSchematic, Runnable linkStack, Supplier<String> sectionProblem, Consumer<FillFix> fix,
        Supplier<String> applyKey, Runnable applyFill, Runnable beginGuide, Consumer<Boolean> fillSelection,
        Runnable repeatSelection) {
        this.state = state;
        this.builds = builds;
        this.clipboard = clipboard;
        this.notice = notice;

        this.numbers = numbers;
        this.placementStatus = placementStatus;
        volume = add(new Button("Fill", null, () -> fillMode(false, selectTool)));
        volume.centerLabel = true;
        volume.active = () -> !replacing();
        fill = actions.add(fillAction(applyFill));
        fill.primary = true;
        fill.centerLabel = true;
        fill.enabled = () -> (state.original ? !builds.busy() : builds.canFill() && builds.impact() != null)
            && placementStatus.get()
                .isEmpty();
        fill.disabledHelp = this::fillHelp;
        fill.keycap = () -> fill.bounds.width >= 180 && fill.enabled.getAsBoolean() ? applyKey.get() : "";
        fill.label = this::fillLabel;
        compare = actions.add(new Button("", null, () -> state.original = !state.original) {

            @Override
            public String tooltip(int x, int y) {
                if (state.original || !enabled.getAsBoolean()) return super.tooltip(x, y);
                String key = host.originalKey();
                String opacity = "Ctrl+Scroll · Preview opacity " + state.previewOpacity + "%";
                return key.isEmpty() ? opacity : "Hold for original\t" + key + "\n" + opacity;
            }
        });
        compare.label = () -> "Show original";
        compare.centerLabel = true;
        compare.enabled = () -> !state.original && builds.canCompareFill();
        compare.disabledHelp = this::fillHelp;
        compare.help = "Compare the proposed edit with the current world";
        fixFill = actions.add(
            new Button("", null, () -> { if (offeredFix != null && offeredFix == fillFix()) fix.accept(offeredFix); }));
        fixFill.label = () -> offeredFix == null ? "" : offeredFix.label;
        fixFill.centerLabel = true;
        swapMatch = add(BlockChips.swapButton(state, builds));
        resetMatch = add(new Button("Reset", null, state.replaceSources::clear));
        resetMatch.quiet = true;
        resetMatch.centerLabel = true;
        resetMatch.enabled = () -> !state.replaceSources.isEmpty() && !builds.busy();
        resetMatch.help = "Clear the blocks to match";
        for (Mode mode : Mode.values()) {
            Button button = add(new Button(mode == Mode.VOLUME ? "Volume" : mode.title, null, () -> {
                state.fillMode = mode;
                fillMode(false, selectTool);
            }));
            button.padding = 3;
            button.active = () -> state.tool == Tool.FILL && !state.replacing && state.fillMode == mode;
            button.centerLabel = true;
            button.help = switch (mode) {
                case VOLUME -> "Fill every selected block";
                case WALLS -> "Fill the exposed sides";
                case FACES -> "Fill the exposed sides, top, and bottom";
                case TOP -> "Fill the top layer of each box";
                case BOTTOM -> "Fill the bottom layer of each box";
                case CENTER -> "Fill the middle block, or two per axis on an even span, of each box";
                case OVERLAY -> "Place one layer above the surface, even under liquids";
                case NEAREST -> "Fill air and liquids from the nearest adjoining material";
            };
            fillModes[mode.ordinal()] = button;
        }
        Button replace = add(new Button("Replace", null, () -> fillMode(true, selectTool)));
        replace.active = this::replacing;
        replace.centerLabel = true;
        replace.help = "Replace a block variant in the selection";
        fillModes[fillModes.length - 1] = replace;
        keepOrientation = advanced.add(
            new Button("Keep orientation", null, () -> state.replaceKeepOrientation = !state.replaceKeepOrientation));
        keepOrientation.checkbox = true;
        keepOrientation.active = () -> state.replaceKeepOrientation;
        keepOrientation.help = "Keep facing, axis, or half for compatible stairs, pillars, slabs, and trapdoors";
        copy = actions.add(new Button("Copy", Icon.COPY, builds::copy));
        copy.centerLabel = true;
        copy.enabled = () -> builds.canCopy() && placementStatus.get()
            .isEmpty();
        copy.help = "Copy the selected region, including entities";
        copy.disabledHelp = this::copyProblem;
        paste = actions.add(
            new ClipboardReport(
                "Paste",
                pasteAction,
                () -> builds.clipboard() == null ? null
                    : new ClipboardReport.Snapshot(
                        builds.clipboardCounts(),
                        builds.clipboard(),
                        builds.unresolvedBlocks(),
                        host::ordinaryBlock),
                numbers,
                notice,
                host::machineId));
        paste.primary = true;
        paste.centerLabel = true;
        paste.label = () -> !placing() ? "Preview paste" : state.pasteReview != null ? "Retry paste" : "Paste blocks";
        paste.enabled = () -> builds.canPaste()
            && (!placing() || pastePinned.getAsBoolean() && state.pastePreviewProblem.isEmpty());
        paste.disabledHelp = () -> placing() && !state.pastePreviewProblem.isEmpty() ? state.pastePreviewProblem
            : placing() && !pastePinned.getAsBoolean() && builds.canPaste()
                ? state.stamping() ? "Right-click to stamp" : "Right-click a face to pin the preview first"
                : pasteProblem();
        discard = actions.add(new Button("Discard preview", null, () -> {
            if (placing()) discardPaste.run();
            else if (state.tool == Tool.SHAPE) {
                if (state.canReturnToStack() && !builds.busy()) {
                    state.discardShapePreview();
                    selectTool.accept(Tool.STACK);
                } else if (state.detaching()) state.detachBay(0);
                else if (state.restorablePinCount() > 0) state.navigatePins(true);
                else state.discardShapePreview();
            } else if (state.tool == Tool.INSPECT && state.measuring) state.clearMeasurePins();
            else state.editPin = null;
        }));
        discard.centerLabel = true;
        discard.enabled = () -> {
            if (placing()) return true;
            if (state.tool == Tool.SHAPE) return state.shapePinned() || !builds.busy();
            return state.tool != Tool.INSPECT || !state.measuring || !state.measurePins.isEmpty();
        };
        discard.disabledHelp = () -> state.tool == Tool.SHAPE ? "Wait for the current edit" : "Place a pin first";
        discard.label = () -> {
            if (placing()) return state.repeatPaste() ? "Stop placing" : "Cancel paste";
            if (targeted()) return unpinLabel();
            if (state.tool == Tool.SHAPE) {
                int count = state.restorablePinCount();
                if (count > 0) return "Restore " + count + (count == 1 ? " pin" : " pins");
                return state.editingSection() || state.revisingShape ? "Cancel"
                    : state.pathMode ? "Clear pins" : "Unpin";
            }
            if (state.tool == Tool.INSPECT) return state.measuring ? "Clear pins" : "Unpin";
            return "Discard preview";
        };
        for (Operation choice : Operation.values()) {
            Button option = add(new Button(operationLabel(choice), null, () -> state.operation = choice));
            if (choice == Operation.REPLACE)
                option.label = () -> state.tool == Tool.BOX ? "New" : operationLabel(choice);
            option.centerLabel = true;
            option.active = () -> (state.wand == null ? state.operation : state.wand.operation()) == choice;
            option.selectedColor = ToolStyle.color(Tool.Family.SELECTION);
            option.help = OPERATION_HELP[choice.ordinal()];
            modes[choice.ordinal()] = option;
        }
        saveSchematic = add(new Button("Save as…", null, saveSchematicAction));
        saveSchematic.centerLabel = true;
        saveSchematic.enabled = () -> builds.clipboard() != null;
        saveSchematic.help = "Save the clipboard as a schematic";
        saveSchematic.disabledHelp = () -> NEED_CLIPBOARD;
        browseSchematics = add(new Button("Browse schematics…", null, browseSchematicsAction));
        browseSchematics.centerLabel = true;
        browseSchematics.help = "Load a schematic into the clipboard and preview it";
        undoSelection = actions.add(new Button("Undo selection", Icon.UNDO, state.selection::undo));
        undoSelection.centerLabel = true;
        undoSelection.label = () -> confirmsSelection() ? ""
            : state.recolor.limiting() ? "Undo area change" : "Undo selection";
        undoSelection.help = "Undo the last selection change · leaves world edits intact";
        undoSelection.enabled = () -> state.selection.canUndo() && builds.canNavigateSelection()
            && placementStatus.get()
                .isEmpty();
        undoSelection.disabledHelp = () -> !placementStatus.get()
            .isEmpty() ? placementStatus.get()
                : !builds.canNavigateSelection() ? "Finish or cancel the preview first" : "Make a selection first";
        clear = actions.add(new Button("Clear", Icon.CLEAR, state::clearSelection));
        clear.centerLabel = true;
        clear.help = "Clear all regions and pending picks · recover regions with Undo selection";
        clear.disabledHelp = () -> "Select a region first";
        clear.enabled = () -> state.selection.count() > 0 || state.first != null || state.solidCenter != null;
        brushSize = add(new NumberSlider(25, Brush.MAX_SIZE, () -> state.brushSize, size -> state.brushSize = size));
        brushSize.help = "Width in blocks · Drag up to 25 or type up to " + Brush.MAX_SIZE;
        for (Footprint footprint : Footprint.values()) {
            Button button = add(new Button(footprint.label, null, () -> state.brushFootprint = footprint));
            button.active = () -> state.brushFootprint == footprint;
            button.selectedColor = ToolStyle.color(Tool.Family.BRUSH);
            button.centerLabel = true;
            brushFootprints[footprint.ordinal()] = button;
        }
        sphere = add(new Button("Sphere brush · Material / Air", null, () -> {
            selectTool.accept(Tool.PAINT);
            state.sphereBrush();
        }));
        sphere.help = "Switch to Paint volume · Choose Air to carve or a block to build";
        paintVolume = add(new Button("Fill volume · Air carves", null, () -> state.paintVolume = !state.paintVolume));
        paintVolume.checkbox = true;
        paintVolume.active = () -> state.paintVolume;
        paintVolume.help = "Replace the whole brush volume, including empty space · Turn off for surface paint";
        paintBuried = add(new Button("Include buried blocks", null, () -> state.paintBuried = !state.paintBuried));
        paintBuried.checkbox = true;
        paintBuried.active = () -> state.paintBuried;
        paintBuried.help = "Paint solid blocks inside the brush, including those under the surface";
        smoothPasses = add(
            new NumberSlider(
                BuildRequest.Sculpt.MAX_STRENGTH,
                () -> state.smoothPasses,
                passes -> state.smoothPasses = passes));
        smoothPasses.help = "Repeat smoothing over the brush or selection";
        for (Terrain.Intent intent : Terrain.Intent.values()) {
            Button button = add(new Button(intent.label, null, () -> state.smoothIntent = intent));
            button.active = () -> state.smoothIntent == intent;
            button.selectedColor = ToolStyle.color(Tool.Family.BRUSH);
            button.centerLabel = true;
            button.help = switch (intent) {
                case KEEP -> "Soften edges while preserving roughly the same volume";
                case ERODE -> "Wear away edges and spikes";
                case BUILD_UP -> "Fill seams, corners and hollows";
            };
            smoothIntents[intent.ordinal()] = button;
        }
        for (int i = 0; i < SCULPT_MODES.length; i++) {
            Terrain.Mode mode = SCULPT_MODES[i];
            Button button = add(new Button(mode.label, null, () -> state.sculptMode = mode));
            button.active = () -> state.sculptMode == mode;
            button.selectedColor = ToolStyle.color(Tool.Family.BRUSH);
            button.centerLabel = true;
            button.help = switch (mode) {
                case RAISE -> "Lift the surface using the selected falloff";
                case LOWER -> "Lower the surface using the selected falloff";
                case FLATTEN -> "Level the surface to the height of the first block in the stroke";
                case TERRACE -> "Snap the ground to steps above and below the first block";
                case TALUS -> "Erode steep slopes and deposit material downhill";
                case ROUGHEN -> "Vary the surface with noise aligned to world coordinates";
                case BLEND -> "Start at a foundation and taper the ground toward its level";
                case RIVERBED -> "Carve a dry channel below the first block, leaving deeper ground intact";
                case GRAVITY -> "Drop blocks onto the ground below";
                default -> "Layer ground as grass, 3 dirt, then stone";
            };
            sculptModes[i] = button;
        }
        for (Terrain.Falloff curve : Terrain.Falloff.values()) {
            Button button = add(new Button(curve.label, null, () -> state.sculptFalloff = curve));
            button.active = () -> state.sculptFalloff == curve;
            button.selectedColor = ToolStyle.color(Tool.Family.BRUSH);
            button.centerLabel = true;
            button.help = switch (curve) {
                case ROUND -> "Round the crest and taper toward the rim";
                case SOFT -> "Blend a rounded center into the ground with a gentle rim";
                case LINEAR -> "Decrease height evenly from center to edge";
                case FLAT -> "Use full strength across the footprint, including square corners";
            };
            falloffs[curve.ordinal()] = button;
        }
        sculptStrength = add(
            new NumberSlider(
                BuildRequest.Sculpt.MAX_STRENGTH,
                () -> state.sculptStrength,
                strength -> state.sculptStrength = strength));
        sculptTaper = add(
            new NumberSlider(Terrain.FULL_TAPER, () -> state.sculptTaper, taper -> state.sculptTaper = taper)
                .format(1, "%"));
        sculptTaper.help = "Share of the brush radius that fades toward the edge. Reduce for a wider flat center";
        terraceStep = add(
            new NumberSlider(
                2,
                BuildRequest.Sculpt.MAX_STRENGTH,
                () -> Math.max(2, state.sculptStrength),
                step -> state.sculptStrength = step,
                false));
        terraceStep.help = "Vertical distance between terrace levels";
        naturalTerrain = add(
            new Button("Natural terrain only", null, () -> state.naturalTerrain = !state.naturalTerrain));
        naturalTerrain.checkbox = true;
        naturalTerrain.active = () -> state.naturalTerrain;
        smoothSelection = actions.add(new Button("Smooth selection", Icon.SMOOTH, builds::smoothSelection));
        smoothSelection.centerLabel = true;
        smoothSelection.enabled = () -> builds.canSmoothSelection() && placementStatus.get()
            .isEmpty();
        smoothSelection.help = "Use the same intent, passes and terrain filter across the selection";
        smoothSelection.disabledHelp = () -> {
            String status = builds.status(false);
            if (!status.isEmpty()) return status;
            if (state.selection.count() == 0) return "Select a region or drag the brush on terrain";
            if (state.selection.count() > BuildRequest.SmoothSelection.MAX_CELLS)
                return "Select up to " + number(BuildRequest.SmoothSelection.MAX_CELLS) + " blocks or use the brush";
            return placementStatus.get();
        };
        match = add(new BlockChips(state.replaceSources, palette, "Choose block to match", () -> {}));
        Button placeShape = actions.add(new Button("Place shape", Icon.SHAPE, () -> {
            if (state.canRecoverTrim()) {
                state.recoverTrim();
                fillSelection.accept(true);
                host.frameSelection();
            } else if (state.shapeConflict != null) state.shapeConflict = null;
            else builds.placeShape();
        }));
        startGuide = add(new Button("Guide first edit", Icon.FILL, beginGuide));
        startGuide.help = "Select, fill and undo a region";
        back = add(new Button("Back", Icon.PREVIOUS, () -> selectTool.accept(Tool.BOX)));
        back.padding = 3;
        back.face = Face.SMALL;
        back.help = "Back to selection without applying the preview";
        anotherArea = add(new Button("Select another area", null, state::clearSelection));
        anotherBlock = add(new Button("Change block", null, () -> fillSelection.accept(false)));
        for (Button button : new Button[] { anotherArea, anotherBlock }) {
            button.centerLabel = true;
            button.face = Face.SMALL;
            button.padding = 2;
        }
        Button fillBox = add(new Button("Fill…", null, () -> fillSelection.accept(false)));
        fillBox.help = "Choose a block and preview a volume fill";
        Button replaceBox = add(new Button("Replace…", null, () -> fillSelection.accept(true)));
        replaceBox.help = "Preview changes to matching blocks only";
        Button moveBox = add(new Button("Move…", null, () -> selectTool.accept(Tool.MOVE)));
        moveBox.help = "Preview moving the selected blocks";
        Button copyBox = add(new Button("Copy", null, builds::copy));
        copyBox.help = "Copy the selection and replace the clipboard";
        repeatBox = add(new Button("Repeat…", null, repeatSelection));
        repeatBox.help = "Repeat this selection as an editable group";
        repeatBox.enabled = () -> sectionProblem.get()
            .isEmpty();
        repeatBox.disabledHelp = sectionProblem;
        repeatBox.centerLabel = true;
        repeatBox.face = Face.SMALL;
        nextActions = new Button[] { fillBox, replaceBox, moveBox, copyBox };
        for (Button next : nextActions) {
            next.centerLabel = true;
            next.face = Face.SMALL;
            next.padding = 2;
            next.enabled = copy.enabled;
            next.disabledHelp = copy.disabledHelp;
        }
        placeShape.label = () -> state.canRecoverTrim() ? "Replace matching trim…"
            : state.shapeConflict != null ? "Resume preview"
                : state.detaching() ? "Detach bay"
                    : state.revisingShape ? "Apply revision"
                        : state.pathMode ? "Place path" : state.groupingShape() ? "Place group" : "Place shape";
        placeShape.primary = true;
        placeShape.centerLabel = true;
        placeShape.enabled = () -> state.shapeConflict != null || builds.canPlaceShape() && placementStatus.get()
            .isEmpty();
        shape = add(new ShapeInspector(state, input, clipboard, palette, placeShape));
        placeShape.disabledHelp = () -> {
            if (state.revisingShape) {
                if (state.affected > BuildRequest.PlaceShape.MAX_REVISION_CELLS)
                    return "Reduce to 131,072 blocks to revise";
                if (!builds.revisionProblem()
                    .isEmpty()) return builds.revisionProblem();
            }
            String status = builds.status(false);
            return status.isEmpty() ? actionStatus(false, false) : status;
        };
        symmetry = add(new SymmetryInspector(state, input));
        transform = add(
            new TransformInspector(
                state,
                builds,
                placementStatus,
                actions,
                input,
                clipboard,
                selectTool,
                host,
                notice,
                linkStack,
                sectionProblem));
        recolor = add(new RecolorInspector(state, builds, palette, actions, input, clipboard, notice, selectTool));
        hollow = add(new HollowInspector(state, builds, placementStatus, numbers, actions));
        blockOperation = add(
            new BlockOperationInspector(
                state,
                builds,
                palette,
                actions.add(fillAction(builds::editTarget)),
                placementStatus));
        selectionTool = add(new SelectionToolInspector(state, builds, numbers, actions, placementStatus, applyKey));
        solidSelection = add(new SolidSelectionInspector(state, builds, numbers, actions, placementStatus, applyKey));
        formula = add(
            new FormulaInspector(
                state,
                builds,
                numbers,
                input,
                clipboard,
                actions.add(fillAction(builds::formula)),
                placementStatus));
        biome = add(new BiomeInspector(state, builds, numbers, input, clipboard, actions, placementStatus));
        vegetation = add(new VegetationInspector(state, builds, actions, placementStatus, pickScatterSchematic));
        lighting = add(new LightingInspector(state, builds, actions, placementStatus, review));
        inspect = add(new InspectInspector(state, clipboard, actions));
        cleanup = add(new CleanupInspector(state, builds, actions, placementStatus, review));
        for (int i = 0; i < physics.length; i++) {
            boolean settle = i == 1;
            Button option = advanced
                .add(new Button(settle ? "Settle" : "Frozen", null, () -> state.settleEdits = settle));
            option.centerLabel = true;
            option.face = Face.SMALL;
            option.active = () -> state.settleEdits == settle;
            option.help = settle ? "Drop sand and gravel onto their support in the same undo step"
                : "Place blocks exactly where they go, even floating sand";
            physics[i] = option;
        }
    }

    /** Placement edits that can let loose blocks settle afterwards. */
    private boolean settles() {
        return switch (state.tool) {
            case STACK -> !state.stackAround();
            case FILL, CLIPBOARD, MOVE, SHAPE -> true;
            default -> false;
        };
    }

    private boolean replacing() {
        return state.tool == Tool.FILL && state.replacing;
    }

    private int matchHeight() {
        return replacing() ? match.contentHeight() + 4 : 0;
    }

    private Mode fillMode() {
        return state.tool == Tool.FILL ? state.fillMode : Mode.VOLUME;
    }

    Button fillAction(Runnable action) {
        Button button = new MaterialAction(
            "",
            null,
            action,
            () -> MaterialAction.preview(state, builds),
            "Incoming blocks",
            numbers,
            clipboard,
            notice);
        button.invalid = () -> builds.impact() != null && builds.impact()
            .unloaded();
        return button;
    }

    private void fillMode(boolean matching, Consumer<Tool> selectTool) {
        state.replacing = matching;
        if (state.tool != Tool.FILL) selectTool.accept(Tool.FILL);
    }

    String copyProblem() {
        if (placing()) return "Finish or cancel the paste before copying";
        if (state.selection.count() == 0 && state.first == null) return "Select a region to copy";
        return builds.status(false);
    }

    String pasteProblem() {
        if (builds.clipboard() == null) return NEED_CLIPBOARD;
        if (!builds.canPaste()) return builds.status(false);
        return "Finish or cancel the current paste first";
    }

    private String unpinLabel() {
        return blockOperation.canUseSelection() ? "Use selection" : "Unpin";
    }

    boolean regionErase() {
        return blockOperation.regionErase();
    }

    boolean targeted() {
        return state.tool == Tool.ERASE || state.tool == Tool.FLOOD || state.tool == Tool.SURFACE;
    }

    boolean placing() {
        return !placementStatus.get()
            .isEmpty();
    }

    boolean needsSelectionShortcut() {
        Button commit = state.tool == Tool.POLYGON ? selectionTool.commit : solidSelection.commit;
        return commit.visible && commit.enabled.getAsBoolean()
            && commit.keycap.get()
                .isEmpty();
    }

    boolean showsFillKey() {
        return fill.visible && !fill.keycap.get()
            .isEmpty();
    }

    boolean overPreviewControl(Input input) {
        return !state.original && input.hovered(compare) && builds.canCompareFill();
    }

    boolean canApplyFill() {
        return fill.enabled.getAsBoolean();
    }

    static String disabledReason(BuildActions builds, Supplier<String> placement, Supplier<String> prerequisite) {
        String problem = placement.get();
        if (problem.isEmpty()) problem = builds.status(false);
        return problem.isEmpty() ? prerequisite.get() : problem;
    }

    boolean applyRegionTool() {
        return switch (state.tool) {
            case FILL -> fill.press();
            case STACK, MOVE -> transform.apply();
            case RECOLOR -> recolor.apply();
            case HOLLOW -> hollow.apply();
            case DEFORM -> formula.apply();
            case BIOME -> biome.apply();
            case CLEANUP -> cleanup.apply();
            case VEGETATION -> vegetation.apply();
            case LIGHTING -> lighting.apply();
            case ERASE, FLOOD, SURFACE -> {
                if (!builds.canEditTarget()) yield false;
                builds.editTarget();
                yield true;
            }
            default -> false;
        };
    }

    boolean editingText() {
        return blockOperation.editingText() || shape.editingText()
            || transform.editingText()
            || brushSize.editing()
            || smoothPasses.editing()
            || sculptStrength.editing()
            || sculptTaper.editing()
            || terraceStep.editing()
            || formula.editingText()
            || biome.editingText();
    }

    private static int sculptHeight(int width) {
        return width >= WIDE_SCULPT ? 73 : 97;
    }

    int bodyHeight(int width, int available) {
        recolor.availableHeight = available;
        int symmetryHeight = mirrors() ? SymmetryInspector.HEIGHT : 0;
        shape.availableHeight = available - symmetryHeight;
        return toolHeight(width) + symmetryHeight;
    }

    int advancedHeight() {
        return (settles() ? 32 : 0) + (replacing() ? 32 : 0);
    }

    void advanced(Rect area) {
        int y = area.y;
        keepOrientation.visible = replacing();
        keepOrientation.bounds = new Rect(area.x, y, area.width, 28);
        if (replacing()) y += 32;
        Theme.row(physics, area, y, 96, settles());
    }

    void drawAdvanced(Paint paint, Rect area) {
        if (settles()) paint.label(
            "Edit physics",
            new Rect(area.x + 12, physics[0].bounds.y, 92, 28),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }

    private boolean mirrors() {
        return !state.detaching() && !state.editingSection() && state.tool.supportsSymmetry();
    }

    private static final int FILL_COLUMNS = 4;

    private int fillRows() {
        return replacing() ? 62 : 120;
    }

    private int toolHeight(int width) {
        return switch (state.tool) {
            case BOX -> (hasRegion() ? 109 : state.selection.count() == 0 ? 90 : 32)
                + (offerActions() ? 56 : startGuide.visible ? 34 : 0);
            case SHAPE -> shape.contentHeight();
            case STACK, MOVE -> transform.contentHeight();
            case RECOLOR -> recolor.contentHeight();
            case HOLLOW -> hollow.contentHeight();
            case FILL -> fillRows() + matchHeight();
            case ERASE, FLOOD, SURFACE -> blockOperation.contentHeight();
            case POLYGON, WAND -> selectionTool.contentHeight();
            case SHAPE_SELECT -> solidSelection.contentHeight();
            case DEFORM -> formula.contentHeight() + formulaBrushHeight();
            case BIOME -> biome.contentHeight();
            case VEGETATION -> vegetation.contentHeight();
            case LIGHTING -> lighting.contentHeight();
            case INSPECT -> inspect.contentHeight();
            case CLEANUP -> cleanup.contentHeight();
            case CLIPBOARD -> placing() ? transform.contentHeight() : 89;
            case PAINT -> state.paintVolume ? 89 : 119;
            case SMOOTH -> INTENT_ROW + 120;
            case SCULPT -> sculptHeight(width) + 30
                + (state.usesSculptTaper() ? 180
                    : state.sculptMode.usesFalloff() ? 150
                        : shiftsSurface() ? 120 : state.sculptMode == Terrain.Mode.FLATTEN ? 90 : 60);
            default -> 0;
        };
    }

    boolean statusOnly() {
        return !placing() && (state.tool == Tool.PAINT || state.tool == Tool.SCULPT || formulaBrushHeight() > 0);
    }

    String actionStatus(boolean guided, boolean maskOffscreen) {
        if (mirrors() && state.symmetryPicking) return "Right-click a block to set the symmetry center";
        if (state.gradientPicking != 0 && state.gradientPins())
            return "Right-click a block to pin the gradient " + (state.gradientPicking == 1 ? "start" : "end");
        return switch (state.tool) {
            case BOX -> boxStatus();
            case FILL -> fillStatus(maskOffscreen);
            case RECOLOR -> recolor.status();
            case HOLLOW -> hollow.actionStatus();
            case ERASE, FLOOD, SURFACE -> blockOperation.status();
            case POLYGON, WAND -> selectionTool.status(guided);
            case SHAPE_SELECT -> solidSelection.status(guided);
            case DEFORM -> formula.status();
            case BIOME -> biome.status();
            case VEGETATION -> vegetation.status();
            case LIGHTING -> lighting.status();
            case INSPECT -> inspect.status(guided);
            case CLEANUP -> cleanup.status();
            case STACK -> transform.stackStatus(guided);
            case MOVE -> transform.moveStatus(guided);
            case SHAPE -> shape.actionStatus(guided, numbers);
            case PAINT, SMOOTH, SCULPT -> brushStatus();
            case CLIPBOARD -> builds.clipboard() == null ? guided ? "" : NEED_CLIPBOARD
                : builds.canCopy() ? "Copy replaces the clipboard" : "";
            default -> "";
        };
    }

    private String brushStatus() {
        if (state.tool == Tool.PAINT) {
            String problem = builds.fillOutputProblem();
            if (!problem.isEmpty()) return problem;
        }
        if (mirrors() && state.mirroredStrokeTooLarge) {
            if (state.stroke == EditorState.Stroke.IDLE) return "Reduce brush size or turn off a mirror";
            return state.tool == Tool.PAINT && state.affected > 0 ? "Mirror limit · Release to paint earlier marks"
                : "Mirror limit · Cancel and use a smaller brush";
        }
        if (state.stroke != EditorState.Stroke.IDLE) {
            String verb = switch (state.tool) {
                case PAINT -> "paint";
                case SMOOTH -> "smooth";
                default -> switch (state.sculptMode) {
                        case GRAVITY -> "drop blocks";
                        case RIVERBED -> "carve channel";
                        case TALUS -> "erode slope";
                        default -> state.sculptMode.label.toLowerCase(Locale.ROOT);
                    };
            };
            String detail = state.affected == BuildRequest.PaintStroke.MAX_BLOCKS ? "Stroke limit"
                : state.affected == 0 ? "" : number(state.affected) + " highlighted";
            return BrushProfile.strokeStatus(state.stroke, verb, detail);
        }
        if (!state.targetPreviewStatus.isEmpty() && (state.heightBrush() || state.tool == Tool.PAINT))
            return state.targetPreviewStatus;
        if (state.tool == Tool.SCULPT
            && (state.sculptMode == Terrain.Mode.FLATTEN || state.sculptMode == Terrain.Mode.TERRACE
                || state.sculptMode == Terrain.Mode.BLEND
                || state.sculptMode == Terrain.Mode.RIVERBED))
            return "First block sets the level";
        return BrushProfile.idleStatus(state);
    }

    enum FillFix {

        SELECT("Select region"),
        SOURCE("Edit source"),
        TARGET("Edit target"),
        OUTPUT("Edit output"),
        MASK("Edit mask");

        final String label;

        FillFix(String label) {
            this.label = label;
        }
    }

    private FillFix fillFix() {
        if (state.first != null || builds.busy()) return null;
        if (state.selection.count() == 0) return FillFix.SELECT;
        if (replacing() && state.replaceSources.isEmpty()) return FillFix.SOURCE;
        if (!state.fillingNearest() && !builds.fillOutputProblem()
            .isEmpty()) return FillFix.OUTPUT;
        EditorState.Impact impact = builds.impact();
        if (impact == null || !impact.complete() || impact.changes() > 0) return null;
        if (impact.masked() > 0) return FillFix.MASK;
        if (impact.matched() == 0) return replacing() ? FillFix.SOURCE : FillFix.TARGET;
        return FillFix.OUTPUT;
    }

    boolean offersMaskFix() {
        return fixFill.visible && offeredFix == FillFix.MASK;
    }

    String fillLabel() {
        if (state.original) return "Show result";
        EditorState.Impact impact = builds.impact();
        String verb = replacing() ? "Replace" : "Fill";
        if (impact == null) return verb;
        if (impact.unloaded()) return "Unloaded chunks";
        return impact.complete() ? verb + " " + number(impact.changes())
            : replacing() ? "Review replace…" : "Review fill…";
    }

    String fillHelp() {
        String status = builds.status(false);
        if (!status.isEmpty()) return status;
        if (state.original) return "Preview the result without changing the world";
        EditorState.Impact impact = builds.impact();
        if (impact == null || !impact.complete()) return fillStatus(false);
        int unchanged = impact.matched() - impact.masked() - impact.changes();
        return number(impact.matched()) + (replacing() ? " matched" : " targeted")
            + " · "
            + number(impact.masked())
            + " excluded · "
            + number(unchanged)
            + " unchanged";
    }

    private String fillStatus(boolean showMask) {
        if (state.original) return "Original · Preview before applying";
        EditorState.Impact impact = builds.impact();
        if (impact == null) {
            if (replacing() && state.replaceSources.isEmpty()) return "Choose a block to match";
            String problem = state.fillingNearest() ? "" : builds.fillOutputProblem();
            return problem.isEmpty() ? "Calculating changes…" : problem;
        }
        if (impact.unloaded()) return "Bounds only · unloaded chunks";
        if (impact.limited()) return "Preview too large · 262,144 limit";
        if (impact.matched() == 0) return replacing() ? "No matching blocks" : "No target blocks";
        if (impact.masked() > 0) {
            String excluded = number(impact.masked()) + " excluded";
            if (impact.changes() > 0 && state.settleEdits) return "Before settling · " + excluded + " by mask";
            return excluded + (showMask ? " · " + state.globalMask.label() : " by mask");
        }
        if (impact.changes() == 0) return "Already matches output";
        String prefix = state.settleEdits ? "Before settling · " : "";
        if (showMask && state.globalMask.active())
            return prefix + (state.usesMask() ? "Mask · " + state.globalMask.label()
                : state.mask() == null ? "Mask ignored" : "Reserved areas protected");
        if (state.fillingNearest()) return prefix + "Air and liquids → nearest material";
        String output = state.pairOutputs() ? "Paired"
            : state.usesFillMix() ? state.patternMode.label : state.material.name;
        String source = fillMode() == Mode.VOLUME ? "Selection" : fillMode().title;
        return prefix + (replacing() ? replacementSummary(output) : source + " → " + output);
    }

    private String replacementSummary(String output) {
        EditorState.MatchEntry first = state.replaceSources.get(0);
        String source = first.material.name + (first.anyMetadata ? " (any)" : "");
        if (state.replaceSources.size() > 1) source += " +" + (state.replaceSources.size() - 1);
        return source + " → " + output;
    }

    /** The brush size and footprint rows under Generate / Deform in brush mode. */
    private int formulaBrushHeight() {
        return state.tool == Tool.DEFORM && state.formulaBrush ? 62 : 0;
    }

    private boolean shiftsSurface() {
        return switch (state.sculptMode) {
            case RAISE, LOWER, TERRACE, TALUS, ROUGHEN, BLEND, RIVERBED -> true;
            default -> false;
        };
    }

    private boolean confirmsSelection() {
        return state.tool == Tool.POLYGON
            || state.tool == Tool.SHAPE_SELECT && state.solidMode != EditorState.SolidMode.CHUNK;
    }

    static String operationLabel(Operation operation) {
        return OPERATION_LABELS[operation.ordinal()];
    }

    private String boxStatus() {
        if (state.needsSelection()) return SelectionToolInspector.missingSelection(state);
        if (state.selection.count() == 0) return "";
        return switch (state.operation) {
            case REPLACE -> state.recolor.limiting() ? "Next box replaces only this area" : "";
            case ADD -> "Next box adds a region";
            case SUBTRACT -> "Next box removes the overlap";
            case INTERSECT -> "Next box keeps only the overlap";
        };
    }

    private boolean hasRegion() {
        return state.first != null || state.selection.activeBox() != null;
    }

    void chooseSource() {
        match.chooseSource();
    }

    void afterFirstEdit(boolean undone) {
        firstEditRevision = state.selection.revision();
        anotherBlock.label = () -> undone ? "Try another block" : "Change block";
    }

    private boolean offerActions() {
        return state.tool == Tool.BOX && state.first == null
            && state.selection.count() > 0
            && !guiding
            && !state.recolor.limiting()
            && !placing();
    }

    void layout(Rect area, boolean toolsVisible, Rect viewport, Rect actions, boolean guidedFill, boolean filled) {
        bounds = area;
        int x = area.x;
        int w = area.width;
        top = area.y;
        boolean selecting = state.tool.family == Tool.Family.SELECTION;
        boolean fillTool = state.tool == Tool.FILL;
        boolean clipboard = state.tool == Tool.CLIPBOARD;
        for (int i = 0; i < fillModes.length - 1; i++) {
            fillModes[i].visible = fillTool && !replacing();
            fillModes[i].bounds = Theme
                .property(area, top + 56 + i / FILL_COLUMNS * 32, 0, i % FILL_COLUMNS, FILL_COLUMNS);
        }
        Button replace = fillModes[fillModes.length - 1];
        back.visible = volume.visible = replace.visible = fillTool;
        back.bounds = new Rect(x, top, 76, 28);
        volume.bounds = Theme.property(area, top, 80, 0, 2);
        replace.bounds = Theme.property(area, top, 80, 1, 2);
        // At minimum width, lend some of Add's space to the two longer labels.
        int extra = w < 248 ? 5 : 0;
        int modeX = x;
        for (int i = 0; i < modes.length; i++) {
            modes[i].visible = selecting;
            int right = x + (w + 4) * (i + 1) / modes.length;
            if (i == Operation.ADD.ordinal()) right -= 2 * extra;
            if (i == Operation.SUBTRACT.ordinal()) right -= extra;
            modes[i].bounds = new Rect(modeX, top, right - modeX - 4, 26);
            modes[i].face = Face.SMALL;
            modeX = right;
        }
        startGuide.bounds = new Rect(x, top + 90, w, 28);
        boolean offer = offerActions();
        int actionX = x;
        int actionY = top + (hasRegion() ? 128 : 56);
        if (!offer) firstEditRevision = -1;
        boolean followUp = offer && firstEditRevision == state.selection.revision();
        repeatBox.visible = offer && !followUp;
        repeatBox.bounds = new Rect(x + w - 88, actionY - 24, 88, 22);
        anotherArea.visible = anotherBlock.visible = followUp;
        anotherArea.bounds = new Rect(x, actionY, w / 2, 28);
        anotherBlock.bounds = new Rect(x + w / 2 + 4, actionY, w - w / 2 - 4, 28);
        for (int i = 0; i < nextActions.length; i++) {
            int right = x + (w + 4) * (i + 1) / 4 - (i == 0 && w < 280 ? 9 : 0);
            nextActions[i].visible = offer && !followUp;
            nextActions[i].bounds = new Rect(actionX, actionY, right - actionX - 4, 28);
            actionX = right;
        }
        boolean painting = state.tool == Tool.PAINT;
        boolean smoothing = state.tool == Tool.SMOOTH;
        boolean sculpting = state.tool == Tool.SCULPT;
        boolean formulaBrush = formulaBrushHeight() > 0;
        boolean brushing = painting || smoothing || sculpting || formulaBrush;
        int sizeY = top + (painting ? 0
            : smoothing ? INTENT_ROW + 31 : formulaBrush ? formula.contentHeight() + 6 : sculptHeight(w));
        brushSize.layout(slider(sizeY), brushing);
        row(brushFootprints, brushing, sizeY + 30);
        sphere.visible = sculpting;
        sphere.bounds = new Rect(x, top + toolHeight(w) - 30, w, 25);
        paintVolume.visible = painting;
        paintVolume.bounds = new Rect(x, sizeY + 60, w, 25);
        paintBuried.bounds = new Rect(x, sizeY + 90, w, 25);
        paintBuried.visible = painting && !state.paintVolume;
        smoothPasses.visible = smoothing;
        smoothPasses.bounds = slider(top + INTENT_ROW);
        row(smoothIntents, smoothing, top);
        int leading = w >= WIDE_SCULPT ? 4 : 3;
        for (int i = 0; i < sculptModes.length; i++) {
            // Keep the longer names in pairs on narrow panels.
            int columns = i < 2 * leading ? leading : 2;
            int row = i < 2 * leading ? i / leading : 2 + (i - 2 * leading) / 2;
            int column = i % columns;
            int left = (w + 3) * column / columns;
            int right = (w + 3) * (column + 1) / columns;
            sculptModes[i].bounds = new Rect(x + left, top + row * 24, right - left - 3, 22);
            sculptModes[i].visible = sculpting;
        }
        boolean strength = sculpting && shiftsSurface();
        boolean terrace = state.sculptMode == Terrain.Mode.TERRACE;
        sculptStrength.visible = strength && !terrace;
        terraceStep.visible = strength && terrace;
        sculptStrength.help = switch (state.sculptMode) {
            case TALUS -> "Maximum layers moved per column";
            case RIVERBED -> "Depth below the starting height and maximum cut per stroke";
            default -> "Maximum height change in blocks";
        };
        Theme.row(falloffs, bounds, sizeY + 120, 56, sculpting && state.sculptMode.usesFalloff());
        sculptTaper.layout(new Rect(x + 84, sizeY + 150, w - 84, 25), state.usesSculptTaper());
        terraceStep.bounds = sculptStrength.bounds = new Rect(x + 84, sizeY + 90, w - 84, 25);
        naturalTerrain.visible = smoothing
            || sculpting && (shiftsSurface() || state.sculptMode == Terrain.Mode.FLATTEN);
        naturalTerrain.help = smoothing ? "Protect non-terrain blocks during smoothing"
            : "Look through trees and buildings to find the ground";
        naturalTerrain.bounds = new Rect(x, sizeY + 60, w, 25);
        match.visible = replacing();
        match.layout(new Rect(x, top + fillRows(), w, match.contentHeight()));
        swapMatch.visible = match.visible;
        swapMatch.bounds = new Rect(x + w - 112, match.bounds.y - 27, 54, 24);
        resetMatch.visible = match.visible;
        resetMatch.bounds = new Rect(x + w - 54, match.bounds.y - 27, 54, 24);
        symmetry.layout(
            new Rect(x, top + toolHeight(w) + 4, w, SymmetryInspector.HEIGHT),
            viewport,
            toolsVisible && mirrors());
        Rect bar = new Rect(
            actions.x + Theme.INSET,
            actions.y + 26,
            actions.width - 2 * Theme.INSET,
            Theme.ACTION_HEIGHT);
        boolean placing = placing();
        smoothSelection.visible = smoothing && !placing;
        smoothSelection.bounds = bar;
        saveSchematic.visible = browseSchematics.visible = clipboard && !placing;
        int saveWidth = Math.min(114, w / 3);
        saveSchematic.bounds = new Rect(x, top + 58, saveWidth, 25);
        browseSchematics.bounds = new Rect(x + saveWidth + 4, top + 58, w - saveWidth - 4, 25);
        paste.help = !placing ? "Position and turn the clipboard before pasting"
            : state.repeatPaste() ? "Paste here and aim again with the same turns and mirrors"
                : "Paste at the pinned position and finish placing";
        discard.help = placing ? "Cancel the preview and keep the clipboard"
            : state.canReturnToStack() ? "Discard group changes and return to Stack" : "";
        fill.visible = !placing && fillTool && !guidedFill;
        copy.visible = !placing && clipboard;
        paste.visible = clipboard || placing;
        boolean pinnedShape = state.tool == Tool.SHAPE && (state.shapePinned() || state.restorablePinCount() > 0);
        boolean targeted = targeted();
        boolean inspecting = state.tool == Tool.INSPECT;
        discard.visible = placing || pinnedShape
            || targeted && blockOperation.pinned()
            || inspecting && (state.measuring || state.editPin != null);
        clear.visible = !placing && selecting && !state.recolor.limiting();
        offeredFix = fillTool && !placing && !filled ? fillFix() : null;
        fixFill.visible = offeredFix != null && !(guidedFill && offeredFix == FillFix.OUTPUT);
        compare.visible = fillTool && !placing && !filled && !state.original && offeredFix == null;
        Rect secondary = guidedFill ? new Rect(bar.right() - 104, actions.y + 3, 104, 24)
            : new Rect(bar.right() - 104, bar.y, 104, bar.height);
        fixFill.bounds = compare.bounds = secondary;
        fill.bounds = state.original && !fixFill.visible ? bar : new Rect(bar.x, bar.y, bar.width - 110, bar.height);
        if (fill.visible) fill.help = fillHelp();
        if (fixFill.visible) fixFill.help = offeredFix == FillFix.MASK ? state.globalMask.label() : fillStatus(false);
        undoSelection.visible = !placing && (selecting || state.inspectingSelection());
        clear.bounds = new Rect(bar.right() - 76, bar.y, 76, bar.height);
        int undoRight = state.recolor.limiting() ? bar.right() : clear.bounds.x - 4;
        int undoX = confirmsSelection() ? undoRight - 32 : bar.x;
        undoSelection.bounds = new Rect(undoX, bar.y, undoRight - undoX, bar.height);
        int secondaryWidth = clipboard ? Math.min(115, bar.width * 2 / 5) : discard.visible ? 115 : 86;
        copy.bounds = new Rect(bar.x, bar.y, secondaryWidth, bar.height);
        if (targeted && !placing) {
            secondaryWidth = blockOperation.canUseSelection() ? 99 : 70;
            discard.help = blockOperation.canUseSelection() ? "Unpin and target the selection" : "Release the pin";
        }
        discard.bounds = new Rect(bar.x, bar.y, secondaryWidth, bar.height);
        paste.bounds = new Rect(bar.x + secondaryWidth + 4, bar.y, bar.width - secondaryWidth - 4, bar.height);
        shape.layout(
            x,
            top,
            w,
            viewport,
            toolsVisible && state.tool == Tool.SHAPE,
            !placing && state.tool == Tool.SHAPE,
            pinnedShape ? paste.bounds : bar);
        boolean transforming = state.tool == Tool.STACK || state.tool == Tool.MOVE || clipboard && placing;
        transform.layout(x, top, w, toolsVisible && transforming, !placing && transforming, bar);
        recolor
            .layout(x, top, w, toolsVisible && state.tool == Tool.RECOLOR, !placing && state.tool == Tool.RECOLOR, bar);
        hollow.layout(x, top, w, toolsVisible && state.tool == Tool.HOLLOW, !placing && state.tool == Tool.HOLLOW, bar);
        blockOperation
            .layout(area, toolsVisible && targeted, !placing && targeted, blockOperation.pinned() ? paste.bounds : bar);
        boolean expressing = state.tool == Tool.DEFORM;
        formula.layout(x, top, w, toolsVisible && expressing, !placing && expressing, bar);
        boolean biomes = state.tool == Tool.BIOME;
        biome.layout(x, top, w, toolsVisible && biomes, !placing && biomes, bar);
        boolean planting = state.tool == Tool.VEGETATION;
        vegetation.layout(area, toolsVisible && planting, !placing && planting, bar);
        boolean relighting = state.tool == Tool.LIGHTING;
        lighting.layout(area, toolsVisible && relighting, !placing && relighting, bar);
        if (undoSelection.visible && state.inspectingSelection()) {
            int width = (bar.width - 4) / 2;
            undoSelection.bounds = new Rect(bar.x, bar.y, width, bar.height);
            inspect.layout(
                area,
                toolsVisible && inspecting,
                true,
                new Rect(bar.x + width + 4, bar.y, bar.width - width - 4, bar.height));
        } else inspect.layout(area, toolsVisible && inspecting, !placing && inspecting, paste.bounds);
        boolean cleaning = state.tool == Tool.CLEANUP;
        cleanup.layout(area, toolsVisible && cleaning, !placing && cleaning, bar);
        boolean tracing = state.tool == Tool.POLYGON || state.tool == Tool.WAND;
        Rect selectAction = new Rect(bar.x, bar.y, Math.max(0, undoX - bar.x - 4), bar.height);
        selectionTool.layout(x, top, w, toolsVisible && tracing, !placing && tracing, selectAction);
        boolean shaping = state.tool == Tool.SHAPE_SELECT;
        solidSelection.layout(x, top, w, toolsVisible && shaping, !placing && shaping, selectAction);
    }

    private Rect slider(int y) {
        return new Rect(bounds.x + 62, y, bounds.width - 62, 25);
    }

    private void row(Button[] buttons, boolean visible, int y) {
        Theme.row(buttons, bounds, y, 0, visible);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Rect area = bounds;
        switch (state.tool) {
            case BOX -> drawSelection(paint, area.x, area.width, top);
            case FILL -> {
                if (replacing()) {
                    paint.label(
                        "From",
                        new Rect(area.x, match.bounds.y - 27, 76, 24),
                        Theme.MUTED,
                        Face.SMALL,
                        Align.LEFT);
                } else {
                    paint.label(
                        "Target",
                        new Rect(area.x, top + 32, area.width, 24),
                        Theme.MUTED,
                        Face.SMALL,
                        Align.LEFT);
                }
            }
            case PAINT -> {
                drawSlider(paint, "Size", brushSize);
            }
            case SMOOTH -> {
                drawSlider(paint, "Passes", smoothPasses);
                drawSlider(paint, "Size", brushSize);
            }
            case SCULPT -> {
                drawSlider(paint, "Size", brushSize);
                if (terraceStep.visible) drawSlider(paint, "Step", terraceStep);
                if (sculptStrength.visible) drawSlider(paint, switch (state.sculptMode) {
                    case TALUS -> "Layers";
                    case RIVERBED -> "Depth";
                    default -> "Height";
                }, sculptStrength);
                if (sculptTaper.visible) drawSlider(paint, "Taper", sculptTaper);
                if (falloffs[0].visible) paint.label(
                    "Falloff",
                    new Rect(bounds.x, falloffs[0].bounds.y, 56, 25),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
            }
            case DEFORM -> {
                if (formulaBrushHeight() > 0) drawSlider(paint, "Size", brushSize);
            }
            case CLIPBOARD -> {
                if (!placing()) drawClipboard(paint, area.x, area.width, top);
            }
            default -> {}
        }
    }

    private void drawSlider(Paint paint, String label, Widget slider) {
        paint.label(label, new Rect(bounds.x, slider.bounds.y, 60, 25), Theme.MUTED, Face.SMALL, Align.LEFT);
        int y = slider.bounds.y + 12;
        if (slider == brushSize) brushProfile.drawSize(paint, state, bounds.x + 46, y);
        if (slider == sculptStrength && state.sculptMode.usesFalloff())
            brushProfile.drawFalloff(paint, state, bounds.x + 58, y);
    }

    private void drawSelection(Paint paint, int x, int w, int top) {
        if (offerActions()) {
            int y = anotherArea.bounds.y - 23;
            paint.label("Use selection", new Rect(x, y, 92, 22), Theme.TEXT, Face.SMALL, Align.LEFT);
            if (!repeatBox.visible && !anotherArea.visible && !state.replaceSources.isEmpty()) {
                String output = state.weightedFill ? state.replacePaired ? "Paired" : state.patternMode.label
                    : state.material == null ? "Choose output" : state.material.name;
                paint.label(
                    replacementSummary(output),
                    new Rect(x + 94, y, w - 94, 22),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.RIGHT);
            }
        }
        Cuboid active = state.selection.activeBox();
        Cuboid pending = state.pending();
        if (active != null || state.first != null) {
            BlockPos a = state.first == null ? active.cornerA : state.first;
            BlockPos b = state.first == null ? active.cornerB : pending == null ? null : pending.cornerB;
            drawCoordinates(paint, x, top + 36, w, "Corner A", a);
            drawCoordinates(paint, x, top + 70, w, state.first == null ? "Corner B" : "Preview B", b);
        } else if (state.selection.count() == 0) {
            int y = top + 44;
            int color = ToolStyle.color(Tool.BOX);
            // Opposite corners of the same volume, as shown by the viewport selection.
            for (int i = 0; i < 2; i++) {
                int left = x + 7 + i * 12;
                int edge = y + 10 - i * 10;
                paint.line(left, edge, left + 32, edge, color);
                paint.line(left, edge + 24, left + 32, edge + 24, color);
                for (int dx = 0; dx <= 32; dx += 32) {
                    paint.line(left + dx, edge, left + dx, edge + 24, color);
                    paint.line(x + 7 + dx, y + 10 + i * 24, x + 19 + dx, y + i * 24, color);
                }
            }
            paint.roundedFill(new Rect(x + 3, y + 30, 8, 8), 2, color);
            paint.roundedFill(new Rect(x + 47, y - 4, 8, 8), 2, color);
            paint
                .label("Right-click a corner", new Rect(x + 68, y - 4, w - 68, 20), Theme.TEXT, Face.TITLE, Align.LEFT);
            paint.label(
                "Then the opposite corner",
                new Rect(x + 68, y + 17, w - 68, 20),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
    }

    private static void drawCoordinates(Paint paint, int x, int y, int w, String label, BlockPos position) {
        paint.smallText(label, x, y + 8, Theme.MUTED);
        if (position == null) return;
        int start = x + 64;
        int field = (w - 64 - 8) / 3;
        drawCoordinate(paint, start, y, field, "X", position.x);
        drawCoordinate(paint, start + field + 4, y, field, "Y", position.y);
        drawCoordinate(paint, start + 2 * (field + 4), y, x + w - start - 2 * (field + 4), "Z", position.z);
    }

    private static void drawCoordinate(Paint paint, int x, int y, int w, String axis, int value) {
        Theme.surface(paint, new Rect(x, y, w, 26), Theme.WELL, Theme.LINE);
        paint.label(axis, new Rect(x + 4, y, 13, 26), Theme.MUTED, Face.SMALL, Align.LEFT);
        paint.label(Integer.toString(value), new Rect(x + 16, y, w - 20, 26), Theme.TEXT, Face.MONO, Align.LEFT);
    }

    private void drawClipboard(Paint paint, int x, int w, int top) {
        BlockClipboard clipboard = builds.clipboard();
        if (clipboard == null) {
            paint.image(EMPTY_CLIPBOARD, new Rect(x + w - 40, top + 9, 36, 32));
            paint.text("Clipboard is empty", x, top + 17, Theme.TEXT, true);
            return;
        }
        BlockPos extent = clipboard.extent;
        paint.fit(
            (builds.architectureOnly() ? "Architecture" : "Clipboard") + " · "
                + number(clipboard.cells.size())
                + (clipboard.cells.size() == 1 ? " block" : " blocks")
                + (clipboard.omittedCells() == 0 ? "" : " · " + number(clipboard.omittedCells()) + " omitted")
                + (clipboard.spacingCells == 0 ? "" : " · " + number(clipboard.spacingCells) + " spacing"),
            new Rect(x, top + 5, w, Paint.LABEL_HEIGHT),
            Theme.TEXT,
            true);
        paint.fitMono(
            (extent.x + 1) + " × "
                + (extent.y + 1)
                + " × "
                + (extent.z + 1)
                + (clipboard.blockEntities == 0 ? ""
                    : " · " + number(clipboard.blockEntities)
                        + (clipboard.blockEntities == 1 ? " block entity" : " block entities"))
                + (clipboard.entities.isEmpty() ? ""
                    : " · " + number(clipboard.entities.size())
                        + (clipboard.entities.size() == 1 ? " entity" : " entities")),
            new Rect(x, top + 26, w, Paint.LABEL_HEIGHT),
            Theme.MUTED);
    }

    private String number(long value) {
        return numbers.format(value);
    }

}
