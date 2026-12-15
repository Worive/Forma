package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.Test;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class MaterialActionTest {

    private final EditorState state = new EditorState();
    private final BuildActions builds = new BuildActions(state, null, () -> 256);
    private final BlockPos origin = new BlockPos(0, 64, 0);
    private final Material stone = new Material("Stone", "minecraft:stone", 0, null);
    private final Material dirt = new Material("Dirt", "minecraft:dirt", 0, null);
    private final BlockCounts counts = BlockCounts.count(Stream.of(stone.block()));

    @Test
    public void fillAndReplaceRecheckOutputSourcesMaskSelectionAndResultBeforeCopy() {
        state.tool(Tool.FILL);
        state.material = stone;
        state.selection.commit(new Cuboid(origin, origin), false);
        state.previewMaterials = new EditorState.PreviewMaterials(builds.fillRequest(), null, 0, counts);
        assertSame(counts, MaterialAction.preview(state, builds));
        state.material = dirt;
        assertNull(MaterialAction.preview(state, builds));
        state.material = stone;
        state.globalMask.air = true;
        assertNull(MaterialAction.preview(state, builds));
        state.globalMask.clear();
        state.replacing = true;
        state.replaceSources.add(new EditorState.MatchEntry(dirt));
        assertNull(MaterialAction.preview(state, builds));
        state.previewMaterials = new EditorState.PreviewMaterials(builds.fillRequest(), null, 1, counts);
        assertNull(MaterialAction.preview(state, builds));
        state.previewMaterials = new EditorState.PreviewMaterials(builds.fillRequest(), null, 0, counts);
        assertSame(counts, MaterialAction.preview(state, builds));
        state.replaceSources.get(0).anyMetadata = true;
        assertNull(MaterialAction.preview(state, builds));
        state.replaceSources.get(0).anyMetadata = false;
        state.clearSelection();
        assertNull(MaterialAction.preview(state, builds));
        state.tool(Tool.FLOOD);
        assertNull(state.previewMaterials);
    }

    @Test
    public void pinnedFloodRejectsPaletteCandidatesAndReleasedPins() {
        state.tool(Tool.FLOOD);
        state.editPin = origin;
        state.material = stone;
        state.previewMaterials = new EditorState.PreviewMaterials(builds.previewTarget(origin, dirt), null, 0, counts);
        assertNull(MaterialAction.preview(state, builds));
        state.previewMaterials = new EditorState.PreviewMaterials(builds.targetEdit(origin), null, 0, counts);
        assertSame(counts, MaterialAction.preview(state, builds));
        state.editPin = null;
        assertNull(MaterialAction.preview(state, builds));
    }

    private String copied;
    private int applied;
    private String notice;

    @Test
    public void hoverIsBoundedAndRightClickCopiesAllVariantsWithoutSubmitting() {
        BlockCounts mix = BlockCounts.count(
            IntStream.rangeClosed(1, 8)
                .mapToObj(i -> new BlockVariant("test:block", i)));
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 200, 30);
        TextEdit.Clipboard clipboard = new TextEdit.Clipboard() {

            public String read() {
                return copied;
            }

            public void write(String text) {
                copied = text;
            }
        };
        Input input = new Input(root, clipboard);
        MaterialAction action = root.add(
            new MaterialAction(
                "Fill",
                null,
                () -> applied++,
                () -> mix,
                "Incoming blocks",
                NumberFormat.getIntegerInstance(Locale.ROOT),
                clipboard,
                text -> notice = text));
        action.bounds = root.bounds;
        action.help = "Edit details";
        String tooltip = action.tooltip(1, 1);
        assertTrue(tooltip.startsWith("Edit details\nIncoming blocks · 8\n1 × #1 · test:block"));
        assertTrue(tooltip.contains("+2 more\nRight-click"));
        assertFalse(tooltip.contains("#7"));
        input.down(1, 1, 1);
        input.up(1, 1, 1);
        assertEquals("Copied block counts", notice);
        assertEquals(
            9,
            copied.lines()
                .count());
        assertTrue(copied.endsWith("1\ttest:block\t8"));
        assertEquals(0, applied);
        input.down(1, 1, 0);
        input.up(1, 1, 0);
        assertEquals(1, applied);
        action.enabled = () -> false;
        copied = null;
        assertEquals("Edit details", action.tooltip(1, 1));
        input.down(1, 1, 1);
        input.up(1, 1, 1);
        assertNull(copied);
        assertEquals(1, applied);
    }

}
