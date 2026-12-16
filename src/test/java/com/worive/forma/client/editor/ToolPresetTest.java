package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.List;

import org.junit.Test;

import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Type;
import com.worive.forma.common.core.ShapeRepeat;

public class ToolPresetTest {

    private static final Material BASE = new Material("Stone", "minecraft:stone", 0, null);
    private static final Material TRIM = new Material("Panel", "example:panel", 13, null);
    private static final List<Material> MATERIALS = List
        .of(BASE, new Material("Panel", "example:panel", 2, null), TRIM);

    private static EditorState shape(Type type) {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setShapeType(type);
        state.material = BASE;
        return state;
    }

    @Test
    public void trimSurvivesRepeatedOpeningsAndLegacyPresetsClearIt() {
        for (Type type : List.of(Type.ARCH, Type.ARCADE, Type.WINDOW_WALL, Type.DOOR_WALL)) {
            EditorState source = shape(type);
            source.shapeRepeat = new ShapeRepeat(4, ShapeRepeat.Direction.NORTH, 3, 2);
            String legacy = ToolPreset.capture(source);
            source.shapeTrim = TRIM;
            String preset = ToolPreset.capture(source);
            assertEquals(legacy + "|TRIM|example:panel|13", preset);
            EditorState target = shape(Type.BOX);
            assertEquals(Tool.SHAPE, ToolPreset.apply(preset, target, MATERIALS));
            assertEquals(source.shape, target.shape);
            assertEquals(source.shapeRepeat, target.shapeRepeat);
            assertSame(BASE, target.material);
            assertSame(TRIM, target.shapeTrim);
            assertEquals(Tool.SHAPE, ToolPreset.apply(legacy, target, MATERIALS));
            assertNull(target.shapeTrim);
        }
    }

    @Test
    public void pathsAndOtherShapesOmitAndRejectTrim() {
        for (Type type : List.of(Type.ARCH, Type.BOX, Type.GABLE)) {
            EditorState state = shape(type);
            state.pathMode = type == Type.ARCH;
            String plain = ToolPreset.capture(state);
            state.shapeTrim = TRIM;
            assertEquals(plain, ToolPreset.capture(state));
            assertNull(ToolPreset.apply(plain + "|TRIM|example:panel|13", state, MATERIALS));
        }
    }

    @Test
    public void invalidTrimLeavesCurrentSettingsIntact() {
        Material chest = new Material("Chest", "minecraft:chest", 0, null);
        chest.blockEntity = true;
        List<Material> materials = List.of(BASE, TRIM, chest);
        String preset = ToolPreset.capture(shape(Type.ARCH)) + "|TRIM|";
        EditorState target = shape(Type.DOOR_WALL);
        target.shapeTrim = TRIM;
        Shape original = target.shape;
        for (String invalid : List.of(
            "example:panel",
            "example:panel|",
            "example:panel|16",
            "example:panel|3",
            "missing:block|0",
            "minecraft:chest|0",
            "example:panel|13|extra")) {
            assertNull(invalid, ToolPreset.apply(preset + invalid, target, materials));
            assertSame(original, target.shape);
            assertSame(TRIM, target.shapeTrim);
        }
    }
}
