package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.Test;

import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.PathSurface;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.ShapeRepeat.Direction;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;

public class BuildActionsTest {

    private final EditorState state = new EditorState();
    private final Backend backend = new Backend();
    private final BuildActions actions = new BuildActions(state, backend, () -> 4);

    private void beginUndo() {
        var timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Place", 2)), 1, -1);
        backend.finish(new BuildResult("Placed", timeline, null, true));
        actions.undo();
        assertEquals(new BuildRequest.Navigate(0), backend.request);
    }

    @Test
    public void undoRestoresMaskedPathWithPinHistoryAsANewPlacement() {
        state.tool(Tool.SHAPE);
        state.setPathMode(true);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.globalMask.air = true;
        state.addPathPoint(new BlockPos(0, 1, 0));
        state.addPathPoint(new BlockPos(3, 1, 0));
        state.setFocusedPinRadius(2);
        var pins = state.pathPoints;
        actions.placeShape();
        beginUndo();
        assertFalse(state.shapePinned());
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertEquals(pins, state.pathPoints);
        assertFalse(state.revisingShape);
        assertTrue(actions.canPlaceShape());
        state.navigatePins(true);
        assertEquals(
            BlockPath.Pin.INHERIT,
            state.focusedPathPin()
                .radius());
    }

    @Test
    public void delayedUndoDoesNotReplaceNewShape() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.shapePin = new BlockPos(0, 1, 0);
        actions.placeShape();
        beginUndo();
        BlockPos newer = state.shapePin = new BlockPos(3, 1, 0);
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertSame(newer, state.shapePin);
    }

    @Test
    public void undoOfARevisionKeepsTheOriginalBuildAsItsTarget() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.shapePin = new BlockPos(0, 1, 0);
        actions.placeShape();
        long original = ((BuildRequest.PlaceShape) backend.request).shapeId();
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        actions.reopenShape();
        BlockPos second = state.shapePin = new BlockPos(2, 1, 0);
        actions.placeShape();
        beginUndo();
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertEquals(second, state.shapePin);
        assertTrue(state.revisingShape);
        actions.placeShape();
        assertEquals(original, ((BuildRequest.PlaceShape) backend.request).revisionOf());
    }

    @Test
    public void undoReusesThePlantingSeed() {
        state.tool(Tool.VEGETATION);
        BlockPos at = new BlockPos(0, 1, 0);
        state.selection.commit(new Cuboid(at, at), false);
        var original = actions.planting();
        actions.plant();
        beginUndo();
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertEquals(original, actions.planting());
    }

    @Test
    public void undoRestoresMoveSourceAndOffset() {
        state.tool(Tool.MOVE);
        BlockPos start = new BlockPos(1, 1, 1);
        state.selection.commit(new Cuboid(start, start), false);
        BlockPos offset = state.moveOffset = new BlockPos(2, 0, 0);
        actions.move();
        beginUndo();
        assertFalse(state.movePending());
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertEquals(start, state.selection.activeBox().min);
        assertEquals(offset, state.moveOffset);
        assertTrue(actions.canMove());
    }

    @Test
    public void undoKeepsFillEditable() {
        state.tool(Tool.FILL);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.selection.commit(new Cuboid(new BlockPos(0, 1, 0), new BlockPos(3, 1, 0)), false);
        actions.fill();
        beginUndo();
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertFalse(state.original);
        assertTrue(actions.canFill());
    }

    @Test
    public void maskedSurfaceRequiresFreshPreviewAfterThicknessChange() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 1, 0));
        state.addPathPoint(new BlockPos(6, 1, 0));
        state.addPathPoint(new BlockPos(0, 1, 4));
        state.addPathPoint(new BlockPos(6, 1, 4));
        state.globalMask.air = true;
        assertFalse(actions.canPlaceShape());
        state.previewMaskedDeck(state.pathCells(4));
        assertTrue(actions.canPlaceShape());
        state.path = state.path.withSurface(new PathSurface(2, 2));
        assertFalse(actions.canPlaceShape());
        var preview = state.pathCells(4);
        preview.remove(new BlockPos(0, 1, 0));
        state.previewMaskedDeck(preview);
        actions.placeShape();
        var masked = (BuildRequest.Masked) backend.request;
        var request = (BuildRequest.PlaceShape) masked.edit();
        assertEquals(List.copyOf(preview.keySet()), request.blocks());

        state.path = state.path.withSurface(new PathSurface(2, 3));
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        assertEquals(4, state.pathPoints.size());
        assertEquals(new PathSurface(2, 3), state.path.surface());
    }

    @Test
    public void surfacePinsAndMaterialsRoundTripThroughPlacementAndRecipe() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        Material brick = new Material("Bricks", "minecraft:brick_block", 0, null);
        state.addPathPoint(new BlockPos(0, 1, 0));
        state.addPathPoint(new BlockPos(6, 1, 0));
        state.addPathPoint(new BlockPos(0, 1, 4));
        assertFalse(actions.canPlaceShape());
        state.addPathPoint(new BlockPos(6, 2, 4));
        state.setFocusedPinMaterial(brick);
        assertFalse(state.splitPath(2, new BlockPos(3, 1, 2), 0.5));
        assertTrue(state.splitPath(1, new BlockPos(3, 2, 0), 0.5));
        assertEquals(
            3,
            state.path.surface()
                .split());
        state.navigatePins(true);
        assertEquals(
            2,
            state.path.surface()
                .split());
        state.navigatePins(false);
        assertEquals(
            3,
            state.path.surface()
                .split());
        state.path = state.path.withSurface(new PathSurface(3, 2))
            .withCurve(BlockPath.Curve.SMOOTH);
        var preview = state.pathCells(4);
        assertTrue(actions.canPlaceShape());
        actions.placeShape();
        var request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(List.copyOf(preview.keySet()), request.blocks());
        assertEquals(
            brick.block(),
            request.variants()
                .get(new BlockPos(6, 2, 4)));
        var design = new BuildTimeline.Design(18, request.recipe(), List.of());
        EditorState restored = new EditorState();
        BuildRecipe.decode(design, List.of(state.material, brick), 4)
            .restore(restored);
        assertEquals(state.path, restored.path);
        assertEquals(state.pathPoints, restored.pathPoints);
        assertEquals(preview, restored.pathCells(4));
    }

    @Test
    public void trimmedWallKeepsExactRotatedVariantsAroundAnOpening() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Brick", "minecraft:brick_block", 0, null);
        Material accent = state.shapeTrim = new Material("Birch", "minecraft:planks", 2, null);
        state.shape = new Shape(Shape.Type.WINDOW_WALL, Shape.Fill.HOLLOW, Shape.Anchor.BASE_CENTER, 7, 4, 1);
        BlockPos at = state.shapePin = new BlockPos(4, 0, 7);
        state.shapeRepeat = new ShapeRepeat(3, Direction.WEST, 2, 2);
        state.shapeTurn = BlockTransform.NONE.rotated(1, -1);
        actions.placeShape();
        var request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(
            28,
            request.variants()
                .size());
        assertEquals(
            state.shapeRepeat.trimBlocks(state.shape, at, state.shapeTurn),
            request.variants()
                .keySet());
        assertTrue(
            request.variants()
                .values()
                .stream()
                .allMatch(accent.block()::equals));
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        state.shapeTrim = null;
        actions.reopenShape();
        assertSame(accent, state.shapeTrim);
    }

    @Test
    public void detachReleasesOneRotatedBayAndProtectsItsSpaceAfterReloadAndShrink() {
        state.tool(Tool.SHAPE);
        Material brick = state.material = new Material("Brick", "minecraft:brick_block", 0, null);
        BlockPos at = state.shapePin = new BlockPos(4, 0, 7);
        ShapeRepeat full = state.shapeRepeat = new ShapeRepeat(3, Direction.WEST, 2);
        state.shapeTurn = BlockTransform.NONE.rotated(1, -1);
        List<BlockPos> preview = state.shapeBlocks(at, 4);
        actions.placeShape();
        var original = (BuildRequest.PlaceShape) backend.request;
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        actions.reopenShape();
        assertTrue(state.detachable());
        state.shapeRepeat = full.resized(2);
        state.detachBay(1);
        assertFalse(state.detaching());
        state.shapeRepeat = full;
        state.detachBay(2);
        assertTrue(state.detaching());
        actions.placeShape();
        var detach = (BuildRequest.DetachSection) backend.request;
        assertEquals(original.shapeId(), detach.revisionOf());
        assertEquals(preview.subList(27, 54), detach.detached());
        backend.finish(new BuildResult("Detached", BuildTimeline.EMPTY, null, false));
        assertFalse(state.shapePinned());
        actions.reopenShape();
        assertFalse(state.detachable());
        assertEquals(full.withOpening(2), state.shapeRepeat);
        state.shapeRepeat = full;
        assertFalse(actions.canPlaceShape());
        state.shapeRepeat = ShapeRepeat.SINGLE;
        assertTrue(actions.canPlaceShape());
        String recipe = BuildRecipe.encode(state, 4);
        assertFalse(recipe.isEmpty());
        BuildRecipe.decode(new BuildTimeline.Design(10, recipe, List.of()), List.of(brick), 4)
            .restore(state);
        assertTrue(actions.canPlaceShape());
        state.shapeRepeat = full;
        assertFalse(actions.canPlaceShape());
        assertTrue(
            state.repeatProblem(at, 4)
                .contains("detached"));
        assertNull(BuildRecipe.decode(new BuildTimeline.Design(10, "D1:bad:" + recipe, List.of()), List.of(brick), 4));
        assertNull(
            BuildRecipe.decode(new BuildTimeline.Design(10, "D1:0,0,0,4,1,7:" + recipe, List.of()), List.of(brick), 4));
    }

    @Test
    public void sectionCaptureLeavesClipboardAloneAndProtectsOriginalCells() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        Material granite = new Material("Granite", "example:rock", 3, null);
        BlockPos top = new BlockPos(0, 1, 0);
        BlockClipboard prior = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, brick.block())));
        BlockClipboard source = new BlockClipboard(
            top,
            List.of(new BlockClipboard.Cell(zero, brick.block()), new BlockClipboard.Cell(top, granite.block())));
        actions.loadClipboard(prior);
        state.selection.commit(new Cuboid(zero, top), false);
        actions.repeatSelection(List.of(brick, granite), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        assertSame(prior, actions.clipboard());
        assertTrue(state.editingSection());
        assertFalse(ToolPreferences.canSavePreset(state));
        BlockPos pin = state.shapePin;
        state.shapePin = zero;
        assertFalse(actions.canPlaceShape());
        state.shapePin = pin;
        assertTrue(actions.canPlaceShape());
        actions.placeShape();
        BuildRequest.PlaceShape edit = (BuildRequest.PlaceShape) backend.request;
        assertEquals(
            4,
            edit.blocks()
                .size());
        assertEquals(
            granite.block(),
            edit.variants()
                .get(pin.add(top)));
        assertTrue(
            edit.recipe()
                .startsWith(SectionRecipe.PREFIX));
        assertNull(BuildRecipe.decode(new BuildTimeline.Design(1, edit.recipe(), List.of()), List.of(brick), 4));
        state.discardShapePreview();
        assertFalse(state.editingSection());
        assertEquals(ShapeRepeat.SINGLE, state.shapeRepeat);
    }

    @Test
    public void renamedRoleReopensAtTheNewVersionWithoutTerrainChanges() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        BlockClipboard source = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, brick.block())));
        state.selection.commit(new Cuboid(zero, zero), false);
        actions.repeatSelection(List.of(brick), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        actions.placeShape();
        var original = (BuildRequest.PlaceShape) backend.request;
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        actions.reopenShape();
        state.renameSectionRole(brick.block(), "Wall");
        actions.placeShape();
        var rename = (BuildRequest.PlaceShape) backend.request;
        assertEquals(original.shapeId(), rename.revisionOf());
        assertEquals(original.blocks(), rename.blocks());
        assertFalse(
            original.recipe()
                .equals(rename.recipe()));
        var timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Update recipe", 0)), 1, -1);
        backend.finish(new BuildResult("Updated", timeline, null, false, BuildResult.Outcome.COMPLETED));
        assertFalse(actions.terrainChanged());
        assertTrue(actions.canRecoverResult());
        assertFalse(state.shapePinned());
        actions.reopenShape();
        assertEquals(
            "Wall",
            state.section()
                .roles()
                .get(brick.block()));
        actions.placeShape();
        assertEquals(rename.shapeId(), ((BuildRequest.PlaceShape) backend.request).revisionOf());
    }

    @Test
    public void repeatUsesTheStackSpacingAndPausesWithoutReleasingTheSource() {
        BlockPos zero = new BlockPos(0, 0, 0);
        BlockPos step = new BlockPos(0, 0, 4);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        var source = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, brick.block())));
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(zero, zero), false);
        state.setStackStep(step);
        state.setStackCopies(3);
        actions.repeatSelection(
            List.of(brick),
            () -> true,
            () -> state.tool(Tool.SHAPE),
            bounds -> { throw new AssertionError("Stack already frames this view"); });
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        state.renameSectionRole(brick.block(), "Post");
        state.tool(Tool.STACK);
        assertFalse(state.editingSection());
        assertTrue(state.pausedBuild());
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.tool(Tool.BOX);
        state.tool(Tool.SHAPE);
        assertTrue(state.canReturnToStack());
        assertEquals(new ShapeRepeat(3, Direction.SOUTH, 3), state.shapeRepeat);
        assertEquals(step, state.shapePin);
        assertEquals(
            "Post",
            state.section()
                .roles()
                .get(brick.block()));
        state.navigateMaterials(true);
        assertTrue(
            state.section()
                .roles()
                .isEmpty());
        state.shapePin = zero;
        assertFalse(actions.canPlaceShape());
        state.discardShapePreview();
        state.tool(Tool.BOX);
        state.tool(Tool.SHAPE);
        assertFalse(state.editingSection());
        assertFalse(state.pausedBuild());
    }

    @Test
    public void linkedStackKeepsEveryPreviewDestinationIncludingEmptyMargins() {
        BuildActions builds = new BuildActions(state, backend, () -> 256);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        BlockPos origin = new BlockPos(-17, 64, 12);
        BlockPos extent = new BlockPos(1, 2, 3);
        BlockPos cell = new BlockPos(1, 0, 2);
        BlockClipboard source = new BlockClipboard(extent, List.of(new BlockClipboard.Cell(cell, brick.block())));
        state.selection.commit(new Cuboid(origin, origin.add(extent)), false);
        Map<Direction, BlockPos> steps = Map.of(
            Direction.EAST,
            new BlockPos(4, 0, 0),
            Direction.WEST,
            new BlockPos(-4, 0, 0),
            Direction.UP,
            new BlockPos(0, 5, 0),
            Direction.DOWN,
            new BlockPos(0, -5, 0),
            Direction.SOUTH,
            new BlockPos(0, 0, 6),
            Direction.NORTH,
            new BlockPos(0, 0, -6));
        steps.forEach((direction, step) -> {
            state.tool(Tool.STACK);
            state.setStackStep(step);
            state.setStackCopies(3);
            Set<BlockPos> expected = new HashSet<>();
            for (BlockPos offset : state.stackOffsets(step)) expected.add(
                origin.add(offset)
                    .add(cell));
            assertEquals("", builds.linkStackProblem());
            builds.linkStack(List.of(brick), () -> true, () -> state.tool(Tool.SHAPE));
            assertTrue(backend.request instanceof BuildRequest.Copy);
            backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
            assertEquals(origin.add(step), state.shapePin);
            assertEquals(new ShapeRepeat(3, direction, 2), state.shapeRepeat);
            assertEquals(
                expected,
                state.sectionCells(state.shapePin, 256)
                    .keySet());
            assertTrue(builds.canPlaceShape());
            state.discardShapePreview();
        });
    }

    @Test
    public void linkRejectsStackOptionsThatSectionsCannotRepresent() {
        BlockPos zero = new BlockPos(0, 0, 0);
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(zero, new BlockPos(1, 0, 0)), false);
        assertEquals("", actions.linkStackProblem());
        state.stackBothSides = true;
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.stackBothSides = false;
        state.stackSkipAir = false;
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.stackSkipAir = true;
        state.entities = Entities.INCLUDE;
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.entities = Entities.SKIP;
        state.globalMask.air = true;
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.globalMask.clear();
        state.settleEdits = true;
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.settleEdits = false;
        state.symmetry = new Symmetry(zero, 1);
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.symmetry = Symmetry.OFF;
        state.distributeTo(new BlockPos(6, 0, 0));
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.setStackStep(new BlockPos(2, 0, 1));
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.setStackStep(new BlockPos(-1, 0, 0));
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.setStackStep(new BlockPos(ShapeRepeat.MAX_GAP + 3, 0, 0));
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        state.setStackStep(new BlockPos(ShapeRepeat.MAX_GAP + 2, 0, 0));
        assertEquals("", actions.linkStackProblem());
        BlockPos extra = new BlockPos(4, 0, 0);
        state.selection.commit(new Cuboid(extra, extra), true);
        assertFalse(
            actions.linkStackProblem()
                .isEmpty());
        actions.linkStack(List.of(), () -> true, () -> state.tool(Tool.SHAPE));
        assertNull(backend.request);
    }

    @Test
    public void pendingLinkCancelsOnSettingsChangesAndRejectsCapturedEntities() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        Cuboid box = new Cuboid(zero, zero);
        state.tool(Tool.STACK);
        state.selection.commit(box, false);
        BlockClipboard.Cell cell = new BlockClipboard.Cell(zero, brick.block());
        BlockClipboard source = new BlockClipboard(zero, List.of(cell));
        Runnable link = () -> actions.linkStack(List.of(brick), () -> true, () -> state.tool(Tool.SHAPE));
        for (Runnable change : List.<Runnable>of(
            () -> state.setStackCopies(2),
            () -> state.setStackStep(new BlockPos(-1, 0, 0)),
            () -> state.blockEntities = BlockEntities.SKIP,
            () -> state.stackSelectResult = true,
            () -> state.stackBothSides = true)) {
            link.run();
            change.run();
            backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
            assertEquals(Tool.STACK, state.tool);
            assertFalse(state.editingSection());
        }
        state.stackBothSides = false;
        link.run();
        BlockClipboard.Builder builder = new BlockClipboard.Builder();
        builder.add(cell);
        BlockClipboard entities = builder
            .build(zero, List.of(box), List.of(new BlockClipboard.Entity(0, 0, 0, new byte[1])));
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, entities));
        assertEquals(BuildResult.Outcome.BLOCKED, actions.outcome());
        assertEquals(Tool.STACK, state.tool);
        assertNull(actions.clipboard());
    }

    @Test
    public void changedSelectionAndMissingMaterialsLeaveEditorUntouched() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        BlockClipboard source = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, brick.block())));
        state.tool(Tool.BOX);
        state.selection.commit(new Cuboid(zero, zero), false);
        actions.repeatSelection(List.of(brick), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        state.selection.clear();
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        assertEquals(Tool.BOX, state.tool);
        assertNull(actions.clipboard());
        state.selection.commit(new Cuboid(zero, zero), false);
        actions.repeatSelection(List.of(), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        assertEquals(BuildResult.Outcome.BLOCKED, actions.outcome());
        assertEquals(Tool.BOX, state.tool);
        assertNull(actions.clipboard());
    }

    @Test
    public void repeatRejectsPartialOrUneditablePlacementsBeforeSubmitting() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        BlockPos at = state.shapePin = new BlockPos(-1, 1, 2);
        state.shapeRepeat = new ShapeRepeat(2, Direction.UP, 0);
        assertFalse(actions.canPlaceShape());
        assertNull(state.shapeBlocks(at, 4));
        state.shapeRepeat = new ShapeRepeat(2, Direction.EAST, 0);
        state.selection.commit(new Cuboid(at, at), false);
        assertFalse(actions.canPlaceShape());
        state.toggleShapeClipping();
        assertTrue(actions.canPlaceShape());
        state.settleEdits = true;
        assertFalse(actions.canPlaceShape());
        state.settleEdits = false;
        state.globalMask.air = true;
        assertFalse(actions.canPlaceShape());
        state.globalMask.clear();
        state.symmetry = new Symmetry(at, 1);
        assertFalse(actions.canPlaceShape());
        state.symmetry = Symmetry.OFF;
        state.shapeRepeat = new ShapeRepeat(5_000, Direction.EAST, 0);
        assertFalse(actions.canPlaceShape());
        actions.placeShape();
        assertNull(backend.request);
        state.shapeRepeat = new ShapeRepeat(2, Direction.EAST, 0);
        state.material = new Material("Oversized", "a".repeat(BuildRequest.PlaceShape.MAX_RECIPE), 0, null);
        actions.placeShape();
        assertNull(backend.request);
        assertEquals(BuildResult.Outcome.BLOCKED, actions.outcome());
    }

    @Test
    public void repeatReopensAsOneVersionAndCopiesAreIndependent() {
        state.tool(Tool.SHAPE);
        Material stone = state.material = new Material("Stone", "minecraft:stone", 0, null);
        BlockPos at = state.shapePin = new BlockPos(4, 0, 7);
        ShapeRepeat repeat = state.shapeRepeat = new ShapeRepeat(3, Direction.WEST, 2);
        state.shapeTurn = BlockTransform.NONE.rotated(1, -1);
        List<BlockPos> preview = state.shapeBlocks(at, 4);
        assertSame(preview, state.shapeBlocks(at, 4));
        actions.placeShape();
        var original = (BuildRequest.PlaceShape) backend.request;
        assertEquals(preview, original.blocks());
        assertFalse(
            original.recipe()
                .isEmpty());
        assertTrue(original.shapeId() > 0);
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        state.shapeRepeat = ShapeRepeat.SINGLE;
        actions.reopenShape();
        assertEquals(repeat, state.shapeRepeat);
        state.shapeRepeat = ShapeRepeat.SINGLE;
        actions.placeShape();
        var revision = (BuildRequest.PlaceShape) backend.request;
        assertEquals(original.shapeId(), revision.revisionOf());
        assertEquals(preview.subList(0, 27), revision.blocks());
        String reason = "The original pier changed";
        backend.finish(
            new BuildResult(
                reason,
                BuildTimeline.EMPTY,
                null,
                false,
                BuildResult.Outcome.BLOCKED,
                new BlockPos(-5, 1, 7)));
        assertEquals(new BlockPos(-5, 1, 7), state.shapeConflict);
        assertFalse(actions.canPlaceShape());
        state.discardShapePreview();
        assertNull(state.shapeConflict);
        var design = new BuildTimeline.Design(original.shapeId(), original.recipe(), List.of(at));
        var loaded = new BuildResult("", new BuildTimeline(List.of(), 0, -1, List.of(design)), null);
        List<Cuboid> frames = new ArrayList<>();
        actions.openSaved(original.shapeId() + 1, List.of(stone), false, () -> true, () -> {}, frames::add);
        backend.finish(loaded);
        assertFalse(state.shapePinned());
        actions.openSaved(original.shapeId(), List.of(stone), true, () -> true, () -> {}, frames::add);
        backend.finish(loaded);
        assertEquals(1, frames.size());
        assertEquals(new BlockPos(-7, 0, 6), frames.get(0).min);
        assertEquals(new BlockPos(5, 2, 8), frames.get(0).max);
        assertEquals(repeat, state.shapeRepeat);
        assertTrue(state.revisionAir.isEmpty());
        assertFalse(actions.canPlaceShape());
        state.shapePin = new BlockPos(9, 0, 7);
        assertFalse(actions.canPlaceShape());
        state.shapePin = new BlockPos(4, 0, 17);
        assertTrue(actions.canPlaceShape());
        actions.placeShape();
        var copy = (BuildRequest.PlaceShape) backend.request;
        assertFalse(copy.revise());
        assertTrue(copy.shapeId() != original.shapeId());
        assertEquals(
            preview.size(),
            copy.blocks()
                .size());
    }

    @Test
    public void fillCapturesSelectionAndBlockVariantWithoutAnIcon() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        state.selection.commit(box, false);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 2, null);
        actions.fill();

        state.selection.clear();
        state.material = null;
        BuildRequest.Fill fill = (BuildRequest.Fill) backend.request;
        assertEquals(Collections.singletonList(box), fill.selection());
        assertEquals(
            Collections.singletonList(
                new OutputPattern.Entry(
                    new BuildRequest.Material(new BlockVariant("minecraft:stonebrick", 2), "Stone bricks"),
                    1)),
            fill.pattern()
                .entries());
        assertEquals("Checking world edit…", actions.status());

        BuildTimeline timeline = new BuildTimeline(
            Collections.singletonList(new BuildTimeline.Entry("Fill", 2)),
            1,
            -1);
        backend.finish(new BuildResult("Filled 2 blocks", timeline, null));
        assertEquals("Filled 2 blocks", actions.status());
        assertSame(timeline, actions.timeline());
        actions.undo();
        assertEquals(new BuildRequest.Navigate(0), backend.request);
        assertEquals("Undoing edit…", actions.status());

        backend.finish(new BuildResult("Undid 2 blocks", new BuildTimeline(timeline.entries, 0, -1), null));
        actions.redo();
        assertEquals(new BuildRequest.Navigate(1), backend.request);
        assertEquals("Redoing edit…", actions.status());
    }

    @Test
    public void fillOnlyCompletesForAChangedSuccessfulResult() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 2, null);
        BuildTimeline timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 1)), 1, -1);
        actions.fill();
        backend.finish(new BuildResult("Filled", timeline, null, true));
        assertTrue(actions.completedFill());
        assertTrue(actions.canRecoverResult());
        actions.recoverResult();
        assertEquals(new BuildRequest.Navigate(0), backend.request);
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertFalse(actions.completedFill());
        for (BuildResult.Outcome outcome : BuildResult.Outcome.values()) {
            actions.fill();
            backend.finish(new BuildResult("No fill", timeline, null, outcome == BuildResult.Outcome.PARTIAL, outcome));
            assertFalse(outcome.name(), actions.completedFill());
        }
    }

    @Test
    public void switchingToolsDuringStopKeepsPartialRecoverySeparateFromReadiness() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), false);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 2, null);
        actions.fill();
        assertTrue(actions.canStop());
        actions.stop();
        state.tool(Tool.MOVE);
        assertFalse(actions.canStop());
        assertEquals("Stopping at the next server tick…", actions.status(false));

        BuildTimeline timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 1)), 1, -1);
        backend.finish(new BuildResult("Stopped after 1 block", timeline, null, true, BuildResult.Outcome.PARTIAL));
        assertEquals("Stopped after 1 block", actions.resultMessage());
        assertEquals("", actions.status(false));
        assertFalse(actions.canMove());
        assertTrue(actions.canRecoverResult());
        actions.recoverResult();
        assertEquals(new BuildRequest.Navigate(0), backend.request);
        assertEquals("Undoing edit…", actions.status(false));
    }

    @Test
    public void cleanupSnapshotsSelectedRegionsAndIgnoresTheBlockMask() {
        state.tool(Tool.CLEANUP);
        state.cleanupKinds.remove(BuildRequest.Cleanup.Kind.EXPERIENCE);
        actions.cleanup();
        assertNull(backend.request);

        Cuboid region = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 1, 2));
        state.selection.commit(region, false);
        state.globalMask.air = true;
        actions.cleanup();
        state.selection.clear();
        assertEquals(
            new BuildRequest.Cleanup(List.of(region), Set.of(BuildRequest.Cleanup.Kind.ITEMS)),
            backend.request);
    }

    @Test
    public void architecturePasteProtectsEquipmentAndRestoresExactClipboardUntilNextLoad() {
        BlockPos first = new BlockPos(0, 0, 0);
        BlockPos tile = new BlockPos(1, 0, 0);
        BlockPos missing = new BlockPos(3, 0, 0);
        BlockPos end = new BlockPos(4, 0, 0);
        BlockClipboard.Cell wall = new BlockClipboard.Cell(first, new BlockVariant("mod:wall", 2));
        BlockClipboard source = BlockClipboard.restored(
            end,
            List.of(wall, new BlockClipboard.Cell(tile, new BlockVariant("mod:wall", 3))),
            List.of(new Cuboid(first, tile), new Cuboid(missing, end)),
            Set.of(missing),
            List.of(new BlockClipboard.Entity(0, 0, 0, new byte[] { 1 })));
        actions.loadClipboard(source);
        assertFalse(actions.toggleArchitecture(block -> false));
        assertSame(source, actions.clipboard());
        assertFalse(actions.architectureOnly());
        assertTrue(actions.toggleArchitecture(block -> block.metadata() == 2));
        BlockClipboard shell = actions.clipboard();
        assertTrue(actions.canRestoreOriginal());
        assertSame(shell, state.pathSource);
        assertEquals(source.region, shell.region);
        assertEquals(end, shell.extent);
        assertEquals(List.of(wall), shell.cells);
        assertEquals(Set.of(tile, missing), shell.omitted);
        assertTrue(shell.entities.isEmpty());
        state.pasteAir = true;
        state.entities = Entities.INCLUDE;
        state.globalMask.minY = 0;
        assertTrue(actions.paste(first));
        BuildRequest.Masked protectedPaste = (BuildRequest.Masked) backend.request;
        assertEquals(state.pasteMask(), protectedPaste.mask());
        assertTrue(
            protectedPaste.mask()
                .skipDevices());
        assertEquals(
            Integer.valueOf(0),
            protectedPaste.mask()
                .minY());
        assertFalse(state.globalMask.skipDevices);
        BuildRequest.Paste paste = (BuildRequest.Paste) protectedPaste.edit();
        assertSame(shell, paste.clipboard());
        assertTrue(paste.pasteAir());
        assertEquals(BlockEntities.SKIP, paste.blockEntities());
        assertEquals(Entities.SKIP, paste.entities());
        backend.finish(new BuildResult("Pasted", BuildTimeline.EMPTY, null, true));
        assertTrue(actions.toggleArchitecture(block -> false));
        assertSame(source, actions.clipboard());
        assertEquals(1, source.entities.size());
        assertEquals(Set.of(missing), source.omitted);
        assertEquals(state.globalMask.mask(), state.pasteMask());
        assertEquals(BlockEntities.WITH_DATA, state.pasteBlockEntities());
        assertEquals(Entities.INCLUDE, state.pasteEntities());
        assertTrue(state.pasteAir);
        state.unmasked.add(state.tool);
        assertTrue(actions.toggleArchitecture(block -> true));
        assertTrue(
            state.pasteMask()
                .skipDevices());
        assertNull(
            state.pasteMask()
                .minY());
        assertNull(state.mask());
        actions.loadClipboard(shell);
        assertTrue(actions.architectureOnly());
        assertFalse(actions.canRestoreOriginal());
        assertFalse(actions.toggleArchitecture(block -> true));
        assertSame(shell, actions.clipboard());
        assertTrue(actions.paste(first));
        BuildRequest.Masked reloaded = (BuildRequest.Masked) backend.request;
        assertTrue(
            reloaded.mask()
                .skipDevices());
        assertNull(
            reloaded.mask()
                .minY());
        BuildRequest.Paste edit = (BuildRequest.Paste) reloaded.edit();
        assertTrue(edit.pasteAir());
        assertEquals(BlockEntities.SKIP, edit.blockEntities());
        assertEquals(Entities.SKIP, edit.entities());
        backend.finish(new BuildResult("Pasted", BuildTimeline.EMPTY, null, true));
        actions.loadClipboard(source);
        assertNull(state.pasteMask());
        assertFalse(actions.architectureOnly());
        assertFalse(actions.canRestoreOriginal());
        assertEquals(BlockEntities.WITH_DATA, state.pasteBlockEntities());
        assertEquals(Entities.INCLUDE, state.pasteEntities());
    }

    @Test
    public void cycleBlockPlacesTheNextMetadataOfTheAimedBlockAndWraps() {
        actions.cycleBlock();
        assertNull(backend.request);

        BlockPos at = new BlockPos(1, 2, 3);
        state.target = new EditorState.Target(at, "Wool", "minecraft:wool", 15);
        actions.cycleBlock();
        assertEquals(
            new BuildRequest.PlaceShape(
                List.of(at),
                new BuildRequest.Material(new BlockVariant("minecraft:wool", 0), "Wool #0")),
            backend.request);
    }

    @Test
    public void radiusCleanupUsesTheAimedPinOrTheViewerAndClampsToTheWorld() {
        state.tool(Tool.CLEANUP);
        state.cleanupRadiusMode = true;
        state.cleanupRadius = 4;
        actions.cleanup();
        assertNull(backend.request);

        state.viewer = new BlockPos(10, 2, 10);
        actions.cleanup();
        Cuboid area = ((BuildRequest.Cleanup) backend.request).selection()
            .get(0);
        assertEquals(new BlockPos(6, 0, 6), area.min);
        assertEquals(new BlockPos(14, 3, 14), area.max);
    }

    @Test
    public void paintSnapshotsOneStrokeAndIgnoresEmptyStrokes() {
        state.tool(Tool.PAINT);
        state.material = new Material("Red wool", "minecraft:wool", 14, null);
        Set<BlockPos> targets = new HashSet<>();
        actions.paint(targets);
        assertNull(backend.request);

        BlockPos target = new BlockPos(-16, 3, 5);
        targets.add(target);
        state.paintBuried = true;
        actions.paint(targets);
        targets.clear();
        state.paintBuried = false;
        assertEquals(
            new BuildRequest.PaintStroke(
                Collections.singleton(target),
                new BuildRequest.Material(new BlockVariant("minecraft:wool", 14), "Red wool"),
                true),
            backend.request);
    }

    @Test
    public void terrainStrokesSnapshotTheBrushAndSelectionMask() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 9, 4));
        state.selection.commit(box, false);
        state.tool(Tool.SMOOTH);
        state.brushSize = 5;
        List<BlockPos> dabs = Collections.singletonList(new BlockPos(2, 6, 2));
        actions.sculpt(dabs);
        assertEquals(
            new BuildRequest.Sculpt(
                dabs,
                5,
                Brush.Footprint.CUBE,
                Terrain.Mode.SMOOTH,
                state.smoothPasses,
                true,
                Collections.singletonList(box),
                Terrain.Intent.KEEP),
            backend.request);

        backend.finish(new BuildResult("Changed 3 blocks", BuildTimeline.EMPTY, null, true));
        state.tool(Tool.SCULPT);
        state.sculptMode = Terrain.Mode.LOWER;
        state.sculptTaper = 42;
        state.sculptFalloff = Terrain.Falloff.FLAT;
        actions.sculpt(dabs);
        state.sculptFalloff = Terrain.Falloff.ROUND;
        BuildRequest.Sculpt lower = (BuildRequest.Sculpt) backend.request;
        assertEquals(Terrain.Mode.LOWER, lower.mode());
        assertEquals(Terrain.Falloff.FLAT, lower.falloff());
        assertEquals(state.sculptStrength, lower.strength());
        assertEquals(100, lower.taper());

        backend.finish(new BuildResult("Changed 3 blocks", BuildTimeline.EMPTY, null, true));
        actions.sculpt(dabs);
        state.sculptTaper = 100;
        assertEquals(42, ((BuildRequest.Sculpt) backend.request).taper());
    }

    @Test
    public void expressionsValidateBeforeSnapshottingTheSelection() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(4, 4, 4));
        state.selection.commit(box, false);
        state.tool(Tool.DEFORM);
        state.generateExpression = "x^2 + y^2 < ";
        assertEquals("Expected a value at column 13", actions.formulaProblem());
        state.generateExpression = "x^2 + y^2 < 1";
        assertEquals("Choose an output block", actions.formulaProblem());
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.generateHollow = true;
        actions.formula();
        BuildRequest.Formula generate = (BuildRequest.Formula) backend.request;
        assertEquals(Collections.singletonList(box), generate.selection());
        assertEquals("x^2 + y^2 < 1", generate.expression());
        assertTrue(generate.hollow());
        assertEquals(
            "Stone",
            generate.pattern()
                .label());

        backend.finish(new BuildResult("Changed 3 blocks", BuildTimeline.EMPTY, null, true));
        state.formulaMode = BuildRequest.Formula.Mode.DEFORM;
        state.coordinates = Expression.Coordinates.WORLD;
        actions.formula();
        BuildRequest.Formula deform = (BuildRequest.Formula) backend.request;
        assertEquals(state.deformExpression, deform.expression());
        assertEquals(Expression.Coordinates.WORLD, deform.coordinates());
        assertNull(deform.pattern());

        backend.finish(new BuildResult("Changed 3 blocks", BuildTimeline.EMPTY, null, true));
        state.formulaBrush = true;
        state.brushSize = 5;
        assertFalse(actions.canFormula());
        assertTrue(actions.canSculpt());
        List<BlockPos> dabs = Arrays.asList(new BlockPos(1, 1, 1), new BlockPos(2, 1, 1));
        actions.sculpt(dabs);
        BuildRequest.Formula stroke = (BuildRequest.Formula) backend.request;
        assertEquals(dabs, stroke.dabs());
        assertEquals(5, stroke.size());
        assertEquals(Collections.singletonList(box), stroke.selection());
    }

    @Test
    public void pasteUsesTheBackendClipboardAndKeepsItAfterCompletion() {
        BlockPos origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        actions.copy();
        assertTrue(backend.request instanceof BuildRequest.Copy);
        assertFalse(actions.canPaste());

        BlockClipboard clipboard = new BlockClipboard(
            origin,
            Collections.singletonList(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stonebrick", 2))));
        backend.finish(new BuildResult("Copied 1 block", BuildTimeline.EMPTY, clipboard));
        BlockPos anchor = new BlockPos(10, 2, 0);
        assertTrue(actions.paste(anchor));
        assertEquals(new BuildRequest.Paste(clipboard, anchor), backend.request);

        backend.finish(new BuildResult("Pasted 1 block", BuildTimeline.EMPTY, null, true));
        assertSame(clipboard, actions.clipboard());
    }

    @Test
    public void pasteCarriesItsTurnAndAirAndSelectsWhereTheCopiedRegionLanded() {
        BlockPos origin = new BlockPos(0, 0, 0);
        BlockClipboard clipboard = new BlockClipboard(
            new BlockPos(2, 0, 0),
            Collections.singletonList(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))),
            Collections.singletonList(new Cuboid(origin, new BlockPos(2, 0, 0))));
        state.selection.commit(new Cuboid(origin, origin), false);
        actions.copy();
        backend.finish(new BuildResult("Copied 1 block", BuildTimeline.EMPTY, clipboard));
        BlockTransform turn = BlockTransform.NONE.rotated(1, -1);
        state.pasteTransform = turn;
        state.pasteAir = true;
        state.pasteSelectResult = true;
        state.blockEntities = BlockEntities.BLOCK_ONLY;
        BlockPos anchor = new BlockPos(10, 5, 10);
        assertTrue(actions.paste(anchor));
        assertEquals(
            new BuildRequest.Paste(clipboard, anchor, turn, true, BlockEntities.BLOCK_ONLY, Entities.SKIP),
            backend.request);

        backend.finish(new BuildResult("Pasted 1 block", BuildTimeline.EMPTY, null, true));
        // A quarter turn about the span's middle stands the three-long row along Z.
        List<Cuboid> selected = state.selection.outlines();
        assertEquals(1, selected.size());
        assertEquals(new BlockPos(11, 5, 9), selected.get(0).min);
        assertEquals(new BlockPos(11, 5, 11), selected.get(0).max);
    }

    @Test
    public void stackSubmitsLargeSelectionsAndSnapshotsItsSettings() {
        BlockPos origin = new BlockPos(0, 0, 0);
        Cuboid box = new Cuboid(origin, new BlockPos(63, 3, 63));
        state.tool(Tool.STACK);
        state.selection.commit(box, false);
        state.stackStep = new BlockPos(0, 0, -64);
        state.stackSkipAir = false;
        state.stackCopies = 3;
        state.blockEntities = BlockEntities.SKIP;
        actions.stack();
        state.selection.clear();
        state.stackStep = new BlockPos(0, 4, 0);
        state.stackSkipAir = true;
        state.blockEntities = BlockEntities.WITH_DATA;
        assertEquals(
            new BuildRequest.Stack(
                Collections.singletonList(box),
                new BlockPos(0, 0, -64),
                3,
                false,
                false,
                BlockEntities.SKIP,
                Entities.SKIP),
            backend.request);
    }

    @Test
    public void distributedStackUsesTheSameExactCornerForPreviewSubmissionAndSelection() {
        BlockPos first = new BlockPos(-18, 0, -3);
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(first, first), false);
        state.stackSelectResult = true;
        state.setStackCopies(6);
        state.distributeTo(new BlockPos(-9, 3, -12));
        List<BlockPos> preview = state.stackOffsets(state.stackStep());
        assertEquals(
            List.of(
                new BlockPos(2, 1, -2),
                new BlockPos(3, 1, -3),
                new BlockPos(5, 2, -5),
                new BlockPos(6, 2, -6),
                new BlockPos(8, 3, -8),
                new BlockPos(9, 3, -9)),
            preview);
        assertTrue(actions.canStack());
        actions.stack();
        assertEquals(preview, ((Stack) backend.request).offsets());
        beginUndo();
        assertEquals(
            new BlockPos(-9, 3, -12),
            state.selection.outlines()
                .get(5).min);
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null));
        assertEquals(first, state.selection.activeBox().min);
        assertEquals(preview, state.stackOffsets(state.stackStep()));
    }

    @Test
    public void distributedStackSkipsCoincidentCellsAndRejectsAnEmptyOrOutOfWorldRun() {
        BlockPos first = new BlockPos(-6, 1, 0);
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(first, first), false);
        state.setStackCopies(6);
        state.stackBothSides = true;
        state.distributeTo(first);
        assertFalse(actions.canStack());
        assertTrue(
            state.stackOffsets(state.stackStep())
                .isEmpty());
        state.distributeTo(new BlockPos(-6, 3, 0));
        assertFalse(actions.canStack());
        state.distributeTo(new BlockPos(-8, 1, 0));
        assertEquals(new BlockPos(-1, 0, 0), state.stackStep());
        actions.stack();
        assertEquals(
            List.of(new BlockPos(2, 0, 0), new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0), new BlockPos(-2, 0, 0)),
            ((Stack) backend.request).offsets());
    }

    @Test
    public void directCopiesRequireAnOrdinaryDragAndLeaveTheSelectionAlone() {
        BlockPos at = new BlockPos(0, 1, 0);
        Cuboid box = new Cuboid(at, new BlockPos(1, 2, 0));
        state.tool(Tool.BOX);
        state.selection.commit(box, false);
        BlockPos step = new BlockPos(1, 0, 0);
        assertTrue(actions.canApplyDrag());
        assertFalse(actions.applyDrag(box.translated(step), step, 1));
        assertFalse(actions.applyDrag(box, step, 0));
        assertFalse(actions.applyDrag(box, new BlockPos(0, -10, 0), 1));
        state.stackSkipAir = false;
        assertFalse(actions.canApplyDrag());
        state.stackSkipAir = true;
        state.entities = Entities.INCLUDE;
        assertFalse(actions.canApplyDrag());
        state.entities = Entities.SKIP;
        state.globalMask.minY = 1;
        assertFalse(actions.canApplyDrag());
        state.globalMask.clear();
        assertTrue(actions.applyDrag(new Cuboid(new BlockPos(1, 1, 0), box.max), step, 2));
        assertFalse(actions.applyDrag(box, step, 1));
        backend.finish(new BuildResult("Stacked 4 blocks", BuildTimeline.EMPTY, null, true));
        assertEquals(Tool.BOX, state.tool);
        assertEquals(box, state.selection.activeBox());
    }

    @Test
    public void stackCanSelectTheNewCopies() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        state.tool(Tool.STACK);
        state.selection.commit(box, false);
        state.stackStep = new BlockPos(3, 0, 0);
        state.stackCopies = 2;
        state.stackSelectResult = true;
        actions.stack();
        backend.finish(new BuildResult("Stacked 4 blocks", BuildTimeline.EMPTY, null, true));
        List<Cuboid> copies = state.selection.outlines();
        assertEquals(2, copies.size());
        assertEquals(new BlockPos(3, 0, 0), copies.get(0).min);
        assertEquals(new BlockPos(7, 0, 0), copies.get(1).max);
    }

    @Test
    public void stackRejectsCopiesBeyondTheBuildHeight() {
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(new BlockPos(0, 1, 0), new BlockPos(0, 1, 0)), false);
        state.stackStep = new BlockPos(0, 2, 0);
        state.stackCopies = 2;
        assertEquals("Only 1 copy fits", actions.stackProblem());
        actions.stack();
        assertNull(backend.request);

        state.stackCopies = 1;
        assertTrue(actions.canStack());
        actions.stack();
        assertTrue(backend.request instanceof BuildRequest.Stack);
    }

    @Test
    public void stackExplainsWhenNoCopyFitsOrAnAdjacentStepIsTooLong() {
        state.tool(Tool.STACK);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1024, 0, 0)), false);
        assertFalse(actions.canStack());
        assertEquals("Use a step of at most 1024 blocks per axis", actions.stackProblem());
        state.stackStep = new BlockPos(0, 0, 0);
        assertEquals("Enter a step or choose a direction", actions.stackProblem());
        state.stackStep = new BlockPos(0, 1, 0);
        state.stackBothSides = true;
        assertEquals("Outside the world · Change the step", actions.stackProblem());
        assertFalse(actions.canStack());
        state.stackBothSides = false;
        assertTrue(actions.canStack());
    }

    @Test
    public void stackStepsDiagonallyAndOnBothSides() {
        Cuboid bounds = new Cuboid(new BlockPos(-8, 2, 7), new BlockPos(-6, 5, 11));
        assertEquals(new BlockPos(3, 0, 0), Stack.adjacent(bounds, 0, false));
        assertEquals(new BlockPos(0, -4, 0), Stack.adjacent(bounds, 1, true));
        assertEquals(new BlockPos(0, 0, 5), Stack.adjacent(bounds, 2, false));
        BlockPos step = new BlockPos(3, 1, -2);
        assertEquals(
            Arrays.asList(
                new BlockPos(-6, -2, 4),
                new BlockPos(-3, -1, 2),
                new BlockPos(3, 1, -2),
                new BlockPos(6, 2, -4)),
            Stack.offsets(step, 2, true));
        // Two blocks of room below and many above: one side alone fits more than both sides.
        assertEquals(Stack.MAX_COPIES, Stack.maxCopies(bounds, new BlockPos(0, 1, 0), false, 256));
        assertEquals(2, Stack.maxCopies(bounds, new BlockPos(0, 1, 0), true, 256));
    }

    @Test
    public void replaceRequiresAndSnapshotsAnIndependentSourceVariant() {
        BlockPos origin = new BlockPos(0, 0, 0);
        Cuboid box = new Cuboid(origin, origin);
        state.selection.commit(box, false);
        state.tool(Tool.FILL);
        state.replacing = true;
        state.material = new Material("White wool", "minecraft:wool", 0, null);
        assertFalse(actions.canFill());

        state.replaceSources.add(new EditorState.MatchEntry(new Material("Red wool", "minecraft:wool", 14, null)));
        actions.fill();
        state.replaceSources.clear();
        state.selection.clear();

        assertEquals(
            new BuildRequest.Replace(
                Collections.singletonList(box),
                List.of(new BlockMask.Entry(new BlockVariant("minecraft:wool", 14), false)),
                new BuildRequest.Material(new BlockVariant("minecraft:wool", 0), "White wool")),
            backend.request);
    }

    @Test
    public void nearestFillUsesNoOutputAndSnapshotsTheDestinationMask() {
        BlockPos origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        state.tool(Tool.FILL);
        state.fillMode = BuildRequest.Fill.Mode.NEAREST;
        state.globalMask.air = true;
        state.globalMask.maxY = 3;
        actions.fill();

        state.globalMask.clear();
        BuildRequest.Masked masked = (BuildRequest.Masked) backend.request;
        assertTrue(
            masked.mask()
                .air());
        assertEquals(
            Integer.valueOf(3),
            masked.mask()
                .maxY());
        BuildRequest.Fill fill = (BuildRequest.Fill) masked.edit();
        assertEquals(BuildRequest.Fill.Mode.NEAREST, fill.mode());
        assertNull(fill.pattern());
    }

    @Test
    public void selectionHistoryWaitsForPendingPicksMovesAndBuilds() {
        BlockPos at = new BlockPos(0, 1, 0);
        state.selection.commit(new Cuboid(at, at), false);
        state.first = at;
        assertFalse(actions.canNavigateSelection());
        state.cancelCorner();
        state.polygon.add(at);
        assertFalse(actions.canNavigateSelection());
        state.polygon.clear();
        state.solidCenter = at;
        assertFalse(actions.canNavigateSelection());
        state.solidCenter = null;
        state.shapePin = at;
        assertFalse(actions.canNavigateSelection());
        state.clearShape();
        state.moveOffset = at;
        assertFalse(actions.canNavigateSelection());
        state.clearMove();
        assertTrue(actions.canNavigateSelection());
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        actions.fill();
        assertFalse(actions.canNavigateSelection());
        BuildTimeline timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 1)), 1, -1);
        backend.finish(new BuildResult("Filled", timeline, null));
        assertTrue(actions.canNavigateSelection());
        state.selection.undo();
        assertSame(timeline, actions.timeline());
        state.selection.redo();
        assertSame(timeline, actions.timeline());
        assertFalse(backend.busy());
    }

    @Test
    public void selectionModifiersMergeOverlapsAndClampShiftsToWorldHeight() {
        state.selection.commit(new Cuboid(new BlockPos(0, 1, 0), new BlockPos(1, 2, 0)), false);
        state.selection.commit(new Cuboid(new BlockPos(3, 1, 0), new BlockPos(4, 2, 0)), true);
        actions.modifySelection(BuildActions.Modifier.EXPAND, 3, new BlockPos(1, 0, 0));
        assertEquals(16, state.selection.count());
        actions.modifySelection(BuildActions.Modifier.SHIFT, 8, new BlockPos(0, 1, 0));
        assertEquals(3, Cuboid.span(state.selection.outlines()).max.y);
        assertEquals(16, state.selection.count());
    }

    @Test
    public void weightedFillSnapshotsAllVariantsAndRefusesEmptyOrInvalidMixes() {
        BlockPos origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        state.tool(Tool.FILL);
        state.fillMode = BuildRequest.Fill.Mode.WALLS;
        state.weightedFill = true;
        assertFalse(actions.canFill());

        EditorState.MixEntry white = new EditorState.MixEntry(new Material("White wool", "minecraft:wool", 0, null));
        EditorState.MixEntry red = new EditorState.MixEntry(new Material("Red wool", "minecraft:wool", 14, null));
        state.fillMix.add(white);
        state.fillMix.add(red);
        white.weight = 0;
        assertFalse(actions.canFill());
        white.weight = 3;
        actions.fill();

        state.fillMix.clear();
        white.weight = 9;
        BuildRequest.Fill fill = (BuildRequest.Fill) backend.request;
        assertEquals(BuildRequest.Fill.Mode.WALLS, fill.mode());
        assertEquals(
            2,
            fill.pattern()
                .entries()
                .size());
        assertEquals(
            3,
            fill.pattern()
                .entries()
                .get(0)
                .weight());
        assertEquals(
            new BlockVariant("minecraft:wool", 14),
            fill.pattern()
                .entries()
                .get(1)
                .material()
                .block());
    }

    @Test
    public void moveNeedsAnOffsetAndTranslatesSelectionOnlyWhenCompleted() {
        BlockPos from = new BlockPos(3, 0, 0);
        Cuboid box = new Cuboid(from, from);
        state.selection.commit(box, false);
        state.tool(Tool.MOVE);
        assertFalse(actions.canMove());
        actions.move();
        assertNull(backend.request);

        state.moveOffset = new BlockPos(-2, 0, 0);
        actions.move();

        assertEquals(
            new BuildRequest.Move(
                Collections.singletonList(box),
                new BlockPos(-2, 0, 0),
                BlockTransform.NONE,
                true,
                BlockEntities.WITH_DATA,
                Entities.SKIP),
            backend.request);
        backend.finish(new BuildResult("Move stopped", BuildTimeline.EMPTY, null, true, BuildResult.Outcome.PARTIAL));
        assertSame(box, state.selection.activeBox());

        actions.move();
        backend.finish(new BuildResult("Changed 2 blocks", BuildTimeline.EMPTY, null, true));
        BlockPos destination = new BlockPos(1, 0, 0);
        assertEquals(destination, state.selection.activeBox().min);
        assertEquals(
            destination,
            state.selection.disjointSnapshot()
                .get(0).min);
    }

    @Test
    public void moveSubmitsAPendingDraggedOffsetOnlyOnConfirm() {
        BlockPos from = new BlockPos(3, 0, 0);
        Cuboid box = new Cuboid(from, from);
        state.selection.commit(box, false);
        state.tool(Tool.MOVE);
        state.moveOffset = new BlockPos(1, 2, -3);
        assertNull(backend.request);

        actions.move();

        assertEquals(
            new BuildRequest.Move(
                Collections.singletonList(box),
                new BlockPos(1, 2, -3),
                BlockTransform.NONE,
                true,
                BlockEntities.WITH_DATA,
                Entities.SKIP),
            backend.request);
        backend.finish(new BuildResult("Cannot move", BuildTimeline.EMPTY, null, true, BuildResult.Outcome.BLOCKED));
        assertEquals(new BlockPos(1, 2, -3), state.moveOffset);

        actions.move();
        backend.finish(new BuildResult("Changed 1 block", BuildTimeline.EMPTY, null, true));
        assertNull(state.moveOffset);
        assertEquals(new BlockPos(4, 2, -3), state.selection.activeBox().min);
    }

    @Test
    public void aRotationAloneIsAMoveAndTurnsTheSelection() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 0));
        state.selection.commit(box, false);
        state.tool(Tool.MOVE);
        state.moveTransform = BlockTransform.NONE.rotated(1, -1);
        assertTrue(actions.canMove());

        actions.move();
        assertEquals(
            new BuildRequest.Move(
                Collections.singletonList(box),
                new BlockPos(0, 0, 0),
                state.moveTransform,
                true,
                BlockEntities.WITH_DATA,
                Entities.SKIP),
            backend.request);
        backend.finish(new BuildResult("Changed 4 blocks", BuildTimeline.EMPTY, null, true));

        assertEquals(new BlockPos(1, 0, -2), state.selection.activeBox().min);
        assertEquals(new BlockPos(1, 0, 1), state.selection.activeBox().max);
        assertTrue(state.moveTransform.identity());
    }

    @Test
    public void completedMoveKeepsASelectionChangedWhileTheJobWasRunning() {
        BlockPos from = new BlockPos(3, 0, 0);
        state.selection.commit(new Cuboid(from, from), false);
        state.tool(Tool.MOVE);
        state.moveOffset = new BlockPos(1, 0, 0);
        actions.move();

        Cuboid replacement = new Cuboid(new BlockPos(9, 0, 0), new BlockPos(10, 0, 0));
        state.selection.commit(replacement, false);
        backend.finish(new BuildResult("Changed 2 blocks", BuildTimeline.EMPTY, null, true));
        assertSame(replacement, state.selection.activeBox());
    }

    @Test
    public void shapeUsesPreviewGeometryAndCompletionClearsOnlyTheSubmittedPin() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        BlockPos pin = new BlockPos(3, 3, 3);
        state.shapePin = pin;
        actions.placeShape();
        BuildRequest.PlaceShape request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(state.shape.blocks(pin, state.selection, 4), request.blocks());
        assertEquals(
            9,
            request.blocks()
                .size());

        BlockPos nextPin = new BlockPos(3, 3, 4);
        state.shapePin = nextPin;
        BuildResult placed = new BuildResult("Placed 9 blocks", BuildTimeline.EMPTY, null, true);
        backend.finish(placed);
        assertSame(nextPin, state.shapePin);

        actions.placeShape();
        backend.finish(placed);
        assertNull(state.shapePin);
    }

    @Test
    public void pathPlacesItsPinnedPointsAndPreservesAChangedPreview() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.addPathPoint(new BlockPos(0, 0, 0));
        assertFalse(actions.canPlaceShape());
        state.addPathPoint(new BlockPos(2, 0, 0));
        actions.placeShape();
        BuildRequest.PlaceShape request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(2, 0, 0)), request.blocks());

        state.addPathPoint(new BlockPos(2, 0, 1));
        BuildResult placed = new BuildResult("Placed 3 blocks", BuildTimeline.EMPTY, null, true);
        backend.finish(placed);
        assertEquals(3, state.pathPoints.size());
        actions.placeShape();
        backend.finish(placed);
        assertTrue(state.pathPoints.isEmpty());
    }

    @Test
    public void latePlacementClearsOnlyAnUnchangedPausedSection() {
        BlockPos zero = new BlockPos(0, 0, 0);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        var source = new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, brick.block())));
        state.selection.commit(new Cuboid(zero, zero), false);
        actions.repeatSelection(List.of(brick), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        backend.finish(new BuildResult("Copied", BuildTimeline.EMPTY, source));
        actions.placeShape();
        state.renameSectionRole(brick.block(), "Post");
        state.tool(Tool.BOX);
        var placed = new BuildResult("Placed", BuildTimeline.EMPTY, null, true);
        backend.finish(placed);
        state.tool(Tool.SHAPE);
        assertEquals(
            "Post",
            state.section()
                .roles()
                .get(brick.block()));
        actions.placeShape();
        state.tool(Tool.BOX);
        backend.finish(placed);
        assertFalse(state.pausedBuild());
        state.tool(Tool.SHAPE);
        assertFalse(state.editingSection());
    }

    @Test
    public void latePlacementKeepsNewSurfaceSplitAndPausedThicknessEdit() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 1, 0));
        state.addPathPoint(new BlockPos(5, 1, 0));
        state.addPathPoint(new BlockPos(0, 1, 4));
        state.addPathPoint(new BlockPos(5, 1, 4));
        state.addPathPoint(new BlockPos(6, 1, 4));
        var placed = new BuildResult("Placed", BuildTimeline.EMPTY, null, true);
        actions.placeShape();
        state.setSurfaceSplit(3);
        backend.finish(placed);
        assertEquals(5, state.pathPoints.size());
        state.navigatePins(true);
        assertEquals(new PathSurface(2, 1), state.path.surface());

        actions.placeShape();
        state.path = state.path.withSurface(new PathSurface(2, 2));
        state.setPathMode(false);
        backend.finish(placed);
        state.setPathMode(true);
        assertEquals(5, state.pathPoints.size());
        assertEquals(new PathSurface(2, 2), state.path.surface());
    }

    @Test
    public void latePlacementKeepsShapeRotatedAtTheSamePin() {
        state.tool(Tool.SHAPE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        var pin = new BlockPos(3, 0, 3);
        state.shapePin = pin;
        actions.placeShape();
        state.shapeTurn = BlockTransform.NONE.rotated(1, -1);
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        assertSame(pin, state.shapePin);
        assertEquals(BlockTransform.NONE.rotated(1, -1), state.shapeTurn);
    }

    @Test
    public void delayedPlacementClearsOnlyTheSubmittedPreviewAcrossModes() {
        state.tool(Tool.SHAPE);
        state.setPathMode(true);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(2, 0, 0));
        actions.placeShape();
        state.setPathMode(false);
        var pin = new BlockPos(5, 0, 0);
        state.shapePin = pin;
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        assertFalse(state.pausedPath());
        assertEquals(pin, state.shapePin);
        state.setPathMode(true);
        assertTrue(state.pathPoints.isEmpty());
        assertFalse(state.canUndoPin());

        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(2, 0, 0));
        var pins = state.pathPoints;
        state.setPathMode(false);
        state.shapePin = pin;
        actions.placeShape();
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, true));
        assertNull(state.shapePin);
        state.setPathMode(true);
        assertEquals(pins, state.pathPoints);
        assertTrue(state.canUndoPin());
    }

    @Test
    public void steppedPathSendsStairsAndPinMaterialsAsCellVariants() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.path = state.path.withStepped(true);
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(2, 2, 0));
        assertEquals("", state.stepProblem());
        actions.placeShape();
        BuildRequest.PlaceShape request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(
            Map.of(
                new BlockPos(1, 1, 0),
                new BlockVariant("minecraft:stone_brick_stairs", 0),
                new BlockPos(2, 2, 0),
                new BlockVariant("minecraft:stone_brick_stairs", 0)),
            request.variants());
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, false));

        Material planks = new Material("Spruce planks", "minecraft:planks", 1, null);
        state.setFocusedPinMaterial(planks);
        assertEquals(1, state.focusedPin);
        actions.placeShape();
        request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(
            new BlockVariant("minecraft:spruce_stairs", 0),
            request.variants()
                .get(new BlockPos(2, 2, 0)));
        assertEquals(
            new BlockVariant("minecraft:planks", 1),
            request.variants()
                .get(new BlockPos(2, 1, 0)));
        assertEquals(
            request.blocks(),
            new ArrayList<>(
                state.pathCells(4)
                    .keySet()));
        backend.finish(new BuildResult("Placed", BuildTimeline.EMPTY, null, false));

        state.setFocusedPinMaterial(new Material("Glass", "minecraft:glass", 0, null));
        assertEquals("Glass has no vanilla stairs and slab", state.stepProblem());
        assertFalse(state.stepping());
        assertFalse(actions.canPlaceShape());
        state.setFocusedPinMaterial(null);
        state.setFocusedPinRadius(1);
        assertTrue(actions.canPlaceShape());
        assertTrue(state.stepping());
        assertEquals(
            request.blocks(),
            new ArrayList<>(
                state.pathCells(4)
                    .keySet()));
    }

    @Test
    public void pathPinsFocusOnClickAndDeleteRemovesTheFocusedOne() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(4, 0, 0));
        state.addPathPoint(new BlockPos(4, 0, 4));
        assertEquals(2, state.focusedPin);
        state.addPathPoint(new BlockPos(4, 0, 0));
        assertEquals(3, state.pathPoints.size());
        assertEquals(1, state.focusedPin);
        assertTrue(state.moveFocusedPin(new BlockPos(4, 2, 0)));
        assertFalse(state.moveFocusedPin(new BlockPos(BlockPath.MAX_LENGTH + 1, 2, 0)));
        assertTrue(state.removeFocusedPin());
        assertEquals(
            List.of(new BlockPos(0, 0, 0), new BlockPos(4, 0, 4)),
            state.pathPoints.stream()
                .map(EditorState.PathPin::pos)
                .toList());
        assertEquals(1, state.focusedPin);
    }

    @Test
    public void reopeningRoadRestoresPinsAndMaterialsWithoutWritingUntilConfirmed() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.ROAD);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(5, 1, 0));
        List<EditorState.PathPin> pins = state.pathPoints;
        actions.placeShape();
        var original = backend.request;
        var timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Shape", 30)), 1, -1);
        backend.finish(new BuildResult("Placed", timeline, null, true));
        state.setPathStyle(EditorState.PathStyle.STAIRS);
        state.material = null;
        actions.reopenShape();
        assertSame(original, backend.request);
        assertFalse(backend.busy());
        assertTrue(state.revisingShape);
        assertEquals(pins, state.pathPoints);
        assertEquals(EditorState.PathStyle.ROAD, state.pathStyle());
        state.removeFocusedPin();
        assertTrue(state.revisingShape);
        state.removeFocusedPin();
        assertFalse(state.revisingShape);
        actions.reopenShape();
        var air = state.revisionAir;
        state.setPathMode(false);
        assertFalse(state.revisingShape);
        state.tool(Tool.BOX);
        state.tool(Tool.SHAPE);
        state.setPathMode(true);
        assertTrue(state.revisingShape);
        assertSame(air, state.revisionAir);
        assertTrue(state.moveFocusedPin(new BlockPos(4, 0, 0)));
        actions.placeShape();
        var revision = (BuildRequest.PlaceShape) backend.request;
        assertTrue(revision.revise());
        assertEquals(((BuildRequest.PlaceShape) original).shapeId(), revision.revisionOf());
        assertTrue(state.moveFocusedPin(new BlockPos(6, 0, 0)));
        var newer = state.pathPoints;
        backend.finish(new BuildResult("Updated", timeline, null, true));
        assertTrue(state.revisingShape);
        assertSame(newer, state.pathPoints);
        actions.placeShape();
        assertEquals(revision.shapeId(), ((BuildRequest.PlaceShape) backend.request).revisionOf());
        backend.finish(new BuildResult("Conflict", timeline, null, false, BuildResult.Outcome.BLOCKED));
        assertTrue(state.revisingShape);
        actions.undo();
        backend.finish(new BuildResult("Undone", BuildTimeline.EMPTY, null, true));
        assertFalse(state.revisingShape);
        assertFalse(
            actions.revisionProblem()
                .isEmpty());
    }

    @Test
    public void roadPlacementRejectsEmptySpansAndReusesOnlyCurrentGeometry() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.ROAD);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(0, 2, 0));
        assertFalse(actions.canPlaceShape());
        actions.placeShape();
        assertNull(backend.request);
        state.moveFocusedPin(new BlockPos(5, 1, 0));
        assertTrue(actions.canPlaceShape());
        Map<BlockPos, BlockVariant> road = state.pathCells(4);
        assertSame(road, state.pathCells(4));
        state.deck = new PathDeck(1, false);
        assertTrue(
            road.size() > state.pathCells(4)
                .size());
        state.selection.commit(new Cuboid(new BlockPos(14, 1, 0), new BlockPos(17, 1, 0)), false);
        assertFalse(actions.canPlaceShape());
        state.toggleShapeClipping();
        assertTrue(actions.canPlaceShape());
    }

    @Test
    public void deckPlacementKeepsMaskedMirroredEdgesAndPinVariantsAfterClipping() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.deck = new PathDeck(2, true);
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.deckEdge = new Material("Birch", "minecraft:planks", 2, null);
        state.addPathPoint(new BlockPos(2, 1, 0));
        state.addPathPoint(new BlockPos(6, 1, 0));
        state.setFocusedPinMaterial(new Material("Glass", "minecraft:glass", 0, null));
        BlockPos pivot = new BlockPos(0, 0, 0);
        state.centerSymmetry(new Cuboid(pivot, pivot));
        state.selection.commit(new Cuboid(new BlockPos(-6, 1, 0), new BlockPos(-2, 2, 2)), false);
        state.globalMask.air = true;
        Map<BlockPos, BlockVariant> preview = state.pathCells(4);
        assertEquals(20, preview.size());
        assertEquals(state.material.block(), preview.get(new BlockPos(-2, 1, 0)));
        assertEquals(new BlockVariant("minecraft:glass", 0), preview.get(new BlockPos(-6, 1, 0)));
        assertEquals(state.deckEdge.block(), preview.get(new BlockPos(-6, 2, 2)));
        assertFalse(actions.canPlaceShape());
        preview.remove(new BlockPos(-2, 1, 0));
        state.previewMaskedDeck(preview);
        assertTrue(actions.canPlaceShape());
        state.deck = new PathDeck(1, true);
        assertFalse(actions.canPlaceShape());
        state.deck = new PathDeck(2, true);
        actions.placeShape();
        BuildRequest.Masked masked = (BuildRequest.Masked) backend.request;
        assertTrue(
            masked.mask()
                .air());
        BuildRequest.PlaceShape request = (BuildRequest.PlaceShape) masked.edit();
        assertEquals(new ArrayList<>(preview.keySet()), request.blocks());
        preview.forEach(
            (pos, block) -> assertEquals(
                block,
                request.variants()
                    .getOrDefault(pos, state.material.block())));
    }

    @Test
    public void ordinaryPathRequiresCellsInsideTheSelectionByDefault() {
        state.tool(Tool.SHAPE);
        state.setPathMode(true);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        BlockPos first = new BlockPos(0, 1, 0);
        state.addPathPoint(first);
        state.addPathPoint(new BlockPos(5, 1, 0));
        BlockPos outside = new BlockPos(12, 1, 0);
        state.selection.commit(new Cuboid(outside, outside), false);
        assertFalse(actions.canPlaceShape());
        state.selection.commit(new Cuboid(first, first), false);
        actions.placeShape();
        assertEquals(List.of(first), ((BuildRequest.PlaceShape) backend.request).blocks());
    }

    @Test
    public void failedUndoLeavesPlacedPathUnpinned() {
        state.tool(Tool.SHAPE);
        state.setPathMode(true);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 1, 0));
        state.addPathPoint(new BlockPos(3, 1, 0));
        actions.placeShape();
        beginUndo();
        backend.finish(new BuildResult("Protected", actions.timeline(), null, false, BuildResult.Outcome.BLOCKED));
        assertFalse(state.shapePinned());
    }

    @Test
    public void mirroredPathCommitsOnlyTheCellsInsideSelection() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.addPathPoint(new BlockPos(2, 0, 0));
        state.addPathPoint(new BlockPos(3, 0, 0));
        BlockPos pivot = new BlockPos(0, 0, 0);
        state.centerSymmetry(new Cuboid(pivot, pivot));
        state.selection.commit(new Cuboid(new BlockPos(-3, 0, 0), new BlockPos(-2, 0, 0)), false);
        assertTrue(state.clipsShape());
        actions.placeShape();
        BuildRequest.PlaceShape request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(List.of(new BlockPos(-2, 0, 0), new BlockPos(-3, 0, 0)), request.blocks());
    }

    @Test
    public void eraseSnapshotsThePinnedTargetAndSelectedVariant() {
        state.tool(Tool.ERASE);
        state.eraseMode = BuildRequest.Erase.Mode.CONNECTED;
        state.eraseMatch = true;
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 2, null);
        assertFalse(actions.canEditTarget());

        BlockPos target = new BlockPos(-12, 3, 5);
        state.editPin = target;
        actions.editTarget();
        state.tool(Tool.FILL);
        state.material = null;

        assertEquals(
            new BuildRequest.Erase(
                Collections.emptyList(),
                target,
                4,
                BuildRequest.Erase.Mode.CONNECTED,
                new BlockVariant("minecraft:stonebrick", 2),
                state.eraseHeight),
            backend.request);
    }

    @Test
    public void surfaceToolPoursStillLiquidAndCalmsTheSelectionWithoutAPin() {
        state.tool(Tool.SURFACE);
        state.surfaceLava = true;
        assertFalse(actions.canEditTarget());
        BlockPos seed = new BlockPos(3, 60, -2);
        state.editPin = seed;
        actions.editTarget();
        assertEquals(
            new BuildRequest.Flood(
                seed,
                8,
                5,
                BuildRequest.Flood.Mode.DOWNWARD,
                new BuildRequest.Material(new BlockVariant("minecraft:lava", 0), "Lava")),
            backend.request);
        backend.finish(new BuildResult("Filled", BuildTimeline.EMPTY, null));

        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2));
        state.selection.commit(box, false);
        state.editPin = null;
        state.surfaceMode = EditorState.SurfaceMode.STILL;
        state.removeFlowing = true;
        actions.editTarget();
        assertEquals(
            new BuildRequest.Liquids(Collections.singletonList(box), null, 8, 5, BuildRequest.Liquids.Mode.STILL, true),
            backend.request);
    }

    @Test
    public void surfaceTreatmentUsesSelectionUntilUserPinsATarget() {
        state.tool(Tool.SURFACE);
        state.surfaceMode = EditorState.SurfaceMode.THAW;
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2));
        state.selection.commit(box, false);
        actions.editTarget();
        assertEquals(
            new BuildRequest.Surface(List.of(box), null, 8, 5, BuildRequest.Surface.Mode.THAW),
            backend.request);
        backend.finish(new BuildResult("Thawed", BuildTimeline.EMPTY, null));

        state.editPin = new BlockPos(1, 2, 3);
        actions.editTarget();
        assertEquals(
            new BuildRequest.Surface(List.of(), state.editPin, 8, 5, BuildRequest.Surface.Mode.THAW),
            backend.request);
    }

    @Test
    public void vegetationRequiresASelectionAndSnapshotsItsDensity() {
        state.tool(Tool.VEGETATION);
        assertFalse(actions.canPlant());
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2));
        state.selection.commit(box, false);
        state.vegetation = BuildRequest.Vegetation.Plant.BIRCH;
        state.vegetationDensity = 26;
        actions.plant();
        state.vegetationDensity = 10;

        BuildRequest.Vegetation request = (BuildRequest.Vegetation) backend.request;
        assertEquals(List.of(box), request.selection());
        assertEquals(BuildRequest.Vegetation.Plant.BIRCH, request.plant());
        assertEquals(26, request.density());
        // The preview plants from the same seed, so it matches what Apply submits.
        assertEquals(state.vegetationSeed, request.seed());
        BlockPos base = new BlockPos(1, 64, 1);
        BuildRequest.Vegetation full = new BuildRequest.Vegetation(List.of(box), request.plant(), 100, request.seed());
        assertEquals(full.plantAt(base), full.plantAt(base));
        assertEquals(
            "minecraft:log",
            full.plantAt(base)
                .get(base)
                .registry());
    }

    @Test
    public void toolsCanIgnoreTheMask() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        state.selection.commit(box, false);
        state.tool(Tool.FILL);
        state.material = new Material("Sand", "minecraft:sand", 0, null);
        state.globalMask.sky = true;
        actions.fill();
        assertTrue(
            ((BuildRequest.Masked) backend.request).mask()
                .sky());
        backend.finish(new BuildResult("Filled", BuildTimeline.EMPTY, null));

        state.unmasked.add(Tool.FILL);
        actions.fill();
        state.selection.clear();
        assertTrue(backend.request instanceof BuildRequest.Fill);
    }

    @Test
    public void relightUsesSelectedChannelsWithoutTheBlockMask() {
        state.tool(Tool.LIGHTING);
        assertFalse(actions.canRelight());
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2));
        state.selection.commit(box, false);
        state.globalMask.solid = true;
        state.lightChannel = BuildRequest.Relight.Channel.SKY;
        actions.relight();
        assertEquals(new BuildRequest.Relight(List.of(box), BuildRequest.Relight.Channel.SKY), backend.request);
    }

    @Test
    public void clearHistoryNeedsEditsAndIgnoresTheBlockMask() {
        assertFalse(actions.canClearHistory());
        BuildTimeline timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Fill", 3)), 1, -1);
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(0, 0, 0)), false);
        actions.copy();
        backend.finish(new BuildResult("Copied", timeline, null));
        state.globalMask.solid = true;
        assertTrue(actions.canClearHistory());
        actions.clearHistory();
        assertEquals(new BuildRequest.ClearHistory(), backend.request);
    }

    @Test
    public void clearAndSetLightSendTheirLevel() {
        state.tool(Tool.LIGHTING);
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 1, 1));
        state.selection.commit(box, false);
        state.lightMode = EditorState.LightMode.CLEAR;
        actions.relight();
        assertEquals(new BuildRequest.Relight(List.of(box), BuildRequest.Relight.Channel.BOTH, 0), backend.request);
        backend.finish(new BuildResult("Done", BuildTimeline.EMPTY, null));

        state.lightMode = EditorState.LightMode.SET;
        state.lightLevel = 9;
        actions.relight();
        assertEquals(new BuildRequest.Relight(List.of(box), BuildRequest.Relight.Channel.BOTH, 9), backend.request);
    }

    @Test
    public void settlePhysicsWrapsPlacementEditsButNotSettleItself() {
        Cuboid box = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0));
        state.selection.commit(box, false);
        state.material = new Material("Sand", "minecraft:sand", 0, null);
        state.settleEdits = true;
        actions.fill();
        BuildRequest.SettleAfter settled = (BuildRequest.SettleAfter) backend.request;
        assertTrue(settled.edit() instanceof BuildRequest.Fill);
        backend.finish(new BuildResult("Filled", BuildTimeline.EMPTY, null));

        actions.settle();
        assertEquals(new BuildRequest.Settle(Collections.singletonList(box)), backend.request);
    }

    @Test
    public void interruptedResultOffersToResumeTheCorrectDirection() {
        BlockPos origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        actions.copy();
        BuildTimeline timeline = new BuildTimeline(
            Collections.singletonList(new BuildTimeline.Entry("Fill", 12)),
            0,
            0);
        backend.finish(new BuildResult("Redo stopped early", timeline, null, false, BuildResult.Outcome.PARTIAL));

        assertTrue(actions.canRecoverResult());
        assertEquals("Resume Redo", actions.recoveryLabel());
        actions.recoverResult();
        assertEquals(new BuildRequest.Navigate(1), backend.request);
        backend.finish(new BuildResult("Redone", new BuildTimeline(timeline.entries, 1, -1), null));
        actions.undo();
        backend.finish(
            new BuildResult(
                "Undo stopped early",
                new BuildTimeline(timeline.entries, 1, 0),
                null,
                false,
                BuildResult.Outcome.PARTIAL));
        assertEquals("Resume Undo", actions.recoveryLabel());
        assertFalse(actions.canClearHistory());
        actions.recoverResult();
        assertEquals(new BuildRequest.Navigate(0), backend.request);
    }

    @Test
    public void biomeSetsTheChosenBiomeOrRegeneratesTheSelection() {
        state.tool(Tool.BIOME);
        assertEquals("Select a region first", actions.biomeProblem());
        Cuboid low = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 3));
        Cuboid high = new Cuboid(new BlockPos(2, 2, 2), new BlockPos(5, 2, 5));
        state.selection.commit(Arrays.asList(low, high), false);
        assertEquals(28, actions.selectionColumns());

        state.biome = 99;
        assertEquals("Choose a biome", actions.biomeProblem());
        assertFalse(actions.canBiome());
        state.biome = 2;
        assertEquals("Desert", actions.biomeName());
        actions.biome();
        BuildRequest.SetBiome request = (BuildRequest.SetBiome) backend.request;
        assertEquals(2, request.biome());
        assertEquals(state.selection.disjointSnapshot(), request.selection());

        backend.finish(new BuildResult("Set biome · 28 columns changed", BuildTimeline.EMPTY, null));
        state.biomeTarget = EditorState.BiomeTarget.FORMULA;
        state.biomeExpression = "x^2 +";
        assertEquals("Expected a value at column 6", actions.biomeProblem());
        state.biomeExpression = "x^2 + z^2 < 1";
        actions.biome();
        request = (BuildRequest.SetBiome) backend.request;
        assertEquals("x^2 + z^2 < 1", request.expression());

        backend.finish(new BuildResult("Set biome · 9 columns changed", BuildTimeline.EMPTY, null));
        state.biomeTarget = EditorState.BiomeTarget.COLUMN;
        assertEquals("Right-click a column", actions.biomeProblem());
        BlockPos pin = new BlockPos(7, 64, -3);
        state.editPin = pin;
        actions.biome();
        request = (BuildRequest.SetBiome) backend.request;
        assertEquals("", request.expression());
        assertEquals(
            pin,
            request.selection()
                .get(0).min);
        assertEquals(
            pin,
            request.selection()
                .get(0).max);

        backend.finish(new BuildResult("Set biome · 1 column changed", BuildTimeline.EMPTY, null));
        state.regenerate = true;
        actions.biome();
        assertEquals(new BuildRequest.Regenerate(state.selection.disjointSnapshot()), backend.request);
    }

    @Test
    public void savedCopyIsIndependentAndLateResultCannotReplaceTheNextPreview() {
        state.tool(Tool.SHAPE);
        Material stone = new Material("Stone", "minecraft:stone", 0, null);
        state.material = stone;
        BlockPos at = new BlockPos(-32, 50, 12);
        state.shapePin = at;
        var design = new BuildTimeline.Design(18, BuildRecipe.encode(state, 256), List.of(at));
        var result = new BuildResult("", new BuildTimeline(List.of(), 0, -1, List.of(design)), null);
        state.clearShape();
        actions.openSaved(
            18,
            List.of(stone),
            true,
            () -> false,
            () -> { throw new AssertionError(); },
            box -> { throw new AssertionError(); });
        backend.finish(result);
        assertFalse(state.shapePinned());
        actions.openSaved(18, List.of(stone), true, () -> true, () -> state.tool(Tool.SHAPE), box -> {});
        backend.finish(result);
        assertEquals(at, state.shapePin);
        assertTrue(state.revisionAir.isEmpty());
        assertFalse(state.revisingShape);
        assertEquals(new BuildRequest.SavedBuilds(18), backend.request);
        state.shapePin = new BlockPos(25, 65, 13);
        actions.placeShape();
        assertFalse(((BuildRequest.PlaceShape) backend.request).revise());
    }

    @Test
    public void openingDuringAnotherEditRetriesHistoryWithoutCreatingAnEdit() {
        actions.requestHistory();
        assertTrue(actions.loadingHistory());
        assertFalse(actions.canStop());
        assertEquals("Loading history…", actions.status());
        backend.finish(new BuildResult("Busy", BuildTimeline.EMPTY, null, false, BuildResult.Outcome.BLOCKED));
        actions.requestHistory();
        assertFalse(backend.busy());
        for (int i = 0; i < 60; i++) actions.requestHistory();
        assertTrue(backend.busy());
        var timeline = new BuildTimeline(List.of(new BuildTimeline.Entry("Shape", 4)), 1, -1);
        backend.finish(new BuildResult("", timeline, null));
        assertEquals(timeline, actions.timeline());
        actions.requestHistory();
        assertFalse(backend.busy());
    }

    private static final class Backend implements BuildBackend {

        private BuildRequest request;
        private Consumer<BuildResult> complete;

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public boolean busy() {
            return complete != null;
        }

        @Override
        public boolean canStop() {
            return busy();
        }

        @Override
        public boolean stop() {
            return canStop();
        }

        @Override
        public List<Biome> biomes() {
            return Arrays.asList(new Biome(1, "Plains"), new Biome(2, "Desert"));
        }

        @Override
        public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
            if (busy()) return false;
            this.request = request;
            this.complete = complete;
            return true;
        }

        void finish(BuildResult result) {
            Consumer<BuildResult> callback = complete;
            complete = null;
            callback.accept(result);
        }
    }

    @Test
    public void clipboardPathRequiresMatchingPreviewAndSendsItsOwnPalette() {
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.ARRAY);
        BlockPos zero = new BlockPos(0, 0, 0);
        BlockPos top = new BlockPos(0, 1, 0);
        BlockVariant wood = new BlockVariant("minecraft:planks", 2);
        BlockVariant brick = new BlockVariant("minecraft:stonebrick", 1);
        BlockClipboard source = new BlockClipboard(
            top,
            List.of(new BlockClipboard.Cell(zero, wood), new BlockClipboard.Cell(top, brick)));
        state.addPathPoint(zero);
        state.addPathPoint(new BlockPos(4, 0, 0));
        actions.loadClipboard(source);
        assertFalse(actions.canPlaceShape());
        state.previewMaskedDeck(state.pathCells(4));
        assertTrue(actions.canPlaceShape());
        state.followPath = true;
        assertFalse(actions.canPlaceShape());
        state.previewMaskedDeck(state.pathCells(4));
        assertTrue(actions.canPlaceShape());
        state.followPath = false;
        state.arraySpacing = 2;
        assertFalse(actions.canPlaceShape());
        state.previewMaskedDeck(state.pathCells(4));
        actions.loadClipboard(null);
        assertFalse(actions.canPlaceShape());
        actions.loadClipboard(source);
        state.previewMaskedDeck(state.pathCells(4));
        actions.placeShape();
        var request = (BuildRequest.PlaceShape) backend.request;
        assertEquals(
            6,
            request.blocks()
                .size());
        assertEquals(
            wood,
            request.material()
                .block());
        assertEquals(
            brick,
            request.variants()
                .get(new BlockPos(2, 1, 0)));
        assertEquals(0, request.shapeId());
    }
}
