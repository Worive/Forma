package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

public class BoundsEditTest {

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
                org.junit.Assert.assertFalse(box.contains(cell.x + step.x, cell.y + step.y, cell.z + step.z));
            }
        }
        assertNull(BoundsEdit.copies(box, box));
        assertNull(BoundsEdit.copies(box, box.contracted(1)));
        assertNull(BoundsEdit.copies(box, box.expanded(new BlockPos(1, 0, -1))));
    }

    private static final BlockPos START = new BlockPos(-8, 63, 5);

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
