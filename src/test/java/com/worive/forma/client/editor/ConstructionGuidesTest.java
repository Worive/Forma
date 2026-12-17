package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.ConstructionGuides.Aim;
import com.worive.forma.client.editor.ConstructionGuides.Face;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class ConstructionGuidesTest {

    @Test
    public void chunkResizeSnapsNegativeBoundariesWithoutChangingHeightOrIdleAxes() {
        ConstructionGuides guides = new ConstructionGuides();
        guides.toggleChunkSnap();
        assertTrue(guides.chunkBorders);
        Cuboid region = new Cuboid(new BlockPos(-1, 5, 0), new BlockPos(15, 9, 15));
        assertEquals(region.dimensions() + " · 2 × 1 chunks", guides.resizeLabel(region));
        assertEquals(1, guides.resizeDistance(1, -1, 0), 0);
        assertEquals(-15, guides.resizeDistance(-1, -1, 2), 0);
        assertEquals(0, guides.resizeDistance(0.25, 7, 0), 0);
        assertEquals(2, guides.resizeDistance(2, 7, 1), 0);
        assertEquals(-16, guides.resizeDistance(-10, 0, 2), 0);
        guides.toggleBorders();
        assertEquals(1, guides.resizeDistance(1, 7, 0), 0);
    }

    @Test
    public void isolatedLayerUsesWorldCoordinatesAndResets() {
        Cutaway cut = new Cutaway();
        Cuboid box = new Cuboid(new BlockPos(-5, 3, -7), new BlockPos(2, 7, -2));
        cut.reset(box);
        cut.single(true);
        cut.nextAxis();
        cut.layers(1);
        assertEquals("Layer Z -3", cut.layerLabel());
        assertEquals(-3, cut.clip(box).min.z);
        cut.flip();
        assertEquals(-6, cut.clip(box).max.z);
        assertNull(cut.clip(new Cuboid(box.max, box.max)));
        cut.reset(box);
        assertEquals(box, cut.clip(box));
    }

    @Test
    public void worldStepsAlignNegativeAndPositiveCoordinatesWithoutMovingIdleAxes() {
        ConstructionGuides guides = new ConstructionGuides();
        guides.cycleDragStep();
        guides.cycleDragStep();
        guides.worldGrid = true;
        assertEquals(-3, guides.dragDistance(-2.2, -5), 0);
        assertEquals(3, guides.dragDistance(2.2, 5.5), 0);
        assertEquals(0, guides.dragDistance(0.01, 5.5), 0);
    }

    @Test
    public void cutawayClipsEitherSideAndPreservesTheLastLayer() {
        Cutaway cut = new Cutaway();
        Cuboid box = new Cuboid(new BlockPos(-2, 1, -2), new BlockPos(2, 5, 2));
        cut.reset(box);
        cut.layers(2);
        assertEquals(3, cut.clip(box).max.y);
        assertNull(cut.clip(box.withHeight(4, 5)));
        cut.flip();
        assertEquals(3, cut.clip(box).min.y);
        cut.nextAxis();
        assertEquals(0, cut.clip(box).min.z);
        cut.layers(100);
        assertEquals(
            25,
            cut.clip(box)
                .volume());
        cut.layers(0);
        assertEquals(box, cut.clip(box));
    }

    @Test
    public void dragStepsSnapRelativeDistancesSymmetricallyAndCycleBackToFreeMovement() {
        ConstructionGuides guides = new ConstructionGuides();
        for (int step = 2; step <= 16; step *= 2) {
            guides.cycleDragStep();
            assertEquals(step, guides.dragStep());
            assertEquals(step, guides.dragDistance(0.5 * step), 0);
            assertEquals(-step, guides.dragDistance(-0.5 * step), 0);
            assertEquals(0, guides.dragDistance(-0.49 * step), 0);
            assertEquals(2 * step, guides.dragDistance(1.7 * step), 0);
        }
        guides.cycleDragStep();
        assertEquals(-3.23, guides.dragDistance(-3.23), 0);
    }

    @Test
    public void rayLandsOnTheOutsideCellOfEitherFaceEvenAtNegativeCoordinates() {
        BlockPos anchor = new BlockPos(-1, 60, 2);
        Face west = Face.between(anchor, new BlockPos(-2, 60, 2));
        assertEquals(new BlockPos(-2, 61, -2), west.project(-5, 65, -1.1, 1, -1, 0, 256, 8));
        Face floor = Face.between(anchor, new BlockPos(-1, 61, 2));
        assertEquals(new BlockPos(-4, 61, -2), floor.project(-0.2, 64, -1.1, -1, -1, 0, 256, 8));
        assertNull(floor.project(0, 64, 0, 1, 0, 0, 256, 8));
        assertNull(floor.project(0, 64, 0, 0, 1, 0, 256, 8));
        assertNull(floor.project(0, 64, 0, 1, -0.01, 0, 256, 8));
        assertNull(west.project(-5, 255, 0, 1, 1, 0, 256, 8));
    }

    @Test
    public void turnedBoundsMeetTheSurfaceAndSnapIndependentlyToCenterAndEdge() {
        ConstructionGuides guides = new ConstructionGuides();
        guides.snap = true;
        Cuboid reference = new Cuboid(new BlockPos(-5, 1, -6), new BlockPos(5, 3, 6));
        Cuboid relative = new Cuboid(new BlockPos(-1, -2, -1), new BlockPos(1, 2, 1));
        BlockPos position = new BlockPos(1, 4, 4);
        Face floor = new Face(position, 1, 1);
        Aim result = guides.align(floor, position, relative, reference);
        assertEquals(new BlockPos(0, 6, 5), result.pin());
        assertEquals(new BlockPos(0, 4, 5), result.contact());
        assertTrue(
            result.label()
                .contains("X center"));
        assertTrue(
            result.label()
                .contains("Z edge"));
        Face ceiling = new Face(position, 1, -1);
        assertEquals(
            new BlockPos(1, 2, 4),
            guides.align(ceiling, position, relative, null)
                .pin());
        guides.snap = false;
        assertEquals(
            position,
            guides.align(ceiling, position, relative, reference)
                .pin());
    }

    @Test
    public void nearbyMaterialEdgesSnapWhileGapsInChunkDataDoNot() {
        ConstructionGuides guides = new ConstructionGuides();
        guides.snap = true;
        BlockPos hit = new BlockPos(-4, 68, 0);
        Face face = new Face(hit, 1, 1);
        Cuboid slab = new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 0, 2));
        Aim result = guides.magnetic(face, hit, slab, null, p -> p.x >= -5);
        assertEquals(new BlockPos(-5, 68, 0), result.pin());
        assertEquals(
            hit,
            guides.magnetic(face, hit, slab, null, p -> p.x >= -5 ? true : null)
                .pin());
        Cuboid selection = new Cuboid(new BlockPos(-4, 24, 0), new BlockPos(4, 26, 10));
        assertEquals(
            hit,
            guides.magnetic(face, hit, slab, selection, p -> p.x >= -5)
                .pin());
    }

    @Test
    public void distributionRefitsAllAxesAndReleasesOnManualAdjustmentOrNewSelection() {
        EditorState state = new EditorState();
        state.tool(Tool.STACK);
        BlockPos start = new BlockPos(2, 6, 3);
        state.selection.commit(new Cuboid(start, new BlockPos(3, 7, 4)), false);
        state.stackCopies = 2;
        state.distributeTo(new BlockPos(-7, 9, 15));
        assertEquals(new BlockPos(-5, 2, 6), state.stackStep());
        state.stackCopies = 3;
        assertEquals(new BlockPos(-3, 1, 4), state.stackStep());
        state.setStackStep(new BlockPos(0, 2, 0));
        assertNull(state.distributionEnd());
        assertEquals(new BlockPos(0, 2, 0), state.stackStep());
        state.distributeTo(new BlockPos(8, 6, 9));
        state.selection.commit(new Cuboid(start, start), false);
        assertNull(state.distributionEnd());
    }
}
