package com.worive.forma.client.viewport;

import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Vec3;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Handles;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.render.MinecraftPaint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.ReferenceMarkers.Kind;
import com.worive.forma.client.viewport.TransformGizmo.AxisGuide;
import com.worive.forma.common.api.BuildRequest.Move;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Anchor;

/**
 * Moves editable selection bounds and tool pins and owns live gizmo gestures. The Move tool's blocks and a pinned
 * paste share one placement gizmo: its arrows shift them and its rings turn them.
 */
public final class ViewportTransform {

    private final Minecraft game;
    private final EditorState state;
    private final WorldViewport scene;
    private final BooleanSupplier placing;
    private final BuildActions builds;
    private final TransformGizmo gizmo;
    /** The placement's turn when a rotation ring was grabbed, restored if the drag is cancelled. */
    private BlockTransform turnBeforeRing;
    private final PathSegments segments = new PathSegments();
    private List<EditorState.PathPin> pathBeforeDrag;
    private int pathFocusBeforeDrag;
    /** Where the focused path pin was when its gizmo was grabbed. The pin follows the drag live. */
    private BlockPos pinBeforeDrag;
    private PathCurveHandles.Drag curveDrag;
    private Resize resize;

    private record Resize(BoundsHandles.Drag drag, Cuboid original, Shape shape, BlockPos pin, boolean separate) {}

    ViewportTransform(Minecraft game, EditorState state, WorldViewport scene, BooleanSupplier placing,
        BuildActions builds) {
        this.game = game;
        this.state = state;
        this.gizmo = new TransformGizmo(state.guides);
        this.scene = scene;
        this.placing = placing;
        this.builds = builds;
    }

    public void resetPivot() {
        gizmo.reset();
    }

    AxisGuide axisGuide() {
        return gizmo.axisGuide();
    }

    public boolean dragging() {
        return resize != null || curveDrag != null || gizmo.dragging();
    }

    private int requestedCopies = 1;
    private BoundsEdit.Copies shownCopies;
    private long shownRevision;

    private void clearPreview() {
        shownCopies = null;
        state.canCommitDrag = false;
        state.copyDragHint = "";
    }

    public void applyShownCopies(int x, int y) {
        if (!state.canCommitDrag || shownCopies == null || state.selection.revision() != shownRevision) return;
        BoundsEdit.CopyPlan current = copyPlan(selectionPreview(x, y));
        if (current == null || current.copies() == null) return;
        BoundsEdit.Copies copies = current.copies();
        if (!shownCopies.source().min.equals(copies.source().min)
            || !shownCopies.source().max.equals(copies.source().max)
            || !shownCopies.step()
                .equals(copies.step())
            || shownCopies.count() != copies.count()) return;
        if (builds.applyDrag(copies.source(), copies.step(), copies.count())) cancelDrag();
    }

    private void clearCopies() {
        requestedCopies = 1;
        clearPreview();
    }

    private BoundsEdit.CopyPlan copyPlan(Cuboid preview) {
        Cuboid box = editableBox();
        if (box == null || !dragging() || preview == null) return null;
        return BoundsEdit.plan(
            box,
            preview,
            state.selection.parts()
                .size() == 1,
            requestedCopies,
            game.theWorld.getHeight());
    }

    BoundsEdit.Copies previewCopies(Cuboid preview, boolean shift) {
        clearPreview();
        if (!shift || preview == null) return null;
        BoundsEdit.CopyPlan plan = copyPlan(preview);
        if (plan == null) return null;
        state.copyDragHint = plan.copies() == null ? plan.problem() : plan.hint();
        if (plan.copies() != null) {
            shownCopies = plan.copies();
            shownRevision = state.selection.revision();
            state.canCommitDrag = builds.canApplyDrag();
            if (resize == null) state.copyDragHint += " · Scroll for count";
            state.copyDragHint += " · Release to review";
        }
        return plan.copies();
    }

    public void scrollCopies(int steps) {
        if (editableBox() != null && gizmo.dragging() && resize == null)
            requestedCopies = Math.max(1, Math.min(Stack.MAX_COPIES, requestedCopies + steps));
    }

    /** Null leaves ordinary drags alone. An empty result switches to Stack for confirmation. */
    public String releaseCopies(int x, int y) {
        Cuboid box = editableBox();
        if (box == null || !dragging()) return null;
        BoundsEdit.CopyPlan plan = copyPlan(selectionPreview(x, y));
        if (plan == null) return null;
        cancelDrag();
        BoundsEdit.Copies copies = plan.copies();
        if (copies == null) return plan.problem();
        state.beginCopyReview(copies.source());
        state.stackMode = EditorState.StackMode.LINE;
        state.stackBothSides = false;
        state.setStackStep(copies.step());
        state.setStackCopies(copies.count());
        return "";
    }

    public void releaseDrag(ScreenMetrics screen, int x, int y) {
        clearCopies();
        updateGesture(screen, x, y);
        if (resize != null) {
            Cuboid result = resized(x, y);
            if (resize.shape == null) {
                if (result != resize.original) state.selection.resizeActive(result);
            } else if (result != resize.original && state.frame.custom()) {
                state.frame
                    .resized(resize.shape.bounds(resize.pin), state.shape.bounds(state.shapePin), state.shapeTurn);
            }
            resize = null;
            return;
        }
        if (curveDrag != null) {
            updateCurveDrag(screen.logicalX(x), screen.logicalY(y));
            curveDrag = null;
            state.finishPinDrag(false);
            return;
        }
        if (gizmo.rotatingAxis() >= 0) {
            if (scene.ringPreview != null) {
                setTurn(turnBeforeRing.rotatedDegrees(gizmo.rotatingAxis(), scene.ringPreview.degrees()));
                scene.ringPreview = null;
            }
            if (placing.getAsBoolean()) state.pasteHistory.finish(false);
            turnBeforeRing = null;
        } else if (movableBounds() != null) {
            place(dragOffset(x, y));
        } else if (stackSource() != null) {
            BlockPos step = stackPreview(x, y);
            if (!step.equals(state.stackStep())) state.setStackStep(step);
        } else if (editablePin() != null) {
            setPin(pinPreview(x, y));
        } else {
            Cuboid box = editableBox();
            Cuboid moved = selectionPreview(x, y);
            if (moved != box) state.selection.resizeActive(moved);
        }
        state.finishPinDrag(false);
        pathBeforeDrag = null;
        pinBeforeDrag = null;
        gizmo.finish();
    }

    public void cancelDrag() {
        clearCopies();
        if (resize != null) {
            if (resize.shape != null) {
                state.shape = resize.shape;
                state.shapePin = resize.pin;
                state.separateShapeXZ = resize.separate;
            }
            resize = null;
        }
        curveDrag = null;
        scene.ringPreview = null;
        if (pathBeforeDrag == null && turnBeforeRing != null) {
            if (placing.getAsBoolean()) state.pasteHistory.finish(true);
            else setTurn(turnBeforeRing);
        }
        state.finishPinDrag(true);
        turnBeforeRing = null;
        pathBeforeDrag = null;
        pinBeforeDrag = null;
        gizmo.finish();
    }

    public void clearDrag() {
        clearCopies();
        if (resize != null || turnBeforeRing != null) cancelDrag();
        state.frame.picking = false;
        state.finishPinDrag(true);
        curveDrag = null;
        turnBeforeRing = null;
        pathBeforeDrag = null;
        pinBeforeDrag = null;
        gizmo.cancel();
    }

    private void configureGizmo() {
        gizmo.handles = state.editingSection() ? Handles.MOVE : state.handles;
        gizmo.localAxes = state.frame.local && !editingPath() ? turn() : null;
    }

    public boolean canExtrude() {
        return state.handles == Handles.RESIZE && !state.frame.picking
            && editableBox() != null
            && state.selection.parts()
                .size() == 1;
    }

    private Cuboid resizeBox() {
        if (state.detaching() || placing.getAsBoolean() || state.handles != Handles.RESIZE) return null;
        if (state.tool == Tool.BOX) return editableBox();
        if (state.tool != Tool.SHAPE || state.editingSection() || state.pathMode || state.shapePin == null) return null;
        Cuboid box = state.shape.bounds(state.shapePin);
        return state.shapeTurn.apply(box, box);
    }

    private BoundsHandles resizeHandles(ScreenMetrics screen, int x, int y) {
        Cuboid bounds = resize == null ? resizeBox() : resized(x, y);
        if (bounds == null) return null;
        boolean shape = state.tool == Tool.SHAPE;
        return new BoundsHandles(
            scene,
            screen,
            bounds,
            shape ? state.shape : null,
            shape ? state.shapeTurn : BlockTransform.NONE);
    }

    private Cuboid resized(int x, int y) {
        return BoundsEdit.resize(
            resize.original,
            resize.drag.sides(),
            resize.drag.delta(x, y, state.guides),
            game.theWorld.getHeight(),
            resize.shape,
            resize.shape == null ? BlockTransform.NONE : state.shapeTurn);
    }

    /** Source before the pending translation. Paste and shape pins already carry their translations. */
    private Cuboid pieceSource() {
        if (placing.getAsBoolean()) {
            BlockClipboard clipboard = builds.clipboard();
            return clipboard == null || state.pasteAnchor == null ? null : clipboard.span(state.pasteAnchor);
        }
        if (state.tool == Tool.MOVE && state.selection.count() > 0) return Cuboid.span(state.selection.outlines());
        if (state.tool == Tool.SHAPE && !state.pathMode && state.shapePin != null)
            return state.editingSection() ? state.shapeBounds(state.shapePin) : state.shape.bounds(state.shapePin);
        return null;
    }

    public boolean pickPivot() {
        if (pieceSource() == null) return false;
        if (state.frame.picking) state.frame.center();
        else {
            state.frame.picking = true;
            if (state.handles == Handles.RESIZE) state.handles = Handles.ALL;
        }
        return true;
    }

    public boolean toggleAxes() {
        if (pieceSource() == null) return false;
        state.frame.local = !state.frame.local;
        return true;
    }

    private BlockPos pivotAt(Cuboid source, int x, int y) {
        BlockPos shift = pending();
        Cuboid bounds = turn().apply(source, source)
            .translated(shift);
        BoundsEdit.Hit hit = BoundsHandles.hit(scene, bounds, x, y);
        return hit == null ? null
            : hit.cell()
                .add(shift.times(-1));
    }

    private void drawPivot(MinecraftPaint paint, ScreenMetrics screen, int x, int y, boolean interactive) {
        if (!interactive) return;
        BlockPos point = pivotAt(pieceSource(), x, y);
        if (point == null) {
            TransformGizmo.label(paint, screen.logicalX(x), screen.logicalY(y), "Pick a pivot on the preview");
            return;
        }
        BlockPos cell = point.add(pending());
        WorldViewport.ProjectedPoint projected = scene.projectPoint(cell.x + 0.5, cell.y + 0.5, cell.z + 0.5);
        if (projected == null) return;
        int px = screen.logicalX((int) Math.floor(projected.x()));
        int py = screen.logicalY((int) Math.floor(projected.y()));
        BoundsHandles.marker(paint, px, py, 10, 0xff101c25, true);
        BoundsHandles.marker(paint, px, py, 8, 0xffffce66, true);
        BoundsHandles.marker(paint, px, py, 5, 0xff101c25, true);
        TransformGizmo.label(paint, px, py, "Pivot · " + cell);
    }

    private static Vec3 cellCenter(BlockPos point) {
        return Vec3.createVectorHelper(point.x + 0.5, point.y + 0.5, point.z + 0.5);
    }

    private Vec3 blocksPivot(Cuboid bounds, BlockPos offset) {
        if (state.frame.custom()) {
            BlockPos point = state.frame.landed(pieceSource(), turn());
            if (point != null) return cellCenter(point.add(offset));
        }
        return center(bounds, offset);
    }

    /** Returns the reference under the pointer without taking any input from the active tool. */
    public String drawReferences(MinecraftPaint paint, ScreenMetrics screen, Rect panel, int x, int y,
        boolean interactive) {
        if (state.frame.picking || resize != null) return "";
        ReferenceMarkers pins = new ReferenceMarkers(scene, screen, panel);
        if (placing.getAsBoolean()) {
            Cuboid bounds = movableBounds();
            if (bounds != null) pins.block(Kind.PASTE, bounds.min.add(dragOffset(x, y)));
        } else {
            if (state.tool == Tool.STACK && state.distributionEnd() != null)
                pins.block(Kind.END, state.distributionEnd());
            if (stackPivot() != null) pins.block(Kind.AXIS, pinPreview(x, y));
            if (state.tool == Tool.SHAPE && !state.pathMode) pins.block(Kind.SHAPE, shapePreview(x, y));
            if (state.tool.supportsSymmetry() && state.symmetry.active()) {
                BlockPos sums = state.symmetry.sums();
                pins.mark(Kind.MIRROR, (sums.x + 1) / 2.0, (sums.y + 1) / 2.0, (sums.z + 1) / 2.0);
            }
            if (state.gradientPins()) {
                pins.block(Kind.START, state.gradientFrom);
                pins.block(Kind.END, state.gradientTo);
            }
            if (state.tool == Tool.SHAPE_SELECT) pins.block(Kind.CENTER, state.solidCenter);
            pins.block(Kind.TARGET, state.editPin);
        }
        return pins.draw(paint, screen.logicalX(x), screen.logicalY(y), interactive);
    }

    private void previewRing(int degrees) {
        scene.ringPreview = new WorldViewport.RingPreview(gizmo.ringCenter(), gizmo.rotatingAxis(), degrees);
    }

    /** Update the live state before both the world preview and the overlay handles read it. */
    public void updateGesture(ScreenMetrics screen, int x, int y) {
        if (resize != null && resize.shape != null) {
            Cuboid box = resized(x, y);
            BoundsEdit.Fit fit = BoundsEdit.fit(box, resize.shape, state.shapeTurn);
            state.shape = fit.shape();
            state.shapePin = fit.pin();
            state.separateShapeXZ = resize.separate || state.shape.width() != state.shape.depth();
        }
        int ringAxis = gizmo.rotatingAxis();
        if (ringAxis >= 0 && turnBeforeRing != null) {
            int degrees = gizmo.ringDegrees(scene, screen, x, y);
            // Keep the compiled mesh and the world scan stable until release. Paths and composite shapes
            // need their geometry regenerated because their parts do not rotate as one rigid object.
            if (scene.ringPreview != null) previewRing(degrees);
            else setTurn(turnBeforeRing.rotatedDegrees(ringAxis, degrees));
        }
    }

    public void draw(MinecraftPaint paint, ScreenMetrics screen, Rect panel, int x, int y, boolean interactive,
        boolean shift) {
        int logicalX = screen.logicalX(x);
        int logicalY = screen.logicalY(y);
        configureGizmo();
        if (state.frame.picking && pieceSource() != null) {
            drawPivot(paint, screen, x, y, interactive);
            return;
        }
        BoundsHandles grips = resizeHandles(screen, x, y);
        if (grips != null) {
            boolean extrude = shift && canExtrude();
            grips.draw(
                paint,
                x,
                y,
                interactive,
                resize == null ? null : resize.drag,
                gizmo.localAxes,
                extrude,
                state.guides);
            return;
        }
        gizmo.displacement(paint, scene, x, y, logicalX, logicalY);
        if (interactive && !dragging()) {
            String hint = state.guides.pickingPlane ? "Right-click a face · Esc cancels"
                : state.guides.hover == null ? "" : state.guides.hover.label();
            if (!hint.isEmpty()) {
                int left = Math.max(panel.x, Math.min(logicalX + 16, panel.right() - paint.monoWidth(hint) - 16));
                TransformGizmo.label(paint, left - 16, Math.max(panel.y + 32, logicalY), hint);
            }
        }
        Cuboid blocks = movableBounds();
        Cuboid box = editableBox();
        Cuboid stack = stackSource();
        if (blocks != null) {
            gizmo.drawBlocks(
                paint,
                scene,
                blocksPivot(blocks, dragOffset(x, y)),
                screen,
                panel,
                logicalX,
                logicalY,
                interactive);
        } else if (stack != null) {
            gizmo.draw(
                paint,
                scene,
                center(stack, stackPreview(x, y)),
                true,
                screen,
                panel,
                logicalX,
                logicalY,
                interactive);
        } else if (box != null) {
            if (gizmo.dragging()) box = selectionPreview(x, y);
            gizmo.draw(paint, scene, box, screen, panel, logicalX, logicalY, interactive);
        } else if (editablePin() != null) {
            if (pinBeforeDrag != null && gizmo.dragging()) setPin(pinPreview(x, y));
            if (editingPath()) {
                drawPath(paint, screen, panel, logicalX, logicalY, interactive);
                return;
            }
            Vec3 pivot = pinPivot(pinPreview(x, y));
            if (shapeTurnable()) gizmo.drawBlocks(paint, scene, pivot, screen, panel, logicalX, logicalY, interactive);
            else gizmo.draw(paint, scene, pivot, centeredPin(), screen, panel, logicalX, logicalY, interactive);
        }
    }

    private void drawPath(MinecraftPaint paint, ScreenMetrics screen, Rect panel, int x, int y, boolean interactive) {
        if (curveDrag != null) updateCurveDrag(x, y);
        List<PathCurveHandles.Handle> handles = curveHandles(screen, panel);
        PathCurveHandles.Handle hovered = interactive && !dragging() ? PathCurveHandles.pick(handles, x, y) : null;
        boolean overGizmo = gizmo.drawPath(
            paint,
            scene,
            state.pathPoints,
            state.focusedPin,
            screen,
            panel,
            x,
            y,
            interactive && hovered == null && curveDrag == null);
        paint.pushClip(panel);
        try {
            if (interactive && !overGizmo && hovered == null && !dragging() && panel.contains(x, y)) {
                PathSegments.Target target = segmentAt(screen, x, y);
                if (target != null) target.draw(paint);
            }
            for (PathCurveHandles.Handle handle : handles) {
                boolean active = curveDrag == null ? handle == hovered
                    : handle.incoming() == curveDrag.handle()
                        .incoming();
                handle.draw(paint, active);
                if (active) handle.drawLabel(paint);
            }
        } finally {
            paint.popClip();
        }
    }

    private PathSegments.Target segmentAt(ScreenMetrics screen, int x, int y) {
        return segments.pick(state, scene::projectPoint, screen, x, y, game.theWorld.getHeight());
    }

    private List<PathCurveHandles.Handle> curveHandles(ScreenMetrics screen, Rect panel) {
        if (!state.path.smooth()) return List.of();
        var pins = state.pathPoints;
        int focus = state.focusedPin;
        if (state.path.surface() != null) {
            int split = Math.min(
                pins.size(),
                state.path.surface()
                    .split());
            if (focus < split) pins = pins.subList(0, split);
            else {
                pins = pins.subList(split, pins.size());
                focus -= split;
            }
        }
        return PathCurveHandles.project(scene, pins, focus, state.path.closed(), screen, panel);
    }

    private boolean beginCurveDrag(ScreenMetrics screen, Rect panel, int x, int y) {
        PathCurveHandles.Handle handle = PathCurveHandles.pick(curveHandles(screen, panel), x, y);
        if (handle == null) return false;
        curveDrag = new PathCurveHandles.Drag(handle, x, y);
        return true;
    }

    private void updateCurveDrag(int x, int y) {
        state.setFocusedPinStrength(
            curveDrag.handle()
                .incoming(),
            curveDrag.strength(x, y));
    }

    public boolean nudge(int forward, int right, int up) {
        Cuboid box = editableBox();
        BlockPos pin = editablePin();
        Cuboid blocks = movableBounds();
        if (box == null && pin == null && blocks == null) return false;
        double yaw = Math.round(game.renderViewEntity.rotationYaw / 90.0) * Math.PI / 2;
        int x = (int) Math.round(-Math.sin(yaw));
        int z = (int) Math.round(Math.cos(yaw));
        int dx = forward * x - right * z;
        int dz = forward * z + right * x;
        int height = game.theWorld.getHeight();
        if (blocks != null) {
            shiftMove(blocks, dx, up, dz);
        } else if (pin != null) {
            setPin(TransformGizmo.movePin(pin, dx, up, dz, height));
        } else {
            Cuboid moved = gizmo.move(box, dx, up, dz, height);
            if (moved != box) state.selection.resizeActive(moved);
        }
        return true;
    }

    /** Moves the editable box or shape pin along the held axis, or along the axis the camera faces most. */
    public boolean scrollMove(int steps, int heldAxis) {
        if (state.reviewingCopies() && !placing.getAsBoolean()) {
            if (!builds.busy())
                state.setStackCopies(Math.max(1, Math.min(Stack.MAX_COPIES, state.stackCopies + steps)));
            return true;
        }
        Cuboid box = editableBox();
        BlockPos pin = editablePin();
        Cuboid blocks = movableBounds();
        if (box == null && pin == null && blocks == null) return false;

        Vec3 look = game.renderViewEntity.getLook(1.0F);
        double[] direction = { look.xCoord, look.yCoord, look.zCoord };
        int axis = heldAxis < 0 ? facingAxis(look) : state.frame.worldAxis(turn(), heldAxis);
        int offset = state.frame.local && heldAxis >= 0 ? steps * state.frame.direction(turn(), axis)
            : direction[axis] < -1e-6 ? -steps : steps;
        int dx = axis == 0 ? offset : 0;
        int dy = axis == 1 ? offset : 0;
        int dz = axis == 2 ? offset : 0;
        int height = game.theWorld.getHeight();
        if (blocks != null) {
            shiftMove(blocks, dx, dy, dz);
            gizmo.showAxisGuide(blocksPivot(movableBounds(), pending()), axis);
        } else if (pin != null) {
            BlockPos moved = TransformGizmo.movePin(pin, dx, dy, dz, height);
            setPin(moved);
            if (!pin.equals(moved)) gizmo.showAxisGuide(pinPivot(moved), axis);
        } else {
            Cuboid moved = gizmo.move(box, dx, dy, dz, height);
            if (moved != box) {
                state.selection.resizeActive(moved);
                gizmo.showAxisGuide(moved, axis);
            }
        }
        return true;
    }

    public boolean beginDrag(ScreenMetrics screen, Rect panel, int x, int y) {
        configureGizmo();
        if (state.frame.picking && pieceSource() != null) {
            Cuboid source = pieceSource();
            BlockPos hit = pivotAt(source, x, y);
            if (hit != null) {
                if (placing.getAsBoolean()) state.pasteHistory.edit(() -> state.frame.pick(source, turn(), hit));
                else state.frame.pick(source, turn(), hit);
            }
            return true;
        }
        BoundsHandles grips = resizeHandles(screen, x, y);
        if (grips != null) {
            BoundsHandles.Drag drag = grips.begin(x, y);
            if (drag == null) return false;
            boolean shape = state.tool == Tool.SHAPE;
            resize = new Resize(drag, resizeBox(), shape ? state.shape : null, state.shapePin, state.separateShapeXZ);
            return true;
        }
        gizmo.freeNormal = state.guides.plane == null ? -1 : state.guides.plane.normal();
        Cuboid blocks = movableBounds();
        if (blocks != null) {
            boolean grabbed = gizmo.beginBlocks(scene, blocksPivot(blocks, pending()), screen, panel, x, y);
            if (gizmo.rotatingAxis() >= 0) {
                turnBeforeRing = turn();
                if (scene.canRotateModel(placing.getAsBoolean())) previewRing(0);
                if (placing.getAsBoolean()) state.pasteHistory.begin();
            }
            return grabbed;
        }
        Cuboid stack = stackSource();
        if (stack != null) return gizmo.begin(scene, center(stack, state.stackStep()), true, screen, panel, x, y);
        if (editingPath()) {
            boolean grabbed = gizmo.beginPath(
                scene,
                state.pathPoints,
                state.focusedPin,
                screen,
                panel,
                x,
                y,
                state::focusPathPin,
                () -> beginCurveDrag(screen, panel, screen.logicalX(x), screen.logicalY(y)));
            if (!grabbed) {
                PathSegments.Target target = segmentAt(screen, screen.logicalX(x), screen.logicalY(y));
                if (target == null) return false;
                List<EditorState.PathPin> before = state.pathPoints;
                int focus = state.focusedPin;
                state.beginPinDrag();
                if (state.splitPath(target.index(), target.pos(), target.fraction())) {
                    gizmo.grabInsertedPin(scene, target.pos(), state.focusedPin, screen, panel, x, y);
                    if (gizmo.dragging()) {
                        pathBeforeDrag = before;
                        pathFocusBeforeDrag = focus;
                        pinBeforeDrag = target.pos();
                    }
                }
                if (!gizmo.dragging()) state.finishPinDrag(false);
                return true;
            }
            if (gizmo.dragging() || curveDrag != null) state.beginPinDrag();
            if (gizmo.rotatingAxis() >= 0) {
                turnBeforeRing = turn();
                pathBeforeDrag = state.pathPoints;
                pathFocusBeforeDrag = state.focusedPin;
            } else if (gizmo.dragging()) pinBeforeDrag = editableShape();
            return grabbed;
        }
        BlockPos pin = editablePin();
        if (pin != null) {
            boolean grabbed = shapeTurnable() ? gizmo.beginBlocks(scene, pinPivot(pin), screen, panel, x, y)
                : gizmo.begin(scene, pinPivot(pin), centeredPin(), screen, panel, x, y);
            if (gizmo.rotatingAxis() >= 0) {
                turnBeforeRing = turn();
                if (!state.groupingShape() && !state.symmetry.active()
                    && !(state.clipsShape() && state.selection.count() > 0)) previewRing(0);
            }
            return grabbed;
        }
        Cuboid box = editableBox();
        return box != null && gizmo.begin(scene, box, screen, panel, x, y);
    }

    private Cuboid stackSource() {
        return !placing.getAsBoolean() && state.tool == Tool.STACK
            && !state.stackAround()
            && state.first == null
            && state.selection.count() > 0 ? Cuboid.span(state.selection.outlines()) : null;
    }

    /** The pinned axis block of rotated copies and revolves, which the gizmo drags, or null when not shown. */
    BlockPos stackPivot() {
        return !placing.getAsBoolean() && state.tool == Tool.STACK && state.stackAround() && state.first == null
            ? state.stackPivot
            : null;
    }

    /** The step to the first copy, which the gizmo sits on and drags, or null when Stack is not shown. */
    BlockPos stackPreview(int x, int y) {
        Cuboid source = stackSource();
        if (source == null) return null;
        BlockPos step = state.stackStep();
        if (!gizmo.dragging() || gizmo.rotatingAxis() >= 0) return step;
        BlockPos dragged = step.add(gizmo.offset(scene, source.translated(step), x, y, game.theWorld.getHeight()));
        return new BlockPos(clampStep(dragged.x), clampStep(dragged.y), clampStep(dragged.z));
    }

    private static int clampStep(int distance) {
        return Math.max(-Stack.MAX_STEP, Math.min(Stack.MAX_STEP, distance));
    }

    /** The shape pin, or in path mode the focused path pin, that the gizmo moves. */
    BlockPos editableShape() {
        if (state.detaching() || placing.getAsBoolean() || state.tool != Tool.SHAPE) return null;
        if (!state.pathMode) return state.shapePin;
        EditorState.PathPin pin = state.focusedPathPin();
        return pin == null ? null : pin.pos();
    }

    private boolean editingPath() {
        return !placing.getAsBoolean() && state.tool == Tool.SHAPE && state.pathMode;
    }

    private BlockPos measurePin() {
        return !placing.getAsBoolean() && state.tool == Tool.INSPECT && state.measuring ? state.focusedPin() : null;
    }

    /** The active shape, path, measure, or Stack pin. */
    private BlockPos editablePin() {
        BlockPos shape = editableShape();
        if (shape != null) return shape;
        BlockPos axis = stackPivot();
        return axis != null ? axis : measurePin();
    }

    private void setPin(BlockPos pin) {
        if (stackPivot() != null) state.stackPivot = pin;
        else if (editableShape() == null) state.moveMeasurePin(pin);
        else if (state.pathMode) state.moveFocusedPin(pin);
        else state.shapePin = pin;
    }

    private boolean centeredPin() {
        return editableShape() == null || centeredShape();
    }

    private Vec3 pinPivot(BlockPos pin) {
        if (editableShape() != null) return shapePivot(pin);
        return Vec3.createVectorHelper(pin.x + 0.5, pin.y + 0.5, pin.z + 0.5);
    }

    private Cuboid editableBox() {
        return !placing.getAsBoolean() && state.tool == Tool.BOX && state.first == null ? state.selection.activeBox()
            : null;
    }

    /**
     * The span the Move tool's blocks or the pinned paste take after the pending turn and mirror, before the offset,
     * or null when neither is shown. The gizmo drags it by its center.
     */
    private Cuboid movableBounds() {
        if (placing.getAsBoolean()) {
            BlockClipboard clipboard = builds.clipboard();
            if (clipboard == null || state.pasteAnchor == null) return null;
            Cuboid span = clipboard.span(state.pasteAnchor);
            return state.pasteTransform.apply(span, span);
        }
        // Not gated on an idle backend, so the preview stays up while a confirmed move is being written.
        if (state.tool != Tool.MOVE || state.first != null || state.selection.count() == 0) return null;
        Cuboid span = Cuboid.span(state.selection.outlines());
        return state.moveTransform.apply(span, span);
    }

    private BlockTransform turn() {
        if (placing.getAsBoolean()) return state.pasteTransform;
        if (editableShape() != null) return state.pathMode ? BlockTransform.NONE : state.shapeTurn;
        return state.moveTransform;
    }

    private void setTurn(BlockTransform turn) {
        if (placing.getAsBoolean() || !editingPath())
            state.frame.turn(state, placing.getAsBoolean() ? builds.clipboard() : null, turn);
        else state.turnPath(
            pathBeforeDrag == null ? state.pathPoints : pathBeforeDrag,
            pathBeforeDrag == null ? state.focusedPin : pathFocusBeforeDrag,
            turn,
            game.theWorld.getHeight());
    }

    private boolean shapeTurnable() {
        return !state.editingSection() && editableShape() != null && (!state.pathMode || state.pathPoints.size() >= 2);
    }

    /** Whether Ctrl+R, Ctrl+Shift+R, and Ctrl+F apply: to a paste, pinned or not, or to the Move tool's blocks. */
    private boolean turnable() {
        return (placing.getAsBoolean() || movableBounds() != null || shapeTurnable()) && !gizmo.dragging();
    }

    /** Turns the moved or pasted blocks a quarter clockwise, seen from above. */
    public boolean rotateMove() {
        if (!turnable()) return false;
        setTurn(state.frame.rotated(turn(), 1, -1));
        return true;
    }

    /**
     * Turns the moved or pasted blocks a quarter clockwise around the horizontal axis the camera faces most, so a
     * lying piece stands up.
     */
    public boolean tiltMove() {
        if (!turnable()) return false;
        Vec3 look = game.renderViewEntity.getLook(1.0F);
        boolean alongX = Math.abs(look.xCoord) >= Math.abs(look.zCoord);
        double toward = alongX ? look.xCoord : look.zCoord;
        setTurn(turn().rotated(alongX ? 0 : 2, toward < 0 ? -1 : 1));
        return true;
    }

    /** Mirrors the moved or pasted blocks along the axis the camera faces most. */
    public boolean flipMove() {
        if (!turnable()) return false;
        setTurn(turn().mirrored(facingAxis(game.renderViewEntity.getLook(1.0F))));
        return true;
    }

    private static int facingAxis(Vec3 look) {
        int axis = Math.abs(look.xCoord) >= Math.abs(look.zCoord) ? 0 : 2;
        return Math.abs(look.yCoord) > Math.abs(axis == 0 ? look.xCoord : look.zCoord) ? 1 : axis;
    }

    /**
     * The previewed Move tool offset including a drag in progress, zero when nothing is pending, or null outside it.
     */
    BlockPos moveOffset(int x, int y) {
        return placing.getAsBoolean() ? null : dragOffset(x, y);
    }

    /** The pinned paste's anchor including a drag in progress, or null when no paste is pinned. */
    BlockPos pasteAnchor(int x, int y) {
        BlockPos drag = placing.getAsBoolean() ? dragOffset(x, y) : null;
        return drag == null ? null : state.pasteAnchor.add(drag);
    }

    /** The pending offset plus a drag in progress, or null when nothing can be dragged. */
    private BlockPos dragOffset(int x, int y) {
        Cuboid blocks = movableBounds();
        if (blocks == null) return null;
        BlockPos pending = pending();
        if (!gizmo.dragging() || gizmo.rotatingAxis() >= 0) return pending;
        Cuboid from = new Cuboid(blocks.min.add(pending), blocks.max.add(pending));
        return limitMove(blocks, pending.add(gizmo.offset(scene, from, x, y, game.theWorld.getHeight())));
    }

    /** The Move tool's pending offset. A paste moves its anchor instead, so nothing is pending on top of it. */
    private BlockPos pending() {
        return placing.getAsBoolean() || state.moveOffset == null ? new BlockPos(0, 0, 0) : state.moveOffset;
    }

    void moveTo(BlockPos point) {
        Cuboid blocks = movableBounds();
        if (point != null && blocks != null) place(limitMove(blocks, point.add(blocks.min.times(-1))));
    }

    private void shiftMove(Cuboid blocks, int dx, int dy, int dz) {
        place(limitMove(blocks, pending().add(new BlockPos(dx, dy, dz))));
    }

    /** Keeps a dragged offset client-side: it moves the paste anchor, or sets the Move offset where zero is none. */
    private void place(BlockPos offset) {
        if (placing.getAsBoolean()) state.pasteHistory.move(state.pasteAnchor.add(offset));
        else state.moveOffset = offset.x == 0 && offset.y == 0 && offset.z == 0 ? null : offset;
    }

    private BlockPos limitMove(Cuboid blocks, BlockPos offset) {
        int y = Math.max(-blocks.min.y, Math.min(game.theWorld.getHeight() - 1 - blocks.max.y, offset.y));
        return new BlockPos(clampMove(offset.x), clampMove(y), clampMove(offset.z));
    }

    private static int clampMove(int distance) {
        return Math.max(-Move.MAX_DISTANCE, Math.min(Move.MAX_DISTANCE, distance));
    }

    private static Vec3 center(Cuboid box, BlockPos offset) {
        BlockPos shift = offset == null ? new BlockPos(0, 0, 0) : offset;
        return Vec3.createVectorHelper(
            (box.min.x + box.max.x + 1) / 2.0 + shift.x,
            (box.min.y + box.max.y + 1) / 2.0 + shift.y,
            (box.min.z + box.max.z + 1) / 2.0 + shift.z);
    }

    private boolean centeredShape() {
        return state.pathMode || !state.editingSection() && state.shape.anchor() != Anchor.MIN_CORNER;
    }

    private Vec3 shapePivot(BlockPos pin) {
        if (state.editingSection()) return center(state.shapeBounds(pin), null);
        if (state.pathMode) return center(new Cuboid(pin, pin), null);
        Cuboid bounds = state.shape.bounds(pin);
        if (shapeTurnable()) {
            BlockPos pivot = state.frame.landed(bounds, state.shapeTurn);
            return pivot == null ? center(state.shapeTurn.apply(bounds, bounds), null) : cellCenter(pivot);
        }
        Anchor anchor = state.shape.anchor();
        double x = anchor == Anchor.MIN_CORNER ? bounds.min.x : (bounds.min.x + bounds.max.x + 1) / 2.0;
        double y = anchor == Anchor.CENTER ? (bounds.min.y + bounds.max.y + 1) / 2.0 : bounds.min.y;
        double z = anchor == Anchor.MIN_CORNER ? bounds.min.z : (bounds.min.z + bounds.max.z + 1) / 2.0;
        return Vec3.createVectorHelper(x, y, z);
    }

    BlockPos shapePreview(int x, int y) {
        return editableShape() != null ? pinPreview(x, y) : state.shapePin;
    }

    /** The active pin including a drag in progress. */
    BlockPos pinPreview(int x, int y) {
        BlockPos pin = pinBeforeDrag != null ? pinBeforeDrag : editablePin();
        return gizmo.dragging() && pin != null && gizmo.rotatingAxis() < 0
            ? gizmo.preview(scene, pin, x, y, game.theWorld.getHeight())
            : pin;
    }

    Cuboid selectionPreview(int x, int y) {
        if (resize != null && resize.shape == null) return resized(x, y);
        Cuboid box = editableBox();
        return gizmo.dragging() && box != null ? gizmo.preview(scene, box, x, y, game.theWorld.getHeight()) : null;
    }
}
