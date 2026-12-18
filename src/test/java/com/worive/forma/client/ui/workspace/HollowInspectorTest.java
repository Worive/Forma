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
import com.worive.forma.client.ui.core.UiKey;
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
    private int submissions;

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
                submissions++;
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
    public void aPressBetweenLayoutsOnlyDismissesTheUnfinishedEdit() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(8, 8, 8)), false);
        input.down(186, 12, 0);
        input.up(186, 12, 0);
        input.key(UiKey.OTHER, '2', false, false);
        input.down(100, 130, 0);
        layout();
        input.up(100, 130, 0);
        assertEquals(0, submissions);
        assertEquals(1, state.shellThickness);
        assertFalse(input.hasFocus());
        assertTrue(inspector.apply());
        assertEquals(1, submissions);
    }

    @Test
    public void labelsAndChoicesKeepTheirColumnsAtBothWidths() {
        for (int width : new int[] { 226, 387 }) {
            root.bounds = new Rect(0, 0, width, 150);
            inspector.layout(0, 0, width, true, true, shelf);
            LabelPaint paint = new LabelPaint();
            input.draw(paint);
            assertEquals(90, inspector.contentHeight(width));
            assertEquals(92, paint.labels.get("Shell (blocks)").width);
            assertEquals(34, paint.labels.get("Interior").y);
            Rect warning = paint.labels.get("Can replace chests and signs");
            assertEquals(66, warning.y);
            assertEquals(width, warning.width);
            var children = inspector.childrenView();
            assertEquals(96, children.get(0).bounds.x);
            assertEquals((width - 100) / 2, children.get(1).bounds.width);
            assertEquals(width, children.get(2).bounds.right());
            assertEquals(shelf, apply.bounds);
        }
    }

    @Test
    public void keyboardEditCommitsOnceBeforeExplicitApply() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(8, 8, 8)), false);
        input.down(186, 12, 0);
        input.up(186, 12, 0);
        for (char c : "1+2".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        layout();
        assertFalse(inspector.apply());
        input.key(UiKey.ENTER, '\r', false, false);
        assertEquals(3, state.shellThickness);
        assertNull(submitted);
        layout();
        input.down(100, 130, 0);
        layout();
        input.up(100, 130, 0);
        assertEquals(1, submissions);
        assertEquals(3, ((BuildRequest.Hollow) submitted).thickness());
    }

    @Test
    public void invalidDraftSurvivesRelayoutAndTabCancelsWithoutSubmitting() {
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(8, 8, 8)), false);
        input.draw(new LabelPaint());
        input.key(UiKey.TAB, '\0', false, false);
        input.key(UiKey.TAB, '\0', false, false);
        input.key(UiKey.ENTER, '\r', false, false);
        input.key(UiKey.OTHER, '0', false, false);
        input.key(UiKey.ENTER, '\r', false, false);
        for (int i = 0; i < 20; i++) {
            inspector.contentHeight(320);
            layout();
            input.reconcileLayout();
            input.draw(new LabelPaint());
            assertFalse(inspector.apply());
        }
        assertEquals(1, state.shellThickness);
        assertEquals(0, submissions);
        input.key(UiKey.TAB, '\0', false, false);
        assertTrue(
            input.focused(
                inspector.childrenView()
                    .get(1)));
        assertTrue(apply.enabled.getAsBoolean());
        input.key(UiKey.TAB, '\0', true, false);
        input.key(UiKey.ENTER, '\r', false, false);
        input.key(UiKey.OTHER, '2', false, false);
        input.key(UiKey.ENTER, '\r', false, false);
        assertEquals(0, submissions);
        assertTrue(inspector.apply());
        assertEquals(1, submissions);
        assertEquals(2, ((BuildRequest.Hollow) submitted).thickness());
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
