package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Shape;

public class ViewportDimensionsTest {

    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final ViewportDimensions dimensions = root.add(new ViewportDimensions(state, input, () -> 256));

    private TextField field(int axis) {
        root.bounds = new Rect(0, 0, 640, 480);
        dimensions.layout(10, 10, 320, true);
        return (TextField) dimensions.childrenView()
            .get(axis);
    }

    @Test
    public void expressionCommitsOneResizeInReverseOrderAndStaysInsideWorld() {
        BlockPos start = new BlockPos(10, 5, 4);
        state.selection.commit(new Cuboid(start, new BlockPos(6, 3, 1)), false);
        TextField x = field(0);
        input.focus(x);
        x.set("3*4");
        input.key(UiKey.ENTER, '\0', false, false);
        Cuboid box = state.selection.activeBox();
        assertSame(start, box.cornerA);
        assertEquals(new BlockPos(-1, 3, 1), box.cornerB);
        TextField y = field(1);
        input.focus(y);
        y.set("7");
        input.key(UiKey.ENTER, '\0', false, false);
        assertTrue(input.focused(y));
        assertSame(box, state.selection.activeBox());
        y.step.accept(20);
        assertEquals(0, state.selection.activeBox().min.y);
        dimensions.layout(10, 10, 160, true);
        assertFalse(dimensions.visible);
    }

    @Test
    public void pinIsFixedAndLinkedShapeUsesInspectorLimits() {
        state.tool(Tool.SHAPE);
        BlockPos pin = new BlockPos(10, 5, 4);
        state.shapePin = pin;
        state.separateShapeXZ = false;
        field(0).step.accept(4);
        assertEquals(7, state.shape.width());
        assertEquals(7, state.shape.depth());
        assertFalse(field(2).visible);
        state.setShapeType(Shape.Type.ARCADE);
        field(0).step.accept(-100);
        assertEquals(Shape.minimumWidth(state.shape.bays()), state.shape.width());
        assertSame(pin, state.shapePin);
        state.pathMode = true;
        dimensions.layout(10, 10, 320, true);
        assertFalse(dimensions.visible);
    }
}
