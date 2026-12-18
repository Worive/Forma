package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

public class BoundsEditTest {

    @Test
    public void grabbingAnAngledShapeDoesNotExpandItToItsBoundingBox() {
        Shape shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 13, 3, 5);
        BlockTransform turn = BlockTransform.NONE.rotatedDegrees(1, 37);
        Cuboid source = shape.bounds(START);
        BoundsEdit.Fit fit = BoundsEdit.fit(turn.apply(source, source), shape, turn);
        assertEquals(shape, fit.shape());
        assertEquals(START, fit.pin());
    }

    @Test
    public void copyUsesWholeBoxOrOneExposedLayerAndRejectsContractionAndEdges() {
        Cuboid box = new Cuboid(new BlockPos(3, 5, 7), new BlockPos(-1, 0, 0));
        BlockPos offset = new BlockPos(4, -1, 2);
        var duplicate = BoundsEdit.copies(box, box.translated(offset));
        assertSame(box, duplicate.source());
        assertEquals(offset, duplicate.step());
        assertEquals(1, duplicate.count());
        for (BlockPos step : new BlockPos[] { new BlockPos(-1, 0, 0), new BlockPos(0, 1, 0), new BlockPos(0, 0, -1) }) {
            var pull = BoundsEdit.copies(box, box.expanded(step.times(3)));
            assertEquals(step, pull.step());
            assertEquals(3, pull.count());
            for (BlockPos cell : pull.source()) {
                assertFalse(box.contains(cell.x + step.x, cell.y + step.y, cell.z + step.z));
            }
        }
        assertNull(BoundsEdit.copies(box, box));
        assertNull(BoundsEdit.copies(box, box.contracted(1)));
        assertNull(BoundsEdit.copies(box, box.expanded(new BlockPos(1, 0, -1))));
    }

    private static final BlockPos START = new BlockPos(-8, 63, 5);

    @Test
    public void duplicateRepeatsTheExactDragWhileExtrusionUsesThePulledDistance() {
        Cuboid box = new Cuboid(START, new BlockPos(-5, 65, 8));
        BlockPos step = new BlockPos(-4, 2, 1);
        var duplicate = BoundsEdit.plan(box, box.translated(step), true, Stack.MAX_COPIES, 256);
        assertEquals("", duplicate.problem());
        assertEquals(new BoundsEdit.Copies(box, step, Stack.MAX_COPIES), duplicate.copies());
        assertEquals(Stack.MAX_COPIES + " copies · Step -4, 2, 1", duplicate.hint());

        Cuboid preview = box.expanded(new BlockPos(0, -3, 0));
        var extrusion = BoundsEdit.plan(box, preview, true, 1, 256);
        assertEquals("", extrusion.problem());
        assertEquals(
            BoundsEdit.copies(box, preview)
                .step(),
            extrusion.copies()
                .step());
        assertEquals(
            3,
            extrusion.copies()
                .count());
        assertEquals(
            63,
            extrusion.copies()
                .source().max.y);
        assertEquals("Extrude 3 blocks", extrusion.hint());
    }

    @Test
    public void unchangedDragsPassThroughAndUnsupportedDragsExplainHowToProceed() {
        Cuboid box = new Cuboid(START, new BlockPos(-5, 65, 8));
        assertNull(BoundsEdit.plan(null, box, true, 1, 256));
        assertNull(BoundsEdit.plan(box, null, true, 1, 256));
        assertNull(BoundsEdit.plan(box, new Cuboid(box.max, box.min), false, 1, 256));
        assertInvalid(BoundsEdit.plan(box, box.translated(new BlockPos(1, 0, 0)), false, 1, 256));
        assertInvalid(BoundsEdit.plan(box, new Cuboid(START, new BlockPos(-6, 65, 8)), true, 1, 256));
        assertInvalid(BoundsEdit.plan(box, box.expanded(new BlockPos(1, 0, -1)), true, 1, 256));
    }

    @Test
    public void planChecksStepCountAndLastLandingAgainstStackLimits() {
        Cuboid box = new Cuboid(START, new BlockPos(-5, 65, 8));
        Cuboid up = box.translated(new BlockPos(0, 1, 0));
        assertEquals(
            "",
            BoundsEdit.plan(box, up, true, 1, 67)
                .problem());
        assertInvalid(BoundsEdit.plan(box, up, true, 2, 67));
        assertInvalid(BoundsEdit.plan(box, up, true, 0, 256));
        assertInvalid(BoundsEdit.plan(box, up, true, Stack.MAX_COPIES + 1, 256));
        Cuboid far = box.translated(new BlockPos(Stack.MAX_STEP + 1, 0, 0));
        assertInvalid(BoundsEdit.plan(box, far, true, 2, 256));
        Cuboid pull = box.expanded(new BlockPos(0, 0, Stack.MAX_COPIES + 1));
        assertInvalid(BoundsEdit.plan(box, pull, true, 1, 256));
        Cuboid border = new Cuboid(new BlockPos(29_999_998, 0, 0), new BlockPos(29_999_998, 1, 1));
        assertInvalid(BoundsEdit.plan(border, border.translated(new BlockPos(1, 0, 0)), true, 2, 256));
    }

    private static void assertInvalid(BoundsEdit.CopyPlan plan) {
        assertNull(plan.copies());
        assertFalse(
            plan.problem()
                .isEmpty());
    }

    @Test
    public void edgeChangesTwoSidesKeepsCornerOrderAndStopsAtOppositeFace() {
        Cuboid box = new Cuboid(START, new BlockPos(-12, 72, 1));
        BlockPos side = new BlockPos(-1, 1, 0);
        Cuboid resized = BoundsEdit.resize(box, side, new BlockPos(-3, 400, 8), 256, null, BlockTransform.NONE);
        assertEquals(START, resized.cornerA);
        assertEquals(new BlockPos(-15, 255, 1), resized.cornerB);
        Cuboid collapsed = BoundsEdit.resize(box, side, new BlockPos(50, -100, 0), 256, null, BlockTransform.NONE);
        assertEquals(new BlockPos(-8, 63, 1), collapsed.min);
        assertEquals(START, collapsed.max);
        assertSame(box, BoundsEdit.resize(box, side, new BlockPos(0, 0, 0), 256, null, BlockTransform.NONE));
    }

    @Test
    public void turnedShapeKeepsOppositeFacesAcrossAnchorModesAndParityChanges() {
        for (Shape.Anchor anchor : Shape.Anchor.values()) {
            Shape shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, anchor, 3, 4, 6);
            Cuboid source = shape.bounds(START);
            BlockTransform turn = BlockTransform.NONE.rotated(1, -1)
                .mirrored(0);
            Cuboid original = turn.apply(source, source);
            Cuboid resized = BoundsEdit
                .resize(original, new BlockPos(-1, 0, 1), new BlockPos(-3, 0, 2), 256, shape, turn);
            BoundsEdit.Fit result = BoundsEdit.fit(resized, shape, turn);
            assertEquals(
                5,
                result.shape()
                    .width());
            assertEquals(
                9,
                result.shape()
                    .depth());
            Cuboid finalSource = result.shape()
                .bounds(result.pin());
            Cuboid landed = turn.apply(finalSource, finalSource);
            assertEquals(original.min.add(new BlockPos(-3, 0, 0)), landed.min);
            assertEquals(original.max.add(new BlockPos(0, 0, 2)), landed.max);
        }
    }

    @Test
    public void hipResizeKeepsSpaceForEavesAndRidgeAfterATurn() {
        Shape shape = new Shape(Shape.Type.HIP, Shape.Fill.HOLLOW, Shape.Anchor.MIN_CORNER, 11, 6, 9);
        BlockTransform turn = BlockTransform.NONE.rotated(1, 1);
        Cuboid source = shape.bounds(START);
        Cuboid box = BoundsEdit
            .resize(turn.apply(source, source), new BlockPos(1, 0, 1), new BlockPos(-30, 0, -30), 256, shape, turn);
        Shape result = BoundsEdit.fit(box, shape, turn)
            .shape();
        assertEquals(3, result.width());
        assertEquals(3, result.depth());
    }

    @Test
    public void flatAndArchedDimensionsRemainLegalAfterTilt() {
        BlockTransform tilt = BlockTransform.NONE.rotated(2, 1);
        for (Shape.Type type : new Shape.Type[] { Shape.Type.RECTANGLE, Shape.Type.ARCADE }) {
            Shape shape = new Shape(type, Shape.Fill.HOLLOW, Shape.Anchor.MIN_CORNER, 21, 6, 3);
            Cuboid source = shape.bounds(START);
            Cuboid box = BoundsEdit
                .resize(tilt.apply(source, source), new BlockPos(1, 1, 0), new BlockPos(-20, -40, 0), 256, shape, tilt);
            Shape result = BoundsEdit.fit(box, shape, tilt)
                .shape();
            assertEquals(type.isFlat() ? 6 : 3, result.height());
            assertEquals(type.isFlat() ? 1 : Shape.minimumWidth(3), result.width());
        }
    }

    @Test
    public void raysPickPreviewCellsFromOutsideAndInsideWithoutRequiringTerrain() {
        Cuboid box = new Cuboid(START, new BlockPos(-5, 65, 8));
        double[] eye = { -7.5, 70, 5.2 };
        assertEquals(
            new BoundsEdit.Hit(new BlockPos(-8, 65, 5), new BlockPos(0, 1, 0)),
            BoundsEdit.hit(box, eye, new double[] { 0, -1, 0 }));
        assertEquals(
            new BoundsEdit.Hit(new BlockPos(-5, 64, 5), new BlockPos(1, 0, 0)),
            BoundsEdit.hit(box, new double[] { -6, 64, 5.2 }, new double[] { 1, 0, 0 }));
        assertNull(BoundsEdit.hit(box, eye, new double[] { 0, 1, 0 }));
        assertNull(BoundsEdit.hit(box, eye, new double[] { 1, 0, 0 }));
    }
}
