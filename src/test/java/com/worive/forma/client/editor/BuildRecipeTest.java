package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.api.BuildTimeline.Design;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Symmetry;

public class BuildRecipeTest {

    private static final Material STONE = new Material("Stone", "minecraft:stone", 0, null);
    private static final Material EDGE = new Material("Brick", "minecraft:brick_block", 0, null);
    private static final BlockPos A = new BlockPos(-16, 77, 32);
    private static final BlockPos B = new BlockPos(18, 80, 40);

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
        Design design = new Design(17, BuildRecipe.encode(source), List.of(A));
        EditorState preview = new EditorState();
        preview.tool(Tool.SHAPE);
        BuildRecipe.decode(design, List.of(STONE, EDGE))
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
        assertNull(BuildRecipe.decode(design, List.of(STONE)));
        assertNull(BuildRecipe.decode(new Design(1, "bad!", List.of()), List.of(STONE)));
    }

    @Test
    public void neverRebindClippingToAnUnrelatedSelection() {
        EditorState source = new EditorState();
        source.tool(Tool.SHAPE);
        source.material = STONE;
        source.shapePin = A;
        source.selection.commit(new Cuboid(A, B), false);
        assertEquals("", BuildRecipe.encode(source));
        source.toggleShapeClipping();
        assertFalse(
            BuildRecipe.encode(source)
                .isEmpty());
    }
}
