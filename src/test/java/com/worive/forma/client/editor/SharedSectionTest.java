package com.worive.forma.client.editor;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.ShapeRepeat;

public class SharedSectionTest {

    private final Material glass = new Material("Glass", "minecraft:glass", 0, null);
    private final Material wool = new Material("Blue", "minecraft:wool", 11, null);
    private final BlockPos zero = new BlockPos(0, 0, 0);
    private final EditorState source = new EditorState();
    private final EditorState recipient = new EditorState();

    public SharedSectionTest() {
        source.tool(Tool.SHAPE);
        source.shapePin = new BlockPos(-500, 80, 400);
        source.setSection(
            new BuildSection(new BlockClipboard(zero, List.of(new BlockClipboard.Cell(zero, glass.block()))))
                .withMaterial(glass.block(), wool.block())
                .withRole(glass.block(), "Windows"));
        source.shapeRepeat = new ShapeRepeat(5, ShapeRepeat.Direction.NORTH, 2, 3);
    }

    @Test
    public void transfersAnIndependentGroupAtTheRecipientsAnchor() {
        String code = SharedSection.copy(source);
        source.shapePin = zero;
        assertEquals(code, SharedSection.copy(source));
        BlockPos at = new BlockPos(10, 65, 10);
        SharedSection.preview(code, at, List.of(glass, wool), 256, recipient, () -> recipient.tool(Tool.SHAPE));
        assertEquals(at, recipient.shapePin);
        assertFalse(recipient.revisingShape);
        assertEquals(
            "Windows",
            recipient.section()
                .roles()
                .get(glass.block()));
        assertEquals(
            4,
            recipient.sectionCells(at, 256)
                .size());
        assertEquals(
            wool.block(),
            recipient.sectionCells(at, 256)
                .get(at));
        recipient.resetSectionMaterials();
        assertEquals(
            wool.block(),
            source.section()
                .output(glass.block()));
    }

    @Test
    public void invalidCodesHeightAndMissingMaterialsLeaveTheDestinationAlone() {
        String code = SharedSection.copy(source);
        for (String invalid : new String[] { null, code + "!", "Forma/S3:", "other", code }) {
            assertThrows(
                IllegalArgumentException.class,
                () -> SharedSection.preview(invalid, zero, List.of(glass), 256, recipient, () -> fail("Changed tool")));
        }
        assertThrows(
            IllegalArgumentException.class,
            () -> SharedSection.preview(
                code,
                new BlockPos(0, 256, 0),
                List.of(glass, wool),
                256,
                recipient,
                () -> fail("Changed tool")));
        assertFalse(recipient.editingSection());
    }
}
