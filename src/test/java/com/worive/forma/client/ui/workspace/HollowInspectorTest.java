package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.Consumer;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class HollowInspectorTest {

    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final Rect shelf = new Rect(0, 120, 226, 30);
    private final HollowInspector inspector;
    private final Button apply;
    private BuildRequest submitted;

    public HollowInspectorTest() {
        state.tool = Tool.HOLLOW;
        root.bounds = new Rect(0, 0, 226, 150);
        BuildBackend backend = new BuildBackend() {

            @Override
            public String unavailable() {
                return "";
            }

            @Override
            public boolean busy() {
                return false;
            }

            @Override
            public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
                submitted = request;
                return false;
            }
        };
        BuildActions builds = new BuildActions(state, backend, () -> 256);
        Widget actions = root.add(new Widget());
        actions.bounds = shelf;
        inspector = root
            .add(new HollowInspector(state, builds, () -> "", NumberFormat.getInstance(Locale.US), actions));
        apply = (Button) actions.childrenView()
            .get(0);
        layout();
    }

    private void layout() {
        inspector.layout(0, 0, 226, true, true, shelf);
    }

    @Test
    public void disabledActionDistinguishesMissingRegionThinBoxAndExcessShell() {
        assertFalse(inspector.apply());
        assertEquals("Select a region to hollow", apply.disabledHelp.get());
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(12, 1, 8)), false);
        assertFalse(inspector.apply());
        assertTrue(
            apply.disabledHelp.get()
                .contains("3 blocks on each axis"));
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(12, 4, 8)), false);
        state.shellThickness = 3;
        assertFalse(inspector.apply());
        assertTrue(
            apply.disabledHelp.get()
                .contains("2 blocks"));
        assertNull(submitted);
        state.shellThickness = 2;
        assertEquals("45 interior · 540 shell blocks", inspector.actionStatus());
        state.globalMask.maxY = 1;
        assertTrue(
            inspector.actionStatus()
                .contains("before masking"));
        assertEquals("Clear interior", apply.label.get());
        input.down(190, 45, 0);
        input.up(190, 45, 0);
        layout();
        assertEquals(shelf, apply.bounds);
        assertEquals("Fill interior", apply.label.get());
        assertFalse(inspector.apply());
        assertTrue(
            apply.disabledHelp.get()
                .contains("Choose an interior block"));
        state.material = new Material("Brick", "minecraft:brick_block", 0, null);
        assertTrue(apply.enabled.getAsBoolean());
    }

    @Test
    public void pendingThicknessCannotApplyTheOldValueOnBlur() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(2, 2, 2)), false);
        assertTrue(apply.enabled.getAsBoolean());
        input.down(186, 12, 0);
        input.up(186, 12, 0);
        layout();
        assertFalse(apply.enabled.getAsBoolean());
        input.down(100, 130, 0);
        input.up(100, 130, 0);
        assertNull(submitted);
        layout();
        assertTrue(apply.enabled.getAsBoolean());
    }

    @Test
    public void largeCompoundSelectionDefersCountingToApply() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(15, 15, 15)), false);
        state.selection.commit(new Cuboid(new BlockPos(20, 0, 0), new BlockPos(23, 3, 3)), true);
        assertEquals("Interior checked on apply", inspector.actionStatus());
        assertTrue(apply.enabled.getAsBoolean());
    }
}
