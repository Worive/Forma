package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Base64;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.api.BuildTimeline.Design;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.ShapeRepeat.Direction;
import com.worive.forma.common.core.Symmetry;

public class BuildRecipeTest {

    private static final Material STONE = new Material("Stone", "minecraft:stone", 0, null);
    private static final Material EDGE = new Material("Brick", "minecraft:brick_block", 0, null);
    private static final BlockPos A = new BlockPos(-16, 77, 32);
    private static final BlockPos B = new BlockPos(18, 80, 40);

    @Test
    public void angledShapeReopensAtTheSameAngle() {
        EditorState source = new EditorState();
        source.tool(Tool.SHAPE);
        source.material = STONE;
        source.shapePin = A;
        source.shapeTurn = BlockTransform.NONE.rotatedDegrees(1, 37);
        Design model = new Design(4, BuildRecipe.encode(source, 256), List.of());
        EditorState restored = new EditorState();
        BuildRecipe.decode(model, List.of(STONE), 256)
            .restore(restored);
        assertEquals(source.shapeTurn, restored.shapeTurn);
    }

    @Test
    public void touchingProfilesKeepIndependentPinsButDuplicatesWithinAProfileAreInvalid() {
        var state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.material = STONE;
        state.addPathPoint(A);
        state.addPathPoint(B);
        state.addPathPoint(B);
        state.setFocusedPinMaterial(EDGE);
        state.addPathPoint(new BlockPos(18, 80, 48));
        var palette = List.of(STONE, EDGE);
        var saved = new Design(1, BuildRecipe.encode(state, 256), List.of());
        var restored = new EditorState();
        BuildRecipe.decode(saved, palette, 256)
            .restore(restored);
        assertEquals(state.pathPoints, restored.pathPoints);
        assertEquals(state.pathCells(256), restored.pathCells(256));

        var pins = state.pathPoints;
        state.pathPoints = List.of(pins.get(0), pins.get(1), pins.get(2), pins.get(2));
        String invalid = BuildRecipe.encode(state, 256);
        assertFalse(invalid.isEmpty());
        assertNull(BuildRecipe.decode(new Design(2, invalid, List.of()), palette, 256));
    }

    @Test
    public void savedSectionRequiresExactOriginalAndOutputVariantsAndRestoresEachIndependently() {
        BlockPos zero = new BlockPos(0, 0, 0), top = new BlockPos(0, 1, 0);
        Material birch = new Material("Birch", "minecraft:planks", 2, null);
        var source = new BlockClipboard(
            top,
            List.of(new BlockClipboard.Cell(zero, STONE.block()), new BlockClipboard.Cell(top, EDGE.block())));
        var palette = List.of(STONE, EDGE, birch);
        var state = new EditorState();
        BuildRecipe.sectionDraft(source, A, new ShapeRepeat(3, Direction.EAST, 1), palette, 256, Set.of())
            .restore(state);
        String original = BuildRecipe.encode(state, 256);
        assertTrue(original.startsWith("S1:"));
        state.changeSectionMaterial(EDGE.block(), birch.block());
        state.changeSectionMaterial(STONE.block(), birch.block());
        var model = new Design(91, BuildRecipe.encode(state, 256), List.of());
        assertTrue(
            model.recipe()
                .startsWith("S2:"));
        assertNull(BuildRecipe.decode(model, List.of(STONE, birch), 256));
        assertNull(
            BuildRecipe.decode(model, List.of(STONE, EDGE, new Material("Oak", "minecraft:planks", 0, null)), 256));
        birch.blockEntity = true;
        assertNull(BuildRecipe.decode(model, palette, 256));
        birch.blockEntity = false;
        var reopened = new EditorState();
        BuildRecipe.decode(model, palette, 256)
            .restore(reopened);
        assertEquals("", reopened.detachProblem());
        assertTrue(
            reopened.sectionCells(A, 256)
                .values()
                .stream()
                .allMatch(birch.block()::equals));
        reopened.changeSectionMaterial(STONE.block(), STONE.block());
        assertFalse(
            reopened.detachProblem()
                .isEmpty());
        assertEquals(
            STONE.block(),
            reopened.sectionCells(A, 256)
                .get(A));
        assertEquals(
            birch.block(),
            reopened.sectionCells(A, 256)
                .get(A.add(top)));
        reopened.changeSectionMaterial(STONE.block(), birch.block());
        assertEquals("", reopened.detachProblem());
        reopened.resetSectionMaterials();
        assertEquals(original, BuildRecipe.encode(reopened, 256));
        assertEquals(
            EDGE.block(),
            reopened.sectionCells(A, 256)
                .get(A.add(top)));
    }

    @Test
    public void roleEditsAreIndependentAcrossRestoresAndShareMaterialHistory() {
        var source = new BlockClipboard(
            new BlockPos(0, 0, 0),
            List.of(new BlockClipboard.Cell(new BlockPos(0, 0, 0), STONE.block())));
        var palette = List.of(STONE, EDGE);
        var state = new EditorState();
        BuildRecipe.sectionDraft(source, A, new ShapeRepeat(3, Direction.EAST, 1), palette, 256, Set.of())
            .restore(state);
        String plain = BuildRecipe.encode(state, 256);
        state.renameSectionRole(STONE.block(), " Wall ");
        state.changeSectionMaterial(STONE.block(), EDGE.block());
        var saved = BuildRecipe.decode(new Design(92, BuildRecipe.encode(state, 256), List.of()), palette, 256);
        var copy = new EditorState();
        saved.restore(copy);
        saved.restore(state);
        assertEquals(
            "Wall",
            copy.section()
                .roles()
                .get(STONE.block()));
        copy.renameSectionRole(STONE.block(), "Trim");
        assertFalse(
            copy.detachProblem()
                .isEmpty());
        copy.navigateMaterials(true);
        assertEquals("", copy.detachProblem());
        copy.navigateMaterials(false);
        copy.resetSectionMaterials();
        assertEquals(
            "Trim",
            copy.section()
                .roles()
                .get(STONE.block()));
        copy.renameSectionRole(STONE.block(), " ");
        assertEquals(plain, BuildRecipe.encode(copy, 256));
        assertEquals(
            "Wall",
            state.section()
                .roles()
                .get(STONE.block()));
        assertEquals(
            EDGE.block(),
            state.section()
                .output(STONE.block()));
    }

    @Test
    public void versionOneAlwaysRestoresASingleShape() {
        String old = "AQBkU0hBUEV8bWluZWNyYWZ0OnN0b25lfDB8Qk9YfFNPTElEfEJBU0VfQ0VOVEVSfDN8M3wzfGZhbHNlfGZhbHNlfDB8"
            + "ZmFsc2V8ZmFsc2V8U1RSQUlHSFR8MHxmYWxzZXxmYWxzZQECAwD////wAAAATQAAACA=";
        EditorState target = new EditorState();
        target.shapeRepeat = new ShapeRepeat(5, Direction.DOWN, 3);
        BuildRecipe.decode(new Design(5, old, List.of()), List.of(STONE), 256)
            .restore(target);
        assertEquals(ShapeRepeat.SINGLE, target.shapeRepeat);
        assertEquals(A, target.shapePin);
        assertEquals(target.shape.blocks(A), target.shapeBlocks(A, 256));
    }

    @Test
    public void repeatedWallsRoundTripWithTheirRotationAndSeparateOpenings() {
        EditorState source = new EditorState();
        source.tool(Tool.SHAPE);
        source.material = STONE;
        source.shapePin = A;
        source.setShapeType(Shape.Type.WINDOW_WALL);
        source.shapeTurn = BlockTransform.NONE.rotated(1, 1);
        source.shapeRepeat = new ShapeRepeat(3, Direction.NORTH, 2, 2);
        String encoded = BuildRecipe.encode(source, 256);
        byte[] bytes = Base64.getDecoder()
            .decode(encoded);
        assertEquals(2, bytes[0]);
        Design model = new Design(4, encoded, List.of(A));
        EditorState restored = new EditorState();
        restored.tool(Tool.SHAPE);
        BuildRecipe.decode(model, List.of(STONE), 256)
            .restore(restored);
        assertEquals(source.shapeRepeat, restored.shapeRepeat);
        assertEquals(source.shape, restored.shape);
        assertEquals(source.shapeBlocks(A, 256), restored.shapeBlocks(A, 256));
        assertEquals(Set.of(A), restored.revisionAir);
        assertFalse(restored.clipsShape());
        assertNull(BuildRecipe.decode(model, List.of(STONE), A.y + 1));
        bytes[0] = 1;
        assertNull(
            BuildRecipe.decode(
                new Design(
                    4,
                    Base64.getEncoder()
                        .encodeToString(bytes),
                    List.of()),
                List.of(STONE),
                256));
        String preset = ToolPreset.capture(source);
        assertNull(ToolPreset.apply(preset.replace("OPEN|2", "OPEN|4"), restored, List.of(STONE)));
        assertNull(ToolPreset.apply(preset.replace("NORTH", "SIDEWAYS"), restored, List.of(STONE)));
        assertNull(ToolPreset.apply(preset.replace("NORTH|2", "NORTH|-1"), restored, List.of(STONE)));
        assertEquals(source.shapeRepeat, restored.shapeRepeat);
        source.symmetry = new Symmetry(A, 1);
        assertEquals("", BuildRecipe.encode(source, 256));
    }

    @Test
    public void roadPreservesTangentsPaletteAndControlPoints() {
        EditorState source = new EditorState();
        source.tool(Tool.SHAPE);
        source.material = STONE;
        source.pathMode = true;
        source.deck = new PathDeck(3, true);
        source.deckEdge = EDGE;
        source.pathPoints = List.of(new EditorState.PathPin(A, 2, EDGE, 20, 80), new EditorState.PathPin(B));
        source.focusedPin = 1;
        source.symmetry = new Symmetry(A, 1);
        source.shapeTurn = BlockTransform.NONE.rotated(1, -1);
        Design design = new Design(17, BuildRecipe.encode(source, 256), List.of(A));
        EditorState preview = new EditorState();
        preview.tool(Tool.SHAPE);
        BuildRecipe.decode(design, List.of(STONE, EDGE), 256)
            .restore(preview);
        assertEquals(source.pathPoints, preview.pathPoints);
        assertEquals(source.deck, preview.deck);
        assertEquals(source.deckEdge, preview.deckEdge);
        assertEquals(source.focusedPin, preview.focusedPin);
        assertEquals(source.shapeTurn, preview.shapeTurn);
        assertEquals(source.symmetry, preview.symmetry);
        assertEquals(Set.of(A), preview.revisionAir);
        assertTrue(preview.revisingShape);
        assertFalse(preview.clipsShape());
        assertNull(BuildRecipe.decode(design, List.of(STONE), 256));
        assertNull(BuildRecipe.decode(new Design(1, "bad!", List.of()), List.of(STONE), 256));
    }

    @Test
    public void neverRebindClippingToAnUnrelatedSelection() {
        EditorState source = new EditorState();
        source.tool(Tool.SHAPE);
        source.material = STONE;
        source.shapePin = A;
        source.selection.commit(new Cuboid(A, B), false);
        assertEquals("", BuildRecipe.encode(source, 256));
        source.toggleShapeClipping();
        assertFalse(
            BuildRecipe.encode(source, 256)
                .isEmpty());
    }
}
