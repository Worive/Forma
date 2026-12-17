package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.common.core.BlockPath.Curve;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PathDeck;

public class MaterialShelfTest {

    private final Material white = new Material("White", "minecraft:wool", 0, null);
    private final Material red = new Material("Red", "minecraft:wool", 14, null);
    private final Material stone = new Material("Stone", "minecraft:stone", 0, null);
    private final List<Material> blocks = List.of(white, stone, red);
    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final MaterialSets sets = MaterialSets.inMemory();
    private final MaterialPalette palette = new MaterialPalette(
        state,
        input,
        null,
        blocks,
        NumberFormat.getIntegerInstance(),
        sets,
        null,
        new Toasts(),
        this::openPicker,
        input::closePopup);
    private final MaterialShelf shelf = root.add(new MaterialShelf(state, input, null, palette, blocks));

    private void openPicker() {
        input.openPopup(palette);
        palette.focusSearch();
    }

    @Before
    public void layout() {
        root.bounds = new Rect(0, 0, 500, 500);
        state.tool(Tool.FILL);
        state.material = stone;
        shelf.layout(new Rect(0, 0, 220, 200));
    }

    private static <T> T child(Widget parent, Class<T> type) {
        return parent.childrenView()
            .stream()
            .filter(type::isInstance)
            .map(type::cast)
            .findFirst()
            .orElseThrow();
    }

    private static Button button(Widget parent, String label) {
        return parent.childrenView()
            .stream()
            .filter(widget -> widget.visible && widget instanceof Button b && label.equals(b.label.get()))
            .map(Button.class::cast)
            .findFirst()
            .orElseThrow();
    }

    private void key(UiKey key) {
        assertTrue(input.key(key, '\0', false, false));
    }

    private void click(Widget widget) {
        int x = widget.bounds.x + 5;
        int y = widget.bounds.y + 5;
        assertTrue(input.down(x, y, 0));
        input.up(x, y, 0);
    }

    @Test
    public void groupedFamiliesExpandWithoutPickingAndExactSearchBypassesHeaders() {
        for (Widget browser : List.of(shelf, palette)) {
            state.material = stone;
            if (browser == palette) {
                palette.openOutput();
                palette.layout(root.bounds);
            }
            PaletteGrid grid = child(browser, PaletteGrid.class);
            click(button(browser, "Group"));
            assertEquals(2, grid.count());
            assertNull(grid.candidate());
            click(grid);
            assertEquals(4, grid.count());
            assertSame(stone, state.material);
            assertSame(white, grid.candidate());
            key(UiKey.RIGHT);
            assertSame(red, grid.candidate());
            key(UiKey.ENTER);
            assertSame(red, state.material);
            assertFalse(input.popupOpen());
        }
        click(child(shelf, TextField.class));
        assertTrue(shelf.editingText());
        for (char c : "minecraft:wool:0".toCharArray()) assertTrue(input.key(UiKey.OTHER, c, false, false));
        assertSame(red, state.material);
        assertEquals(1, child(shelf, PaletteGrid.class).count());
        key(UiKey.DOWN);
        assertFalse(shelf.editingText());
        key(UiKey.ENTER);
        assertSame(white, state.material);
        assertFalse(input.popupOpen());
    }

    @Test
    public void shortShelfScrollsWithoutChoosingOrCapturingWorldInput() {
        shelf.layout(new Rect(0, 0, 100, 104));
        PaletteGrid grid = child(shelf, PaletteGrid.class);
        int x = grid.bounds.x + 5;
        int y = grid.bounds.y + 5;
        assertSame(white, grid.at(x, y));
        assertFalse(shelf.scroll(140, y, -1));
        assertTrue(shelf.scroll(x, y, -1));
        assertSame(red, grid.at(x, y));
        assertSame(stone, state.material);
        assertFalse(input.hasCapture());
        assertFalse(input.hasFocus());
    }

    @Test
    public void pairedOutputAddsOnlyNewVariantsAndLeavesSourcesAndMaskIntact() {
        state.replacing = state.replacePaired = state.weightedFill = true;
        var source = new EditorState.MatchEntry(stone);
        state.replaceSources.add(source);
        var existing = new EditorState.MixEntry(red);
        existing.weight = 9;
        state.fillMix.add(existing);
        state.globalMask.maxY = 12;
        BlockPos at = new BlockPos(2, 4, 6);
        state.selection.commit(new Cuboid(at, at), false);
        long revision = state.selection.revision();
        shelf.layout(shelf.bounds);
        assertTrue(button(shelf, "Add paired output").active.getAsBoolean());
        PaletteGrid grid = child(shelf, PaletteGrid.class);
        click(grid);
        click(grid);
        assertEquals(2, state.fillMix.size());
        assertSame(existing, state.fillMix.get(0));
        assertEquals(9, existing.weight);
        assertSame(white, state.fillMix.get(1).material);
        assertSame(stone, state.material);
        assertEquals(List.of(source), state.replaceSources);
        assertEquals(Integer.valueOf(12), state.globalMask.maxY);
        assertEquals(revision, state.selection.revision());
        assertTrue(state.pairOutputs());
    }

    @Test
    public void roadChoicesRespectInheritanceAndStaySeparateFromTheModalField() {
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.deck = new PathDeck(2, true);
        state.addPathPoint(new BlockPos(0, 5, 0));
        state.addPathPoint(new BlockPos(5, 5, 0));
        shelf.layout(shelf.bounds);
        PaletteGrid grid = child(shelf, PaletteGrid.class);
        click(button(shelf, "Edge"));
        click(grid);
        assertSame(white, state.deckEdge);
        assertSame(stone, state.pinMaterial(1));
        click(button(shelf, "Pin 2"));
        input.focus(grid);
        key(UiKey.END);
        key(UiKey.ENTER);
        assertSame(red, state.pinMaterial(1));
        assertSame(stone, state.pinMaterial(0));
        click(button(shelf, "Deck"));
        click(grid);
        assertSame(white, state.material);
        assertSame(red, state.pinMaterial(1));
        assertSame(white, state.pinMaterial(0));
        palette.open("Source", () -> stone, value -> { throw new AssertionError(); }, value -> true);
        assertFalse(shelf.scroll(10, 100, -1));
        grid.activate();
        assertTrue(input.popupOpen());
        input.closePopup();
        state.tool(Tool.RECOLOR);
        shelf.layout(shelf.bounds);
        input.focus(grid);
        key(UiKey.END);
        key(UiKey.ENTER);
        assertSame(white, state.material);
    }

    @Test
    public void fourDirectRecentsFitNarrowFillAndPaintAndLeaveSavedMixUntouched() {
        OutputPatternInspector output = root.add(new OutputPatternInspector(state, input, null, palette));
        var existing = new EditorState.MixEntry(stone);
        state.fillMix.add(existing);
        for (Tool tool : List.of(Tool.FILL, Tool.PAINT)) {
            state.tool(tool);
            state.weightedFill = false;
            for (int meta : new int[] { 0, 3, 5, 14 }) sets.used(new BlockVariant("minecraft:wool", meta));
            output.layout(new Rect(0, 220, 220, output.contentHeight()));
            List<Button> tiles = output.childrenView()
                .stream()
                .filter(w -> w.visible && w instanceof Button b && b.help.startsWith("Recent"))
                .map(Button.class::cast)
                .toList();
            assertEquals(4, tiles.size());
            click(tiles.get(0));
            assertSame(red, state.material);
            click(tiles.get(1));
            assertEquals(5, state.material.metadata);
            assertEquals(List.of(existing), state.fillMix);
            state.weightedFill = true;
            output.layout(new Rect(0, 220, 220, output.contentHeight()));
            assertTrue(
                tiles.stream()
                    .noneMatch(tile -> tile.visible));
        }
    }

    @Test
    public void leftPickerUsesAvailableWidthAndRestoresRightAndWeightedLayouts() {
        OutputPatternInspector output = root.add(new OutputPatternInspector(state, input, null, palette));
        state.replacing = true;
        sets.used(new BlockVariant("missing:block", 0));
        assertEquals(63, output.leftHeight(196));
        for (int meta : new int[] { 0, 1, 2, 3, 4, 5, 14 }) sets.used(new BlockVariant("minecraft:wool", meta));
        for (int width : new int[] { 196, 221, 248 }) {
            assertEquals(93, output.leftHeight(width));
            output.layoutLeft(new Rect(8, 205, width, output.leftHeight(width)));
            Button picker = button(output, "Stone");
            assertTrue(picker.arrow);
            assertEquals(width, picker.bounds.width);
            assertTrue(button(output, "Pairs").bounds.bottom() <= picker.bounds.y);
            List<Button> tiles = output.childrenView()
                .stream()
                .filter(w -> w.visible && w instanceof Button b && b.help.startsWith("Recent"))
                .map(Button.class::cast)
                .toList();
            assertEquals(6, tiles.size());
            int right = output.bounds.x;
            for (Button tile : tiles) {
                assertTrue(tile.bounds.x >= right);
                assertTrue(tile.bounds.y > picker.bounds.bottom());
                assertEquals(output.bounds.bottom(), tile.bounds.bottom());
                right = tile.bounds.right();
            }
            assertEquals(output.bounds.right(), right);
            assertTrue(picker.dropAccepts.test(tiles.get(0).dragSource.get()));
        }
        click(button(output, "Stone"));
        assertTrue(input.popupOpen());
        input.closePopup();
        click(button(output, "Weighted"));
        assertEquals(0, output.leftHeight(196));
        output.layout(new Rect(10, 205, 300, output.contentHeight()));
        assertEquals(300, button(output, "Add block").bounds.width);
        click(button(output, "Single"));
        assertEquals(54, output.contentHeight());
        output.layout(new Rect(10, 205, 220, output.contentHeight()));
        assertEquals(25, button(output, "Stone").bounds.height);
        assertTrue(button(output, "Stone").bounds.width < 220);
        state.tool(Tool.FLOOD);
        assertEquals(64, output.leftHeight(196));
        output.layoutLeft(new Rect(8, 205, 196, output.leftHeight(196)));
        assertEquals(205, button(output, "Stone").bounds.y);
        state.tool(Tool.RECOLOR);
        assertEquals(0, output.leftHeight(196));
    }

    @Test
    public void embeddedShelfKeepsTargetsAndExactSearchThroughDockChanges() {
        Rect area = new Rect(8, 10, 196, 104);
        shelf.layoutEmbedded(area);
        TextField search = child(shelf, TextField.class);
        PaletteGrid grid = child(shelf, PaletteGrid.class);
        assertEquals(area.y, search.bounds.y);
        assertEquals(area.right(), button(shelf, "Group").bounds.right());
        click(search);
        for (char c : "minecraft:wool:14".toCharArray()) assertTrue(input.key(UiKey.OTHER, c, false, false));
        shelf.layout(area);
        assertTrue(search.bounds.y > area.y);
        assertTrue(shelf.editingText());
        shelf.layoutEmbedded(area);
        assertSame(red, grid.candidate());
        key(UiKey.ENTER);
        assertSame(red, state.material);
        state.weightedFill = true;
        shelf.layoutEmbedded(area);
        assertTrue(button(shelf, "Add to mix").bounds.bottom() <= search.bounds.y);
        assertTrue(grid.bounds.height >= 34);
        click(grid);
        assertSame(red, state.fillMix.get(0).material);
        state.tool(Tool.RECOLOR);
        shelf.layoutEmbedded(area);
        assertFalse(button(shelf, "Browse only").enabled.getAsBoolean());
        state.material = stone;
        click(grid);
        assertSame(stone, state.material);
    }

    @Test
    public void embeddedGridFillsUnevenWidthsAndScrollsToTheLastVariant() {
        List<Material> variants = new java.util.ArrayList<>();
        for (int i = 0; i < 16; i++) variants.add(new Material("Wool", "minecraft:wool", i, null));
        PaletteGrid grid = root.add(new PaletteGrid(variants, () -> null, palette::useOutput));
        for (int width : new int[] { 196, 221, 248 }) {
            grid.layoutShelf(new Rect(8, 220, width, 36), true);
            input.focus(grid);
            key(UiKey.HOME);
            int x = grid.bounds.right() - 10;
            assertSame(variants.get(width == 248 ? 5 : 4), grid.at(x, 225));
            assertNull(grid.at(x + 1, 225));
            key(UiKey.END);
            assertSame(variants.get(15), grid.candidate());
            assertSame(stone, state.material);
        }
        key(UiKey.ENTER);
        assertSame(variants.get(15), state.material);
    }

    @Test
    public void roadFitsThreePinsAndSymmetryAtLogical720p() {
        root.bounds = new Rect(0, 0, 1280, 720);
        state.tool(Tool.SHAPE);
        state.pathMode = true;
        state.deck = new PathDeck(1, true);
        state.path = state.path.withCurve(Curve.SMOOTH);
        ShapeInspector shape = new ShapeInspector(state, input, null, palette, new Button("", null, () -> {}));
        int reserved = 12 + SymmetryInspector.HEIGHT;
        shape.availableHeight = 398 - reserved;
        assertEquals(314, shape.contentHeight());
        state.addPathPoint(new BlockPos(2, 5, 0));
        state.addPathPoint(new BlockPos(5, 5, 3));
        state.addPathPoint(new BlockPos(8, 5, 0));
        shape.layout(0, 0, 220, root.bounds, true, true, Rect.EMPTY);
        Rect edge = button(shape, "Inherit").bounds;
        assertTrue(edge.x >= 92);
        assertTrue(edge.width >= 72);
        assertTrue(edge.bottom() <= shape.bounds.bottom());
        Rect override = button(shape, "Use deck").bounds;
        assertEquals(26, override.height);
        assertTrue(override.bottom() <= shape.bounds.bottom());
        assertTrue(shape.bounds.height + reserved <= 398);

        // Resize the tool section without changing the screen.
        shape.availableHeight = 448 - reserved;
        assertTrue(shape.contentHeight() + reserved <= 448);
        assertTrue(shape.contentHeight() + reserved > 398);
        state.path = state.path.withCurve(Curve.SAG);
        assertTrue(shape.contentHeight() + reserved <= 448);
    }
}
