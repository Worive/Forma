package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.PathStyle;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolHints;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

public class ToolPaletteTest {

    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private String[] saved = { "SHAPE" };

    private ToolPreferences load() {
        return new ToolPreferences(
            new String[0],
            slots -> {},
            new ToolHints(List.of(), seen -> {}),
            saved,
            ids -> saved = ids);
    }

    private ToolPalette palette(ToolPreferences preferences) {
        root.bounds = new Rect(0, 0, 1280, 720);
        ToolPalette rail = root.add(new ToolPalette(state, input, null, state::tool, preferences));
        rail.layout(1280, 0, 34, 691);
        return rail;
    }

    private ToolPalette grid(ToolPreferences preferences) {
        ToolPalette rail = palette(preferences);
        rail.layoutMode("GRID");
        rail.layout(1280, 0, 34, 691);
        return rail;
    }

    @Test
    public void autoShowsEveryToolWithItsNameAndIconAfterResizeAndReset() {
        ToolPalette rail = palette(new ToolPreferences());
        assertEquals("AUTO", rail.layoutMode());
        for (int width : List.of(1280, 960, 1920)) {
            rail.layout(width, 0, 34, width * 9 / 16 - 29);
            assertSame(Rect.EMPTY, rail.materialArea());
            input.focus(rail.search());
            for (Tool tool : ToolPreferences.CATALOG) {
                key(UiKey.DOWN);
                rail.layout(width, 0, 34, width * 9 / 16 - 29);
                Button row = (Button) input.focusedWidget();
                assertEquals(tool.title, row.label.get());
                assertSame(ToolStyle.icon(tool), row.icon);
                assertTrue(row.bounds.width > row.bounds.height);
                assertTrue(row.bounds.bottom() <= rail.bounds.bottom());
            }
            rail.layoutMode("GRID");
            rail.layout(width, 0, 34, width * 9 / 16 - 29);
            assertTrue(rail.materialArea().height > 0);
            rail.layoutMode("AUTO");
        }
    }

    @Test
    public void gridKeepsAllToolsAndCatalogAboveTheMaterialArea() {
        ToolPalette rail = grid(new ToolPreferences());
        assertEquals(23, ToolPreferences.CATALOG.size());
        for (int width : List.of(840, 960, 1280, 1920)) {
            for (int top : List.of(34, 76)) {
                rail.layout(width, 3, top, 511);
                Rect area = rail.materialArea();
                assertEquals(Math.max(216, Math.min(264, width / 6 + 20)), rail.bounds.width);
                assertEquals(3, area.x);
                assertEquals(rail.bounds.width, area.width);
                assertEquals(511, area.bottom());
                if (width == 960) assertTrue(area.height >= 230);
                assertFalse(rail.scroll(area.x + 10, area.y, -1));
                input.focus(rail.search());
                key(UiKey.DOWN);
                Rect first = input.focusedWidget().bounds;
                int step = first.width + 3;
                for (int i = 0; i < 24; i++) {
                    if (i > 0) key(UiKey.TAB);
                    Rect tile = input.focusedWidget().bounds;
                    assertEquals(first.width, tile.width);
                    assertEquals(first.width, tile.height);
                    assertEquals(first.x + i % 6 * step, tile.x);
                    assertEquals(first.y + i / 6 * step, tile.y);
                    assertTrue(tile.right() < area.right());
                    assertTrue(tile.bottom() < area.y);
                    input.move(tile.x + 2, tile.y + 2);
                    String title = i == 23 ? "Open All Tools" : ToolPreferences.CATALOG.get(i).title + "\t";
                    assertTrue(
                        input.tooltip()
                            .startsWith(title));
                }
                input.move(first.x, area.y);
                assertEquals("", input.tooltip());
            }
        }
        rail.layout(1280, 0, 34, 180);
        assertEquals(233, rail.bounds.width);
        assertSame(Rect.EMPTY, rail.materialArea());
    }

    @Test
    public void listAndStripsKeepTheirOwnLayout() {
        ToolPalette rail = palette(new ToolPreferences());
        rail.layout(839, 0, 34, 691);
        assertEquals(ToolPalette.ICON_WIDTH, rail.bounds.width);
        assertSame(Rect.EMPTY, rail.materialArea());
        rail.layoutMode("LIST");
        rail.layout(1280, 0, 34, 691);
        assertEquals(212, rail.bounds.width);
        assertSame(Rect.EMPTY, rail.materialArea());
        rail.collapse.press();
        assertTrue(rail.collapsed());
        rail.layout(1280, 0, 34, 691);
        assertEquals(ToolPalette.ICON_WIDTH, rail.bounds.width);
        rail.collapsed(false);
        rail.layout(1280, 0, 34, 691, true);
        assertEquals(ToolPalette.ICON_WIDTH, rail.bounds.width);
        assertFalse(rail.collapsed());
        assertEquals("LIST", rail.layoutMode());
        rail.layoutMode("ICONS");
        rail.layout(1280, 0, 34, 691);
        assertFalse(rail.search().visible);
        rail.layoutMode("GRID");
        rail.layout(800, 0, 34, 691);
        assertEquals(216, rail.bounds.width);
        assertTrue(rail.search().visible);
    }

    @Test
    public void gridArrowsFollowVisualRowsAndRevealOffscreenTools() {
        ToolPalette rail = grid(new ToolPreferences());
        input.focus(rail.search());
        key(UiKey.DOWN);
        Rect first = input.focusedWidget().bounds;
        key(UiKey.RIGHT);
        Rect second = input.focusedWidget().bounds;
        assertEquals(first.y, second.y);
        assertTrue(second.x >= first.right());
        key(UiKey.DOWN);
        assertEquals(second.x, input.focusedWidget().bounds.x);
        key(UiKey.ENTER);
        assertEquals(Tool.SHAPE, state.tool);
        rail.layout(1280, 0, 34, 180);
        key(UiKey.END);
        rail.layout(1280, 0, 34, 180);
        input.reconcileLayout();
        key(UiKey.ENTER);
        assertEquals(Tool.CLEANUP, state.tool);
    }

    @Test
    public void captionTracksHoverKeyboardAndIdleSelectionAndPinsRemainReachable() {
        ToolPalette rail = grid(new ToolPreferences());
        assertEquals(Tool.BOX, rail.captionTool());
        input.focus(rail.search());
        key(UiKey.DOWN);
        Rect first = input.focusedWidget().bounds;
        key(UiKey.RIGHT);
        Rect second = input.focusedWidget().bounds;
        input.focus(null);
        input.move(second.x + 5, second.y + 5);
        assertEquals(Tool.POLYGON, rail.captionTool());
        input.focus(rail.search());
        key(UiKey.DOWN);
        key(UiKey.END);
        assertEquals(Tool.CLEANUP, rail.captionTool());
        assertTrue(input.key(UiKey.ENTER, '\0', false, true));
        rail.layout(1280, 0, 34, 691);
        assertEquals(first.x, input.focusedWidget().bounds.x);
        assertEquals(first.y, input.focusedWidget().bounds.y);
        input.move(first.x + 5, first.y + 5);
        assertTrue(
            input.tooltip()
                .startsWith(Tool.CLEANUP.title + "\tRight-click to unpin"));
        key(UiKey.RIGHT);
        assertEquals(Tool.BOX, rail.captionTool());
        key(UiKey.END);
        assertEquals(Tool.INSPECT, rail.captionTool());
        key(UiKey.ENTER);
        input.focus(null);
        input.move(600, 300);
        assertEquals(Tool.INSPECT, rail.captionTool());
    }

    @Test
    public void scrollingNamedFavoritesNeverCoversMaterials() {
        saved = new String[] { "SHAPE.ROAD", "SHAPE.STAIRS", "SHAPE.PIERS", "SHAPE.PROFILE", "SHAPE.ARRAY",
            "SHAPE.PATH", "FILL.WALLS", "SURFACE.DRAIN" };
        ToolPalette rail = grid(load());
        rail.layout(960, 0, 76, 511);
        Rect area = rail.materialArea();
        assertTrue(area.height >= 230);
        input.focus(rail.search());
        key(UiKey.DOWN);
        rail.layout(960, 0, 76, 511);
        Rect first = input.focusedWidget().bounds;
        assertTrue(rail.scroll(first.x, first.y, -10));
        rail.layout(960, 0, 76, 511);
        input.reconcileLayout();
        assertFalse(input.hasFocus());
        input.move(first.x, area.y + 2);
        assertEquals("", input.tooltip());
        assertFalse(rail.scroll(first.x, area.y + 2, 1));
        input.focus(rail.search());
        key(UiKey.UP);
        rail.layout(960, 0, 76, 511);
        input.reconcileLayout();
        assertEquals(Tool.CLEANUP, rail.captionTool());
        assertTrue(input.focusedWidget().bounds.bottom() < area.y);
        key(UiKey.TAB);
        key(UiKey.ENTER);
        assertTrue(rail.catalogOpen());
    }

    @Test
    public void pinSearchResultsReloadAndActivateIndependentModesWithoutChangingInputs() {
        ToolPreferences preferences = load();
        ToolPalette rail = grid(preferences);
        for (String query : List.of("bridge", "stairs", "walls", "drain")) {
            rail.search()
                .set(query);
            rail.layout(1280, 0, 34, 691);
            input.focus(rail.search());
            key(UiKey.DOWN);
            assertTrue(input.key(UiKey.ENTER, '\0', false, true));
        }
        assertEquals(Tool.BOX, state.tool);
        assertEquals(
            List.of("SHAPE", "SHAPE.ROAD", "SHAPE.STAIRS", "FILL.WALLS", "SURFACE.DRAIN"),
            preferences.favoriteIds());
        rail.visible = false;
        ToolPreferences restored = load();
        assertEquals(preferences.favoriteIds(), restored.favoriteIds());
        ToolPalette next = grid(restored);
        Material stone = new Material("Stone", "minecraft:stone", 0, null);
        state.material = stone;
        EditorState.MatchEntry mask = new EditorState.MatchEntry(stone);
        state.globalMask.blocks.add(mask);
        state.selection.commit(new Cuboid(new BlockPos(0, 1, 0), new BlockPos(2, 3, 4)), false);
        long revision = state.selection.revision();
        state.setPathStyle(PathStyle.STAIRS);
        input.focus(next.search());
        key(UiKey.DOWN);
        assertEquals("Road", ((Button) input.focusedWidget()).label.get());
        key(UiKey.ENTER);
        assertTrue(state.pathMode);
        assertEquals(PathStyle.ROAD, state.pathStyle());
        state.tool(Tool.BOX);
        chooseNext("Stairs");
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(PathStyle.STAIRS, state.pathStyle());
        state.replacing = true;
        chooseNext("Walls");
        assertFalse(state.replacing);
        assertEquals(BuildRequest.Fill.Mode.WALLS, state.fillMode);
        chooseNext("Drain");
        assertEquals(EditorState.SurfaceMode.DRAIN, state.surfaceMode);
        assertSame(stone, state.material);
        assertEquals(List.of(mask), state.globalMask.blocks);
        assertEquals(revision, state.selection.revision());
        assertTrue(input.key(UiKey.ENTER, '\0', false, true));
        next.layout(1280, 0, 34, 691);
        assertFalse(
            restored.favoriteIds()
                .contains("SURFACE.DRAIN"));
        input.focus(next.search());
        key(UiKey.DOWN);
        next.layout(1280, 0, 34, 691);
        Rect road = input.focusedWidget().bounds;
        input.down(road.x + 5, road.y + 5, 1);
        input.up(road.x + 5, road.y + 5, 1);
        assertEquals(List.of("SHAPE", "SHAPE.STAIRS", "FILL.WALLS"), load().favoriteIds());
        next.layout(1280, 0, 34, 691);
        input.focus(next.search());
        key(UiKey.DOWN);
        key(UiKey.DOWN);
        key(UiKey.DOWN);
        key(UiKey.ENTER);
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(PathStyle.STAIRS, state.pathStyle());
    }

    private void chooseNext(String label) {
        key(UiKey.DOWN);
        assertEquals(label, ((Button) input.focusedWidget()).label.get());
        key(UiKey.ENTER);
    }

    private void key(UiKey key) {
        assertTrue(input.key(key, '\0', false, false));
    }
}
