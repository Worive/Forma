package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildBackend.Progress;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.SelectionBoundary;
import com.worive.forma.common.core.SelectionShapes;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.ShapeRepeat.Direction;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

/** Translates editor state into build requests and presents the latest results to the workspace. */
public final class BuildActions {

    private static final int MAX_HOLLOW_PREVIEW_CELLS = 2048;
    private static final BuildRequest.Material WATER = new BuildRequest.Material(
        new BlockVariant("minecraft:water", 0),
        "Water");
    private static final BuildRequest.Material LAVA = new BuildRequest.Material(
        new BlockVariant("minecraft:lava", 0),
        "Lava");

    private final BuildBackend backend;
    private final IntSupplier worldHeight;
    private final Predicate<BlockPos> isAir;
    private final EditorState state;
    private BlockClipboard clipboard;
    private BlockClipboard originalClipboard;
    private BlockCounts clipboardCounts;
    private Map<String, Integer> unresolvedBlocks = Map.of();
    private BuildTimeline timeline = BuildTimeline.EMPTY;
    private boolean requestedHistory;
    private boolean loadingHistory;
    private int retryHistory;

    /** Once per world, after the backend handshake. Do not treat this read as a user action. */
    public void requestHistory() {
        if (requestedHistory || !ready() || retryHistory-- > 0) return;
        retryHistory = 60;
        requestedHistory = loadingHistory = true;
        if (!backend.submit(new BuildRequest.SavedBuilds(BuildRequest.SavedBuilds.HISTORY_ONLY), result -> {
            loadingHistory = false;
            if (result.outcome() == Outcome.BLOCKED) requestedHistory = false;
            else timeline = result.timeline();
        }, () -> requestedHistory = loadingHistory = false)) requestedHistory = loadingHistory = false;
    }

    public boolean loadingHistory() {
        return loadingHistory;
    }

    private String message = "";
    private BlockPos conflict;
    private boolean recentEdit;
    private boolean terrainChanged;
    private int resultSerial;
    private int completedFillSerial = -1;
    private int completedRoadSerial = -1;
    private ShapeDraft lastShape;
    private long lastShapeId;
    private boolean copied;
    private boolean stopping;
    private String historyProgress = "";
    private Outcome outcome = Outcome.UNCHANGED;
    private long hollowRevision = -1;
    private int hollowThickness;
    private int interiorCount;
    private List<BuildBackend.Biome> biomes;
    private long columnsRevision = -1;
    private long columns;
    private String checkedExpression;
    private Expression.SyntaxError syntaxError;

    public BuildActions(EditorState state, BuildBackend backend, IntSupplier worldHeight) {
        this(state, backend, worldHeight, pos -> false);
    }

    public BuildActions(EditorState state, BuildBackend backend, IntSupplier worldHeight, Predicate<BlockPos> isAir) {
        this.isAir = isAir;
        this.state = state;
        this.backend = backend;
        this.worldHeight = worldHeight;
    }

    private boolean ready() {
        return backend.unavailable()
            .isEmpty() && !backend.busy();
    }

    /** Writes also wait for an interrupted edit to be resolved with Undo or Redo. */
    public boolean canWrite() {
        return ready() && !timeline.interrupted();
    }

    private boolean canWriteSelection() {
        return canCopy() && !timeline.interrupted();
    }

    private BuildRequest.Material material() {
        return material(state.material);
    }

    private static BuildRequest.Material material(Material selected) {
        return new BuildRequest.Material(selected.block(), selected.name);
    }

    public boolean canFill() {
        if (state.tool == Tool.FILL && state.original) return false;
        EditorState.Impact impact = state.tool == Tool.FILL ? impact() : null;
        return (impact == null || !impact.unloaded() && (impact.limited() || impact.changes() > 0))
            && canWriteSelection()
            && (state.fillingNearest() || fillOutputProblem().isEmpty())
            && (!replacing() || !state.replaceSources.isEmpty());
    }

    public String fillOutputProblem() {
        if (!state.usesFillMix()) return state.material == null ? "Choose an output block" : "";
        if (state.fillMix.isEmpty()) return "Add an output block";
        if (state.pairOutputs()) {
            if (state.fillMix.size() != state.replaceSources.size()) return "Choose one output per source row";
            if (state.replaceSources.stream()
                .anyMatch(entry -> entry.anyMetadata)) return "Turn off Any meta for paired rows";
            if (state.replaceSources.stream()
                .map(entry -> entry.material.block())
                .distinct()
                .count() != state.replaceSources.size()) return "Choose distinct source blocks";
            return "";
        }
        for (EditorState.MixEntry entry : state.fillMix) {
            if (entry.weight < 1 || entry.weight > OutputPattern.MAX_WEIGHT) {
                return "Enter weights from 1 to " + OutputPattern.MAX_WEIGHT;
            }
        }
        if (state.patternMode == EditorState.PatternMode.GRADIENT) {
            if (state.gradientFrom == null || state.gradientTo == null) return "Pick the gradient's start and end";
            if (state.gradientFrom.equals(state.gradientTo)) return "Pick two different gradient points";
        }
        return "";
    }

    private OutputPattern fillPattern() {
        return state.outputPattern();
    }

    private boolean replacing() {
        return state.tool == Tool.FILL && state.replacing;
    }

    public void repeatSelection(List<Material> materials, BooleanSupplier current, Runnable selectShape,
        Consumer<Cuboid> frame) {
        if (!canWriteSelection() || state.globalMask.active() || state.settleEdits || state.symmetry.active()) return;
        if (linkStackProblem().isEmpty()) {
            linkStack(materials, current, selectShape);
            return;
        }
        Cuboid bounds = Cuboid.span(state.selection.outlines());
        boolean west = (long) bounds.min.x + 3L * (bounds.max.x - bounds.min.x + 1) > 30000000;
        BlockPos pin = bounds.min.add(BuildRequest.Stack.adjacent(bounds, 0, west));
        ShapeRepeat repeat = new ShapeRepeat(2, west ? Direction.WEST : Direction.EAST, 0);
        captureSection(materials, current, selectShape, frame, bounds, pin, repeat);
    }

    private void captureSection(List<Material> materials, BooleanSupplier current, Runnable selectShape,
        Consumer<Cuboid> frame, Cuboid bounds, BlockPos pin, ShapeRepeat repeat) {
        long revision = state.selection.revision();
        BlockPos origin = bounds.min;
        submit(new BuildRequest.Copy(state.selection.disjointSnapshot()), null, result -> {
            if (result.outcome() != Outcome.COMPLETED) return;
            message = "Section capture cancelled";
            if (!current.getAsBoolean() || revision != state.selection.revision()
                || state.shapePinned()
                || state.pausedBuild()) return;
            try {
                BlockClipboard source = result.clipboard();
                if (source == null) throw new IllegalArgumentException("Select blocks to repeat");
                if (!origin.add(source.extent)
                    .equals(bounds.max)) throw new IllegalArgumentException("Section bounds changed · Capture again");
                ShapeDraft draft = BuildRecipe.sectionDraft(source, pin, repeat, materials, worldHeight(), Set.of());
                if (new SectionRecipe(
                    draft.section()
                        .source(),
                    pin,
                    repeat).encode()
                        .isEmpty())
                    throw new IllegalArgumentException("Section too complex to save · Select fewer blocks");
                boolean fromStack = state.tool == Tool.STACK && frame == null;
                var review = state.copyReview();
                selectShape.run();
                draft.restore(state);
                if (fromStack) state.rememberStack(review);
                state.revisingShape = false;
                state.protectSectionSource(origin);
                if (frame != null) frame.accept(Cuboid.span(List.of(state.shapeBounds(pin), bounds)));
                message = "Drag to move the group · Original stays in place";
            } catch (IllegalArgumentException invalid) {
                outcome = Outcome.BLOCKED;
                message = invalid.getMessage();
            }
        }, true);
    }

    public boolean canCopy() {
        return ready() && state.first == null && state.selection.count() > 0;
    }

    public boolean canPaste() {
        return canWrite() && clipboard != null;
    }

    public int worldHeight() {
        return worldHeight.getAsInt();
    }

    public BlockClipboard clipboard() {
        return clipboard;
    }

    /** Replaces the clipboard with blocks loaded outside the world, such as a schematic file. */
    public void loadClipboard(BlockClipboard loaded) {
        loadClipboard(loaded, Map.of());
    }

    public Map<String, Integer> unresolvedBlocks() {
        return unresolvedBlocks;
    }

    public void loadClipboard(BlockClipboard loaded, Map<String, Integer> missing) {
        unresolvedBlocks = Map.copyOf(missing);
        if (clipboard != loaded) state.stampMode(false);
        originalClipboard = null;
        activateClipboard(loaded);
    }

    public boolean architectureOnly() {
        return state.architectureOnly;
    }

    /** Saved shells carry protection but contain no unfiltered original. */
    public boolean canRestoreOriginal() {
        return originalClipboard != null;
    }

    /** Refuse an empty shell so switching modes cannot turn a paste into an air-only edit. */
    public boolean toggleArchitecture(Predicate<BlockVariant> ordinaryBlock) {
        if (architectureOnly()) {
            if (!canRestoreOriginal()) return false;
            state.stampMode(false);
            activateClipboard(originalClipboard);
            originalClipboard = null;
            return true;
        }
        if (clipboard == null) return false;
        BlockClipboard filtered = ArchitectureCopy.filter(clipboard, ordinaryBlock);
        if (filtered.cells.isEmpty()) return false;
        state.stampMode(false);
        originalClipboard = clipboard;
        activateClipboard(filtered);
        return true;
    }

    private void activateClipboard(BlockClipboard loaded) {
        clipboard = loaded;
        state.pathSource = loaded;
        state.architectureOnly = loaded != null && loaded.architectureOnly;
        clipboardCounts = null;
    }

    /** Source blocks only. Omissions, paste masks and the destination never change the clipboard. */
    public BlockCounts clipboardCounts() {
        if (clipboard == null) return null;
        if (clipboardCounts == null) clipboardCounts = BlockCounts.count(
            clipboard.cells.stream()
                .map(cell -> cell.block));
        return clipboardCounts;
    }

    public void copy() {
        if (!canCopy()) return;
        submit(new BuildRequest.Copy(state.selection.disjointSnapshot()));
    }

    /** Pastes with the pending turn, mirror, and air setting, and selects the result when asked. */
    public boolean paste(BlockPos anchor) {
        return paste(anchor, () -> {});
    }

    /** Returns queue acceptance. Only a completed paste advances the placement preview. */
    public boolean paste(BlockPos anchor, Runnable onPasted) {
        return paste(anchor, false, onPasted);
    }

    public boolean paste(BlockPos anchor, boolean emptyOnly, Runnable onPasted) {
        return paste(anchor, emptyOnly, null, onPasted);
    }

    public boolean paste(BlockPos anchor, boolean emptyOnly, Map<BlockPos, BlockVariant> reviewedClears,
        Runnable onPasted) {
        if (!canPaste()) return false;
        BuildRequest.Paste request = new BuildRequest.Paste(
            clipboard,
            anchor,
            state.pasteTransform,
            !emptyOnly && state.pasteAir,
            emptyOnly ? BuildRequest.BlockEntities.SKIP : state.pasteBlockEntities(),
            emptyOnly ? BuildRequest.Entities.SKIP : state.pasteEntities(),
            emptyOnly,
            reviewedClears);
        boolean selectResult = state.pasteSelectResult;
        long revision = state.selection.revision();
        return submit(physics(request), state.pasteMask(), result -> {
            if (state.pasteAnchor == anchor) {
                state.pasteReview = result.outcome() == Outcome.BLOCKED && request.pasteAir() ? result.conflict()
                    : null;
            }
            if (result.outcome() != Outcome.COMPLETED) return;
            if (selectResult && state.first == null && state.selection.revision() == revision) {
                state.selection.commit(pastedBoxes(request), false);
            }
            onPasted.run();
        });
    }

    /** The copied boxes where a paste lands them. */
    static List<Cuboid> pastedBoxes(BuildRequest.Paste paste) {
        Cuboid span = paste.clipboard()
            .span(paste.anchor());
        List<Cuboid> boxes = new ArrayList<>();
        for (Cuboid box : paste.clipboard().region) {
            boxes.add(
                paste.transform()
                    .apply(box.translated(paste.anchor()), span));
        }
        return boxes;
    }

    public String stackProblem() {
        if (state.selection.count() == 0) return "Select a region first";
        if (state.stackAround()) return state.stackPivot == null ? "Right-click a block to pin the axis" : "";
        BlockPos run = state.stackRun();
        BlockPos offset = run != null ? run : state.stackStep();
        if (offset.equals(new BlockPos(0, 0, 0)))
            return run != null ? "Choose an end away from the source" : "Enter a step or choose a direction";
        if (!BuildRequest.Stack.withinStepLimit(offset, run != null ? state.stackCopies : 1))
            return "Use a step of at most " + BuildRequest.Stack.MAX_STEP + " blocks per axis";
        Cuboid span = Cuboid.span(state.selection.outlines());
        if (run != null) {
            int height = worldHeight.getAsInt();
            if (!BuildRequest.Stack.inWorld(span.translated(run), height)
                || state.stackBothSides && !BuildRequest.Stack.inWorld(span.translated(run.times(-1)), height))
                return "Outside the world · Change the end";
            return "";
        }
        int max = BuildRequest.Stack.maxCopies(span, offset, state.stackBothSides, worldHeight.getAsInt());
        if (state.stackCopies <= max) return "";
        if (max == 0) return "Outside the world · Change the step";
        return "Only " + max + (max == 1 ? " copy fits" : " copies fit") + (state.stackBothSides ? " per side" : "");
    }

    public boolean canStack() {
        return state.tool == Tool.STACK && canWriteSelection() && stackProblem().isEmpty();
    }

    public String linkStackProblem() {
        if (state.tool != Tool.STACK || state.stackAround() || state.stackRun() != null)
            return "Use a straight Stack with a fixed step";
        if (state.first != null || state.selection.outlines()
            .size() != 1) return "Select one box to link";
        if (state.shapePinned() || state.pausedBuild()) return "Finish the current shape or path first";
        if (!state.stackSkipAir) return "Turn on Skip air to link";
        if (state.stackBothSides) return "Turn off Both sides to link";
        if (state.entities != BuildRequest.Entities.SKIP) return "Skip entities to link";
        if (state.globalMask.active() || state.symmetry.active() || state.settleEdits)
            return "Turn off masks, symmetry and settling to link";
        if (state.stackCopies < 1) return "Choose at least one copy";
        String problem = stackProblem();
        if (!problem.isEmpty()) return problem;
        BlockPos step = state.stackStep();
        if ((step.x != 0 ? 1 : 0) + (step.y != 0 ? 1 : 0) + (step.z != 0 ? 1 : 0) != 1)
            return "Choose a single axis to link";
        int gap = stackGap(
            state.selection.outlines()
                .get(0),
            step);
        if (gap < 0) return "Move copies apart to avoid overlap";
        if (gap > ShapeRepeat.MAX_GAP) return "Use a gap of at most " + ShapeRepeat.MAX_GAP + " blocks";
        return "";
    }

    private static int stackGap(Cuboid box, BlockPos step) {
        if (step.x != 0) return Math.abs(step.x) - (box.max.x - box.min.x + 1);
        if (step.y != 0) return Math.abs(step.y) - (box.max.y - box.min.y + 1);
        return Math.abs(step.z) - (box.max.z - box.min.z + 1);
    }

    public void linkStack(List<Material> materials, BooleanSupplier current, Runnable selectShape) {
        if (!canWriteSelection() || !linkStackProblem().isEmpty()) return;
        Cuboid box = state.selection.outlines()
            .get(0);
        BlockPos step = state.stackStep();
        Direction direction = step.x != 0 ? (step.x > 0 ? Direction.EAST : Direction.WEST)
            : step.y != 0 ? (step.y > 0 ? Direction.UP : Direction.DOWN)
                : step.z > 0 ? Direction.SOUTH : Direction.NORTH;
        ShapeRepeat repeat = new ShapeRepeat(state.stackCopies, direction, stackGap(box, step));
        BuildRequest.BlockEntities data = state.blockEntities;
        boolean selectResult = state.stackSelectResult;
        BooleanSupplier unchanged = () -> current.getAsBoolean() && linkStackProblem().isEmpty()
            && step.equals(state.stackStep())
            && repeat.count() == state.stackCopies
            && data == state.blockEntities
            && selectResult == state.stackSelectResult;
        captureSection(materials, unchanged, selectShape, null, box, box.min.add(step), repeat);
    }

    /** Apply a live one-box drag without changing tools or replacing the selection with the source face. */
    public boolean canApplyDrag() {
        return state.tool == Tool.BOX && state.selection.activeBox() != null
            && state.selection.parts()
                .size() == 1
            && canWriteSelection()
            && state.stackSkipAir
            && state.entities == BuildRequest.Entities.SKIP
            && !state.globalMask.active()
            && !state.settleEdits
            && !state.symmetry.active();
    }

    public boolean applyDrag(Cuboid source, BlockPos step, int count) {
        if (!canApplyDrag()) return false;
        Cuboid active = state.selection.activeBox();
        if (!active.contains(source.min.x, source.min.y, source.min.z)
            || !active.contains(source.max.x, source.max.y, source.max.z)
            || count < 1
            || count > BuildRequest.Stack.MAX_COPIES
            || !BuildRequest.Stack.withinStepLimit(step, 1)
            || step.equals(new BlockPos(0, 0, 0))
            || count > BuildRequest.Stack.maxCopies(source, step, false, worldHeight.getAsInt())) return false;
        submitStack(
            new BuildRequest.Stack(List.of(source), step, count, false, true, state.blockEntities, state.entities),
            null);
        return true;
    }

    public void stack() {
        if (!canStack()) return;
        var review = state.copyReview();
        if (state.stackAround()) {
            state.finishCopyReview(false);
            submit(state.stackAroundRequest(state.stackPivot));
            return;
        }
        List<Cuboid> selection = state.selection.disjointSnapshot();
        BlockPos run = state.stackRun();
        BuildRequest.Stack request = new BuildRequest.Stack(
            selection,
            run != null ? run : state.stackStep(),
            state.stackCopies,
            state.stackBothSides,
            state.stackSkipAir,
            state.blockEntities,
            state.entities,
            run != null);
        submitStack(request, review);
    }

    private void submitStack(BuildRequest.Stack request, EditorState.CopyReview review) {
        List<Cuboid> selection = request.selection();
        boolean selectResult = state.stackSelectResult;
        long revision = state.selection.revision();
        submit(physics(request), result -> {
            if (result.outcome() != Outcome.COMPLETED || !result.placementChanged()) return;
            if (review != null && state.copyReview() == review) state.finishCopyReview(false);
            if (!selectResult || state.first != null || state.selection.revision() != revision) return;
            List<Cuboid> copies = new ArrayList<>();
            for (BlockPos offset : request.offsets()) {
                for (Cuboid box : selection) copies.add(box.translated(offset));
            }
            BlockPos end = state.distributionEnd();
            long before = state.selection.recordedEdits();
            state.selection.commit(copies, false);
            if (state.selection.recordedEdits() == before) return;
            BlockPos step = state.stackStep();
            rememberPreview(
                Tool.STACK,
                () -> state.copyReview() == null && !state.stackAround()
                    && state.distributionEnd() == null
                    && state.stackCopies == request.copies()
                    && state.stackStep()
                        .equals(step),
                () -> {
                    state.selection.undo();
                    if (end != null) state.distributeTo(end);
                });
        });
    }

    public boolean canMove() {
        return state.tool == Tool.MOVE && state.movePending() && canWriteSelection();
    }

    /** Applies the pending offset, turn, and mirror set with the gizmo, shortcuts, or inspector. */
    public void move() {
        if (!canMove()) return;
        BlockPos pending = state.moveOffset;
        BlockPos offset = pending == null ? new BlockPos(0, 0, 0) : pending;
        BlockTransform transform = state.moveTransform;
        long revision = state.selection.revision();
        List<Cuboid> selection = state.selection.disjointSnapshot();
        Cuboid span = Cuboid.span(selection);
        BuildRequest.Move request = new BuildRequest.Move(
            selection,
            offset,
            transform,
            state.moveSkipAir,
            state.blockEntities,
            state.entities);
        submit(physics(request), result -> {
            boolean unchanged = state.moveOffset == pending && state.moveTransform == transform;
            if (result.outcome() == Outcome.COMPLETED && result.placementChanged()
                && state.first == null
                && state.selection.revision() == revision) {
                long before = state.selection.recordedEdits();
                state.selection.map(
                    box -> transform.apply(box, span)
                        .translated(offset));
                boolean moved = state.selection.recordedEdits() != before;
                if (unchanged) rememberPreview(Tool.MOVE, () -> !state.movePending(), () -> {
                    if (moved) state.selection.undo();
                    state.moveOffset = pending;
                    state.moveTransform = transform;
                });
            }
            // A rejected or stopped move keeps the pending placement so it can be adjusted and retried.
            if (result.outcome() == Outcome.COMPLETED && unchanged) state.clearMove();
        });
    }

    public boolean canHollow() {
        return state.tool == Tool.HOLLOW && canWriteSelection()
            && (state.hollowWithAir || state.material != null)
            && hollowInteriorCount() != 0;
    }

    public long hollowInteriorCount() {
        if (state.selection.count() == 0) return 0;
        if (state.selection.outlines()
            .size() == 1) {
            Cuboid interior = SelectionBoundary.inset(state.selection.activeBox(), state.shellThickness);
            return interior == null ? 0 : interior.volume();
        }
        if (state.selection.count() > MAX_HOLLOW_PREVIEW_CELLS) return -1;
        long revision = state.selection.revision();
        if (hollowRevision != revision || hollowThickness != state.shellThickness) {
            hollowRevision = revision;
            hollowThickness = state.shellThickness;
            interiorCount = new SelectionBoundary(state.selection.disjointSnapshot(), true).interior(hollowThickness)
                .size();
        }
        return interiorCount;
    }

    public void hollow() {
        if (!canHollow()) return;
        submit(
            new BuildRequest.Hollow(
                state.selection.disjointSnapshot(),
                state.shellThickness,
                state.hollowWithAir ? null : material()));
    }

    public boolean canEditTarget() {
        if (!canWrite()) return false;
        if (state.tool == Tool.ERASE) {
            if (state.eraseMode == BuildRequest.Erase.Mode.REPLACE_NEAR) {
                return state.editPin != null && !state.replaceSources.isEmpty() && fillOutputProblem().isEmpty();
            }
            return (!state.eraseMatch || state.material != null)
                && (state.eraseMode == BuildRequest.Erase.Mode.REGION ? canCopy() : state.editPin != null);
        }
        if (state.tool == Tool.SURFACE) {
            return state.editPin != null
                || (state.surfaceMode == EditorState.SurfaceMode.STILL || state.surfaceMode.terrain != null)
                    && canCopy();
        }
        return state.tool == Tool.FLOOD && state.material != null && state.editPin != null;
    }

    private long targetSelectionRevision = -1;
    private List<Cuboid> targetSelection = List.of();
    private Cuboid replaceArea;

    public void editTarget() {
        if (!canEditTarget()) return;
        submit(targetEdit(state.editPin));
    }

    /** The same parameters drive the viewport's hover and the pinned edit sent to the backend. */
    public BuildRequest targetEdit(BlockPos pin) {
        return previewTarget(pin, null);
    }

    /** A palette candidate only changes the output, never an Erase filter or a source match. */
    public BuildRequest previewTarget(BlockPos pin, Material candidate) {
        Material output = candidate == null ? state.material : candidate;
        if (state.tool == Tool.ERASE && state.eraseMode == BuildRequest.Erase.Mode.REPLACE_NEAR) {
            if (pin == null || output == null || state.replaceSources.isEmpty()) return null;
            int radius = state.eraseRadius;
            BlockPos min = new BlockPos(pin.x - radius, Math.max(0, pin.y - radius), pin.z - radius);
            BlockPos max = new BlockPos(
                pin.x + radius,
                Math.min(worldHeight.getAsInt() - 1, pin.y + radius),
                pin.z + radius);
            // Cuboids compare by identity. Reuse unchanged bounds so a stationary preview hits the viewport cache.
            if (replaceArea == null || !min.equals(replaceArea.min) || !max.equals(replaceArea.max))
                replaceArea = new Cuboid(min, max);
            return new BuildRequest.Replace(
                List.of(replaceArea),
                EditorState.MatchEntry.entries(state.replaceSources),
                candidate == null ? fillPattern() : new OutputPattern(material(candidate)),
                state.replaceKeepOrientation);
        }
        if (state.tool == Tool.ERASE) {
            boolean region = state.eraseMode == BuildRequest.Erase.Mode.REGION;
            if (region ? state.selection.count() == 0 : pin == null) return null;
            if (state.eraseMatch && state.material == null) return null;
            return new BuildRequest.Erase(
                region ? targetSelection() : List.of(),
                pin,
                state.eraseRadius,
                state.eraseMode,
                state.eraseMatch ? state.material.block() : null,
                state.eraseHeight);
        }
        if (state.tool == Tool.FLOOD && pin != null && output != null)
            return new BuildRequest.Flood(pin, state.floodRadius, state.floodDepth, state.floodMode, material(output));
        if (state.tool == Tool.SURFACE && pin != null && state.surfaceMode == EditorState.SurfaceMode.FILL)
            return new BuildRequest.Flood(
                pin,
                state.floodRadius,
                state.floodDepth,
                BuildRequest.Flood.Mode.DOWNWARD,
                state.surfaceLava ? LAVA : WATER);
        if (state.tool == Tool.SURFACE && pin != null && state.surfaceMode == EditorState.SurfaceMode.WATERFALL)
            return new BuildRequest.Waterfall(pin, state.waterfallLength, state.surfaceLava);
        return state.tool == Tool.SURFACE && canEditTarget() ? surface() : null;
    }

    private List<Cuboid> targetSelection() {
        long revision = state.selection.revision();
        if (targetSelectionRevision != revision) {
            targetSelection = state.selection.disjointSnapshot();
            targetSelectionRevision = revision;
        }
        return targetSelection;
    }

    private BuildRequest surface() {
        // Make still and surface treatments can use the selection when nothing is pinned.
        List<Cuboid> region = state.editPin == null ? state.selection.disjointSnapshot() : Collections.emptyList();
        if (state.surfaceMode.terrain != null) {
            return new BuildRequest.Surface(
                region,
                state.editPin,
                state.floodRadius,
                state.floodDepth,
                state.surfaceMode.terrain);
        }
        return new BuildRequest.Liquids(
            region,
            state.editPin,
            state.floodRadius,
            state.floodDepth,
            state.surfaceMode == EditorState.SurfaceMode.DRAIN ? BuildRequest.Liquids.Mode.DRAIN
                : BuildRequest.Liquids.Mode.STILL,
            state.removeFlowing);
    }

    public boolean canPlant() {
        if (state.tool != Tool.VEGETATION || !canWriteSelection()) return false;
        if (!state.scatter) return true;
        int count = scatterSourceCount();
        return !state.scatterScanning && count > 0 && count <= BuildRequest.ScatterSchematics.MAX_SOURCES;
    }

    public int scatterSourceCount() {
        return state.scatterSources.size() + (scattersClipboard() ? 1 : 0);
    }

    private boolean scattersClipboard() {
        return state.scatterClipboard && clipboard != null && !clipboard.cells.isEmpty();
    }

    /** What Scatter schematics places copies of: the clipboard when chosen, then the loaded schematics. */
    public List<BlockClipboard> scatterSources() {
        List<BlockClipboard> sources = new ArrayList<>();
        if (scattersClipboard()) sources.add(clipboard);
        for (EditorState.ScatterSource source : state.scatterSources) sources.add(source.clipboard());
        return sources;
    }

    /** The scatter Apply would submit, which the viewport also previews. */
    public BuildRequest.ScatterSchematics scattering() {
        return new BuildRequest.ScatterSchematics(
            state.selection.disjointSnapshot(),
            scatterSources(),
            new Scatter.Settings(
                state.vegetationDensity,
                state.scatterSpacing,
                state.scatterTurn,
                state.scatterMirror,
                state.vegetationSeed),
            state.scatterFoundation,
            state.entities);
    }

    /** The planting Apply would submit, which the viewport also previews. */
    public BuildRequest.Vegetation planting() {
        return new BuildRequest.Vegetation(
            state.selection.disjointSnapshot(),
            state.vegetation,
            state.vegetationDensity,
            state.vegetationSeed);
    }

    public void plant() {
        if (!canPlant()) return;
        if (state.scatter) {
            submit(scattering());
            return;
        }
        var request = planting();
        submit(request, result -> {
            if (!result.placementChanged() || state.vegetationSeed != request.seed()) return;
            long next = state.vegetationSeed = ThreadLocalRandom.current()
                .nextLong();
            if (result.outcome() == Outcome.COMPLETED) rememberPreview(
                Tool.VEGETATION,
                () -> !state.scatter && state.vegetationSeed == next
                    && state.vegetation == request.plant()
                    && state.vegetationDensity == request.density(),
                () -> state.vegetationSeed = request.seed());
        });
    }

    public boolean canRelight() {
        return state.tool == Tool.LIGHTING && canWriteSelection();
    }

    public void relight() {
        if (!canRelight()) return;
        int level = switch (state.lightMode) {
            case RECALCULATE -> BuildRequest.Relight.RECALCULATE;
            case CLEAR -> 0;
            case SET -> state.lightLevel;
        };
        submit(new BuildRequest.Relight(state.selection.disjointSnapshot(), state.lightChannel, level));
    }

    public boolean canSettle() {
        return canWriteSelection();
    }

    /** Drops loose blocks in the selected columns onto their support as one undoable edit. */
    public void settle() {
        if (canSettle()) submit(new BuildRequest.Settle(state.selection.disjointSnapshot()));
    }

    public boolean canRemoveFloatingTrees() {
        return state.tool == Tool.VEGETATION && canWriteSelection();
    }

    public void removeFloatingTrees() {
        if (canRemoveFloatingTrees()) submit(new BuildRequest.RemoveFloatingTrees(state.selection.disjointSnapshot()));
    }

    public void removeUnsupported() {
        if (canWriteSelection()) submit(new BuildRequest.RemoveUnsupported(state.selection.disjointSnapshot()));
    }

    /** Lets loose blocks settle after a placement edit when the editor asks for it. */
    private BuildRequest physics(BuildRequest edit) {
        return state.settleEdits ? new BuildRequest.SettleAfter(edit) : edit;
    }

    public boolean canPaint() {
        return state.tool == Tool.PAINT && fillOutputProblem().isEmpty() && canWrite();
    }

    public void paint(Set<BlockPos> blocks) {
        if (canPaint() && !blocks.isEmpty()) submit(paintRequest(blocks));
    }

    public BuildRequest.PaintStroke paintRequest(Set<BlockPos> blocks) {
        return new BuildRequest.PaintStroke(blocks, fillPattern(), state.paintBuried, state.paintVolume);
    }

    public boolean canSculpt() {
        if (state.tool == Tool.DEFORM) return state.formulaBrush && canWrite() && formulaProblem().isEmpty();
        return (state.tool == Tool.SMOOTH || state.tool == Tool.SCULPT) && canWrite();
    }

    public void sculpt(List<BlockPos> dabs) {
        if (!canSculpt() || dabs.isEmpty()) return;
        if (state.tool == Tool.DEFORM) {
            submit(formulaRequest(dabs));
            return;
        }
        submit(sculptRequest(dabs));
    }

    public BuildRequest.Sculpt sculptRequest(List<BlockPos> dabs) {
        boolean smoothing = state.tool == Tool.SMOOTH;
        Terrain.Profile profile = state.sculptProfile();
        return new BuildRequest.Sculpt(
            dabs,
            state.brushSize,
            state.brushFootprint,
            smoothing ? Terrain.Mode.SMOOTH : state.sculptMode,
            smoothing ? state.smoothPasses : state.sculptStrength,
            state.naturalTerrain,
            state.selection.disjointSnapshot(),
            state.smoothIntent,
            smoothing ? state.symmetry : Symmetry.OFF,
            profile == null ? Terrain.Falloff.ROUND : profile.falloff(),
            profile == null ? Terrain.FULL_TAPER : profile.taper());
    }

    public boolean canSmoothSelection() {
        return state.tool == Tool.SMOOTH && canWriteSelection()
            && state.selection.count() <= BuildRequest.SmoothSelection.MAX_CELLS;
    }

    /** Smooths every column of the selection with the brush's passes and natural-terrain filter, as one edit. */
    public void smoothSelection() {
        if (!canSmoothSelection()) return;
        submit(
            new BuildRequest.SmoothSelection(
                state.selection.disjointSnapshot(),
                state.smoothPasses,
                state.naturalTerrain,
                state.smoothIntent));
    }

    /** Share one syntax check between the field, preview and action until the expression changes. */
    public Expression.SyntaxError formulaError() {
        if (state.distorting()) return null;
        String expression = state.expression();
        if (!expression.equals(checkedExpression)) {
            checkedExpression = expression;
            try {
                Expression.compile(expression);
                syntaxError = null;
            } catch (Expression.SyntaxError error) {
                syntaxError = error;
            }
        }
        return syntaxError;
    }

    /** Why the expression tool cannot apply, or an empty string when it can. */
    public String formulaProblem() {
        return formulaProblem(null);
    }

    public String formulaProblem(Material candidate) {
        if (state.distorting()) {
            if (state.invalidDistortSeed) return "Enter a seed from 0 to " + Distort.MAX_SEED;
            if (!state.distort()
                .valid()) return "Distort settings are outside the supported range";
        } else if (formulaError() != null) return syntaxError.getMessage();
        if (state.formulaBrush) return state.generating() ? fillOutputProblem() : "";
        if (state.selection.count() == 0) return "Select a region or switch to Brush";
        if (state.selection.count() > BuildRequest.Formula.MAX_VOLUME)
            return "Select at most " + BuildRequest.Formula.MAX_VOLUME + " blocks";
        return state.generating() && (candidate == null || state.usesFillMix()) ? fillOutputProblem() : "";
    }

    public boolean canFormula() {
        return state.tool == Tool.DEFORM && !state.formulaBrush && canWriteSelection() && formulaProblem().isEmpty();
    }

    public void formula() {
        if (!canFormula()) return;
        var request = formulaRequest(List.of());
        submit(request, result -> {
            if (result.outcome() == Outcome.COMPLETED && state.generating()) rememberPreview(
                Tool.DEFORM,
                () -> state.generating() && !state.formulaBrush
                    && formulaProblem().isEmpty()
                    && request.equals(formulaRequest(List.of())),
                () -> {});
        });
    }

    /** Preview and submission use the same selection, pattern and brush coordinates. */
    public BuildRequest.Formula formulaRequest(List<BlockPos> dabs) {
        return previewFormula(dabs, null);
    }

    public BuildRequest.Formula previewFormula(List<BlockPos> dabs, Material candidate) {
        boolean browsing = candidate != null && !state.usesFillMix() && !state.formulaBrush && dabs.isEmpty();
        OutputPattern pattern = !state.generating() ? null
            : browsing ? new OutputPattern(material(candidate)) : fillPattern();
        return new BuildRequest.Formula(
            state.selection.disjointSnapshot(),
            state.formulaMode,
            state.expression(),
            state.coordinates,
            state.generateHollow,
            pattern,
            dabs,
            dabs.isEmpty() ? 1 : state.brushSize,
            dabs.isEmpty() ? Brush.Footprint.CUBE : state.brushFootprint,
            state.distort());
    }

    public List<BuildBackend.Biome> biomes() {
        if (biomes == null) biomes = backend.biomes();
        return biomes;
    }

    /** The chosen biome's name, or an empty string when the world has no biome with that ID. */
    public String biomeName() {
        for (BuildBackend.Biome biome : biomes()) {
            if (biome.id() == state.biome) return biome.name();
        }
        return "";
    }

    /** Distinct XZ columns under the selection. */
    public long selectionColumns() {
        long revision = state.selection.revision();
        if (columnsRevision != revision) {
            columnsRevision = revision;
            columns = SelectionShapes.columns(state.selection.outlines());
        }
        return columns;
    }

    private boolean biomeColumn() {
        return !state.regenerate && state.biomeTarget == EditorState.BiomeTarget.COLUMN;
    }

    /** Why Biome & Regen cannot apply, or an empty string when it can. */
    public String biomeProblem() {
        if (biomeColumn()) {
            if (state.editPin == null) return "Right-click a column";
        } else if (state.selection.count() == 0) return "Select a region first";
        if (!state.regenerate && state.biomeTarget == EditorState.BiomeTarget.FORMULA) {
            try {
                Expression.compile(state.biomeExpression);
            } catch (Expression.SyntaxError error) {
                return error.getMessage();
            }
        }
        return state.regenerate || !biomeName().isEmpty() ? "" : "Choose a biome";
    }

    public boolean canBiome() {
        return state.tool == Tool.BIOME && (biomeColumn() ? canWrite() : canWriteSelection())
            && biomeProblem().isEmpty();
    }

    public void biome() {
        if (!canBiome()) return;
        if (state.regenerate) {
            submit(new BuildRequest.Regenerate(state.selection.disjointSnapshot()));
            return;
        }
        // A pinned column is a one-block selection, so undo and chunk resend work as for any footprint.
        List<Cuboid> selection = biomeColumn() ? List.of(new Cuboid(state.editPin, state.editPin))
            : state.selection.disjointSnapshot();
        boolean formula = state.biomeTarget == EditorState.BiomeTarget.FORMULA;
        submit(
            new BuildRequest.SetBiome(selection, state.biome, formula ? state.biomeExpression : "", state.coordinates));
    }

    /** Where a radius cleanup is centered: the pinned block, else the viewer. */
    private BlockPos cleanupCenter() {
        return state.editPin != null ? state.editPin : state.viewer;
    }

    public boolean canCleanup() {
        if (state.tool != Tool.CLEANUP || state.cleanupKinds.isEmpty()) return false;
        return state.cleanupRadiusMode ? canWrite() && cleanupCenter() != null : canWriteSelection();
    }

    public void cleanup() {
        if (!canCleanup()) return;
        BlockPos center = cleanupCenter();
        int r = state.cleanupRadius;
        List<Cuboid> area = state.cleanupRadiusMode
            ? List.of(
                new Cuboid(
                    selectionCorner(center.add(new BlockPos(-r, -r, -r)), worldHeight.getAsInt()),
                    selectionCorner(center.add(new BlockPos(r, r, r)), worldHeight.getAsInt())))
            : state.selection.disjointSnapshot();
        submit(new BuildRequest.Cleanup(area, state.cleanupKinds));
    }

    public boolean canCycleBlock() {
        return canWrite() && state.target != null;
    }

    /** Steps the aimed block to its next metadata value, 0 to 15 and around, as one placement. */
    public void cycleBlock() {
        if (!canCycleBlock()) return;
        EditorState.Target target = state.target;
        int next = (target.metadata + 1) & 15;
        submit(
            new BuildRequest.PlaceShape(
                List.of(target.position),
                new BuildRequest.Material(new BlockVariant(target.registry, next), target.name + " #" + next)));
    }

    public record SavedBuild(long id, String label, BlockPos anchor) {}

    public void browseSaved(List<Material> materials, Consumer<List<SavedBuild>> show) {
        if (!ready()) return;
        submit(new BuildRequest.SavedBuilds(0), null, result -> {
            List<SavedBuild> rows = new ArrayList<>();
            for (BuildTimeline.Design model : result.timeline().designs) {
                ShapeDraft draft = BuildRecipe.decode(model, materials, worldHeight());
                if (draft == null) {
                    rows.add(new SavedBuild(model.id(), "Unavailable material or build version", null));
                    continue;
                }
                if (draft.section() != null) {
                    rows.add(
                        new SavedBuild(
                            model.id(),
                            draft.repeat()
                                .occupied() + " × Custom section",
                            draft.pin()));
                    continue;
                }
                String kind = draft.pathMode() ? draft.path()
                    .surface() != null ? "Surface"
                        : draft.deck() != null ? "Road"
                            : draft.path()
                                .stepped() ? "Stairs" : "Path"
                    : draft.shape()
                        .type()
                        .name()
                        .substring(0, 1)
                        + draft.shape()
                            .type()
                            .name()
                            .substring(1)
                            .toLowerCase(java.util.Locale.ROOT);
                if (draft.repeat()
                    .active())
                    kind = draft.repeat()
                        .count() + " × "
                        + kind;
                BlockPos anchor = draft.pathMode() ? draft.points()
                    .get(0)
                    .pos() : draft.pin();
                rows.add(new SavedBuild(model.id(), kind + " · " + draft.material().name, anchor));
            }
            Collections.reverse(rows);
            show.accept(rows);
        });
    }

    /** Fetch the current version again. Closing the popup cancels a late restore. */
    public void openSaved(long id, List<Material> materials, boolean copy, BooleanSupplier current,
        Runnable selectShape, Consumer<Cuboid> frame) {
        openSaved(new BuildRequest.SavedBuilds(id), materials, copy, current, selectShape, frame);
    }

    public void openAt(BlockPos at, List<Material> materials, BooleanSupplier current, Runnable selectShape) {
        if (at != null) openSaved(new BuildRequest.SavedBuilds(0, at), materials, false, current, selectShape, null);
    }

    private void openSaved(BuildRequest.SavedBuilds query, List<Material> materials, boolean copy,
        BooleanSupplier current, Runnable selectShape, Consumer<Cuboid> frame) {
        if (!canWrite() || state.globalMask.active() || state.settleEdits) return;
        submit(query, null, result -> {
            if (query.at() != null && result.timeline().designs.isEmpty()) return;
            if (!current.getAsBoolean() || state.shapePinned() || state.pausedBuild()) return;
            for (BuildTimeline.Design model : result.timeline().designs) {
                if (query.at() == null && model.id() != query.id()) continue;
                ShapeDraft draft = BuildRecipe.decode(model, materials, worldHeight());
                if (draft == null) break;
                selectShape.run();
                draft.restore(state);
                if (copy) state.useShapeCopy(worldHeight());
                else {
                    lastShape = draft;
                    lastShapeId = model.id();
                }
                state.pickedBuildCell = query.at();
                if (frame == null) return;
                if (!draft.pathMode()) {
                    frame.accept(state.shapeBounds(draft.pin()));
                } else {
                    List<Cuboid> pins = new ArrayList<>();
                    for (EditorState.PathPin point : draft.points()) pins.add(new Cuboid(point.pos(), point.pos()));
                    frame.accept(Cuboid.span(pins));
                }
                return;
            }
            message = "Build unavailable. Reopen Saved builds to refresh.";
        });
    }

    public String revisionProblem() {
        if (lastShape == null) return "Place a shape or path with no mask or settling first";
        if (!canWrite()) return "Finish the current edit first";
        if (state.globalMask.active() || state.settleEdits) return "Turn off the mask and settling first";
        if (lastShape.clippedSelectionChanged(state)) return "The clipping selection has changed";
        return "";
    }

    /** Reopen the recipe without undoing or writing any blocks. */
    public void reopenShape() {
        if (revisionProblem().isEmpty() && state.tool == Tool.SHAPE && !state.shapePinned()) lastShape.restore(state);
    }

    public boolean canPlaceShape() {
        return state.tool == Tool.SHAPE && state.shapeReady()
            && (!state.pathMode || state.pathStyle() != EditorState.PathStyle.STAIRS || state.stepping())
            && state.pathProblem()
                .isEmpty()
            && (state.editingSection() || state.copyPath() || state.material != null)
            && canWrite()
            && !state.symmetryPicking
            && state.shapeConflict == null
            && state.repeatProblem(state.shapePin, worldHeight())
                .isEmpty()
            && !state.mirroredShapeTooLarge
            && (!state.revisingShape
                || revisionProblem().isEmpty() && state.affected <= BuildRequest.PlaceShape.MAX_REVISION_CELLS)
            && (!state.pathMode
                || state.deck == null && state.path.surface() == null
                    && !state.copyPath()
                    && state.shapeLimit()
                        .count() == 0
                || hasPathCells());
    }

    private boolean hasPathCells() {
        Map<BlockPos, BlockVariant> cells = state.needsPathPreview() ? state.maskedDeckCells()
            : state.pathCells(worldHeight());
        return cells != null && !cells.isEmpty();
    }

    public boolean completedRoad() {
        return resultSerial == completedRoadSerial;
    }

    // Hide superseded piers and path segments during preview only where we observed empty space.
    // The server independently validates and restores the actual terrain.
    private ShapeDraft draft(List<BlockPos> blocks) {
        Set<BlockPos> air = new HashSet<>();
        for (BlockPos pos : blocks) {
            if (state.revisionAir.contains(pos) || isAir.test(pos)) air.add(pos);
        }
        return new ShapeDraft(state, Collections.unmodifiableSet(air));
    }

    private void detachSection() {
        if (lastShape == null || state.reopened != lastShape
            || !state.detachProblem()
                .isEmpty())
            return;
        Cuboid box = state.detachedBounds();
        List<BlockPos> detached = new ArrayList<>();
        for (BlockPos pos : state.shapeBlocks(state.shapePin, worldHeight())) {
            if (box.contains(pos.x, pos.y, pos.z)) detached.add(pos);
        }
        EditorState remaining = new EditorState();
        remaining.tool(Tool.SHAPE);
        lastShape.restore(remaining);
        remaining.shapeRepeat = remaining.shapeRepeat.withOpening(state.detachBay());
        remaining.detached = box;
        String recipe = BuildRecipe.encode(remaining, worldHeight());
        if (recipe.isEmpty() || detached.isEmpty()) {
            message = "Cannot save this detached bay";
            outcome = Outcome.BLOCKED;
            recentEdit = false;
            resultSerial++;
            return;
        }
        Set<BlockPos> air = new HashSet<>(lastShape.air());
        for (BlockPos pos : detached) air.remove(pos);
        ShapeDraft draft = new ShapeDraft(remaining, Set.copyOf(air));
        long id = ThreadLocalRandom.current()
            .nextLong(1, Long.MAX_VALUE);
        ShapeDraft original = lastShape;
        submit(new BuildRequest.DetachSection(lastShapeId, id, recipe, detached), null, result -> {
            if (result.outcome() == Outcome.COMPLETED) {
                state.releasedBay = box;
                lastShape = draft;
                lastShapeId = id;
            } else if (state.reopened == original && result.outcome() == Outcome.BLOCKED)
                state.shapeConflict = result.conflict();
        });
    }

    public void placeShape() {
        if (!canPlaceShape()) return;
        if (state.detaching()) {
            detachSection();
            return;
        }
        BlockPos pin = state.shapePin;
        var submitted = state.placement();
        Runnable restore = state.capturePlacement(submitted);
        ShapeDraft previousShape = lastShape;
        long previousId = lastShapeId;
        Map<BlockPos, BlockVariant> cells = state.editingSection() ? state.sectionCells(pin, worldHeight())
            : state.needsPathPreview() ? state.maskedDeckCells()
                : state.pathMode ? state.pathCells(worldHeight.getAsInt()) : null;
        List<BlockPos> blocks = !state.pathMode ? state.shapeBlocks(pin, worldHeight.getAsInt())
            : cells == null ? null : new ArrayList<>(cells.keySet());
        if (state.pathMode && blocks != null && blocks.isEmpty()) return;
        if (blocks == null) {
            state.mirroredShapeTooLarge = true;
            return;
        }
        BlockVariant base = state.editingSection() || state.copyPath() ? cells.get(blocks.get(0))
            : state.material.block();
        Map<BlockPos, BlockVariant> variants = new HashMap<>();
        if (cells != null) cells.forEach((cell, block) -> { if (!base.equals(block)) variants.put(cell, block); });
        if (state.supportsTrim() && state.shapeTrim != null && !base.equals(state.shapeTrim.block())) {
            BlockVariant accent = state.shapeTrim.block();
            Set<BlockPos> trim = state.trimBlocks(pin, worldHeight());
            for (BlockPos block : blocks) if (trim.contains(block)) variants.put(block, accent);
        }
        boolean road = state.pathMode && state.deck != null;
        boolean editable = !state.copyPath() && !state.supportedDeck()
            && state.mask() == null
            && !state.settleEdits
            && blocks.size() <= BuildRequest.PlaceShape.MAX_REVISION_CELLS;
        String recipe = editable ? BuildRecipe.encode(state, worldHeight()) : "";
        if (state.groupingShape() && recipe.isEmpty()) {
            message = "Group settings are too large to save";
            outcome = Outcome.BLOCKED;
            recentEdit = false;
            resultSerial++;
            return;
        }
        ShapeDraft draft = editable ? draft(blocks) : null;
        // Bind a delayed revision to exactly the placement the player reopened.
        long id = editable ? ThreadLocalRandom.current()
            .nextLong(1, Long.MAX_VALUE) : 0;
        var shape = new BuildRequest.PlaceShape(
            blocks,
            state.editingSection() ? new BuildRequest.Material(base, "Custom section")
                : state.copyPath()
                    ? new BuildRequest.Material(
                        base,
                        state.copyStyle == EditorState.PathStyle.ARRAY ? "Array" : "Profile")
                    : material(),
            variants,
            state.revisingShape ? lastShapeId : 0,
            id,
            recipe);
        submit(physics(shape), result -> {
            if (shape.revise() && state.revisingShape
                && state.shapePin == pin
                && !state.pathMode
                && result.outcome() == Outcome.BLOCKED
                && submitted.equals(state.placement())) state.shapeConflict = result.conflict();
            boolean saved = result.outcome() == Outcome.COMPLETED && (result.placementChanged() || shape.revise());
            if (saved) {
                lastShape = draft;
                lastShapeId = id;
                if (state.revisingShape && draft != null) state.revisionAir = draft.air();
            }
            if (road && result.outcome() == Outcome.COMPLETED && result.placementChanged())
                completedRoadSerial = resultSerial;
            boolean visible = saved && state.tool == Tool.SHAPE && submitted.equals(state.placement());
            if (result.placementChanged() || saved) state.finishPlacement(submitted);
            if (visible && !state.shapePinned()) {
                var cleared = state.placement();
                rememberPreview(Tool.SHAPE, () -> !state.editingPins() && cleared.equals(state.placement()), () -> {
                    if (submitted.revision()) {
                        lastShape = previousShape;
                        lastShapeId = previousId;
                    }
                    restore.run();
                });
            }
        });
    }

    /** How a selection modifier changes each selected box. */
    public enum Modifier {

        EXPAND("Expand"),
        CONTRACT("Contract"),
        SHIFT("Shift");

        public final String title;

        Modifier(String title) {
            this.title = title;
        }
    }

    public boolean canNavigateSelection() {
        return !busy() && !state.movePending()
            && state.first == null
            && state.polygon.isEmpty()
            && state.solidCenter == null
            && !state.shapePinned()
            && state.pasteAnchor == null;
    }

    public boolean canModifySelection() {
        return state.first == null && state.selection.count() > 0;
    }

    /**
     * Expands, contracts, or shifts every selected box by a number of blocks toward a unit direction, or on all faces
     * when the direction is null. Boxes stay within the world height. Selection history is local to the editor.
     */
    public void modifySelection(Modifier modifier, int amount, BlockPos direction) {
        if (!canModifySelection() || amount < 0 || direction == null && modifier == Modifier.SHIFT) return;
        int height = worldHeight.getAsInt();
        if (modifier == Modifier.SHIFT) {
            Cuboid span = Cuboid.span(state.selection.outlines());
            int room = direction.x > 0 ? 29_999_999 - span.max.x
                : direction.x < 0 ? span.min.x + 30_000_000
                    : direction.z > 0 ? 29_999_999 - span.max.z
                        : direction.z < 0 ? span.min.z + 30_000_000
                            : direction.y > 0 ? height - 1 - span.max.y : span.min.y;
            BlockPos offset = direction.times(Math.max(0, Math.min(amount, room)));
            state.selection.reshape(box -> box.translated(offset));
            return;
        }
        state.selection.reshape(box -> {
            Cuboid changed;
            if (direction == null) {
                BlockPos all = new BlockPos(amount, amount, amount);
                changed = modifier == Modifier.EXPAND ? box.expanded(all)
                    .expanded(all.times(-1)) : box.contracted(amount);
            } else {
                BlockPos by = direction.times(amount);
                changed = modifier == Modifier.EXPAND ? box.expanded(by) : box.contracted(by);
            }
            return new Cuboid(selectionCorner(changed.min, height), selectionCorner(changed.max, height));
        });
    }

    private static BlockPos selectionCorner(BlockPos corner, int height) {
        return new BlockPos(
            Math.max(-30_000_000, Math.min(29_999_999, corner.x)),
            Math.max(0, Math.min(height - 1, corner.y)),
            Math.max(-30_000_000, Math.min(29_999_999, corner.z)));
    }

    public boolean canDetailFace(BlockPos normal, int distance, boolean bevel) {
        return singleBox() && SelectionShapes.canDetail(state.selection.activeBox(), normal, distance, bevel);
    }

    public boolean singleBox() {
        return canModifySelection() && state.selection.outlines()
            .size() == 1;
    }

    public boolean detailFace(BlockPos normal, int distance, boolean bevel) {
        if (!canDetailFace(normal, distance, bevel)) return false;
        List<Cuboid> boxes = SelectionShapes.faceDetail(state.selection.activeBox(), normal, distance, bevel);
        if (boxes.isEmpty()) return false;
        state.selection.commit(boxes, false);
        return true;
    }

    public boolean multipleParts() {
        return state.selection.parts()
            .size() > 1;
    }

    public boolean canSpaceParts(int axis) {
        return state.selection.canSpace(axis);
    }

    public void arrangeParts(int axis, com.worive.forma.common.core.Selection.Arrange mode) {
        if (canModifySelection()) state.selection.arrange(axis, mode);
    }

    public void alignSelectionToChunks() {
        if (canModifySelection()) state.selection.reshape(Cuboid::alignedToChunks);
    }

    /** Stretches every selected box from the bottom of the world to the top. */
    public void selectFullHeight() {
        if (canModifySelection()) state.selection.reshape(box -> box.withHeight(0, worldHeight.getAsInt() - 1));
    }

    /** Whether a mask is on and the selection is small enough to test it block by block. */
    public boolean canKeepMasked() {
        return canModifySelection() && state.globalMask.active()
            && state.selection.count() <= SelectionShapes.MAX_MASKED;
    }

    /** Trims the selection to the blocks the global mask accepts, keeping its parts. */
    public void keepMasked(BiPredicate<BlockMask, BlockPos> allows) {
        if (!canKeepMasked()) return;
        BlockMask mask = state.globalMask.mask();
        state.selection
            .intersect(SelectionShapes.keep(state.selection.disjointSnapshot(), pos -> allows.test(mask, pos)));
    }

    public BuildTimeline timeline() {
        return timeline;
    }

    public boolean canNavigate(int target) {
        return ready() && timeline.canNavigate(target);
    }

    public String status() {
        return status(true);
    }

    public String status(boolean includeResult) {
        String unavailable = backend.unavailable();
        if (!unavailable.isEmpty()) return unavailable;
        if (backend.busy()) {
            if (loadingHistory) return "Loading history…";
            if (stopping) return "Stopping at the next server tick…";
            if (!historyProgress.isEmpty()) return historyProgress;
            return backend.progress() == null ? "Checking world edit…" : "Applying world edit…";
        }
        if (state.first != null) return "Set corner B to finish the box";
        if (timeline.interrupted() && (!includeResult || message.isEmpty()))
            return "Resolve partial history with Undo or Redo";
        if (state.tool == Tool.STACK || state.tool == Tool.MOVE) {
            if (state.selection.count() == 0)
                return state.tool == Tool.MOVE ? "Select a region to move" : "Select a region to stack";
        }
        if ((state.tool == Tool.PAINT || state.tool == Tool.SMOOTH || state.tool == Tool.SCULPT) && state.affected > 0)
            return "";
        if (includeResult && !message.isEmpty()) return message;
        if (state.selection.count() == 0 && state.tool == Tool.FILL) return "Select a region to fill or replace";
        if (state.selection.count() == 0 && state.tool == Tool.CLIPBOARD && clipboard == null)
            return "Copy a region or load a schematic";
        return "";
    }

    public String resultMessage() {
        return message;
    }

    public BlockPos conflict() {
        return conflict;
    }

    public boolean busy() {
        return backend.busy();
    }

    public Progress progress() {
        return backend.progress();
    }

    public boolean canStop() {
        return !loadingHistory && !stopping && backend.canStop();
    }

    public void stop() {
        stopping = backend.stop() || stopping;
    }

    public Outcome outcome() {
        return outcome;
    }

    /** Changes whenever an edit finishes or is refused, so the UI can announce each result once. */
    public int resultSerial() {
        return resultSerial;
    }

    public boolean terrainChanged() {
        return outcome == Outcome.COMPLETED && terrainChanged;
    }

    public boolean copied() {
        return copied;
    }

    public String recoveryLabel() {
        if (!timeline.interrupted()) return "Undo";
        return timeline.interruptedRedo() ? "Resume Redo" : "Resume Undo";
    }

    public boolean canRecoverResult() {
        return (recentEdit || timeline.interrupted()) && canNavigate(recoveryTarget());
    }

    public void recoverResult() {
        navigate(recoveryTarget());
    }

    private int recoveryTarget() {
        return timeline.interruptedRedo() ? timeline.redoTarget() : timeline.undoTarget();
    }

    public BuildRequest fillRequest() {
        return fillRequest(null);
    }

    /** Only the viewport may substitute a single output block. Apply and its impact always use fillRequest(). */
    public BuildRequest previewFill(Material candidate) {
        return fillRequest(
            state.tool == Tool.FILL && !state.usesFillMix() && !state.fillingNearest() ? candidate : null);
    }

    private BuildRequest fillRequest(Material candidate) {
        if (state.selection.count() == 0 || state.first != null) return null;
        if (candidate == null && !state.fillingNearest() && !fillOutputProblem().isEmpty()) return null;
        OutputPattern pattern = state.fillingNearest() ? null
            : candidate == null ? fillPattern() : new OutputPattern(material(candidate));
        if (replacing()) return state.replaceSources.isEmpty() ? null
            : new BuildRequest.Replace(
                state.selection.disjointSnapshot(),
                EditorState.MatchEntry.entries(state.replaceSources),
                pattern,
                state.replaceKeepOrientation,
                state.pairOutputs());
        BuildRequest.Fill.Mode mode = state.tool == Tool.FILL ? state.fillMode : BuildRequest.Fill.Mode.VOLUME;
        return new BuildRequest.Fill(state.selection.disjointSnapshot(), pattern, mode);
    }

    public EditorState.Impact impact() {
        EditorState.Impact impact = state.impact;
        return impact != null && impact.request()
            .equals(fillRequest()) && java.util.Objects.equals(impact.mask(), state.mask()) ? impact : null;
    }

    public boolean canCompareFill() {
        EditorState.Impact preview = state.tool == Tool.FILL ? impact() : null;
        return preview != null && preview.complete() && preview.changes() > 0;
    }

    public boolean completedFill() {
        return resultSerial == completedFillSerial;
    }

    public boolean canRecolor() {
        return state.tool == Tool.RECOLOR && !state.original
            && !state.invalidRecolor
            && !state.recolor.browsing
            && canWriteSelection()
            && state.recolor.request(state.selection, null) != null;
    }

    public void recolor() {
        if (canRecolor()) submit(physics(state.recolor.request(state.selection, null)), result -> {
            if (!result.placementChanged()) return;
            state.recolor.refreshAfterEdit();
            if (result.outcome() == Outcome.COMPLETED)
                rememberPreview(Tool.RECOLOR, state.recolor::awaitingUndo, () -> {});
        });
    }

    public void fill() {
        if (canFill()) submit(physics(fillRequest()), this::recordFill);
    }

    private void recordFill(BuildResult result) {
        if (result.outcome() == Outcome.COMPLETED && result.placementChanged()) completedFillSerial = resultSerial;
    }

    private record AppliedPreview(Tool tool, long selection, int serial, BooleanSupplier unchanged, Runnable restore) {}

    private AppliedPreview appliedPreview;

    private void rememberPreview(Tool tool, BooleanSupplier unchanged, Runnable restore) {
        if (recentEdit && state.tool == tool)
            appliedPreview = new AppliedPreview(tool, state.selection.revision(), resultSerial, unchanged, restore);
    }

    private boolean untouched(AppliedPreview preview) {
        return state.tool == preview.tool && state.first == null
            && state.selection.revision() == preview.selection
            && preview.unchanged.getAsBoolean();
    }

    public boolean canRestorePreview() {
        return appliedPreview != null && appliedPreview.serial == resultSerial
            && recentEdit
            && !timeline.interrupted()
            && untouched(appliedPreview);
    }

    public void rememberPaste(Runnable show, Runnable advance) {
        EditorState.PasteDraft draft = state.detachPaste(clipboard);
        advance.run();
        PasteHistory next = state.pasteHistory;
        long revision = next.revision();
        rememberPreview(
            Tool.CLIPBOARD,
            () -> draft.source() == clipboard && next == state.pasteHistory
                && revision == next.revision()
                && state.pasteAnchor == null,
            () -> {
                state.restorePaste(draft);
                show.run();
            });
    }

    public void forgetPaste() {
        if (appliedPreview != null && appliedPreview.tool == Tool.CLIPBOARD) appliedPreview = null;
    }

    public boolean canRestorePaste() {
        return state.tool == Tool.CLIPBOARD && canRestorePreview();
    }

    public void undo() {
        navigate(timeline.undoTarget());
    }

    public void redo() {
        navigate(timeline.redoTarget());
    }

    public boolean canClearHistory() {
        return canWrite() && !timeline.entries.isEmpty();
    }

    public void clearHistory() {
        if (canClearHistory()) submit(new BuildRequest.ClearHistory());
    }

    public void navigate(int target) {
        if (!canNavigate(target)) return;
        AppliedPreview preview = target == timeline.undoTarget() && canRestorePreview() ? appliedPreview : null;
        historyProgress = timeline.replaysForward(target) ? "Redoing edit…" : "Undoing edit…";
        submit(new BuildRequest.Navigate(target), result -> {
            if (preview != null && appliedPreview == preview
                && result.outcome() == Outcome.COMPLETED
                && timeline.position == target
                && !timeline.interrupted()
                && untouched(preview)) preview.restore.run();
            appliedPreview = null;
        });
    }

    private boolean submit(BuildRequest request) {
        return submit(request, result -> {});
    }

    private boolean submit(BuildRequest edit, Consumer<BuildResult> onComplete) {
        return submit(edit, state.mask(), onComplete);
    }

    private boolean submit(BuildRequest edit, BlockMask mask, Consumer<BuildResult> onComplete) {
        return submit(edit, mask, onComplete, false);
    }

    private boolean submit(BuildRequest edit, BlockMask mask, Consumer<BuildResult> onComplete,
        boolean sectionCapture) {
        BuildRequest request = mask == null || edit instanceof BuildRequest.Copy
            || edit instanceof BuildRequest.SavedBuilds
            || edit instanceof BuildRequest.Navigate
            || edit instanceof BuildRequest.ClearHistory
            || edit instanceof BuildRequest.SetBiome
            || edit instanceof BuildRequest.Relight
            || edit instanceof BuildRequest.Cleanup ? edit : new BuildRequest.Masked(edit, mask);
        conflict = null;
        state.releasedBay = null;
        state.globalMask.overrideOnce = false;
        boolean queued = backend.submit(request, result -> {
            stopping = false;
            historyProgress = "";
            message = result.message();
            conflict = result.conflict();
            outcome = result.outcome();
            terrainChanged = result.placementChanged() || edit instanceof BuildRequest.Navigate;
            if (terrainChanged && state.recolor.task() == null
                && (state.recolor.active() != null || state.tool == Tool.RECOLOR)
                && !(edit instanceof BuildRequest.Recolor)) state.recolor.refreshAfterWorldChange();
            copied = !sectionCapture && request instanceof BuildRequest.Copy && outcome == Outcome.COMPLETED;
            resultSerial++;
            if (!(edit instanceof BuildRequest.Navigate)) appliedPreview = null;
            boolean recorded = result.placementChanged()
                || outcome == Outcome.COMPLETED && (edit instanceof BuildRequest.DetachSection
                    || edit instanceof BuildRequest.PlaceShape shape && shape.revise());
            recentEdit = !(request instanceof BuildRequest.Navigate) && recorded && result.timeline().position > 0;
            if (recorded || edit instanceof BuildRequest.Navigate || edit instanceof BuildRequest.ClearHistory) {
                lastShape = null;
                if (!(edit instanceof BuildRequest.PlaceShape shape) || outcome != Outcome.COMPLETED || !shape.revise())
                    state.cancelRevision();
            }
            timeline = result.timeline();
            if (!sectionCapture && result.clipboard() != null) loadClipboard(result.clipboard());
            onComplete.accept(result);
        }, () -> {
            stopping = false;
            historyProgress = "";
            outcome = Outcome.BLOCKED;
            recentEdit = false;
            message = "World edit could not run";
            copied = false;
            resultSerial++;
        });
        if (!queued) {
            historyProgress = "";
            outcome = Outcome.BLOCKED;
            recentEdit = false;
            message = "A world edit is already queued";
            copied = false;
            resultSerial++;
        }
        return queued;
    }
}
