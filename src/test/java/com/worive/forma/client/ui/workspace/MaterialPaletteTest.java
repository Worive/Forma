package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.Test;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialColors;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.MaterialSets.Entry;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

public class MaterialPaletteTest {

    private final Material white = new Material("White", "minecraft:wool", 0, null);
    private final Material red = new Material("Red", "minecraft:wool", 14, null);
    private final Material stone = new Material("Stone", "minecraft:stone", 0, null);
    private final EditorState state = new EditorState();
    private final MaterialSets sets = MaterialSets.inMemory();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private BlockVariant firstBlock = white.block();
    private final SelectionBlocks selection = new SelectionBlocks(
        state.selection,
        pos -> pos.x == 0 ? firstBlock : red.block(),
        List.of(white, red, stone),
        NumberFormat.getIntegerInstance());
    private String shared;
    private final TextEdit.Clipboard clipboard = new TextEdit.Clipboard() {

        public void write(String value) {
            shared = value;
        }

        public String read() {
            return shared;
        }
    };
    private final MaterialPalette palette = new MaterialPalette(
        state,
        input,
        clipboard,
        List.of(white, red, stone),
        NumberFormat.getIntegerInstance(),
        sets,
        selection,
        new Toasts(),
        this::openPicker,
        input::closePopup);
    private final OutputPatternInspector output = root.add(new OutputPatternInspector(state, input, null, palette));

    @Test
    public void roleFieldsReplacePickersWithoutMovingRowsAndCommitOnBlur() {
        BlockPos zero = new BlockPos(0, 0, 0), top = new BlockPos(0, 1, 0);
        var source = new BlockClipboard(
            top,
            List.of(new BlockClipboard.Cell(zero, white.block()), new BlockClipboard.Cell(top, red.block())));
        var backend = new BuildBackend() {

            public String unavailable() {
                return "";
            }

            public boolean busy() {
                return false;
            }

            public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
                complete.accept(new BuildResult("Copied", BuildTimeline.EMPTY, source));
                return true;
            }
        };
        state.selection.commit(new Cuboid(zero, top), false);
        new BuildActions(state, backend, () -> 256)
            .repeatSelection(List.of(white, red), () -> true, () -> state.tool(Tool.SHAPE), bounds -> {});
        root.bounds = new Rect(0, 0, 232, 200);
        var rows = root.add(new SectionMaterials(state, palette, clipboard));
        rows.layout(0, 0, 232);
        int height = rows.height();
        assertEquals("2 materials", rows.heading());
        input.down(190, 10, 0);
        input.up(190, 10, 0);
        rows.layout(0, 0, 232);
        assertEquals(height, rows.height());
        input.down(50, 40, 0);
        input.up(50, 40, 0);
        for (char c : "Wall".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.down(190, 10, 0);
        input.up(190, 10, 0);
        state.changeSectionMaterial(white.block(), red.block());
        state.changeSectionMaterial(red.block(), white.block());
        rows.layout(0, 0, 232);
        assertEquals(height, rows.height());
        assertEquals(
            "Wall",
            state.section()
                .roles()
                .get(white.block()));
        assertTrue(buttons(rows).anyMatch(b -> "Wall".equals(b.label.get()) && b.bounds.y == 30));
        assertTrue(buttons(rows).anyMatch(b -> "White".equals(b.label.get()) && b.bounds.y == 60));
    }

    @Test
    public void colorDockPreviewsUntilChosenAndReranksWhenSwitchingPalettes() {
        var materials = List.of(white, red, stone);
        for (Material m : materials) {
            int rgb = m == white ? 0xffffff : m == red ? 0xff0000 : 0x888888;
            m.sample = new MaterialColors.Sample(
                rgb,
                ColorMath.lab(rgb),
                "cube",
                "Smooth",
                true,
                true,
                true,
                true,
                false,
                t -> 0);
        }
        state.tool(Tool.RECOLOR);
        var origin = new BlockPos(0, 0, 0);
        state.selection.commit(new Cuboid(origin, origin), false);
        state.recolor.tick(state.selection, p -> white.block(), b -> "Wall");
        root.bounds = new Rect(0, 0, 300, 620);
        RecolorBrowser browser = root.add(palette.recolor);
        browser.layout(root.bounds);
        PaletteGrid grid = (PaletteGrid) browser.childrenView()
            .stream()
            .filter(PaletteGrid.class::isInstance)
            .findFirst()
            .orElseThrow();
        assertSame(white, grid.candidate());
        int x = grid.bounds.x + 50, y = grid.bounds.y + 12;
        assertNull(browser.preview(x, y, 0));
        assertSame(stone, browser.preview(x, y, 160));
        assertNull(state.recolor.request(state.selection, null));
        assertNull(browser.preview(-1, -1, 200));
        input.down(x, y, 0);
        input.up(x, y, 0);
        assertEquals(
            stone.block(),
            state.recolor.active()
                .output());
        browser.layout(root.bounds);
        assertSame(stone, grid.candidate());
        state.recolor.set(red.block());
        browser.layout(root.bounds);
        assertSame(red, grid.candidate());
        state.recolor.active().locked = true;
        browser.layout(root.bounds);
        assertFalse(grid.visible);
        assertNull(browser.preview(x, y, 400));
        assertNull(browser.preview(x, y, 700));
    }

    private void openPicker() {
        input.openPopup(palette);
        palette.focusSearch();
    }

    private void layout() {
        root.bounds = new Rect(0, 0, 500, 500);
        output.layout(root.bounds);
        if (input.popupOpen()) palette.layout(root.bounds);
    }

    private Stream<Button> buttons(Widget parent) {
        return parent.childrenView()
            .stream()
            .filter(child -> child.visible)
            .flatMap(child -> child instanceof Button button ? Stream.of(button) : buttons(child));
    }

    private Button button(String label) {
        layout();
        return buttons(input.clickable()).filter(button -> label.equals(button.label.get()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Missing button " + label));
    }

    private void selectSet(int row) {
        layout();
        int y = palette.bounds.y + 32 + row * MaterialSetList.ROW;
        input.down(20, y, 0);
        input.up(20, y, 0);
    }

    @Test
    public void losingWindowFocusKeepsTheSetPickerAndDoubleClickLoadsTheRow() {
        sets.save("Trim", List.of(new Entry(stone.block(), 1)));
        state.tool = Tool.FILL;
        state.material = white;
        output.openSets();
        input.releasePointer();
        assertTrue(input.popupOpen());
        selectSet(0);
        assertSame(white, state.material);
        selectSet(0);
        assertFalse(input.popupOpen());
        assertSame(stone, state.material);
    }

    @Test
    public void pasteSelectsAnIndependentMixWithoutOverwritingOrLoadingIt() {
        String name = "A".repeat(MaterialSets.MAX_NAME);
        var original = sets.save(name, List.of(new Entry(stone.block(), 1)));
        state.tool = Tool.PAINT;
        state.weightedFill = true;
        output.addMaterial(white);
        output.openSets();
        assertFalse(button("Copy").press());
        selectSet(0);
        assertTrue(button("Copy").press());
        assertEquals(original, MaterialSets.shared(shared));
        shared = "ordinary text";
        assertTrue(button("Paste").press());
        assertEquals(List.of(original), sets.sets());
        var entries = List.of(new Entry(red.block(), 4), new Entry(white.block(), 1));
        shared = MaterialSets.share(new MaterialSets.Set(name, entries));
        assertTrue(button("Paste").press());
        assertTrue(button("Paste").press());
        assertEquals(
            2,
            sets.sets()
                .size());
        assertEquals(original, sets.find(name));
        assertEquals(
            entries,
            sets.find(name.substring(4) + " (2)")
                .entries());
        assertEquals(1, state.fillMix.size());
        assertTrue(button("Load").press());
        assertEquals(red.block(), state.fillMix.get(0).material.block());
        assertEquals(4, state.fillMix.get(0).weight);
    }

    @Test
    public void pairsUseOutputOrderWithoutChangingTheSavedMix() {
        state.tool = Tool.FILL;
        state.replacing = true;
        state.replaceSources.add(new EditorState.MatchEntry(white));
        state.replaceSources.add(new EditorState.MatchEntry(red));
        output.addMaterial(red);
        output.addMaterial(white);
        state.fillMix.get(0).weight = 7;
        state.patternMode = PatternMode.GRADIENT;
        assertTrue(button("Pairs").press());
        assertTrue(state.pairOutputs());
        assertEquals(
            1,
            state.outputPattern()
                .entries()
                .get(0)
                .weight());
        assertEquals(
            red.block(),
            state.outputPattern()
                .entries()
                .get(0)
                .material()
                .block());
        layout();
        assertFalse(buttons(root).anyMatch(b -> "Gradient".equals(b.label.get())));
        assertTrue(button("Weighted").press());
        assertFalse(state.pairOutputs());
        assertEquals(7, state.fillMix.get(0).weight);
        assertTrue(button("Depth").press());
        assertEquals(
            PatternMode.DEPTH,
            MaterialSets.Pattern.capture(state)
                .mode());
        assertTrue(button("Damp").press());
        state.dampStrength = 47;
        var damp = MaterialSets.Pattern.capture(state);
        state.dampStrength = 0;
        damp.restore(state);
        assertEquals(
            new OutputPattern.Damp(state.clusterScale, 47),
            state.outputPattern()
                .layout());
        assertTrue(button("Shade").press());
        state.patternStrength(38);
        var shade = MaterialSets.Pattern.capture(state);
        assertTrue(button("Occlusion").press());
        state.patternStrength(64);
        assertEquals(
            new OutputPattern.Occlusion(64),
            state.outputPattern()
                .layout());
        state.shadeStrength = 0;
        shade.restore(state);
        assertEquals(
            new OutputPattern.Shade(38),
            state.outputPattern()
                .layout());
        assertTrue(button("Wear").press());
        assertEquals(
            PatternMode.WEAR,
            MaterialSets.Pattern.capture(state)
                .mode());
    }

    private void openSelectionSets() {
        state.tool = Tool.PAINT;
        state.material = stone;
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 0)), false);
        output.openSets();
        layout();
        for (char c : "Trim".toCharArray()) input.key(UiKey.OTHER, c, false, false);
    }

    @Test
    public void savingSelectionKeepsActiveOutputAndLoadsExactVariantsOnRequest() {
        openSelectionSets();
        state.weightedFill = state.fillMixStarted = true;
        state.fillMix.add(new MixEntry(stone));
        state.patternMode = PatternMode.GRADIENT;
        assertFalse(button("Save selection").press());
        selection.tick(true);
        assertTrue(button("Save selection").press());
        assertTrue(input.popupOpen());
        assertTrue(
            sets.recent()
                .isEmpty());
        assertEquals(1, state.fillMix.size());
        assertSame(stone, state.fillMix.get(0).material);
        assertEquals(PatternMode.GRADIENT, state.patternMode);
        var saved = sets.find("Trim");
        assertNull(saved.pattern());
        assertEquals(List.of(new Entry(red.block(), 3), new Entry(white.block(), 1)), saved.entries());
        assertTrue(button("Load").press());
        assertFalse(input.popupOpen());
        assertSame(red, state.fillMix.get(0).material);
        assertSame(white, state.fillMix.get(1).material);
        assertEquals(3, state.fillMix.get(0).weight);
    }

    @Test
    public void selectionOverwriteRequiresItsOwnConfirmation() {
        var old = sets.save("Trim", List.of(new Entry(stone.block(), 1)));
        openSelectionSets();
        selection.tick(true);
        assertTrue(button("Overwrite").press());
        assertTrue(button("Save selection").press());
        assertSame(old, sets.find("Trim"));
        assertTrue(button("Confirm overwrite").press());
        assertEquals(
            selection.sample(),
            sets.find("Trim")
                .entries());
        assertSame(stone, state.material);
    }

    @Test
    public void unsupportedSelectionReportsExactVariantAndNeverSavesAPartialSet() {
        openSelectionSets();
        red.blockEntity = true;
        selection.tick(true);
        assertEquals("Block entity · minecraft:wool:14", button("Save selection").disabledHelp.get());
        assertFalse(button("Save selection").press());
        red.blockEntity = false;
        for (String id : List.of("minecraft:wool", "missing:block")) {
            firstBlock = new BlockVariant(id, 7);
            selection.tick(false);
            selection.tick(true);
            Button save = button("Save selection");
            assertTrue(
                save.disabledHelp.get()
                    .endsWith(id + ":7"));
            assertFalse(save.press());
            assertFalse(button("Mix from region").press());
        }
        assertTrue(
            sets.sets()
                .isEmpty());
        assertSame(stone, state.material);
    }

    @Test
    public void samplingUsesOnlyFinishedCountsAndCanBeSavedAsAnOrdinarySet() {
        state.tool = Tool.PAINT;
        state.material = stone;
        state.selection.commit(new Cuboid(new BlockPos(0, 0, 0), new BlockPos(3, 0, 0)), false);
        output.openSets();
        assertTrue(palette.samplingSelection());
        assertFalse(button("Mix from region").press());
        assertSame(stone, state.material);
        selection.tick(true);
        assertTrue(button("Mix from region").press());
        assertFalse(input.popupOpen());
        assertTrue(state.usesFillMix());
        assertEquals(
            List.of(new Entry(red.block(), 3), new Entry(white.block(), 1)),
            palette.outputSets()
                .current()
                .get());
        assertEquals(
            "3:1",
            sets.save(
                "Trim",
                palette.outputSets()
                    .current()
                    .get())
                .ratio());
        assertEquals(List.of(red.block(), white.block()), sets.recent());
    }

    @Test
    public void outputSaveAndLoadRestoreThePatternAcrossToolsWithoutSiteCoordinates() {
        sets.save("Stonework", List.of(new Entry(stone.block(), 1)));
        state.tool = Tool.FILL;
        state.weightedFill = true;
        state.patternMode = PatternMode.GRADIENT;
        state.patternSeed = -9876;
        state.gradientSpherical = true;
        state.gradientDither = 9;
        state.gradientFrom = new BlockPos(4, 5, 6);
        state.gradientTo = new BlockPos(2, 1, 0);
        output.addMaterial(white);
        output.addMaterial(red);
        state.fillMix.get(0).weight = 7;

        output.openSets();
        selectSet(0);
        assertTrue(button("Overwrite").press());
        assertTrue(button("Confirm overwrite").press());
        assertEquals(
            "7:1",
            sets.find("Stonework")
                .ratio());
        state.tool = Tool.PAINT;
        state.weightedFill = false;
        state.fillMix.clear();
        state.gradientPicking = 1;
        state.patternMode = PatternMode.RANDOM;
        state.patternSeed = 42;
        state.gradientSpherical = false;
        state.gradientDither = 0;
        output.openSets();
        selectSet(0);
        assertTrue(button("Load").press());
        assertTrue(state.usesFillMix());
        assertEquals(PatternMode.GRADIENT, state.patternMode);
        assertEquals(-9876, state.patternSeed);
        assertEquals(9, state.gradientDither);
        assertTrue(state.gradientSpherical);
        assertEquals(0, state.gradientPicking);
        assertNull(state.gradientFrom);
        assertNull(state.gradientTo);
        assertNull(state.outputPattern());
        assertEquals(7, state.fillMix.get(0).weight);
    }

    @Test
    public void patternOnOneBlockReopensAsAMixOnlyInOutputFields() {
        var pattern = new MaterialSets.Pattern(PatternMode.CLUSTERED, 42, 17, false, 0);
        sets.save("Rough", List.of(new Entry(white.block(), 1)), pattern);
        sets.save("Old", List.of(new Entry(stone.block(), 3), new Entry(red.block(), 1)));
        state.tool = Tool.SHAPE;
        output.openSets();
        selectSet(0);
        assertTrue(button("Load").press());
        assertEquals(PatternMode.RANDOM, state.patternMode);
        assertSame(white, state.material);

        state.tool = Tool.DEFORM;
        output.openSets();
        selectSet(0);
        assertTrue(button("Load").press());
        assertTrue(state.usesFillMix());
        assertEquals(17, state.clusterScale);
        assertEquals(42, state.patternSeed);
        output.openSets();
        selectSet(1);
        assertTrue(button("Load").press());
        assertEquals(PatternMode.CLUSTERED, state.patternMode);
        assertEquals(17, state.clusterScale);
        assertEquals(42, state.patternSeed);
        assertEquals(2, state.fillMix.size());
    }

    @Test
    public void savedSingleWeightedRowRetainsItsRatioForTheNextBlock() {
        sets.save("Wool", List.of(new Entry(white.block(), 5)));
        state.tool = Tool.PAINT;
        output.openSets();
        selectSet(0);
        assertTrue(button("Load").press());
        assertTrue(state.usesFillMix());
        assertEquals(5, state.fillMix.get(0).weight);
        assertSame(white, state.fillMix.get(0).material);
    }

    @Test
    public void savedMixLoadsInPaintAndGenerateWithItsOrderWeightsAndRecentVariants() {
        sets.save("Wool", List.of(new Entry(white.block(), 3), new Entry(red.block(), 1)));
        sets.used(stone.block());
        for (Tool tool : List.of(Tool.PAINT, Tool.DEFORM, Tool.FILL)) {
            state.tool = tool;
            state.weightedFill = false;
            state.fillMix.clear();
            output.openSets();
            selectSet(0);
            assertTrue(button("Load").press());
            assertFalse(input.popupOpen());
            assertTrue(state.usesFillMix());
            assertEquals(
                sets.find("Wool")
                    .entries(),
                palette.outputSets()
                    .current()
                    .get());
            assertEquals(List.of(white.block(), red.block(), stone.block()), sets.recent());
            state.fillMix.get(1).weight = 0;
            assertTrue(
                palette.outputSets()
                    .current()
                    .get()
                    .isEmpty());
        }
    }

    @Test
    public void colorFiltersShareTheHeaderAndKeepResultsFullWidth() {
        state.material = stone;
        palette.openOutput();
        assertTrue(button("Color").press());
        Rect wide = new Rect(12, 12, 800, 428);
        palette.layout(wide);
        Widget results = palette.childrenView()
            .stream()
            .filter(PaletteGrid.class::isInstance)
            .findFirst()
            .orElseThrow();
        Rect grid = results.bounds;
        Widget filters = palette.childrenView()
            .stream()
            .filter(ColorFilters.class::isInstance)
            .findFirst()
            .orElseThrow();
        assertTrue(filters.bounds.x > wide.x && filters.bounds.bottom() < results.bounds.y);
        assertEquals(wide.width, grid.width);
        assertTrue(grid.height >= 210);
        assertTrue(button("Block filters").press());
        palette.layout(wide);
        assertTrue(filters.bounds.bottom() <= wide.bottom());
        assertTrue(filters.bounds.x > wide.x && filters.bounds.bottom() < results.bounds.y);
        palette.layout(new Rect(12, 12, 320, 428));
        Rect stacked = results.bounds;
        assertTrue(filters.bounds.bottom() < stacked.y);
        assertEquals(320, stacked.width);
        assertTrue(button("Blocks").press());
        assertTrue(palette.editingText());
    }

    @Test
    public void switchingFromSetsToBlocksAddsRecentVariantsToTheVisibleMix() {
        state.tool = Tool.PAINT;
        state.weightedFill = true;
        state.material = stone;
        output.addMaterial(white);
        sets.usedAll(List.of(white.block(), red.block()));
        output.openSets();
        layout();
        assertFalse(buttons(palette).anyMatch(b -> "Sets".equals(b.label.get())));
        assertTrue(button("Blocks").press());
        layout();
        List<Button> tiles = buttons(input.clickable()).filter(b -> b.help.startsWith("Recent"))
            .toList();
        assertFalse(
            tiles.get(0)
                .press());
        assertTrue(
            tiles.get(1)
                .press());
        assertSame(red, state.fillMix.get(1).material);
        assertSame(stone, state.material);
        assertEquals(List.of(red.block(), white.block()), sets.recent());
    }

    @Test
    public void singleBlockFieldsLeaveTheMixAloneAndChangingARowChecksDuplicates() {
        sets.save("Stone", List.of(new Entry(stone.block(), 1)));
        sets.save("White wool", List.of(new Entry(white.block(), 1)));
        sets.save("Both", List.of(new Entry(white.block(), 1), new Entry(red.block(), 1)));
        state.weightedFill = true;
        output.addMaterial(white);
        output.addMaterial(red);
        state.fillMix.get(1).weight = 5;
        state.tool = Tool.SHAPE;
        output.openSets();
        selectSet(0);
        assertTrue(button("Load").press());
        assertSame(stone, state.material);
        state.tool = Tool.FILL;
        assertTrue(state.usesFillMix());
        assertTrue(button("Red").press());
        layout();
        assertFalse(buttons(palette).anyMatch(b -> "Blocks".equals(b.label.get())));
        assertTrue(button("Sets").press());
        selectSet(2);
        assertFalse(button("Load").press());
        selectSet(1);
        assertFalse(button("Load").press());
        selectSet(0);
        assertTrue(button("Load").press());
        assertSame(stone, state.fillMix.get(1).material);
        assertEquals(5, state.fillMix.get(1).weight);
    }

    @Test
    public void draggingAndReversingMoveWholeGradientRowsWithoutMovingPins() {
        state.tool = Tool.PAINT;
        state.weightedFill = true;
        state.patternMode = PatternMode.GRADIENT;
        state.gradientFrom = new BlockPos(0, 64, 0);
        state.gradientTo = new BlockPos(0, 80, 0);
        output.addMaterial(white);
        output.addMaterial(red);
        output.addMaterial(stone);
        MixEntry first = state.fillMix.get(0);
        first.weight = 4;
        Rect from = button("White").bounds;
        Rect to = button("Stone").bounds;
        input.down(from.x + 5, from.y + 5, 0);
        input.move(to.x + 5, to.y + 5);
        assertSame(
            white,
            input.dragging()
                .payload());
        input.up(to.x + 5, to.y + 5, 0);
        assertSame(first, state.fillMix.get(2));
        assertSame(red, state.fillMix.get(0).material);
        assertTrue(button("Reverse").press());
        assertSame(first, state.fillMix.get(0));
        assertEquals(4, first.weight);
        assertSame(red, state.fillMix.get(2).material);
        assertEquals(new BlockPos(0, 64, 0), state.gradientFrom);
        assertEquals(new BlockPos(0, 80, 0), state.gradientTo);
        state.gradientDither = 2;
        assertTrue(button("Reseed").enabled.getAsBoolean());
        state.gradientPicking = 1;
        assertTrue(button("Single").press());
        assertEquals(0, state.gradientPicking);
    }
}
