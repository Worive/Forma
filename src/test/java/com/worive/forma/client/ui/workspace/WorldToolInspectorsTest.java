package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;
import java.util.function.Consumer;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class WorldToolInspectorsTest {

    private final EditorState state = new EditorState();
    private final Widget shelf = new Widget();
    private final Rect panel = new Rect(0, 0, 232, 400);
    private final Rect action = new Rect(0, 410, 232, 28);
    private final BlockPos origin = new BlockPos(0, 0, 0);
    private BuildRequest submitted;
    private Consumer<BuildResult> completion;
    private final BuildActions builds = new BuildActions(state, new BuildBackend() {

        @Override
        public String unavailable() {
            return "";
        }

        @Override
        public List<Biome> biomes() {
            return List.of(new Biome(1, "Plains"));
        }

        @Override
        public boolean busy() {
            return false;
        }

        @Override
        public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
            submitted = request;
            completion = complete;
            return true;
        }
    }, () -> 256);

    private static Button button(Widget parent, String label) {
        for (Widget child : parent.childrenView()) {
            if (child.visible && child instanceof Button button && label.equals(button.label.get())) return button;
        }
        throw new AssertionError("Missing " + label);
    }

    @Test
    public void pinnedCopiesKeepPreviewOrderAndSeedAcrossClipboardChangesAndApply() {
        state.tool = Tool.VEGETATION;
        state.scatter = true;
        state.vegetationSeed = 42;
        state.selection.commit(new Cuboid(origin, new BlockPos(15, 5, 15)), false);
        VegetationInspector inspector = new VegetationInspector(state, builds, shelf, () -> "", () -> {});
        inspector.layout(panel, true, true, action);
        Button pin = button(inspector, "Pin clipboard");
        assertFalse(pin.press());
        builds.loadClipboard(new BlockClipboard(origin, List.of()));
        assertFalse(pin.press());
        BlockClipboard tree = new BlockClipboard(
            origin,
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:log", 0))));
        BlockClipboard rock = new BlockClipboard(
            origin,
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))));
        builds.loadClipboard(tree);
        assertTrue(pin.press());
        assertFalse(pin.press());
        assertFalse(button(inspector, "Clipboard").press());
        builds.loadClipboard(rock);
        assertEquals(List.of(tree), builds.scatterSources());
        assertTrue(button(inspector, "Clipboard").press());
        List<BlockClipboard> preview = builds.scatterSources();
        assertEquals(List.of(rock, tree), preview);
        assertTrue(pin.press());
        builds.loadClipboard(null);
        assertEquals(preview, builds.scatterSources());
        assertTrue(inspector.apply());
        BuildRequest.ScatterSchematics request = (BuildRequest.ScatterSchematics) submitted;
        assertEquals(preview, request.sources());
        assertEquals(
            42,
            request.settings()
                .seed());
        completion.accept(new BuildResult("Scattered", BuildTimeline.EMPTY, null, true));
        assertEquals(
            request.settings(),
            builds.scattering()
                .settings());
    }

    @Test
    public void scatterCountsClipboardAgainstSourceLimitAndKeepsLayoutControlInPlace() {
        state.tool = Tool.VEGETATION;
        VegetationInspector inspector = new VegetationInspector(state, builds, shelf, () -> "", () -> {});
        inspector.layout(panel, true, true, action);
        assertTrue(button(inspector, "Scatter").press());
        state.selection.commit(new Cuboid(origin, origin), false);
        inspector.layout(panel, true, true, action);
        assertFalse(inspector.apply());
        assertFalse(button(inspector, "Clipboard").press());
        int layoutY = button(inspector, "New layout").bounds.y;
        BlockClipboard copy = new BlockClipboard(
            origin,
            List.of(new BlockClipboard.Cell(origin, new BlockVariant("minecraft:stone", 0))));
        for (int i = 0; i < BuildRequest.ScatterSchematics.MAX_SOURCES; i++) {
            state.scatterSources.add(new EditorState.ScatterSource("stone", copy));
        }
        builds.loadClipboard(new BlockClipboard(origin, copy.cells));
        inspector.layout(panel, true, true, action);
        assertEquals(layoutY, button(inspector, "New layout").bounds.y);
        assertFalse(button(inspector, "Add schematic…").press());
        assertFalse(button(inspector, "Pin clipboard").press());
        assertFalse(builds.canPlant());
        builds.plant();
        assertFalse(inspector.apply());
        assertNull(submitted);
        assertTrue(button(inspector, "Clipboard").press());
        assertFalse(button(inspector, "Clipboard").press());
        assertEquals("Calculating preview…", inspector.status());
        assertFalse(inspector.apply());
        state.scatterScanning = false;
        assertEquals("No copies in preview", inspector.status());
        assertTrue(inspector.apply());
        assertEquals(
            BuildRequest.ScatterSchematics.MAX_SOURCES,
            ((BuildRequest.ScatterSchematics) submitted).sources()
                .size());
    }

    @Test
    public void biomeScopeFollowsTheTargetAndIgnoresInactiveFormulaErrors() {
        state.tool = Tool.BIOME;
        BiomeInspector inspector = new BiomeInspector(
            state,
            builds,
            NumberFormat.getIntegerInstance(),
            new Input(shelf),
            null,
            shelf,
            () -> "");
        inspector.layout(0, 0, panel.width, true, true, action);
        state.selection.commit(new Cuboid(origin, new BlockPos(0, 9, 0)), false);
        assertEquals("1 column · Plains", inspector.status());
        assertTrue(button(inspector, "Formula").press());
        assertEquals("Formula over 1 column · Plains", inspector.status());
        state.biomeExpression = "(";
        assertFalse(inspector.apply());
        assertEquals(builds.biomeProblem(), button(shelf, "Set biome").tooltip(0, 0));
        assertTrue(button(inspector, "Column").press());
        assertFalse(inspector.apply());
        assertEquals("Right-click a column", inspector.status());
        state.editPin = new BlockPos(-7, 30, 12);
        assertEquals("X -7 · Z 12 · Plains", inspector.status());
        assertTrue(inspector.apply());
        List<Cuboid> columns = ((BuildRequest.SetBiome) submitted).selection();
        assertEquals(1, columns.size());
        assertEquals(state.editPin, columns.get(0).min);
        assertEquals(state.editPin, columns.get(0).max);
        assertTrue(button(inspector, "Regenerate").press());
        assertEquals("10 selected blocks", inspector.status());
        assertTrue(inspector.apply());
        assertEquals(new BuildRequest.Regenerate(state.selection.disjointSnapshot()), submitted);
    }

    @Test
    public void cleanupRequiresAScopeAndTypesBeforeReview() {
        state.tool = Tool.CLEANUP;
        StringBuilder question = new StringBuilder();
        CleanupInspector inspector = new CleanupInspector(
            state,
            builds,
            shelf,
            () -> "",
            (text, run) -> question.append(text));
        inspector.layout(panel, true, true, action);
        assertFalse(inspector.apply());
        int top = button(inspector, "Hostile mobs").bounds.y;
        assertTrue(button(inspector, "Radius").press());
        inspector.layout(panel, true, true, action);
        assertEquals(top, button(inspector, "Hostile mobs").bounds.y);
        assertFalse(inspector.apply());
        assertEquals("Right-click to pin a center", inspector.status());
        state.viewer = origin;
        state.cleanupKinds.clear();
        assertFalse(inspector.apply());
        assertEquals("Choose an entity type to remove", button(shelf, "Remove entities…").tooltip(0, 0));
        assertEquals(0, question.length());
        assertTrue(button(inspector, "Dropped items").press());
        assertTrue(inspector.apply());
        assertTrue(
            question.toString()
                .contains("camera"));
        assertNull(submitted);
    }
}
