package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.ConstructionGuides.Aim;
import com.worive.forma.client.editor.ConstructionGuides.Face;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Stroke;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.PasteHistory;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.WandGesture;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Flood;
import com.worive.forma.common.api.BuildRequest.PaintStroke;
import com.worive.forma.common.api.BuildRequest.Sculpt;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Brush.FaceBlock;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Measure;

/** Handles tool actions in the world panel after the screen routes input there. */
public final class ViewportTools {

    private final EditorState state;
    private final WorldViewport scene;
    private final BuildActions builds;
    public final ViewportTransform transform;
    private Collection<FaceBlock> previewFaces;
    private PaintStroke previewStroke;
    private final Map<BlockPos, FaceBlock> stroke = new LinkedHashMap<>();
    private final List<BlockPos> dabs = new ArrayList<>();
    private int paintButton = -1;
    private int wandX, wandY;
    private BlockPos lastPaintPoint;
    private int paintX;
    private int paintY;
    private boolean placing;
    private String groundProblem = "";
    private Cuboid invalidStamp;
    private long placementRevision;

    public ViewportTools(Minecraft game, EditorState state, WorldViewport scene, BuildActions builds) {
        this.state = state;
        this.scene = scene;
        this.builds = builds;
        this.transform = new ViewportTransform(game, state, scene, this::placing, builds);
    }

    private static Face face(MovingObjectPosition hit) {
        return Face.between(WorldViewport.blockPosition(hit), WorldViewport.adjacentPosition(hit));
    }

    private boolean guided() {
        if (state.guides.pickingPlane || !state.guides.snap && state.guides.plane == null) return false;
        if (placing) return true;
        if (state.symmetryPicking || pickingGradient()) return false;
        return switch (state.tool) {
            case SHAPE, BOX, POLYGON, STACK -> true;
            case INSPECT -> state.measuring;
            case MOVE -> state.selection.count() > 0;
            default -> false;
        };
    }

    /** Bounds relative to the pin after turning. Paste, Move and Stack use a minimum-corner pin. */
    private Cuboid relativeBounds() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Cuboid box;
        if (placing && builds.clipboard() != null) {
            Cuboid span = builds.clipboard()
                .span(zero);
            box = state.pasteTransform.apply(span, span);
        } else if (state.tool == Tool.SHAPE && !state.pathMode) {
            return state.shapeBounds(zero);
        } else if (state.tool == Tool.MOVE
            || state.tool == Tool.STACK && !state.stackAround() && state.selection.count() > 0) {
                box = Cuboid.span(state.selection.outlines());
                if (state.tool == Tool.MOVE) box = state.moveTransform.apply(box, box);
            } else return null;
        return box.translated(box.min.times(-1));
    }

    private boolean placesOutside() {
        return placing || state.tool == Tool.SHAPE
            || state.tool == Tool.MOVE
            || state.tool == Tool.STACK && !state.stackAround();
    }

    private Aim aim(MovingObjectPosition hit, int x, int y) {
        Face plane = state.guides.plane;
        if (plane != null) return align(plane, scene.onPlane(plane, x, y));
        return align(
            face(hit),
            placesOutside() ? WorldViewport.adjacentPosition(hit) : WorldViewport.blockPosition(hit));
    }

    private Aim align(Face surface, BlockPos point) {
        if (point == null) return null;
        Cuboid bounds = state.guides.snap ? relativeBounds() : null;
        if (surface != null && state.guides.snap && state.guides.plane == null && placesOutside())
            return scene.magneticAim(surface, point, bounds);
        return state.guides.align(surface, point, bounds, state.selection.activeBox());
    }

    private BlockPos constructionPoint(int x, int y) {
        if (!guided()) return placesOutside() ? scene.pickPlacement(x, y) : scene.pick(x, y);
        Aim result = aim(scene.traceBlock(x, y), x, y);
        return result == null ? null : result.pin();
    }

    public void target(int x, int y) {
        if (state.guides.pickingPlane) {
            Face picked = face(scene.traceBlock(x, y));
            if (picked != null) {
                state.guides.plane = picked;
                state.guides.pickingPlane = false;
            }
            return;
        }
        if (state.symmetryPicking && state.tool.supportsSymmetry() && !placing) {
            BlockPos point = scene.pick(x, y);
            if (point != null) state.centerSymmetry(new Cuboid(point, point));
        } else if (pickingGradient()) {
            BlockPos point = scene.pick(x, y);
            if (point == null) return;
            if (state.gradientPicking == 1) state.gradientFrom = point;
            else state.gradientTo = point;
            state.gradientPicking = 0;
        } else if (!placing && state.tool == Tool.RECOLOR) {
            state.recolor.pick(scene.pick(x, y));
        } else if (!placing && state.tool == Tool.SHAPE
            && (state.detaching() || state.revisingShape && state.openingBounds() != null)) {
                int bay = state.bayAt(scene.pick(x, y));
                if (bay == 0) return;
                if (state.detaching()) state.detachBay(bay);
                else state.shapeRepeat = state.shapeRepeat.withOpening(bay);
            } else if (placing || state.tool == Tool.SHAPE) {
                BlockPos point = constructionPoint(x, y);
                if (point != null) {
                    if (placing) {
                        targetPaste(point, scene.terrain());
                    } else if (state.pathMode) state.addPathPoint(point);
                    else if (!state.detaching()) state.shapePin = point;
                }
            } else if (state.tool == Tool.INSPECT && state.measuring) {
                state.addMeasurePin(constructionPoint(x, y));
                transform.resetPivot();
            } else if (state.tool == Tool.MOVE && guided()) {
                transform.moveTo(constructionPoint(x, y));
            } else if (state.tool == Tool.STACK && !state.stackAround()) {
                state.distributeTo(constructionPoint(x, y));
            } else if (state.tool == Tool.STACK) {
                BlockPos point = constructionPoint(x, y);
                if (point != null) {
                    state.stackPivot = point;
                    transform.resetPivot();
                }
            } else if (state.tool == Tool.INSPECT || state.tool == Tool.ERASE && state.eraseMode != Erase.Mode.REGION
                || state.tool == Tool.CLEANUP && state.cleanupRadiusMode
                || state.tool == Tool.BIOME && !state.regenerate
                    && state.biomeTarget == EditorState.BiomeTarget.COLUMN) {
                        BlockPos point = scene.pick(x, y);
                        if (point != null) state.editPin = point;
                    } else
                if (state.tool == Tool.FLOOD || state.tool == Tool.SURFACE) {
                    // Picking passes through liquid, so the liquid tool pins the cell in front of the clicked face.
                    BlockPos point = state.tool == Tool.FLOOD && state.floodMode == Flood.Mode.MATCHING
                        ? scene.pick(x, y)
                        : scene.pickPlacement(x, y);
                    if (point != null) state.editPin = point;
                } else if (state.tool == Tool.BOX && state.selectCorner(constructionPoint(x, y))) {
                    transform.resetPivot();
                } else if (state.tool == Tool.POLYGON) {
                    state.addPolygonPoint(constructionPoint(x, y), builds.worldHeight());
                } else if (state.tool == Tool.SHAPE_SELECT) {
                    state.pickSolid(scene.pick(x, y), builds.worldHeight());
                }
    }

    public boolean wandReady() {
        return state.tool == Tool.WAND && !placing && !state.guides.pickingPlane && !pickingGradient();
    }

    public void beginWand(int x, int y) {
        BlockPos seed = scene.pick(x, y);
        if (seed == null) return;
        wandX = x;
        wandY = y;
        state.wand = new WandGesture(state, seed, scene::connectedMatches);
    }

    /** Sample between events in framebuffer pixels, including a fast release. Never bridge a panel. */
    public void sweepWand(int x, int y, boolean overWorld) {
        if (!overWorld) {
            wandX = -1;
            return;
        }
        if (wandX < 0) state.wand.sample(scene.pick(x, y));
        else {
            int dx = x - wandX, dy = y - wandY;
            int steps = Math.max(Math.abs(dx), Math.abs(dy));
            for (int i = 1; i <= steps; i++) {
                state.wand.sample(
                    scene.pick(wandX + Math.round((float) dx * i / steps), wandY + Math.round((float) dy * i / steps)));
            }
        }
        wandX = x;
        wandY = y;
    }

    /** Grows the selected box to the clicked block. Returns false when the box tool has no box to grow. */
    public boolean extend(int x, int y) {
        if (placing || state.tool != Tool.BOX || !state.extendSelection(constructionPoint(x, y))) return false;
        transform.resetPivot();
        return true;
    }

    /** Starts a stroke for the paint and terrain brushes. Returns false when the active tool has no stroke. */
    public boolean beginPaint(int button, int x, int y) {
        if (state.guides.pickingPlane || state.symmetryPicking
            || pickingGradient()
            || !builds.canPaint() && !builds.canSculpt()) return false;
        paintButton = button;
        state.stroke = Stroke.AIMING;
        paintX = x;
        paintY = y;
        samplePaint(scene.pick(x, y));
        return true;
    }

    public boolean painting() {
        return paintButton >= 0;
    }

    public void paintMouse(int button, boolean pressed, boolean overWorld, int x, int y) {
        if (!overWorld) {
            paintX = -1;
        } else if (button < 0 || button == paintButton && !pressed) {
            sweepPaint(x, y);
        }
        if (button == paintButton && !pressed) {
            if (state.tool == Tool.PAINT) builds.paint(stroke.keySet());
            else builds.sculpt(dabs);
            cancelPaint();
        }
    }

    private void sweepPaint(int x, int y) {
        if (paintX < 0) {
            samplePaint(scene.pick(x, y));
        } else {
            int dx = x - paintX;
            int dy = y - paintY;
            int steps = Math.max(Math.abs(dx), Math.abs(dy));
            for (int step = 1; step <= steps && stroke.size() < PaintStroke.MAX_BLOCKS; step++) {
                int sampleX = paintX + Math.round((float) dx * step / steps);
                int sampleY = paintY + Math.round((float) dy * step / steps);
                samplePaint(scene.pick(sampleX, sampleY));
            }
        }
        paintX = x;
        paintY = y;
    }

    private void samplePaint(BlockPos point) {
        if (point == null || stroke.size() == PaintStroke.MAX_BLOCKS) return;
        if (point.equals(lastPaintPoint)) {
            if (state.stroke == Stroke.REACH_LIMIT) state.stroke = Stroke.ACTIVE;
            return;
        }
        boolean painting = state.tool == Tool.PAINT;
        if (!painting) {
            if (dabs.size() == Sculpt.MAX_DABS) return;
            if (!dabs.isEmpty() && !Sculpt.reaches(dabs.get(0), point)) {
                state.stroke = Stroke.REACH_LIMIT;
                return;
            }
            dabs.add(point);
            state.stroke = dabs.size() == Sculpt.MAX_DABS ? Stroke.DAB_LIMIT : Stroke.ACTIVE;
            if (state.tool == Tool.DEFORM || state.heightBrush()) {
                lastPaintPoint = point;
                return;
            }
        }
        List<FaceBlock> faces = scene.paintFaces(point, lastPaintPoint, painting && state.paintBuried);
        if (state.tool.supportsSymmetry() && state.symmetry.active()) {
            int additions = faces.size();
            for (FaceBlock block : faces) {
                if (stroke.containsKey(block.position)) additions--;
            }
            state.mirroredStrokeTooLarge = faces.size() > PaintStroke.MAX_BLOCKS
                || stroke.size() + additions > PaintStroke.MAX_BLOCKS;
            if (state.mirroredStrokeTooLarge) return;
        }
        for (FaceBlock block : faces) {
            stroke.putIfAbsent(block.position, block);
            if (stroke.size() == PaintStroke.MAX_BLOCKS) break;
        }
        if (state.stroke == Stroke.AIMING && !stroke.isEmpty()) state.stroke = Stroke.ACTIVE;
        lastPaintPoint = point;
    }

    public void cancelPaint() {
        paintButton = -1;
        state.stroke = Stroke.IDLE;
        lastPaintPoint = null;
        previewFaces = null;
        previewStroke = null;
        stroke.clear();
        dabs.clear();
        state.mirroredStrokeTooLarge = false;
    }

    public void drawFeedback(MovingObjectPosition hit, int x, int y, boolean over, boolean popupOpen,
        Material candidate, boolean previewingTrim, BuildSection section, boolean shift) {
        if (state.wand != null) state.wand.refresh(state.selection);
        boolean guided = guided();
        state.guides.hover = over && guided ? aim(hit, x, y) : null;
        // A ray parallel to or behind the construction plane must not suggest a usable terrain hit.
        scene.inspect(guided && state.guides.plane != null && state.guides.hover == null ? null : hit);
        BlockPos adjacent = !guided ? WorldViewport.adjacentPosition(hit)
            : state.guides.hover == null ? null : state.guides.hover.pin();
        boolean shaping = !placing && state.tool == Tool.SHAPE;
        if (shaping && state.pathMode) {
            scene.inspectPath(candidate);
        } else {
            BlockPos pin = popupOpen ? state.shapePin : transform.shapePreview(x, y);
            BlockPos shapePoint = pin == null ? adjacent : pin;
            scene.inspectShape(
                shaping && !state.detaching() ? shapePoint : null,
                candidate == null || previewingTrim ? state.material : candidate,
                !state.supportsTrim() ? null : previewingTrim && candidate != null ? candidate : state.shapeTrim,
                section);
        }
        boolean measuring = !placing && state.tool == Tool.INSPECT && state.measuring;
        scene.inspectMeasure(measuring ? shownPins(x, y, popupOpen) : List.of());
        invalidStamp = null;
        BlockPos anchor = !placing ? null
            : state.pasteAnchor == null ? anchorAt(adjacent, state.followGround ? scene.terrain() : null)
                : transform.pasteAnchor(x, y);
        BuildRequest brush = null;
        Collection<FaceBlock> paintPreview = Collections.emptyList();
        if (!placing && !popupOpen
            && !state.symmetryPicking
            && !pickingGradient()
            && (builds.canPaint() || builds.canSculpt())) {
            BlockPos point = WorldViewport.blockPosition(hit);
            if (state.heightBrush()) {
                if (painting() && !dabs.isEmpty()) brush = builds.sculptRequest(dabs);
                else if (point != null) brush = builds.sculptRequest(List.of(point));
            } else if (state.tool == Tool.DEFORM) {
                paintPreview = Collections.emptyList();
            } else if (painting()) {
                state.affected = stroke.size();
                paintPreview = stroke.values();
            } else {
                paintPreview = scene.hoverPaintFaces(point);
            }
        }
        BuildRequest edit = !placing && state.tool == Tool.FILL ? builds.previewFill(candidate) : null;
        state.recolor.browsing = state.tool == Tool.RECOLOR && candidate != null;
        if (!placing && state.previewingRecolor())
            edit = state.recolor.limiting() ? state.recolor.areaPreview(state.visibleSelection())
                : state.recolor.request(state.selection, candidate);
        if (!placing && (state.tool == Tool.ERASE || state.tool == Tool.FLOOD
            || state.tool == Tool.SURFACE && (state.surfaceMode == EditorState.SurfaceMode.FILL
                || state.surfaceMode == EditorState.SurfaceMode.WATERFALL))) {
            BlockPos pin = state.editPin;
            if (pin == null && !popupOpen) {
                pin = state.tool == Tool.ERASE || state.tool == Tool.FLOOD && state.floodMode == Flood.Mode.MATCHING
                    ? WorldViewport.blockPosition(hit)
                    : adjacent;
            }
            edit = builds.previewTarget(pin, candidate);
        }
        if (!placing && state.tool == Tool.DEFORM
            && builds.formulaProblem(candidate)
                .isEmpty()) {
            if (!state.formulaBrush) edit = builds.previewFormula(List.of(), candidate);
            else if (painting() && !dabs.isEmpty()) edit = builds.formulaRequest(dabs);
            else if (!popupOpen && hit != null) {
                BlockPos point = WorldViewport.blockPosition(hit);
                if (point != null) edit = builds.formulaRequest(List.of(point));
            }
        }
        if (state.tool == Tool.PAINT && !paintPreview.isEmpty()) {
            var pattern = state.outputPattern();
            if (state.paintVolume || pattern.entries()
                .stream()
                .anyMatch(
                    e -> e.material()
                        .block()
                        .registry()
                        .equals("minecraft:air"))) {
                // A held stroke only grows. Reuse its immutable snapshot across frames at the same pointer.
                if (paintPreview != previewFaces || previewStroke.blocks()
                    .size() != paintPreview.size()
                    || !pattern.equals(previewStroke.pattern())
                    || state.paintVolume != previewStroke.volume()
                    || state.paintBuried != previewStroke.includeBuried()) {
                    previewFaces = paintPreview;
                    previewStroke = builds.paintRequest(
                        painting() ? stroke.keySet()
                            : paintPreview.stream()
                                .map(face -> face.position)
                                .collect(java.util.stream.Collectors.toSet()));
                }
                brush = previewStroke;
                paintPreview = Collections.emptyList();
            }
        } else {
            previewFaces = null;
            previewStroke = null;
        }
        if (brush != null) edit = brush;
        scene.inspectTarget(edit, candidate != null, builds.resultSerial());
        scene.scatterSources = builds.scatterSources();
        Cuboid resized = popupOpen ? null : transform.selectionPreview(x, y);
        BoundsEdit.Copies copies = transform.previewCopies(resized, shift);
        scene.drawOverlays(
            anchor == null ? null : builds.clipboard(),
            anchor,
            invalidStamp,
            copies == null ? resized : null,
            copies,
            transform.moveOffset(x, y),
            transform.stackPreview(x, y),
            transform.stackPivot() == null ? null : popupOpen ? state.stackPivot : transform.pinPreview(x, y),
            builds.busy(),
            transform.axisGuide(),
            paintPreview);
    }

    private List<BlockPos> shownPins(int x, int y, boolean popupOpen) {
        List<BlockPos> pins = new ArrayList<>(state.measurePins);
        if (!popupOpen && state.measureFocus >= 0) pins.set(state.measureFocus, transform.pinPreview(x, y));
        return pins;
    }

    /** Removes the focused measure pin. Returns false outside Measure or without pins. */
    public boolean removeMeasurePin() {
        return !placing && state.tool == Tool.INSPECT && state.measuring && state.removeMeasurePin();
    }

    public List<Cuboid> frameBoxes(boolean popupOpen) {
        if (state.detaching() && state.detachProblem()
            .isEmpty()) return List.of(state.detachedBounds());
        if (state.tool == Tool.INSPECT && state.measuring && !state.measurePins.isEmpty())
            return Collections.singletonList(Measure.bounds(state.measurePins));
        BlockPos pin = popupOpen ? null : transform.editableShape();
        if (pin == null) return state.selection.outlines();
        return Collections.singletonList(state.pathMode ? new Cuboid(pin, pin) : state.shapeBounds(pin));
    }

    public boolean cancelPreview() {
        if (state.detaching()) {
            state.detachBay(0);
            return true;
        }
        if (state.symmetryPicking) {
            state.symmetryPicking = false;
            return true;
        }
        if (state.gradientPicking != 0) {
            state.gradientPicking = 0;
            return true;
        }
        if (state.movePending()) {
            state.clearMove();
            return true;
        }
        if (state.solidCenter != null) {
            state.solidCenter = null;
            return true;
        }
        if (!state.polygon.isEmpty()) {
            state.removeDrawingPoints(false);
            return true;
        }
        if (state.tool == Tool.STACK && state.stackAround() && state.stackPivot != null) {
            state.stackPivot = null;
            transform.resetPivot();
            return true;
        }
        if (state.editPin != null) {
            state.editPin = null;
            return true;
        }
        if (state.tool == Tool.INSPECT && state.measuring && state.clearMeasurePins()) return true;
        if (!state.shapePinned()) return state.cancelCorner();
        state.discardShapePreview();
        return true;
    }

    public boolean placing() {
        return placing;
    }

    private boolean pickingGradient() {
        return !placing && state.gradientPicking != 0 && state.gradientPins();
    }

    public boolean pastePinned() {
        return placing && state.pasteAnchor != null;
    }

    public boolean hasConfirmation() {
        if (placing) return true;
        return switch (state.tool) {
            case SHAPE -> state.shapeReady();
            case POLYGON -> !state.polygonBoxes(builds.worldHeight())
                .isEmpty();
            case SHAPE_SELECT -> !state.solidBoxes(builds.worldHeight())
                .isEmpty() && state.solidMode != EditorState.SolidMode.CHUNK;
            case STACK -> state.selection.count() > 0;
            default -> false;
        };
    }

    public boolean beginPlacement() {
        if (!builds.canPaste()) return false;
        state.frame.center();
        state.cancelCorner();
        state.pasteHistory.clear();
        state.pasteReview = null;
        state.pasteAnchor = null;
        state.stampMode(false);
        // The catalog can request a mirror before placement starts. Cancel resets the transform.
        placementRevision++;
        groundProblem = "";
        placing = true;
        return true;
    }

    public void confirm() {
        if (!placing) {
            switch (state.tool) {
                case POLYGON -> state.commitPolygon(builds.worldHeight());
                case SHAPE_SELECT -> state.commitSolid(builds.worldHeight());
                case STACK -> builds.stack();
                case SHAPE -> builds.placeShape();
                default -> {}
            }
            return;
        }
        if (pastePinned() && builds.canPaste()) {
            if (state.followGround && !state.pasteAnchor.equals(land(state.pasteAnchor, scene.terrain()))) {
                if (groundProblem.isEmpty()) groundProblem = "Snap to ground or aim again";
                return;
            }
            if (!state.pastePreviewProblem.isEmpty()) return;
            paste(state.followGround);
        }
    }

    private void paste(boolean emptyOnly) {
        BlockPos pin = state.pasteAnchor;
        if (pin == null) return;
        BlockTransform turn = state.pasteTransform;
        BlockClipboard source = builds.clipboard();
        var review = !emptyOnly && state.pasteAir && scene != null ? scene.reviewedAir(source, pin) : null;
        if (!emptyOnly && state.pasteAir && scene != null && review == null) return;
        long revision = ++placementRevision;
        PasteHistory submitted = state.pasteHistory;
        long adjustment = submitted.revision();
        builds.paste(pin, emptyOnly, review, () -> {
            // A new pin at even the same coordinates belongs to the user's next placement.
            if (revision != placementRevision || builds.clipboard() != source) return;
            if (!placing) {
                state.completePausedPaste(submitted, adjustment, pin, turn);
                return;
            }
            if (adjustment != state.pasteHistory.revision() || state.pasteAnchor != pin
                || !state.pasteTransform.equals(turn)
                || transform.dragging()) return;
            builds.rememberPaste(() -> placing = true, () -> {
                if (state.stampGrid && state.stampOrigin == null) {
                    Cuboid span = source.span(pin);
                    state.startStampGrid(source, turn.apply(span, span).min);
                }
                if (state.repeatPaste()) {
                    if (state.followGround) state.pasteTransform = EditorState.nextTurn(turn, state.cycleTurn);
                    state.pasteHistory.clear();
                    state.pasteReview = null;
                    state.pasteAnchor = null;
                } else cancelPlacement();
            });
        });
    }

    void targetPaste(BlockPos point, GroundStamp terrain) {
        boolean stamp = state.stamping();
        if ((stamp || state.followGround) && !builds.canPaste()) return;
        BlockPos anchor = anchorAt(point, terrain);
        if (anchor == null) return;
        state.pasteHistory.move(anchor);
        if (state.followGround || stamp && terrain.problem(builds.clipboard(), anchor, null)
            .isEmpty()) paste(true);
    }

    private BlockPos anchorAt(BlockPos corner, GroundStamp terrain) {
        BlockPos anchor = state.pasteAnchorAt(builds.clipboard(), corner);
        if (state.followGround && anchor != null) return land(anchor, terrain);
        groundProblem = "";
        return anchor;
    }

    private BlockPos land(BlockPos anchor, GroundStamp terrain) {
        GroundStamp.Target target = terrain.land(builds.clipboard(), anchor);
        groundProblem = target.problem();
        if (groundProblem.isEmpty()) return target.anchor();
        if (target.anchor() != null) {
            Cuboid span = builds.clipboard()
                .span(target.anchor());
            invalidStamp = state.pasteTransform.apply(span, span);
        }
        return null;
    }

    public void leaveWorkspace() {
        state.guides.clear();
        state.discardPasteDraft();
        cancelPlacement();
    }

    /** Leaves placement and discards its pin, turn, and mirror. */
    public boolean cancelPlacement() {
        builds.forgetPaste();
        // A catalog action can set a mirror before the first preview exists.
        if (placing) transform.clearDrag();
        state.pasteHistory.clear();
        state.pasteTransform = BlockTransform.NONE;
        if (!placing) return false;
        state.frame.center();
        placing = false;
        state.pastePreviewProblem = "";
        state.pasteTotals = "";
        state.stampMode(false);
        state.pasteReview = null;
        state.pasteAnchor = null;
        return true;
    }

    public String placementStatus() {
        if (!placing) return "";
        if (state.followGround) {
            if (!groundProblem.isEmpty()) return "Skipped · " + groundProblem;
            return "Right-click to stamp on ground · Esc stops";
        }
        if (!state.pastePreviewProblem.isEmpty()) return state.pastePreviewProblem;
        if (state.stamping()) return "Right-click to stamp in air · Esc stops";
        if (state.stampGrid && state.stampOrigin != null && state.pasteAnchor == null)
            return "Right-click to pin · Confirm each paste";
        if (state.pasteAnchor == null) return "Right-click a face to pin the preview";
        if (state.mask() != null) return "Pinned · Mask filters destinations";
        if (state.stampGrid && state.stampOrigin == null) return "Paste to set the stamp grid";
        if (state.stampGrid) return "Pinned · Confirm paste";
        return state.repeatPaste() ? "Pinned · Aim again after paste" : "Pinned · Drag to adjust";
    }
}
