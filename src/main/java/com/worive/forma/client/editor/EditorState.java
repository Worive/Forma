package com.worive.forma.client.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Cleanup;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.api.BuildRequest.Flood;
import com.worive.forma.common.api.BuildRequest.Formula;
import com.worive.forma.common.api.BuildRequest.Relight.Channel;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.api.BuildRequest.StackAround;
import com.worive.forma.common.api.BuildRequest.Surface;
import com.worive.forma.common.api.BuildRequest.Vegetation.Plant;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.PathCopies;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.PathSurface;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Selection;
import com.worive.forma.common.core.SelectionShapes;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Anchor;
import com.worive.forma.common.core.Shape.Fill;
import com.worive.forma.common.core.Shape.Type;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.StepBlocks;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

public final class EditorState {

    /** A path pin with its own footprint radius, or {@link BlockPath.Pin#INHERIT}, and material, or null. */
    public record PathPin(BlockPos pos, int radius, Material material, int incoming, int outgoing) {

        public PathPin(BlockPos pos) {
            this(pos, BlockPath.Pin.INHERIT, null, BlockPath.DEFAULT_STRENGTH, BlockPath.DEFAULT_STRENGTH);
        }

        private PathPin movedTo(BlockPos point) {
            return new PathPin(point, radius, material, incoming, outgoing);
        }

        private BlockPath.Pin geometry(boolean stairs) {
            return new BlockPath.Pin(pos, stairs ? 0 : radius, incoming, outgoing);
        }
    }

    public enum PathStyle {

        PATH,
        ROAD,
        STAIRS,
        PROFILE,
        ARRAY,
        SURFACE
    }

    public enum Operation {

        REPLACE,
        ADD,
        SUBTRACT,
        INTERSECT;

        void apply(Selection selection, List<Cuboid> boxes) {
            switch (this) {
                case SUBTRACT -> selection.subtract(boxes);
                case INTERSECT -> selection.intersect(boxes);
                default -> selection.commit(boxes, this == ADD);
            }
        }
    }

    /** How the Shape Select tool turns picks into a selection. */
    public enum SolidMode {

        SPHERE("Sphere"),
        ELLIPSOID("Ellipsoid"),
        CYLINDER("Cylinder"),
        CONVEX("Convex hull"),
        CHUNK("Chunk");

        public final String title;

        SolidMode(String title) {
            this.title = title;
        }
    }

    private record SolidKey(SolidMode mode, BlockPos center, BlockPos hover, int x, int y, int z, int height,
        int chunks, List<BlockPos> points, int worldHeight) {}

    /** What the Lighting tool does to the saved light of the selection. */
    public enum LightMode {

        RECALCULATE("Recalculate"),
        CLEAR("Clear"),
        SET("Set");

        public final String title;

        LightMode(String title) {
            this.title = title;
        }
    }

    /** What the Surface / Liquids tool does at its pinned block or selection. */
    /** Which columns Set biome changes. */
    public enum BiomeTarget {

        SELECTION("Selection"),
        FORMULA("Formula"),
        COLUMN("Column");

        public final String title;

        BiomeTarget(String title) {
            this.title = title;
        }
    }

    public enum SurfaceMode {

        FILL("Fill liquid"),
        DRAIN("Drain"),
        STILL("Make still"),
        WATERFALL("Waterfall"),
        SNOW(Surface.Mode.SNOW),
        THAW(Surface.Mode.THAW),
        GREEN(Surface.Mode.GREEN),
        EXTINGUISH(Surface.Mode.EXTINGUISH),
        NATURALIZE(Surface.Mode.NATURALIZE);

        public final String title;
        public final Surface.Mode terrain;

        SurfaceMode(String title) {
            this.title = title;
            terrain = null;
        }

        SurfaceMode(Surface.Mode terrain) {
            this.title = terrain.title;
            this.terrain = terrain;
        }
    }

    public static final class Target {

        public final BlockPos position;
        public final String name;
        public final String registry;
        public final int metadata;

        public Target(BlockPos position, String name, String registry, int metadata) {
            this.position = position;
            this.name = name;
            this.registry = registry;
            this.metadata = metadata;
        }
    }

    /** Target details available from the loaded client chunk. */
    public record Inspection(Target target, int dimension, String biome, int blockLight, int skyLight,
        String blockEntity, Cuboid machineBounds, int worldHeight) {}

    /** A detached camera position and look direction in one dimension. */
    public record CameraView(double x, double y, double z, float yaw, float pitch, boolean centered, int dimension) {}

    public final NamedSelections namedSelections = new NamedSelections();
    public final CameraViews cameraViews = new CameraViews();
    public final RecolorSession recolor = new RecolorSession();
    public final Selection selection = Selection.withHistory(32);
    public Tool tool = Tool.BOX;
    public Operation operation = Operation.REPLACE;
    public final ConstructionGuides guides = new ConstructionGuides();
    public BlockPos first;
    public final List<BlockPos> polygon = new ArrayList<>();
    private List<BlockPos> committedPoints = List.of();
    private long pointRevision = -1;
    private boolean restoredPoints, pointSelectionChanged;
    private SelectionShapes.PolygonMode committedPolygonMode;
    private final ArrayDeque<BlockPos> undonePoints = new ArrayDeque<>();

    private void resetPointHistory() {
        pointRevision = -1;
        committedPoints = List.of();
        undonePoints.clear();
    }

    public boolean pointHistory() {
        return (tool == Tool.POLYGON || tool == Tool.SHAPE_SELECT && solidMode == SolidMode.CONVEX)
            && (!polygon.isEmpty() || !undonePoints.isEmpty() || pointRevision == selection.revision());
    }

    public boolean canNavigatePoints(boolean back) {
        if (back && !polygon.isEmpty() || !back && !undonePoints.isEmpty()) return true;
        if (pointRevision != selection.revision()) return false;
        return back ? !restoredPoints && (!pointSelectionChanged || selection.canUndo())
            : restoredPoints && polygon.equals(committedPoints)
                && (tool != Tool.POLYGON || polygonMode == committedPolygonMode)
                && (!pointSelectionChanged || selection.canRedo());
    }

    public void navigatePoints(boolean back) {
        if (!canNavigatePoints(back)) return;
        if (back && !polygon.isEmpty()) {
            undonePoints.addLast(polygon.remove(polygon.size() - 1));
            return;
        }
        if (!back && !undonePoints.isEmpty()) {
            polygon.add(undonePoints.removeLast());
            return;
        }
        if (back) {
            if (pointSelectionChanged) selection.undo();
            polygon.addAll(committedPoints);
            if (tool == Tool.POLYGON) polygonMode = committedPolygonMode;
        } else {
            if (pointSelectionChanged) selection.redo();
            polygon.clear();
        }
        restoredPoints = back;
        pointRevision = selection.revision();
    }

    private void commitPoints(List<Cuboid> boxes) {
        long before = selection.recordedEdits();
        commitSelection(boxes);
        undonePoints.clear();
        committedPoints = List.copyOf(polygon);
        committedPolygonMode = polygonMode;
        restoredPoints = false;
        // Committing the same area again must never undo the previous distinct selection.
        pointSelectionChanged = before != selection.recordedEdits();
        pointRevision = selection.revision();
        polygon.clear();
    }

    public SelectionShapes.PolygonMode polygonMode = SelectionShapes.PolygonMode.CONNECTED;
    private SelectionShapes.PolygonMode polygonPreviewMode;
    public boolean polygonTooLarge;
    public boolean polygonInvalid;
    private List<BlockPos> polygonPreviewPins = List.of();
    private List<Cuboid> polygonPreviewBoxes = List.of();
    private int polygonPreviewHeight;
    public SolidMode solidMode = SolidMode.SPHERE;
    public BlockPos solidCenter;
    public int solidX = 5;
    public int solidY = 5;
    public int solidZ = 5;
    public int solidHeight = 10;
    public int chunkRadius;
    private SolidKey solidKey;
    private List<Cuboid> solidBoxes = List.of();
    private boolean solidTooLarge;
    public WandGesture wand;
    public int wandRange = 8;
    private long wandRevision = -1;
    private int wandMatches;
    private boolean wandLimited;
    public SelectionShapes.Match wandMatch = SelectionShapes.Match.EXACT;
    public boolean wandUp = true;
    public boolean wandDown = true;
    public boolean wandHorizontal = true;
    public boolean wandDiagonal;
    public int wandGap;
    public int wandLimit = SelectionShapes.MAX_CONNECTED;
    public Target target;
    public Inspection inspection;
    private boolean inspectSelection;

    /** Keep Inspect undo local until the builder leaves the tool, even after the last selection step. */
    public void editMachineSelection(boolean exclude) {
        Cuboid plan = machinePlan();
        if (plan == null) return;
        long before = selection.revision();
        if (exclude) selection.subtract(List.of(plan));
        else selection.commit(plan, false);
        if (selection.revision() != before) inspectSelection = true;
    }

    public boolean inspectingSelection() {
        return tool == Tool.INSPECT && inspectSelection;
    }

    public int serviceClearance;
    public Material material;
    public Shape shape = new Shape(Type.BOX, Fill.SOLID, Anchor.BASE_CENTER, 3, 3, 3);
    public ShapeRepeat shapeRepeat = ShapeRepeat.SINGLE;
    public String repeatPreviewProblem = "";
    public BlockPos shapeConflict;
    public Cuboid releasedBay;

    /** Only transfer a material-only change on a single, unchanged, unclipped wall. */
    public boolean canRecoverTrim() {
        if (shapeConflict == null || !revisingShape
            || reopened == null
            || reopened.trim() == null
            || !supportsTrim()
            || groupingShape()
            || reopened.repeat()
                .active()
            || reopened.clipped()
            || symmetry.active()
            || reopened.symmetry()
                .active()
            || !shape.equals(reopened.shape())
            || !shapeTurn.equals(reopened.turn())
            || !reopened.pin()
                .equals(shapePin)
            || material == null
            || !material.block()
                .equals(
                    reopened.material()
                        .block()))
            return false;
        BlockVariant source = reopened.trim()
            .block();
        return !source.equals(material.block()) && (shapeTrim == null || !source.equals(shapeTrim.block()));
    }

    public void recoverTrim() {
        if (!canRecoverTrim()) return;
        Cuboid bounds = shapeBounds(shapePin);
        Material source = reopened.trim();
        Material output = shapeTrim == null ? material : shapeTrim;
        clearShape();
        selection.commit(bounds, false);
        replaceSources.clear();
        replaceSources.add(new MatchEntry(source));
        weightedFill = replacePaired = replaceKeepOrientation = false;
        material = output;
        impact = null;
    }

    boolean openedGroup;
    private Set<BlockPos> copiedGroup;
    private GroupGeometry groupGeometry;
    private Shape countedShape;
    private int sectionBlocks;
    public boolean separateShapeXZ;
    public BlockPos shapePin;
    public boolean revisingShape;
    public Set<BlockPos> revisionAir = Set.of();
    public boolean pathMode;
    private boolean clipShapeToSelection = true;
    private boolean clipPathToSelection = true;
    public BlockTransform shapeTurn = BlockTransform.NONE;
    private final Selection unrestrictedShape = new Selection();
    public BlockPath path = new BlockPath(0, false, false);
    /** A null edge follows the local pin material. */
    public PathDeck deck;
    private PathDeck lastDeck = new PathDeck(2, false);
    public Material deckEdge;
    public Material shapeTrim;

    public boolean supportsTrim() {
        return !pathMode && !editingSection()
            && (shape.type()
                .arched()
                || shape.type()
                    .wall());
    }

    /**
     * Coordinates use the same transformed source and first-wins mirror order as shapeBlocks.
     * The caller intersects these positions with the actual preview or placement cells.
     */
    public Set<BlockPos> trimBlocks(BlockPos pin, int height) {
        Set<BlockPos> trim = shapeRepeat.trimBlocks(shape, pin, shapeTurn);
        if (!symmetry.active()) return trim;
        Map<BlockPos, Boolean> source = new LinkedHashMap<>();
        Cuboid bounds = shape.bounds(pin);
        for (BlockPos local : shape.blocks(pin)) {
            BlockPos pos = shapeTurn.identity() ? local : shapeTurn.apply(local, bounds);
            source.put(pos, trim.contains(pos));
        }
        Map<BlockPos, Boolean> reflected = symmetry.cells(source, shapeLimit(), height, Shape.MAX_BLOCKS);
        if (reflected == null) return Set.of();
        reflected.values()
            .removeIf(value -> !value);
        return reflected.keySet();
    }

    public PathStyle copyStyle;
    public int arraySpacing = 5;
    public boolean followPath;
    public BlockClipboard pathSource;

    public boolean copyPath() {
        return pathMode && copyStyle != null;
    }

    public boolean supportedDeck() {
        return pathMode && deck != null && deck.pierSpacing() > 0;
    }

    public boolean needsPathPreview() {
        return maskedDeck() || copyPath() || supportedDeck();
    }

    public String pathProblem() {
        if (revisingShape && (copyPath() || supportedDeck())) return "Start a new path for this style";
        if (supportedDeck() && symmetry.active()) return "Turn off symmetry to add piers";
        if (pathMode && path.surface() != null && !shapeReady()) return pathPoints.size() < path.surface()
            .split() ? "Add pins for profile A" : "Draw B in the same direction as A";
        if (!copyPath()) return "";
        if (copyStyle == PathStyle.PROFILE && shapeReady()) {
            BlockPos start = pathPoints.get(0)
                .pos();
            if (pathPoints.stream()
                .allMatch(pin -> pin.pos().x == start.x && pin.pos().z == start.z))
                return "Move a pin sideways to sweep the profile";
        }
        if (copyStyle == PathStyle.ARRAY && followPath) return PathCopies.followProblem(pathSource);
        return PathCopies.problem(pathSource, copyStyle == PathStyle.PROFILE);
    }

    /** Terrain-dependent and copied paths may only send cells from a complete, matching preview. */
    private record DeckPreview(List<PathPin> pins, BlockPath path, PathDeck deck, Material material, Material edge,
        long selectionRevision, Symmetry symmetry, BlockMask mask, PathStyle copyStyle, int spacing, boolean follow,
        BlockClipboard source, Map<BlockPos, BlockVariant> cells) {}

    private DeckPreview deckPreview;

    // The inspector, keyboard shortcuts and confirmation all ask about the same unmasked road.
    // Keep a single result keyed by its actual geometry, never by the last drawn frame.
    private record RoadGeometry(List<PathPin> pins, BlockPath path, PathDeck deck, Material material, Material edge,
        long selectionRevision, Symmetry symmetry, int worldHeight, Map<BlockPos, BlockVariant> cells) {}

    private RoadGeometry roadGeometry;

    private record SurfaceGap(List<PathPin> pins, BlockPath path, int pin) {}

    private SurfaceGap surfaceGap;

    public int surfaceGapPin() {
        return surfaceGap != null && surfaceGap.pins == pathPoints && surfaceGap.path.equals(path) ? surfaceGap.pin
            : -1;
    }

    public void previewMaskedDeck(Map<BlockPos, BlockVariant> cells) {
        deckPreview = cells == null ? null
            : new DeckPreview(
                pathPoints,
                path,
                deck,
                material,
                deckEdge,
                clipsShape() ? selection.revision() : -1,
                symmetry,
                mask(),
                copyStyle,
                arraySpacing,
                followPath,
                copyPath() ? pathSource : null,
                Collections.unmodifiableMap(cells));
    }

    public Map<BlockPos, BlockVariant> maskedDeckCells() {
        DeckPreview p = deckPreview;
        if (p == null || p.pins != pathPoints
            || !p.path.equals(path)
            || !Objects.equals(p.deck, deck)
            || p.copyStyle != copyStyle
            || p.spacing != arraySpacing
            || p.follow != followPath
            || p.source != (copyPath() ? pathSource : null)
            || p.material != material
            || p.edge != deckEdge
            || !p.symmetry.equals(symmetry)
            || p.selectionRevision != (clipsShape() ? selection.revision() : -1)
            || !Objects.equals(p.mask, mask())) return null;
        return p.cells;
    }

    public boolean maskedDeck() {
        return pathMode && (deck != null || path.surface() != null) && mask() != null;
    }

    public List<PathPin> pathPoints = List.of();

    private record Pins(List<PathPin> points, int focus, int split, boolean closed) {}

    private Pins currentPins() {
        return new Pins(
            pathPoints,
            focusedPin,
            path.surface() == null ? 0
                : path.surface()
                    .split(),
            path.closed());
    }

    private void resizeProfile(int split) {
        path = path.withSurface(
            new PathSurface(
                split,
                path.surface()
                    .thickness()));
    }

    /** Use the same numbering on the world markers and in the inspector, restarting at B1 after the seam. */
    public String pathPinLabel(int index) {
        PathSurface surface = path.surface();
        if (surface == null) return Integer.toString(index + 1);
        return index < surface.split() ? "A" + (index + 1) : "B" + (index - surface.split() + 1);
    }

    public void setSurfaceSplit(int split) {
        if (path.surface() == null || split == path.surface()
            .split()) return;
        Pins previous = currentPins();
        resizeProfile(split);
        // Keep the pin snapshot distinct for history and callers tracking the submitted list.
        pathPoints = List.copyOf(new ArrayList<>(pathPoints));
        pathLimited = false;
        if (beforePinDrag == null) rememberPins(previous);
    }

    /** Reverse the pairing across the sheet while keeping each smooth handle on its original span. */
    public boolean reverseProfileB() {
        PathSurface surface = path.surface();
        if (surface == null || pathPoints.size() < surface.split() + 2) return false;
        int split = surface.split();
        List<PathPin> next = new ArrayList<>(pathPoints.subList(0, split));
        for (int i = pathPoints.size() - 1; i >= split; i--) {
            PathPin pin = pathPoints.get(i);
            next.add(new PathPin(pin.pos, pin.radius, pin.material, pin.outgoing, pin.incoming));
        }
        // The length budget includes the jump between the two profiles, which now ends at a different pin.
        pathLimited = !BlockPath.fits(
            next.stream()
                .map(PathPin::pos)
                .toList());
        if (pathLimited) return false;
        changePins(next);
        if (focusedPin >= split) focusedPin = split + next.size() - 1 - focusedPin;
        return true;
    }

    private final ArrayDeque<Pins> previousPins = new ArrayDeque<>();
    private final ArrayDeque<Pins> nextPins = new ArrayDeque<>();
    private Pins beforePinDrag;

    /** Keep the original pin list for identity checks since ShapeDraft copies it. Include non-recipe settings. */
    record Placement(ShapeDraft draft, List<PathPin> pins, PathStyle copyStyle, int spacing, boolean follow,
        BlockClipboard source, BlockMask mask, boolean settle, boolean revision) {}

    Placement placement() {
        return new Placement(
            new ShapeDraft(this, Set.of()),
            pathPoints,
            copyStyle,
            arraySpacing,
            followPath,
            pathSource,
            mask(),
            settleEdits,
            revisingShape);
    }

    private record PausedPath(Pins pins, Placement placement, Set<BlockPos> air) {}

    private PausedPath paused;

    private record PausedSection(Placement placement, ShapeDraft original, Set<BlockPos> air, Set<BlockPos> source,
        BlockPos picked, BlockPos conflict, int detach, List<BuildSection> undo, List<BuildSection> redo,
        long stackRevision, CopyReview review) {}

    private PausedSection pausedSection;

    public boolean pausedBuild() {
        return pausedSection != null || pausedPath();
    }

    private void pauseSection() {
        pausedSection = captureSection(placement());
        copyReview = null;
    }

    private PausedSection captureSection(Placement placement) {
        return new PausedSection(
            placement,
            reopened,
            revisionAir,
            copiedGroup,
            pickedBuildCell,
            shapeConflict,
            detachBay,
            List.copyOf(previousMaterials),
            List.copyOf(nextMaterials),
            stackReturnRevision,
            copyReview);
    }

    private void resumeSection() {
        PausedSection saved = pausedSection;
        // Symmetry belongs to the workspace. A change made elsewhere must still prevent unsafe placement.
        Symmetry current = symmetry;
        saved.placement.draft.restore(this);
        symmetry = current;
        restoreSection(saved);
    }

    private void restoreSection(PausedSection saved) {
        revisingShape = saved.placement.revision;
        revisionAir = saved.air;
        reopened = saved.original;
        copiedGroup = saved.source;
        pickedBuildCell = saved.picked;
        shapeConflict = saved.conflict;
        detachBay = saved.detach;
        previousMaterials.addAll(saved.undo);
        nextMaterials.addAll(saved.redo);
        if (selection.revision() == saved.stackRevision) {
            stackReturnRevision = saved.stackRevision;
            copyReview = saved.review;
        }
    }

    public boolean pausedPath() {
        return paused != null && !paused.pins.points.isEmpty();
    }

    /** Retain the editable draft, including local history, independently of server recipe eligibility. */
    Runnable capturePlacement(Placement saved) {
        var sectionState = captureSection(saved);
        var undoPins = List.copyOf(previousPins);
        var redoPins = List.copyOf(nextPins);
        return () -> {
            clearVisibleShape();
            saved.draft.restoreVisible(this);
            restoreSection(sectionState);
            copyStyle = saved.copyStyle;
            arraySpacing = saved.spacing;
            followPath = saved.follow;
            pathSource = saved.source;
            if (pathMode) {
                previousPins.addAll(undoPins);
                nextPins.addAll(redoPins);
            }
        };
    }

    /** The submitted preview may have been parked, edited or replaced while awaiting the server. */
    void finishPlacement(Placement submitted) {
        if (pausedSection != null && submitted.equals(pausedSection.placement)) {
            pausedSection = null;
            return;
        }
        ShapeDraft draft = submitted.draft;
        Placement current = draft.pathMode() && paused != null ? paused.placement : placement();
        if (submitted.equals(current)) finishPlacement(draft.pin(), submitted.pins);
    }

    void finishPlacement(BlockPos pin, List<PathPin> submitted) {
        if (!submitted.isEmpty() && paused != null && paused.pins.points == submitted) discardPausedPath();
        else if (shapePin == pin && pathPoints == submitted) clearVisibleShape();
    }

    private void discardPausedPath() {
        paused = null;
        previousPins.clear();
        nextPins.clear();
    }

    void cancelRevision() {
        if (pausedSection != null && pausedSection.placement.revision) pausedSection = null;
        if (paused != null && paused.placement.revision) discardPausedPath();
        if (revisingShape) clearVisibleShape();
    }

    public boolean editingPins() {
        return tool == Tool.SHAPE && pathMode
            && (!pathPoints.isEmpty() || !nextPins.isEmpty() || !previousPins.isEmpty());
    }

    public boolean canUndoPin() {
        return beforePinDrag == null && !previousPins.isEmpty();
    }

    public boolean canRedoPin() {
        return beforePinDrag == null && !nextPins.isEmpty();
    }

    public int restorablePinCount() {
        return editingPins() && pathPoints.isEmpty() && canUndoPin() ? previousPins.getLast().points.size() : 0;
    }

    public void navigatePins(boolean back) {
        if (!editingPins() || !(back ? canUndoPin() : canRedoPin())) return;
        (back ? nextPins : previousPins).addLast(currentPins());
        restorePins((back ? previousPins : nextPins).removeLast());
    }

    private void restorePins(Pins snapshot) {
        if (snapshot.split > 0 && path.surface() != null) resizeProfile(snapshot.split);
        if (path.surface() == null) path = path.withClosed(snapshot.closed);
        pathPoints = snapshot.points;
        focusedPin = snapshot.focus;
        pathLimited = false;
        deckPreview = null;
        roadGeometry = null;
        mirroredShapeTooLarge = false;
    }

    public void beginPinDrag() {
        beforePinDrag = currentPins();
    }

    public void finishPinDrag(boolean cancel) {
        if (beforePinDrag == null) return;
        Pins previous = beforePinDrag;
        beforePinDrag = null;
        if (cancel) restorePins(previous);
        else rememberPins(previous);
    }

    private void changePins(List<PathPin> points) {
        Pins previous = currentPins();
        if (points.size() < 3 && path.closed()) path = path.withClosed(false);
        pathPoints = List.copyOf(points);
        if (beforePinDrag == null) rememberPins(previous);
    }

    private void rememberPins(Pins previous) {
        if (previous.closed == path.closed() && previous.points.equals(pathPoints)
            && (pathPoints.isEmpty() || path.surface() == null
                || previous.split == path.surface()
                    .split()))
            return;
        if (previousPins.size() == 64) previousPins.removeFirst();
        previousPins.addLast(previous);
        nextPins.clear();
    }

    /** The pin the gizmo, the pin overrides, and Delete act on, or -1. */
    public int focusedPin = -1;
    public boolean pathLimited;
    public Symmetry symmetry = Symmetry.OFF;
    public boolean symmetryPicking;
    public boolean mirroredShapeTooLarge;
    public boolean mirroredStrokeTooLarge;
    public BlockPos editPin;
    /** Inspect measures between pins instead of reading one block. */
    public boolean measuring;
    /** Measure pins in order. The focused one moves with the gizmo, and Delete removes it. */
    public final List<BlockPos> measurePins = new ArrayList<>();
    public int measureFocus = -1;
    public Erase.Mode eraseMode = Erase.Mode.REGION;
    public Flood.Mode floodMode = Flood.Mode.RECURSIVE;
    public int eraseRadius = 4;
    public int eraseHeight = 8;
    public int floodRadius = 8;
    public int floodDepth = 5;
    public int waterfallLength = 5;
    public boolean eraseMatch;
    public SurfaceMode surfaceMode = SurfaceMode.FILL;
    public boolean surfaceLava;
    public boolean removeFlowing;
    public Set<Cleanup.Kind> cleanupKinds = EnumSet.of(Cleanup.Kind.ITEMS, Cleanup.Kind.EXPERIENCE);
    /** Cleans a cube around the pinned block or the viewer instead of the selection. */
    public boolean cleanupRadiusMode;
    public int cleanupRadius = 16;
    /** The block at the editor camera, which the player follows. Null until the workspace first draws. */
    public BlockPos viewer;
    public Plant vegetation = Plant.OAK;
    public int vegetationDensity = 10;
    /** Fixed until a planting lands, so the preview shows what Apply plants. */
    public long vegetationSeed = java.util.concurrent.ThreadLocalRandom.current()
        .nextLong();
    /** Vegetation scatters schematics instead of plants. */
    public boolean scatter;
    /** Schematics loaded to scatter, besides the clipboard when {@link #scatterClipboard} is set. */
    public final List<ScatterSource> scatterSources = new ArrayList<>();
    public boolean scatterClipboard = true;
    public int scatterSpacing = 8;
    public boolean scatterTurn = true;
    public boolean scatterMirror;
    public boolean scatterFoundation;
    /** How many copies the scatter preview shows, set by the viewport. */
    public int scatterCopies;
    public boolean scatterScanning;
    public boolean scatterTooLarge;
    public Channel lightChannel = Channel.BOTH;
    public LightMode lightMode = LightMode.RECALCULATE;
    public int lightLevel = 15;
    /**
     * Whether Fill, Paste, Move, linear Stack, and Shape placement let loose blocks settle in the same history entry.
     */
    public boolean settleEdits;
    /** Offset from the source to the first copy, or null for the copy right next to it along +X. */
    public BlockPos stackStep;
    private BlockPos stackStart;
    private BlockPos stackEnd;
    private long stackEndRevision;

    record CopyReview(long revision, Runnable restore, Handles handles) {}

    private CopyReview copyReview;
    private long stackReturnRevision = -1;

    CopyReview copyReview() {
        return copyReview;
    }

    void rememberStack(CopyReview review) {
        copyReview = review;
        stackReturnRevision = selection.revision();
    }

    public boolean canReturnToStack() {
        return tool == Tool.SHAPE && editingSection() && !revisingShape && selection.revision() == stackReturnRevision;
    }

    public void beginCopyReview(Cuboid source) {
        Cuboid active = selection.activeBox();
        Runnable restore = active.min.equals(source.min) && active.max.equals(source.max) ? null
            : selection.previewResize(source);
        copyReview = new CopyReview(selection.revision(), restore, handles);
    }

    public boolean reviewingCopies() {
        return tool == Tool.STACK && stackMode == StackMode.LINE
            && first == null
            && copyReview != null
            && selection.revision() == copyReview.revision();
    }

    public Handles finishCopyReview(boolean cancel) {
        Handles previous = copyReview == null ? handles : copyReview.handles();
        if (cancel && reviewingCopies() && copyReview.restore() != null) copyReview.restore()
            .run();
        copyReview = null;
        return previous;
    }

    public String copyDragHint = "";
    public boolean canCommitDrag;
    public int stackCopies = 1;
    public boolean stackBothSides;
    public boolean stackSkipAir = true;
    public boolean stackSelectResult;
    public StackMode stackMode = StackMode.LINE;
    /** The block the axis of rotated copies and revolves runs through, client-only until the stack is applied. */
    public BlockPos stackPivot;
    public Revolve.Axis stackAxis = Revolve.Axis.Y;
    public int stackRise;
    public int revolveDegrees = 360;
    public String stackPreviewProblem = "";
    public long stackPreviewCount = -1;
    public boolean stackPreviewUpperBound;
    public String targetPreviewStatus = "";
    public boolean previewTooLarge;
    public boolean targetPreviewIncomplete;
    public boolean invalidRecolor;
    public boolean original;
    public boolean fillDifferences;

    public boolean hoveringTarget() {
        return editPin == null && (tool == Tool.FLOOD || tool == Tool.ERASE && eraseMode != Erase.Mode.REGION);
    }

    public enum Handles {
        ALL,
        MOVE,
        ROTATE,
        RESIZE
    }

    public final TransformFrame frame = new TransformFrame();
    public Handles handles = Handles.ALL;

    public void cycleHandles() {
        if (editingSection()) return;
        frame.picking = false;
        handles = switch (handles) {
            case ALL -> tool == Tool.BOX || tool == Tool.SHAPE && !pathMode ? Handles.RESIZE : Handles.MOVE;
            case RESIZE -> Handles.MOVE;
            case MOVE -> tool == Tool.BOX ? Handles.ALL : Handles.ROTATE;
            case ROTATE -> Handles.ALL;
        };
    }

    public boolean reducedMotion, isolated, isolationLoading;
    public int previewOpacity = 75;

    public record Impact(BuildRequest request, BlockMask mask, int matched, int masked, int changes, boolean limited,
        boolean unloaded) {

        public boolean complete() {
            return !limited && !unloaded;
        }
    }

    public Impact impact;

    public record PreviewMaterials(BuildRequest request, BlockMask mask, int resultSerial, BlockCounts counts) {}

    public PreviewMaterials previewMaterials;
    public boolean moveSkipAir = true;
    /** A dragged Move tool offset shown only on the client until the move is confirmed. */
    public BlockPos moveOffset;
    /** The Move tool's pending turn and mirror, also client-only until confirmed. */
    public BlockTransform moveTransform = BlockTransform.NONE;
    /**
     * Where a pinned paste puts the clipboard's minimum corner before its turn, or null while it follows the cursor.
     */
    public BlockPos pasteAnchor;
    public PasteHistory pasteHistory = new PasteHistory(this);

    private PasteDraft pausedPaste;

    record PasteDraft(BlockClipboard source, PasteHistory history, PasteHistory.Pose pose, boolean local,
        Handles handles, boolean grid, BlockPos origin, boolean ground, boolean cycle) {}

    /** Detach the history before the viewport clears the active placement. */
    public void pausePaste(BlockClipboard source) {
        pasteHistory.finish(false);
        pausedPaste = detachPaste(source);
    }

    /** Keep the submitted pose and its local undo stack independent of the next placement. */
    PasteDraft detachPaste(BlockClipboard source) {
        PasteHistory submitted = pasteHistory;
        pasteHistory = new PasteHistory(this);
        return new PasteDraft(
            source,
            submitted,
            submitted.pose(),
            frame.local,
            handles,
            stampGrid,
            stampOrigin,
            followGround,
            cycleTurn);
    }

    public boolean hasPasteDraft(BlockClipboard source) {
        if (pausedPaste != null && pausedPaste.source != source) pausedPaste = null;
        return pausedPaste != null;
    }

    /** A successful reply can arrive while a different tool owns the shared transform frame. */
    public void completePausedPaste(PasteHistory submitted, long revision, BlockPos pin, BlockTransform turn) {
        PasteDraft draft = pausedPaste;
        if (draft == null || draft.history != submitted
            || submitted.revision() != revision
            || draft.pose.anchor() != pin
            || !draft.pose.turn()
                .equals(turn))
            return;
        pausedPaste = null;
        if (!keepPlacing && !draft.grid && !draft.ground) return;
        BlockPos origin = draft.origin;
        if (draft.grid && origin == null) {
            Cuboid span = draft.source.span(pin);
            origin = turn.apply(span, span).min;
        }
        submitted.clear();
        pausedPaste = new PasteDraft(
            draft.source,
            submitted,
            new PasteHistory.Pose(null, nextTurn(turn, draft.cycle), draft.pose.pivot()),
            draft.local,
            draft.handles,
            draft.grid,
            origin,
            draft.ground,
            draft.cycle);
    }

    public void discardPasteDraft() {
        pausedPaste = null;
    }

    public void resumePaste(BlockClipboard source) {
        if (!hasPasteDraft(source)) return;
        PasteDraft draft = pausedPaste;
        pausedPaste = null;
        restorePaste(draft);
    }

    void restorePaste(PasteDraft draft) {
        pasteHistory = draft.history;
        pasteHistory.restore(draft.pose);
        frame.local = draft.local;
        handles = draft.handles;
        stampMode(draft.grid);
        followGround = draft.ground;
        cycleTurn = draft.cycle;
        if (draft.origin != null) startStampGrid(draft.source, draft.origin);
    }

    /** Pin the minimum corner after rotating. */
    public BlockPos pasteAnchorAt(BlockClipboard source, BlockPos corner) {
        if (source == null || corner == null) return null;
        Cuboid span = source.span(new BlockPos(0, 0, 0));
        Cuboid turned = pasteTransform.apply(span, span);
        if (stampGrid && stampOrigin != null) {
            corner = new BlockPos(
                snapStamp(corner.x, stampOrigin.x, turned.max.x - turned.min.x + 1),
                corner.y,
                snapStamp(corner.z, stampOrigin.z, turned.max.z - turned.min.z + 1));
        }
        return corner.add(turned.min.times(-1));
    }

    private static int snapStamp(int point, int origin, int size) {
        int delta = point - origin;
        return origin + Integer.signum(delta) * ((Math.abs(delta) + size / 2) / size) * size;
    }

    /** The pending paste's turn and mirror about the middle of the clipboard, client-only until confirmed. */
    public BlockTransform pasteTransform = BlockTransform.NONE;
    public boolean pasteAir;
    public String pastePreviewProblem = "";
    public String pasteTotals = "";
    public BlockPos pasteReview;
    /** Resume aiming with the same transform after each completed paste. */
    public boolean keepPlacing;
    /** Stamp mode is scoped to this placement. Only the first successful paste establishes the grid. */
    public boolean stampGrid;
    public boolean followGround, cycleTurn;

    public void groundMode(boolean enabled) {
        stampMode(false);
        followGround = enabled;
    }

    public static BlockTransform nextTurn(BlockTransform turn, boolean cycle) {
        return cycle && turn.y() == 2 ? turn.rotated(1, 1) : turn;
    }

    public BlockPos stampOrigin;
    private BlockClipboard stampSource;

    public void stampMode(boolean enabled) {
        followGround = cycleTurn = false;
        stampGrid = enabled;
        stampOrigin = null;
        stampSource = null;
    }

    public void startStampGrid(BlockClipboard source, BlockPos corner) {
        stampOrigin = corner;
        stampSource = source;
    }

    public boolean repeatPaste() {
        return keepPlacing || stampGrid || followGround;
    }

    public boolean stamping() {
        if (followGround) return pasteAnchor == null;
        // Keep the grid, but require normal pin/confirm for destructive air, data and entity copies.
        return stampGrid && stampSource != null
            && pasteAnchor == null
            && !pasteAir
            && (stampSource.blockEntities == 0 || blockEntities == BlockEntities.SKIP)
            && (stampSource.entities.isEmpty() || entities == Entities.SKIP);
    }

    boolean architectureOnly;

    /** Architecture protection applies even when Paste ignores the global mask. */
    public BlockMask pasteMask() {
        if (!architectureOnly) return mask();
        return usesMask() ? globalMask.mask(true) : globalMask.reservationsOnly(true);
    }

    public BlockEntities pasteBlockEntities() {
        return architectureOnly ? BlockEntities.SKIP : blockEntities;
    }

    public Entities pasteEntities() {
        return architectureOnly ? Entities.SKIP : entities;
    }

    /** What Paste, Move, and Stack do with blocks that hold block entity data. */
    public BlockEntities blockEntities = BlockEntities.WITH_DATA;
    /** Whether Paste, Move, and Stack carry entities. */
    public Entities entities = Entities.SKIP;
    /** Whether the scanned Move preview holds block entities, set by the viewport. */
    public boolean moveBlockEntities;
    /** Blocks the Move preview overwrites, and blocks outside the selection its air clears, set by the viewport. */
    public int moveOverwritten, moveCleared;
    public boolean pasteSelectResult;
    public boolean replacing;
    public boolean replaceKeepOrientation;
    public boolean replacePaired;
    /** The blocks Replace matches. */
    public final List<MatchEntry> replaceSources = new ArrayList<>();
    /** The destination mask, edited in the Mask panel, that block-writing edits honor; see {@link #mask()}. */
    public final MaskSettings globalMask = new MaskSettings();
    /** Tools whose edits ignore the mask. */
    public final Set<Tool> unmasked = EnumSet.noneOf(Tool.class);
    public boolean weightedFill;
    public boolean fillMixStarted;
    public final List<MixEntry> fillMix = new ArrayList<>();
    public PatternMode patternMode = PatternMode.RANDOM;
    public int clusterScale = 6;
    public int shadeStrength = 100;
    public int occlusionStrength = 100;
    public int dampStrength = OutputPattern.DEFAULT_DAMP_STRENGTH;
    /** The gradient's pinned start and end, null until picked. */
    public BlockPos gradientFrom, gradientTo;
    public boolean gradientSpherical;
    public int gradientDither;
    /** Which gradient pin the next right-click sets: 1 for the start, 2 for the end, 0 for none. */
    public int gradientPicking;
    /** Fixed until the user asks for a new one, so previews show what Apply places and strokes join up. */
    public long patternSeed = java.util.concurrent.ThreadLocalRandom.current()
        .nextLong();
    /** Which cells the Fill tool fills: the whole selection, its walls or faces, or its top or bottom layer. */
    public Mode fillMode = Mode.VOLUME;

    public boolean fillingNearest() {
        return tool == Tool.FILL && !replacing && fillMode == Mode.NEAREST;
    }

    public int shellThickness = 1;
    public boolean hollowWithAir = true;
    public int brushSize = 1;
    private int sculptSize = 10;
    private int otherBrushSize = 1;
    public Brush.Footprint brushFootprint = Brush.Footprint.CUBE;
    public boolean paintVolume;
    public boolean paintBuried;
    public int smoothPasses = 4;
    public Terrain.Intent smoothIntent = Terrain.Intent.KEEP;
    public Terrain.Mode sculptMode = Terrain.Mode.RAISE;
    public Terrain.Falloff sculptFalloff = Terrain.Falloff.ROUND;
    public int sculptTaper = Terrain.FULL_TAPER;

    public boolean usesSculptTaper() {
        return tool == Tool.SCULPT && sculptMode.usesFalloff() && sculptFalloff != Terrain.Falloff.FLAT;
    }

    public void sphereBrush() {
        if (brushSize == 1) brushSize = 5;
        paintVolume = true;
        brushFootprint = Brush.Footprint.SPHERE;
    }

    public boolean heightBrush() {
        return tool == Tool.SCULPT && sculptMode != Terrain.Mode.GRAVITY && sculptMode != Terrain.Mode.NATURALIZE;
    }

    public Terrain.Profile sculptProfile() {
        if (tool != Tool.SCULPT || !sculptMode.usesFalloff()) return null;
        int taper = usesSculptTaper() ? sculptTaper : Terrain.FULL_TAPER;
        return new Terrain.Profile(sculptMode, sculptStrength, sculptFalloff, taper);
    }

    public int sculptStrength = 3;
    public boolean naturalTerrain = true;
    public Formula.Mode formulaMode = Formula.Mode.GENERATE;
    public String generateExpression = "x^2 + y^2 + z^2 < 1";
    public String deformExpression = "y -= 0.2";
    public Expression.Coordinates coordinates = Expression.Coordinates.NORMALIZED;
    public boolean generateHollow;
    public int distortScale = 8;
    public int distortStrength = 3;
    public int distortSeed = 1;
    public boolean invalidDistortSeed;
    /** Generate / Deform runs under a drag stroke's brush footprint instead of over the selection. */
    public boolean formulaBrush;
    public boolean formulaControlsOnly;
    public boolean regenerate;
    public int biome = 1;
    public BiomeTarget biomeTarget = BiomeTarget.SELECTION;
    public String biomeExpression = "x^2 + z^2 < 1";

    /** A brush can collect terrain or formula dabs even when it highlights no exposed faces. */
    public enum Stroke {
        IDLE,
        AIMING,
        ACTIVE,
        REACH_LIMIT,
        DAB_LIMIT
    }

    public Stroke stroke = Stroke.IDLE;
    public int affected;
    public int cameraSpeedSteps = 4;

    public enum PatternMode {

        RANDOM("Random"),
        CLUSTERED("Clustered"),
        GRADIENT("Gradient"),
        DEPTH("Depth"),
        WEAR("Wear"),
        DAMP("Damp"),
        SHADE("Shade"),
        OCCLUSION("Occlusion");

        public boolean hasStrength() {
            return this == DAMP || this == SHADE || this == OCCLUSION;
        }

        public final String label;

        PatternMode(String label) {
            this.label = label;
        }
    }

    public static final class MixEntry {

        public Material material;
        public int weight = 1;

        public MixEntry(Material material) {
            this.material = material;
        }
    }

    /** A block to match, with or without its exact metadata. */
    public static final class MatchEntry {

        public final Material material;
        public boolean anyMetadata;

        public MatchEntry(Material material) {
            this.material = material;
        }

        public static List<BlockMask.Entry> entries(List<MatchEntry> matches) {
            List<BlockMask.Entry> entries = new ArrayList<>(matches.size());
            for (MatchEntry match : matches)
                entries.add(new BlockMask.Entry(match.material.block(), match.anyMetadata));
            return entries;
        }
    }

    /** Area tools select group members. The mask still belongs to the palette being previewed. */
    public Tool maskTool() {
        return recolor.limiting() ? Tool.RECOLOR : tool;
    }

    /** Whether the current tool's edits honor the mask. */
    public boolean usesMask() {
        return !unmasked.contains(maskTool());
    }

    public boolean ignoresReservations() {
        return globalMask.overrideOnce && maskTool().masked() && !usesMask();
    }

    /** The mask the current tool's edits honor, or null when they may change any block. */
    public BlockMask mask() {
        return usesMask() ? globalMask.mask() : globalMask.reservationsOnly(false);
    }

    public int patternStrength() {
        return switch (patternMode) {
            case SHADE -> shadeStrength;
            case OCCLUSION -> occlusionStrength;
            case DAMP -> dampStrength;
            default -> OutputPattern.DEFAULT_DAMP_STRENGTH;
        };
    }

    public void patternStrength(int value) {
        switch (patternMode) {
            case SHADE -> shadeStrength = value;
            case OCCLUSION -> occlusionStrength = value;
            case DAMP -> dampStrength = value;
            default -> {}
        }
    }

    public boolean supportsFillMix() {
        return tool == Tool.FILL || tool == Tool.PAINT || generating();
    }

    public boolean usesFillMix() {
        return weightedFill && supportsFillMix();
    }

    public boolean pairOutputs() {
        return tool == Tool.FILL && replacing && weightedFill && replacePaired;
    }

    public boolean gradientPins() {
        return usesFillMix() && !pairOutputs() && !fillingNearest() && patternMode == PatternMode.GRADIENT;
    }

    /** The output the current tool places, or null while it is incomplete or invalid. */
    public OutputPattern outputPattern() {
        if (!usesFillMix()) return material == null ? null : new OutputPattern(output(material));
        List<OutputPattern.Entry> entries = new ArrayList<>(fillMix.size());
        for (MixEntry entry : fillMix)
            entries.add(new OutputPattern.Entry(output(entry.material), pairOutputs() ? 1 : entry.weight));
        try {
            if (pairOutputs()) return new OutputPattern(entries, 0);
            return new OutputPattern(entries, patternSeed, switch (patternMode) {
                case RANDOM -> new OutputPattern.Uniform();
                case DEPTH -> new OutputPattern.Depth(clusterScale);
                case SHADE -> new OutputPattern.Shade(shadeStrength);
                case OCCLUSION -> new OutputPattern.Occlusion(occlusionStrength);
                case DAMP -> new OutputPattern.Damp(clusterScale, dampStrength);
                case WEAR -> new OutputPattern.Wear(clusterScale);
                case CLUSTERED -> new OutputPattern.Clustered(clusterScale);
                case GRADIENT -> new OutputPattern.Gradient(
                    gradientFrom,
                    gradientTo,
                    gradientSpherical,
                    gradientDither);
            });
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return null;
        }
    }

    private static BuildRequest.Material output(Material material) {
        return new BuildRequest.Material(material.block(), material.name);
    }

    public boolean generating() {
        return tool == Tool.DEFORM && formulaMode == Formula.Mode.GENERATE;
    }

    public boolean distorting() {
        return tool == Tool.DEFORM && formulaMode == Formula.Mode.DISTORT;
    }

    /** The Distort settings when Distort is the mode, or null. */
    public Distort distort() {
        return distorting() ? new Distort(distortScale, distortStrength, distortSeed) : null;
    }

    public String expression() {
        return formulaMode == Formula.Mode.GENERATE ? generateExpression : deformExpression;
    }

    public double cameraSpeed() {
        return cameraSpeedSteps / 4.0;
    }

    public boolean cancelCorner() {
        if (first == null) return false;
        first = null;
        return true;
    }

    public void clearSelection() {
        replaceSelection(List.of());
    }

    public void replaceSelection(List<Cuboid> boxes) {
        selection.commit(boxes, false);
        resetPointHistory();
        cancelCorner();
        polygon.clear();
        solidCenter = null;
        clearMove();
    }

    public boolean movePending() {
        return moveOffset != null || !moveTransform.identity();
    }

    public void clearMove() {
        if (tool == Tool.MOVE) frame.center();
        moveOffset = null;
        moveTransform = BlockTransform.NONE;
    }

    public void setSolidMode(SolidMode mode) {
        if (solidMode == mode) return;
        resetPointHistory();
        solidMode = mode;
        solidCenter = null;
        polygon.clear();
    }

    public void startMeasuring() {
        measuring = true;
        editPin = null;
    }

    private Operation buildingOperation;

    public void beginRecolorArea(RecolorSession.Area mode) {
        recolor.begin(RecolorSession.Task.SPLIT, selection);
        if (!recolor.limiting()) return;
        recolor.area(mode);
        buildingOperation = operation;
        operation = Operation.REPLACE;
    }

    public boolean previewingRecolor() {
        return tool == Tool.RECOLOR || recolor.limiting();
    }

    public void tool(Tool next) {
        if (next != tool) globalMask.overrideOnce = globalMask.inspecting = false;
        if (buildingOperation != null && next.family != Tool.Family.SELECTION) {
            if (recolor.limiting()) recolor.restore(selection);
            operation = buildingOperation;
            buildingOperation = null;
        }
        if (tool != next) {
            if (next == Tool.SCULPT) {
                otherBrushSize = brushSize;
                brushSize = sculptSize;
            } else if (tool == Tool.SCULPT) {
                sculptSize = brushSize;
                brushSize = otherBrushSize;
            }
            resetPointHistory();
            inspectSelection = false;
            if (editingSection()) pauseSection();
            if (next != Tool.STACK || tool != Tool.BOX && tool != Tool.SHAPE) finishCopyReview(false);
            wand = null;
            if (tool == Tool.RECOLOR && recolor.task() == RecolorSession.Task.ISOLATE) {
                recolor.restore(selection);
                isolated = false;
            }
            cancelCorner();
            guides.hover = null;
            polygon.clear();
            solidCenter = null;
            if (editingPins()) pausePath();
            else clearVisibleShape();
            if (next == Tool.SHAPE && pausedSection != null) resumeSection();
            else if (next == Tool.SHAPE && pathMode) resumePath();
            symmetryPicking = false;
            gradientPicking = 0;
            editPin = null;
            stackPivot = null;
            if (stackEnd != null) setStackStep(stackStep());
            stackPreviewProblem = "";
            stackPreviewCount = -1;
            targetPreviewStatus = "";
            targetPreviewIncomplete = false;
            invalidRecolor = false;
            impact = null;
            previewMaterials = null;
            original = false;
            inspection = null;
            clearMove();
            frame.center();
            frame.local = false;
            handles = Handles.ALL;
        }
        tool = next;
    }

    public BlockPos focusedPin() {
        return measureFocus < 0 ? null : measurePins.get(measureFocus);
    }

    /** Adds a measure pin and focuses it, or focuses the pin already at that block. */
    public void addMeasurePin(BlockPos point) {
        if (point == null) return;
        measureFocus = measurePins.indexOf(point);
        if (measureFocus >= 0) return;
        measurePins.add(point);
        measureFocus = measurePins.size() - 1;
    }

    public void moveMeasurePin(BlockPos point) {
        if (measureFocus >= 0) measurePins.set(measureFocus, point);
    }

    /** Removes the focused pin and focuses its successor, or the new last pin. */
    public boolean removeMeasurePin() {
        if (measureFocus < 0) return false;
        measurePins.remove(measureFocus);
        measureFocus = Math.min(measureFocus, measurePins.size() - 1);
        return true;
    }

    public boolean clearMeasurePins() {
        if (measurePins.isEmpty()) return false;
        measurePins.clear();
        measureFocus = -1;
        return true;
    }

    public void setShapeType(Type type) {
        if (type == shape.type()) return;
        if (type.roof()) {
            separateShapeXZ = true;
            if (shape.type()
                .roof()) {
                int depth = type == Type.HIP ? Math.max(3, shape.depth()) : shape.depth();
                shape = new Shape(
                    type,
                    shape.fill(),
                    shape.anchor(),
                    Math.max(3, shape.width()),
                    shape.height(),
                    depth);
            } else shape = new Shape(type, Fill.HOLLOW, shape.anchor(), 9, 5, 13);
            return;
        }
        if (type.staircase()) {
            separateShapeXZ = true;
            if (shape.type()
                .staircase())
                shape = new Shape(type, Fill.SOLID, shape.anchor(), shape.width(), shape.height(), shape.depth());
            else shape = type == Type.SPIRAL ? new Shape(type, Fill.SOLID, shape.anchor(), 3, 9, 3)
                : new Shape(type, Fill.SOLID, shape.anchor(), 5, 13, 7);
            return;
        }
        if (type.wall()) {
            separateShapeXZ = true;
            if (shape.type()
                .wall()) {
                shape = new Shape(
                    type,
                    Fill.SOLID,
                    shape.anchor(),
                    shape.width(),
                    shape.height(),
                    shape.depth(),
                    shape.bays());
            } else {
                boolean windows = type == Type.WINDOW_WALL;
                shape = new Shape(type, Fill.SOLID, shape.anchor(), windows ? 13 : 10, windows ? 5 : 4, 1, 3);
            }
            return;
        }
        if (type.arched()) {
            boolean arcade = type == Type.ARCADE;
            separateShapeXZ = true;
            shape = new Shape(type, Fill.HOLLOW, shape.anchor(), arcade ? 25 : 9, 7, 1);
            return;
        }
        Fill fill = type != Type.BOX && shape.fill() == Fill.SIDE_WALLS ? Fill.HOLLOW : shape.fill();
        shape = new Shape(type, fill, shape.anchor(), shape.width(), shape.height(), shape.depth());
    }

    public boolean shapePinned() {
        return pathMode ? !pathPoints.isEmpty() : shapePin != null;
    }

    public boolean shapeReady() {
        return pathMode ? pathPoints.size() >= (path.surface() == null ? 2
            : path.surface()
                .split() + 2)
            : shapePin != null;
    }

    private void pausePath() {
        finishPinDrag(false);
        paused = new PausedPath(currentPins(), placement(), revisionAir);
        revisingShape = false;
        revisionAir = Set.of();
        restorePins(new Pins(List.of(), -1, 0, false));
    }

    private void resumePath() {
        if (paused == null) return;
        material = paused.placement.draft.material();
        revisingShape = paused.placement.revision;
        revisionAir = paused.air;
        restorePins(paused.pins);
        paused = null;
    }

    public void setPathMode(boolean path) {
        if (pathMode == path) return;
        if (editingPins()) pausePath();
        clearVisibleShape();
        pathMode = path;
        if (path) resumePath();
    }

    public void clearShape() {
        pausedSection = null;
        paused = null;
        clearVisibleShape();
    }

    /** Clearing a draft is a pin edit. Cancelling a revision still releases the submitted shape. */
    public void discardShapePreview() {
        if (!pathMode || revisingShape) {
            clearVisibleShape();
            return;
        }
        finishPinDrag(false);
        Pins previous = currentPins();
        restorePins(new Pins(List.of(), -1, 0, false));
        rememberPins(previous);
    }

    /** Unpinning or placing a shape leaves a paused path and its pin history intact. */
    public void clearVisibleShape() {
        if (tool == Tool.SHAPE) {
            frame.center();
            if (handles == Handles.RESIZE) handles = Handles.ALL;
        }
        deckPreview = null;
        roadGeometry = null;
        revisingShape = false;
        openedGroup = false;
        reopened = null;
        detached = null;
        detachBay = 0;
        pickedBuildCell = null;
        stackReturnRevision = -1;
        if (section != null) {
            section = null;
            sectionHighlight = null;
            previousMaterials.clear();
            nextMaterials.clear();
            shapeRepeat = previousRepeat;
            clipShapeToSelection = previousClip;
        }
        copiedGroup = null;
        groupGeometry = null;
        shapeConflict = null;
        repeatPreviewProblem = "";
        revisionAir = Set.of();
        shapePin = null;
        beforePinDrag = null;
        if (paused == null) {
            previousPins.clear();
            nextPins.clear();
        }
        pathPoints = List.of();
        if (path.closed()) path = path.withClosed(false);
        shapeTurn = BlockTransform.NONE;
        focusedPin = -1;
        pathLimited = false;
        mirroredShapeTooLarge = false;
    }

    ShapeDraft reopened;
    Cuboid detached;
    private int detachBay;
    BlockPos pickedBuildCell;

    public int suggestedBay() {
        int picked = bayAt(pickedBuildCell);
        return picked == 0 ? (shapeRepeat.count() + 1) / 2 : picked;
    }

    public int bayAt(BlockPos point) {
        if (point == null || pathMode || shapePin == null || !shapeRepeat.active() || shapeRepeat.fixedEnds()) return 0;
        return shapeRepeat.bayAt(firstBay(), point);
    }

    private Cuboid firstBay() {
        return section == null ? ShapeRepeat.SINGLE.bounds(shape, shapePin, shapeTurn)
            : section.bounds(shapePin, ShapeRepeat.SINGLE);
    }

    public boolean detachable() {
        return revisingShape && reopened != null
            && !shapeRepeat.fixedEnds()
            && !reopened.repeat()
                .fixedEnds()
            && detached == null
            && !pathMode
            && reopened.repeat()
                .active()
            && reopened.repeat()
                .opening() == 0;
    }

    public boolean detaching() {
        return detachBay != 0;
    }

    public int detachBay() {
        return detachBay;
    }

    public void detachBay(int bay) {
        if (bay == 0 || bay > 0 && detachProblem().isEmpty() && bay <= shapeRepeat.count()) detachBay = bay;
    }

    public String detachProblem() {
        if (!detachable()) return "Reopen a complete group";
        if (globalMask.active() || symmetry.active() || settleEdits || clipsShape() && selection.count() > 0)
            return "Turn off masks, symmetry, clipping and settling";
        if (!reopened.repeat()
            .equals(shapeRepeat)
            || !reopened.pin()
                .equals(shapePin)
            || !shapeTurn.equals(reopened.turn())
            || section != reopened.section()
            || supportsTrim() && !Objects.equals(
                shapeTrim == null ? null : shapeTrim.block(),
                reopened.trim() == null ? null
                    : reopened.trim()
                        .block())
            || section == null && (!shape.equals(reopened.shape()) || material == null
                || !material.block()
                    .equals(
                        reopened.material()
                            .block())))
            return "Apply or cancel changes before detaching";
        return "";
    }

    public Cuboid openingBounds() {
        int bay = shapeRepeat.opening();
        if (bay == 0 || pathMode || shapePin == null || detached != null || !repeatPreviewProblem.isEmpty())
            return null;
        return shapeRepeat.bayBounds(firstBay(), bay);
    }

    public Cuboid detachedBounds() {
        if (!detaching()) return detached;
        return shapeRepeat.bayBounds(firstBay(), detachBay);
    }

    public BlockVariant sectionHighlight;
    private final ArrayDeque<BuildSection> previousMaterials = new ArrayDeque<>();
    private final ArrayDeque<BuildSection> nextMaterials = new ArrayDeque<>();

    public boolean canNavigateMaterials(boolean back) {
        return editingSection() && !detaching() && !(back ? previousMaterials : nextMaterials).isEmpty();
    }

    public void navigateMaterials(boolean back) {
        if (!canNavigateMaterials(back)) return;
        (back ? nextMaterials : previousMaterials).addLast(section);
        section = (back ? previousMaterials : nextMaterials).removeLast();
    }

    private BuildSection section;
    private ShapeRepeat previousRepeat;
    private boolean previousClip;
    private String summary;

    public BuildSection section() {
        return section;
    }

    public boolean editingSection() {
        return section != null;
    }

    public String sectionSummary() {
        return summary;
    }

    public void changeSectionMaterial(BlockVariant source, BlockVariant replacement) {
        if (section != null && !detaching()) updateSection(section.withMaterial(source, replacement));
    }

    public void renameSectionRole(BlockVariant source, String name) {
        if (section != null && !detaching()) updateSection(section.withRole(source, name));
    }

    public void resetSectionMaterials() {
        if (section != null && !detaching()) updateSection(section.withMaterials(Map.of()));
    }

    private void updateSection(BuildSection changed) {
        if (changed == section) return;
        if (previousMaterials.size() == 64) previousMaterials.removeFirst();
        previousMaterials.addLast(section);
        nextMaterials.clear();
        // Restoring the saved palette must make the group eligible for detachment again.
        BuildSection saved = reopened == null ? null : reopened.section();
        section = saved != null && saved.source() == changed.source()
            && saved.roles()
                .equals(changed.roles())
            && saved.substitutions()
                .equals(changed.substitutions()) ? saved : changed;
    }

    void setSection(BuildSection value) {
        section = value;
        if (value == null) return;
        previousRepeat = shapeRepeat;
        previousClip = clipShapeToSelection;
        BlockPos size = value.source().extent;
        int count = value.counts()
            .size();
        summary = (size.x + 1) + " × "
            + (size.y + 1)
            + " × "
            + (size.z + 1)
            + " · "
            + count
            + (count == 1 ? " source material" : " source materials");
    }

    void protectSectionSource(BlockPos origin) {
        copiedGroup = new HashSet<>();
        for (BlockClipboard.Cell cell : section.source().cells) copiedGroup.add(origin.add(cell.offset));
        groupGeometry = null;
    }

    public Cuboid shapeBounds(BlockPos pin) {
        if (!editingSection()) return shapeRepeat.bounds(shape, pin, shapeTurn);
        Cuboid bounds = section.bounds(pin, shapeRepeat);
        // Keep the move handle accessible even when a proposed span overflows.
        return bounds == null ? new Cuboid(pin, pin) : bounds;
    }

    public Map<BlockPos, BlockVariant> sectionCells(BlockPos pin, int height) {
        return groupCells(pin, height) == null ? null : groupGeometry.variants;
    }

    public boolean groupingShape() {
        return !pathMode && (editingSection() || shapeRepeat.active() || openedGroup);
    }

    /** A copy gets a new identity and may use gaps or openings, but never the original's occupied cells. */
    void useShapeCopy(int height) {
        revisingShape = false;
        revisionAir = Set.of();
        if (openedGroup) {
            detached = null;
            reopened = null;
            copiedGroup = new HashSet<>(groupCells(shapePin, height));
            groupGeometry = null;
        }
    }

    private record GroupGeometry(Shape shape, ShapeRepeat repeat, BlockTransform turn, BlockPos pin, int height,
        BuildSection source, Map<BlockPos, BlockVariant> variants, List<BlockPos> cells) {}

    /** Share one expansion between the surface, textured models, overlap check and final request. */
    private List<BlockPos> groupCells(BlockPos pin, int height) {
        GroupGeometry cached = groupGeometry;
        if (cached != null && cached.height == height
            && cached.source == section
            && cached.pin.equals(pin)
            && cached.shape.equals(shape)
            && cached.repeat.equals(shapeRepeat)
            && cached.turn.equals(shapeTurn)) return cached.cells;
        int limit = BuildRequest.PlaceShape.MAX_REVISION_CELLS;
        Map<BlockPos, BlockVariant> variants = editingSection() ? section.cells(pin, shapeRepeat, height, limit) : null;
        List<BlockPos> cells = editingSection() ? variants == null ? null : new ArrayList<>(variants.keySet())
            : shapeRepeat.blocks(shape, pin, shapeTurn, height, BuildRequest.PlaceShape.MAX_REVISION_CELLS);
        if (copiedGroup != null && cells != null && !Collections.disjoint(copiedGroup, cells)) cells = null;
        if (detached != null && cells != null
            && cells.stream()
                .anyMatch(pos -> detached.contains(pos.x, pos.y, pos.z)))
            cells = null;
        groupGeometry = new GroupGeometry(
            shape,
            shapeRepeat,
            shapeTurn,
            pin,
            height,
            section,
            variants,
            cells == null ? null : Collections.unmodifiableList(cells));
        return groupGeometry.cells;
    }

    /** A revision can shrink back to one section but must still be a complete, editable placement. */
    public String repeatProblem(BlockPos pin, int height) {
        if (!groupingShape()) return "";
        if (symmetry.active()) return "Turn off symmetry to repeat";
        if (clipsShape() && selection.count() > 0) return "Turn off Clip to selection to repeat";
        if (globalMask.active()) return "Turn off the mask to repeat";
        if (settleEdits) return "Turn off settling to repeat";
        if (detaching() && !detachProblem().isEmpty()) return detachProblem();
        if (editingSection()) {
            if (!shapeTurn.identity()) return "Custom sections cannot rotate";
            if (!section.validEnds(shapeRepeat)) return "Leave at least one block in the repeating middle";
            if (section.total(shapeRepeat, null) > BuildRequest.PlaceShape.MAX_REVISION_CELLS)
                return "Reduce group to 131,072 blocks";
            if (pin != null && groupCells(pin, height) == null)
                return groupGeometry.variants == null ? "Group outside world · Move or shorten"
                    : detached != null ? "Keep the detached bay clear" : "Move the copy clear of the original";
            return "";
        }
        if (pin != null && !shapeRepeat.fits(shape, pin, shapeTurn, height))
            return "Group outside world · Move or shorten";
        if (!shape.equals(countedShape)) {
            countedShape = shape;
            sectionBlocks = shape.blockCount();
        }
        if (sectionBlocks > BuildRequest.PlaceShape.MAX_REVISION_CELLS / shapeRepeat.occupied())
            return "Reduce group to 131,072 blocks";
        if (detached != null && pin != null && groupCells(pin, height) == null) return "Keep the detached bay clear";
        if (copiedGroup != null && pin != null && groupCells(pin, height) == null)
            return "Move the copy clear of the original";
        return "";
    }

    /** Returns the exact placement cells, or null when the whole preview cannot be placed. */
    public List<BlockPos> shapeBlocks(BlockPos pin, int worldHeight) {
        if (pathMode) {
            Map<BlockPos, BlockVariant> cells = pathCells(worldHeight);
            return cells == null ? null : new ArrayList<>(cells.keySet());
        }
        if (groupingShape()) {
            if (!repeatProblem(pin, worldHeight).isEmpty()) return null;
            return groupCells(pin, worldHeight);
        }
        Selection limit = shapeLimit();
        if (shapeTurn.identity() && !symmetry.active()) return shape.blocks(pin, limit, worldHeight);
        List<BlockPos> blocks = shape.blocks(pin);
        if (!shapeTurn.identity()) {
            Cuboid bounds = shape.bounds(pin);
            blocks.replaceAll(cell -> shapeTurn.apply(cell, bounds));
        }
        return symmetry.blocks(blocks, limit, worldHeight, Shape.MAX_BLOCKS);
    }

    public boolean clipsShape() {
        return pathMode ? clipPathToSelection : clipShapeToSelection;
    }

    public void toggleShapeClipping() {
        if (pathMode) clipPathToSelection = !clipPathToSelection;
        else clipShapeToSelection = !clipShapeToSelection;
    }

    public Selection shapeLimit() {
        return clipsShape() ? selection : unrestrictedShape;
    }

    /** Turns every pin around the focused pin. A turn that would put a pin outside the build height is ignored. */
    public void turnPath(List<PathPin> original, int focus, BlockTransform turn, int height) {
        BlockPos pivot = original.get(focus).pos;
        Cuboid center = new Cuboid(pivot, pivot);
        List<PathPin> turned = new ArrayList<>(original.size());
        for (PathPin pin : original) {
            BlockPos pos = turn.apply(pin.pos, center);
            if (pos.y < 0 || pos.y >= height) return;
            turned.add(pin.movedTo(pos));
        }
        if (!turned.equals(pathPoints)) changePins(turned);
    }

    private PathSurface lastSurface = new PathSurface(2, 1);

    public PathStyle pathStyle() {
        if (path.surface() != null) return PathStyle.SURFACE;
        if (copyStyle != null) return copyStyle;
        return deck != null ? PathStyle.ROAD : path.stepped() ? PathStyle.STAIRS : PathStyle.PATH;
    }

    /** Switch the footprint without disturbing the curve, pin overrides or the last road width and curbs. */
    public void setPathStyle(PathStyle style) {
        setPathMode(true);
        if (deck != null) lastDeck = deck;
        copyStyle = style == PathStyle.PROFILE || style == PathStyle.ARRAY ? style : null;
        deck = style == PathStyle.ROAD ? lastDeck : null;
        if (path.surface() != null) lastSurface = path.surface();
        path = path.withStepped(style == PathStyle.STAIRS)
            .withSurface(style == PathStyle.SURFACE ? lastSurface : null);
    }

    public List<BlockPath.Pin> pathGeometry() {
        boolean stairs = pathStyle() == PathStyle.STAIRS;
        List<BlockPath.Pin> pins = new ArrayList<>(pathPoints.size());
        for (PathPin pin : pathPoints) pins.add(pin.geometry(stairs));
        return pins;
    }

    /**
     * The path's placement cells with the block each one gets, or null when their mirrored total exceeds the edit
     * limit. A cell's block is null when neither its pin nor the path has a material.
     */
    public Map<BlockPos, BlockVariant> pathCells(int worldHeight) {
        if (deck == null && path.surface() == null && shapeLimit().count() == 0 || needsPathPreview()) {
            roadGeometry = null;
            return buildPathCells(worldHeight);
        }
        long revision = clipsShape() ? selection.revision() : -1;
        RoadGeometry cached = roadGeometry;
        if (cached != null && cached.pins == pathPoints
            && cached.path.equals(path)
            && Objects.equals(cached.deck, deck)
            && cached.material == material
            && cached.edge == deckEdge
            && cached.selectionRevision == revision
            && cached.symmetry.equals(symmetry)
            && cached.worldHeight == worldHeight) return cached.cells;
        Map<BlockPos, BlockVariant> cells = buildPathCells(worldHeight);
        roadGeometry = new RoadGeometry(
            pathPoints,
            path,
            deck,
            material,
            deckEdge,
            revision,
            symmetry,
            worldHeight,
            cells == null ? null : Collections.unmodifiableMap(cells));
        return roadGeometry.cells;
    }

    private Map<BlockPos, BlockVariant> buildPathCells(int worldHeight) {
        boolean stairs = stepping();
        BlockPath settings = path.withStepped(stairs);
        if (pathStyle() == PathStyle.STAIRS) settings = settings.withHollow(false);
        List<BlockPath.Pin> pins = pathGeometry();
        if (copyPath()) {
            var line = settings.centerline(pins);
            var copies = copyStyle == PathStyle.ARRAY ? PathCopies.array(line, pathSource, arraySpacing, followPath)
                : PathCopies.profile(line, pathSource);
            return copies == null ? null : symmetry.cells(copies, shapeLimit(), worldHeight, PathCopies.MAX_CELLS);
        }
        boolean mirrored = symmetry.active();
        Map<BlockPos, BlockVariant> blocks = new LinkedHashMap<>();
        Selection limit = mirrored ? null : shapeLimit();
        Map<BlockPos, BlockPath.Cell> geometry;
        if (settings.surface() != null) {
            var mesh = settings.surfaceMesh(pins, limit, worldHeight);
            surfaceGap = mesh == null || mesh.gapPin() < 0 ? null : new SurfaceGap(pathPoints, path, mesh.gapPin());
            geometry = mesh == null ? null : mesh.cells();
        } else geometry = settings.cells(pins, limit, worldHeight, deck);
        if (geometry == null) return null;
        geometry.forEach((cell, placed) -> {
            Material material = placed.edge() && deckEdge != null ? deckEdge : pinMaterial(placed.pin());
            BlockVariant full = material == null ? null : material.block();
            StepBlocks family = !stairs || full == null ? null : StepBlocks.of(full);
            blocks.put(cell, family == null ? full : family.step(placed, full));
        });
        return mirrored ? symmetry.cells(blocks, shapeLimit(), worldHeight, Shape.MAX_BLOCKS) : blocks;
    }

    /** Whether the placed path turns its climbs into stairs and slabs. */
    public boolean stepping() {
        return deck == null && path.stepped() && stepProblem().isEmpty();
    }

    /** Why stairs and slabs cannot step this path, or an empty string. */
    public String stepProblem() {
        if (symmetry.active()) return "Turn off symmetry to step a path";
        List<Material> used = new ArrayList<>();
        used.add(material);
        for (PathPin pin : pathPoints) if (pin.material != null) used.add(pin.material);
        for (Material block : used) {
            if (block == null) return "Choose a material first";
            if (StepBlocks.of(block.block()) == null) return block.name + " has no vanilla stairs and slab";
        }
        return "";
    }

    public Material pinMaterial(int index) {
        Material own = index >= 0 && index < pathPoints.size() ? pathPoints.get(index).material : null;
        return own != null ? own : material;
    }

    public PathPin focusedPathPin() {
        return focusedPin >= 0 && focusedPin < pathPoints.size() ? pathPoints.get(focusedPin) : null;
    }

    public void focusPathPin(int index) {
        focusedPin = index;
        pathLimited = false;
    }

    /** Moves the focused pin unless the path would outgrow its length budget. */
    public boolean moveFocusedPin(BlockPos to) {
        PathPin pin = focusedPathPin();
        if (pin == null || to == null || pin.pos.equals(to)) return false;
        if (path.surface() == null && existingPathPin(focusedPin, to) >= 0) return false;
        List<BlockPos> positions = new ArrayList<>();
        for (PathPin each : pathPoints) positions.add(each == pin ? to : each.pos);
        if (!path.accepts(positions)) return false;
        replaceFocused(pin.movedTo(to));
        return true;
    }

    public void setFocusedPinRadius(int radius) {
        PathPin pin = focusedPathPin();
        if (pin != null) replaceFocused(new PathPin(pin.pos, radius, pin.material, pin.incoming, pin.outgoing));
    }

    public void setFocusedPinMaterial(Material material) {
        PathPin pin = focusedPathPin();
        if (pin != null) replaceFocused(new PathPin(pin.pos, pin.radius, material, pin.incoming, pin.outgoing));
    }

    public void setFocusedPinStrength(boolean incoming, int value) {
        PathPin pin = focusedPathPin();
        if (pin == null || value == (incoming ? pin.incoming : pin.outgoing)) return;
        replaceFocused(
            new PathPin(
                pin.pos,
                pin.radius,
                pin.material,
                incoming ? value : pin.incoming,
                incoming ? pin.outgoing : value));
    }

    public boolean removeFocusedPin() {
        if (focusedPathPin() == null) return false;
        List<PathPin> next = new ArrayList<>(pathPoints);
        next.remove(focusedPin);
        if (next.isEmpty() && revisingShape) {
            clearShape();
            return true;
        }
        changePins(next);
        if (path.surface() != null && focusedPin < path.surface()
            .split()
            && path.surface()
                .split() > 2)
            resizeProfile(
                path.surface()
                    .split() - 1);
        focusedPin = Math.min(focusedPin, pathPoints.size() - 1);
        pathLimited = false;
        return true;
    }

    private void replaceFocused(PathPin pin) {
        List<PathPin> next = new ArrayList<>(pathPoints);
        next.set(focusedPin, pin);
        changePins(next);
    }

    public void centerSymmetry(Cuboid region) {
        symmetry = symmetry.centered(region);
        symmetryPicking = false;
        mirroredShapeTooLarge = false;
        mirroredStrokeTooLarge = false;
    }

    /** Profiles can meet at a block while retaining independent handles and materials. */
    public int existingPathPin(int index, BlockPos point) {
        PathSurface surface = path.surface();
        for (int i = 0; i < pathPoints.size(); i++) {
            if (surface != null && (index < surface.split()) != (i < surface.split())) continue;
            if (pathPoints.get(i).pos.equals(point)) return i;
        }
        return -1;
    }

    /** Targeting the start closes an outline. Picking a pin with the gizmo only changes focus. */
    public void addPathPoint(BlockPos point) {
        if (point == null) return;
        if (path.surface() == null && !path.closed() && pathPoints.size() >= 3 && point.equals(pathPoints.get(0).pos)) {
            BlockPath loop = path.withClosed(true);
            Pins previous = currentPins();
            focusPathPin(0);
            pathLimited = !loop.accepts(
                pathPoints.stream()
                    .map(PathPin::pos)
                    .toList());
            if (pathLimited) return;
            // Placement acknowledgements identify the submitted draft by its pin list.
            pathPoints = List.copyOf(new ArrayList<>(pathPoints));
            path = loop;
            if (beforePinDrag == null) rememberPins(previous);
            return;
        }
        insertPathPin(pathPoints.size(), new PathPin(point));
    }

    /** Split the indicated span, retaining its local material and blended radius. */
    public boolean splitPath(int index, BlockPos point, double fraction) {
        if (index <= 0 || index > pathPoints.size() || index == pathPoints.size() && !path.closed() || point == null)
            return false;
        if (path.surface() != null && (index == path.surface()
            .split()
            || index < path.surface()
                .split()
                && path.surface()
                    .split() == BlockPath.MAX_POINTS - 2))
            return false;
        PathPin start = pathPoints.get(index - 1);
        PathPin end = pathPoints.get(index % pathPoints.size());
        int from = start.radius < 0 ? path.radius() : start.radius;
        int to = end.radius < 0 ? path.radius() : end.radius;
        int radius = start.radius == end.radius ? start.radius : (int) Math.round(from + fraction * (to - from));
        Material local = fraction < 0.5 ? start.material : end.material;
        return insertPathPin(
            index,
            new PathPin(point, radius, local, BlockPath.DEFAULT_STRENGTH, BlockPath.DEFAULT_STRENGTH));
    }

    private boolean insertPathPin(int index, PathPin pin) {
        int existing = existingPathPin(index, pin.pos);
        if (existing >= 0) {
            focusPathPin(existing);
            return false;
        }
        List<BlockPos> positions = new ArrayList<>();
        for (PathPin each : pathPoints) positions.add(each.pos);
        positions.add(index, pin.pos);
        pathLimited = !path.accepts(positions);
        if (pathLimited) return false;
        List<PathPin> next = new ArrayList<>(pathPoints);
        next.add(index, pin);
        boolean first = path.surface() != null && index < pathPoints.size()
            && index < path.surface()
                .split();
        changePins(next);
        if (first) resizeProfile(
            path.surface()
                .split() + 1);
        focusedPin = index;
        return true;
    }

    public boolean removeDrawingPoints(boolean all) {
        if (!polygon.isEmpty()) {
            if (all) {
                resetPointHistory();
                polygon.clear();
            } else navigatePoints(true);
            return true;
        }
        if (!editingPins() || pathPoints.isEmpty()) return false;
        if (all) {
            changePins(List.of());
            focusedPin = -1;
            pathLimited = false;
        } else removePathPoint();
        return true;
    }

    public void removePathPoint() {
        if (pathPoints.isEmpty()) return;
        changePins(pathPoints.subList(0, pathPoints.size() - 1));
        focusedPin = Math.min(focusedPin, pathPoints.size() - 1);
        pathLimited = false;
    }

    /** Accepts a picked corner and returns true when the second point commits a box. */
    public boolean selectCorner(BlockPos point) {
        if (tool != Tool.BOX || point == null) return false;
        if (first == null) {
            first = point;
            return false;
        }
        commitSelection(Collections.singletonList(new Cuboid(first, point)));
        cancelCorner();
        return true;
    }

    public enum StackMode {

        LINE("Line"),
        ROTATE("Rotated copies"),
        REVOLVE("Revolve");

        public final String title;

        StackMode(String title) {
            this.title = title;
        }
    }

    /** Whether Stack turns around a pinned axis instead of repeating by a step. */
    public boolean stackAround() {
        return stackMode != StackMode.LINE;
    }

    public StackAround stackAroundRequest(BlockPos pivot) {
        return new StackAround(
            selection.disjointSnapshot(),
            pivot,
            stackMode == StackMode.REVOLVE,
            stackCopies,
            stackRise,
            revolveDegrees,
            stackSkipAir,
            blockEntities,
            stackAxis);
    }

    /** Preserve the final copy's minimum corner when the copy count changes. */
    public void distributeTo(BlockPos point) {
        if (selection.count() == 0 || point == null) return;
        stackStart = Cuboid.span(selection.outlines()).min;
        stackEnd = point;
        stackEndRevision = selection.revision();
        stackStep = stackStep();
    }

    public BlockPos distributionEnd() {
        return stackEndRevision == selection.revision() && !stackAround() ? stackEnd : null;
    }

    public void setStackStep(BlockPos step) {
        stackStart = stackEnd = null;
        stackStep = step;
    }

    public void setStackCopies(int count) {
        stackCopies = count;
        if (distributionEnd() != null) stackStep = stackStep();
    }

    public BlockPos stackRun() {
        BlockPos end = distributionEnd();
        return end == null ? null : end.add(stackStart.times(-1));
    }

    /** A drag overrides the destination and releases it on mouse-up. */
    public List<BlockPos> stackOffsets(BlockPos step) {
        BlockPos run = stackRun();
        return run != null && step.equals(stackStep()) ? Stack.distribute(run, stackCopies, stackBothSides)
            : Stack.offsets(step, stackCopies, stackBothSides);
    }

    /** The step to the first copy. */
    public BlockPos stackStep() {
        BlockPos run = stackRun();
        if (run != null) return Stack.first(run, stackCopies);
        if (stackStep != null) return stackStep;
        return selection.count() == 0 ? new BlockPos(1, 0, 0)
            : Stack.adjacent(Cuboid.span(selection.outlines()), 0, false);
    }

    /** Grows the active box of the box tool to include the point. Returns false when there is no box to grow. */
    public boolean extendSelection(BlockPos point) {
        Cuboid active = selection.activeBox();
        if (tool != Tool.BOX || first != null || active == null || point == null) return false;
        selection.resizeActive(Cuboid.span(List.of(active, new Cuboid(point, point))));
        return true;
    }

    /** Adds a polygon point. Picking the first point again closes and commits the polygon. */
    public void addPolygonPoint(BlockPos point, int worldHeight) {
        if (point == null) return;
        if (polygon.size() >= 3 && point.equals(polygon.get(0))) commitPolygon(worldHeight);
        else addPoint(point, SelectionShapes.MAX_POLYGON_POINTS);
    }

    private void addPoint(BlockPos point, int limit) {
        if (polygon.size() >= limit || polygon.contains(point)) return;
        resetPointHistory();
        polygon.add(point);
    }

    public List<Cuboid> polygonBoxes(int worldHeight) {
        if (polygonPreviewMode != polygonMode || polygonPreviewHeight != worldHeight
            || !polygonPreviewPins.equals(polygon)) {
            polygonPreviewMode = polygonMode;
            polygonPreviewHeight = worldHeight;
            polygonPreviewPins = List.copyOf(polygon);
            List<Cuboid> boxes = SelectionShapes.polygonSurface(polygon, worldHeight, polygonMode);
            polygonTooLarge = boxes == null;
            polygonInvalid = boxes != null && boxes.isEmpty() && polygon.size() >= 3;
            polygonPreviewBoxes = boxes == null ? List.of() : boxes;
        }
        return polygonPreviewBoxes;
    }

    public boolean needsSelection() {
        return selection.count() == 0 && (operation == Operation.INTERSECT || operation == Operation.SUBTRACT);
    }

    public boolean commitPolygon(int worldHeight) {
        if (needsSelection()) return false;
        List<Cuboid> boxes = polygonBoxes(worldHeight);
        if (boxes.isEmpty()) return false;
        commitPoints(boxes);
        return true;
    }

    /** Takes a picked block as a center, radius, hull point, or chunk, depending on the shape mode. */
    public void pickSolid(BlockPos point, int worldHeight) {
        if (point == null) return;
        switch (solidMode) {
            case CHUNK -> commitSelection(SelectionShapes.chunks(point, chunkRadius, worldHeight));
            case CONVEX -> addPoint(point, SelectionShapes.MAX_HULL_POINTS);
            default -> {
                if (solidCenter == null) {
                    solidCenter = point;
                    return;
                }
                int dx = Math.abs(point.x - solidCenter.x);
                int dy = Math.abs(point.y - solidCenter.y);
                int dz = Math.abs(point.z - solidCenter.z);
                int max = SelectionShapes.MAX_RADIUS;
                if (solidMode == SolidMode.SPHERE)
                    solidX = Math.min(max, (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)));
                else {
                    solidX = Math.min(max, dx);
                    solidZ = Math.min(max, dz);
                    if (solidMode == SolidMode.ELLIPSOID) solidY = Math.min(max, dy);
                }
            }
        }
    }

    /**
     * The boxes the Shape Select tool would select now, empty while it lacks a center, points, or a chunk. Cached
     * until a picked block or a setting changes.
     */
    public List<Cuboid> solidBoxes(int worldHeight) {
        BlockPos hover = solidMode == SolidMode.CHUNK && target != null ? target.position : null;
        SolidKey key = new SolidKey(
            solidMode,
            solidCenter,
            hover,
            solidX,
            solidY,
            solidZ,
            solidHeight,
            chunkRadius,
            List.copyOf(polygon),
            worldHeight);
        if (key.equals(solidKey)) return solidBoxes;
        solidKey = key;
        solidTooLarge = false;
        List<Cuboid> boxes = List.of();
        switch (solidMode) {
            case CHUNK -> {
                if (hover != null) boxes = SelectionShapes.chunks(hover, chunkRadius, worldHeight);
            }
            case CONVEX -> {
                if (polygon.size() >= 4 && SelectionShapes.hullSpansVolume(polygon)) {
                    boxes = SelectionShapes.convex(polygon, worldHeight);
                    solidTooLarge = boxes == null;
                }
            }
            default -> {
                if (solidCenter != null) {
                    boolean sphere = solidMode == SolidMode.SPHERE;
                    boolean cylinder = solidMode == SolidMode.CYLINDER;
                    boxes = SelectionShapes.solid(
                        cylinder,
                        solidCenter,
                        solidX,
                        sphere ? solidX : solidY,
                        sphere ? solidX : solidZ,
                        solidHeight,
                        worldHeight);
                    solidTooLarge = boxes == null;
                }
            }
        }
        return solidBoxes = boxes == null ? List.of() : boxes;
    }

    /** Whether the pending sphere, cylinder, or hull holds more than SelectionShapes.MAX_SOLID blocks. */
    public boolean solidTooLarge(int worldHeight) {
        solidBoxes(worldHeight);
        return solidTooLarge;
    }

    public boolean commitSolid(int worldHeight) {
        if (solidMode == SolidMode.CHUNK || needsSelection()) return false;
        List<Cuboid> boxes = solidBoxes(worldHeight);
        if (boxes.isEmpty()) return false;
        if (solidMode == SolidMode.CONVEX) commitPoints(boxes);
        else commitSelection(boxes);
        solidCenter = null;
        return true;
    }

    /** Rendering and Recolor use the proposed area. History and edits always use the committed selection. */
    public Selection visibleSelection() {
        return wand != null && wand.preview() != null ? wand.preview() : selection;
    }

    public void finishWand() {
        wand.refresh(selection);
        selection.copyFrom(wand.preview());
        wandRevision = selection.revision();
        wandMatches = wand.matches();
        wandLimited = wandMatches >= wandLimit;
        wand = null;
    }

    /** The last wand search, independent of how its matches were combined with the selection. */
    public int wandMatches() {
        return wandRevision == selection.revision() ? wandMatches : -1;
    }

    public boolean wandLimited() {
        return wandRevision == selection.revision() && wandLimited;
    }

    /** Replaces, adds to, subtracts from, or intersects the selection, as the Select tools' operation says. */
    public void commitSelection(List<Cuboid> boxes) {
        operation.apply(selection, boxes);
    }

    /** Expected pinned footprint plus horizontal service space, if the whole plan fits. */
    public Cuboid machinePlan() {
        if (measuring || inspection == null || !inspection.target().position.equals(editPin)) return null;
        Cuboid box = inspection.machineBounds();
        if (box == null) return null;
        if (serviceClearance > 0) {
            BlockPos margin = new BlockPos(serviceClearance, 0, serviceClearance);
            box = new Cuboid(box.min.add(margin.times(-1)), box.max.add(margin));
        }
        return Stack.inWorld(box, inspection.worldHeight()) ? box : null;
    }

    public Cuboid pending() {
        if (first == null) return null;
        if (guides.plane != null || guides.hover != null)
            return guides.hover == null ? null : new Cuboid(first, guides.hover.pin());
        return target == null ? null : new Cuboid(first, target.position);
    }

    public record ScatterSource(String name, BlockClipboard clipboard) {}
}
