package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.PathStyle;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Terrain;

public class ToolCatalogTest {

    private static final Rect VIEWPORT = new Rect(152, 34, 827, 658);

    private final EditorState state = new EditorState();
    private final Widget root = new Widget();
    private final Input input = new Input(root);
    private final ToolPreferences preferences = new ToolPreferences();
    private final ToolCatalog catalog = new ToolCatalog(state, input, null, state::tool, preferences);

    @Test
    public void pinningACatalogActionLeavesTheSearchAndToolSettingsUntouched() {
        openAndSearch("replace");
        input.key(UiKey.DOWN, '\0', false, false);
        Rect card = input.focusedWidget().bounds;
        input.down(card.x + 5, card.y + 5, 1);
        input.up(card.x + 5, card.y + 5, 1);
        assertEquals(List.of(Tool.FILL), preferences.favorites());
        assertEquals(List.of("FILL.REPLACE"), preferences.favoriteIds());
        assertTrue(input.popupOpen(catalog));
        assertEquals(Tool.BOX, state.tool);
        assertFalse(state.replacing);
        input.key(UiKey.ENTER, '\0', false, true);
        assertTrue(
            preferences.favorites()
                .isEmpty());
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.FILL, state.tool);
        assertTrue(state.replacing);
    }

    @Test
    public void favoritesMoveToTheTopOnceAndKeepKeyboardFocusAndSearchRanking() {
        root.bounds = new Rect(0, 0, 1280, 1000);
        ToolPalette rail = root.add(new ToolPalette(state, input, null, state::tool, preferences));
        rail.layoutMode("LIST");
        preferences.toggleFavorite(Tool.CLIPBOARD);
        preferences.toggleFavorite(Tool.WAND);
        rail.layout(1280, 0, 0, 1000);
        input.focus(rail.search());
        input.key(UiKey.DOWN, '\0', false, false);
        assertEquals(Tool.CLIPBOARD.title, ((Button) input.focusedWidget()).label.get());
        input.key(UiKey.DOWN, '\0', false, false);
        assertEquals(Tool.WAND.title, ((Button) input.focusedWidget()).label.get());
        input.key(UiKey.ENTER, '\0', false, true);
        rail.layout(1280, 0, 0, 1000);
        input.reconcileLayout();
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.WAND, state.tool);
        assertEquals(List.of(Tool.CLIPBOARD), preferences.favorites());

        input.focus(rail.search());
        int clipboardRows = 0;
        for (int i = 0; i < ToolPreferences.CATALOG.size(); i++) {
            input.key(UiKey.DOWN, '\0', false, false);
            if (((Button) input.focusedWidget()).label.get()
                .equals(Tool.CLIPBOARD.title)) clipboardRows++;
        }
        assertEquals(1, clipboardRows);
        assertEquals(Tool.CLEANUP.title, ((Button) input.focusedWidget()).label.get());
        rail.search()
            .set("mirror");
        input.focus(rail.search());
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.MOVE, state.tool);
    }

    @Test
    public void compactRailTracksSelectionAndKeyboardWithoutResettingManualScroll() {
        root.bounds = new Rect(0, 0, 680, 410);
        ToolPalette rail = root.add(new ToolPalette(state, input, null, state::tool, preferences));
        state.tool(Tool.CLEANUP);
        rail.layout(680, 0, 34, 381);
        input.move(16, 338);
        assertTrue(
            input.tooltip()
                .startsWith(Tool.CLEANUP.title));
        assertTrue(rail.scroll(16, 338, 20));
        rail.layout(680, 0, 34, 381);
        input.move(16, 59);
        assertTrue(
            input.tooltip()
                .startsWith(Tool.BOX.title));

        input.key(UiKey.TAB, '\0', false, false);
        assertTrue(input.key(UiKey.UP, '\0', false, false));
        assertFalse(rail.editingText());
        assertTrue(input.key(UiKey.END, '\0', false, false));
        rail.layout(680, 0, 34, 381);
        input.reconcileLayout();
        assertTrue(input.key(UiKey.UP, '\0', false, false));
        assertTrue(input.key(UiKey.ENTER, '\0', false, false));
        assertEquals(Tool.INSPECT, state.tool);
    }

    @Test
    public void compactRailUnpinsWithRightClickAndHidesEmptyFavorites() {
        root.bounds = new Rect(0, 0, 800, 600);
        ToolPalette rail = root.add(new ToolPalette(state, input, null, state::tool, preferences));
        preferences.toggleFavorite(Tool.FILL);
        rail.layout(800, 0, 0, 600);
        input.move(16, 8);
        assertEquals("Favorites", input.tooltip());
        input.move(16, 24);
        assertTrue(
            input.tooltip()
                .startsWith(Tool.FILL.title + "\tRight-click to unpin"));
        input.down(16, 24, 1);
        input.up(16, 24, 1);
        rail.layout(800, 0, 0, 600);
        input.move(16, 8);
        assertEquals("Selection", input.tooltip());
        assertTrue(
            preferences.favorites()
                .isEmpty());
        assertEquals(Tool.BOX, state.tool);
    }

    @Test
    public void searchByOutcomeOnlyActivatesOnEnter() {
        openAndSearch("repeat selection");
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.OTHER, 'f', false, false);

        assertTrue(input.popupOpen(catalog));
        assertEquals(Tool.BOX, state.tool);

        input.key(UiKey.ENTER, '\0', false, false);
        assertFalse(input.popupOpen());
        assertEquals(Tool.STACK, state.tool);
    }

    @Test
    public void catalogIncludesPaintAndEveryReferenceCard() {
        openAndSearch("paint");
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.PAINT, state.tool);
        for (Tool tool : ToolPreferences.CATALOG) {
            assertTrue(ToolStyle.icon(tool) != null);
            assertTrue(ToolStyle.color(tool) != 0);
        }
    }

    @Test
    public void everyCatalogToolIsAvailableAndRegenerateFindsBiome() {
        for (Tool tool : ToolPreferences.CATALOG) assertTrue(tool.name(), tool.available);
        openAndSearch("lava pools");
        input.key(UiKey.ENTER, '\0', false, false);
        assertTrue(catalog.editingText());
        assertEquals(Tool.BOX, state.tool);

        openAndSearch("regenerate");
        input.key(UiKey.ENTER, '\0', false, false);
        assertFalse(input.popupOpen());
        assertEquals(Tool.BIOME, state.tool);
    }

    @Test
    public void terrainBrushesAreFoundByTheirModes() {
        openAndSearch("raise lower");
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.SCULPT, state.tool);
    }

    @Test
    public void analyzeFindsInspect() {
        openAndSearch("analyze");
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.INSPECT, state.tool);
    }

    @Test
    public void exactToolTitlesWinWithoutApplyingAnEmbeddedAction() {
        state.replacing = true;
        state.setPathStyle(PathStyle.ROAD);
        for (Tool tool : ToolPreferences.CATALOG) {
            choose(tool.title);
            assertEquals(tool.title, tool, state.tool);
        }
        assertTrue(state.replacing);
        assertEquals(PathStyle.ROAD, state.pathStyle());
    }

    @Test
    public void specificModesOutrankParentWordsAndIncidentalDescriptionMatches() {
        choose("replace");
        assertEquals(Tool.FILL, state.tool);
        assertTrue(state.replacing);
        choose("fill walls");
        assertFalse(state.replacing);
        assertEquals(BuildRequest.Fill.Mode.WALLS, state.fillMode);
        choose("floor fill");
        assertEquals(BuildRequest.Fill.Mode.BOTTOM, state.fillMode);
        choose("replace connected blocks");
        assertEquals(Tool.FLOOD, state.tool);
        assertEquals(BuildRequest.Flood.Mode.MATCHING, state.floodMode);
        choose("scatter clipboard");
        assertEquals(Tool.VEGETATION, state.tool);
        assertTrue(state.scatter);
        choose("smooth build up");
        assertEquals(Terrain.Intent.BUILD_UP, state.smoothIntent);
        choose("drain water");
        assertEquals(EditorState.SurfaceMode.DRAIN, state.surfaceMode);
    }

    @Test
    public void constructionSearchOpensEachWorkflowAndKeepsTheSameCurve() {
        choose("spiral");
        assertEquals(Shape.Type.SPIRAL, state.shape.type());
        choose("switchback");
        assertEquals(Shape.Type.SWITCHBACK, state.shape.type());
        choose("profile");
        assertTrue(state.copyPath());
        assertEquals(PathStyle.PROFILE, state.pathStyle());
        state.addPathPoint(new BlockPos(0, 6, 8));
        state.addPathPoint(new BlockPos(8, 6, 4));
        var pins = state.pathPoints;
        choose("array");
        assertEquals(PathStyle.ARRAY, state.pathStyle());
        choose("piers");
        assertTrue(state.supportedDeck());
        assertEquals(pins, state.pathPoints);
    }

    @Test
    public void pathActionsSwitchStylesWhileKeepingPinsAndDeckSettings() {
        choose("bridge deck");
        assertEquals(Tool.SHAPE, state.tool);
        assertTrue(state.pathMode);
        assertEquals(PathStyle.ROAD, state.pathStyle());
        state.deck = new PathDeck(3, true);
        state.addPathPoint(new BlockPos(2, 50, 2));
        state.addPathPoint(new BlockPos(8, 52, 2));
        List<EditorState.PathPin> pins = state.pathPoints;
        choose("path stairs");
        assertEquals(PathStyle.STAIRS, state.pathStyle());
        choose("Draw path");
        assertEquals(PathStyle.PATH, state.pathStyle());
        choose("  ROAD / Bridge   Deck  ");
        assertEquals(new PathDeck(3, true), state.deck);
        assertEquals(pins, state.pathPoints);
        assertEquals(1, state.focusedPin);
    }

    @Test
    public void switchingModesThroughSearchClearsOnlyObsoletePins() {
        BlockPos pin = new BlockPos(0, 5, 1);
        state.tool(Tool.INSPECT);
        state.editPin = pin;
        choose("measure");
        assertTrue(state.measuring);
        assertEquals(null, state.editPin);
        state.tool(Tool.SHAPE_SELECT);
        state.solidCenter = pin;
        choose("select cylinder");
        assertEquals(null, state.solidCenter);
        state.solidCenter = pin;
        choose("select cylinder");
        assertEquals(pin, state.solidCenter);
    }

    @Test
    public void placementAndSelectionChooseDifferentCylinderTools() {
        choose("select cylinder");
        assertEquals(Tool.SHAPE_SELECT, state.tool);
        assertEquals(EditorState.SolidMode.CYLINDER, state.solidMode);
        choose("road");
        choose("place cylinder");
        assertEquals(Tool.SHAPE, state.tool);
        assertFalse(state.pathMode);
        assertEquals(Shape.Type.CYLINDER, state.shape.type());
    }

    @Test
    public void switchingRoofProfilesKeepsDimensionsAndPin() {
        choose("roof");
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(Shape.Type.GABLE, state.shape.type());
        assertEquals(Shape.Fill.HOLLOW, state.shape.fill());
        assertTrue(state.separateShapeXZ);
        ShapeInspector.resize(state, 0, 17);
        state.shapePin = new BlockPos(-1, 70, 5);
        choose("hipped");
        assertEquals(Shape.Type.HIP, state.shape.type());
        choose("curved roof");
        assertEquals(Shape.Type.BARREL, state.shape.type());
        choose("shed");
        assertEquals(Shape.Type.SHED, state.shape.type());
        assertEquals(17, state.shape.width());
        assertEquals(13, state.shape.depth());
        assertEquals(new BlockPos(-1, 70, 5), state.shapePin);
    }

    @Test
    public void wallSearchKeepsThePinAndCountAcrossOpeningTypes() {
        choose("window");
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(Shape.Type.WINDOW_WALL, state.shape.type());
        assertEquals(
            38,
            state.shape.blocks(new BlockPos(0, 0, 0))
                .size());
        state.shapePin = new BlockPos(-2, 67, 3);
        state.shape = state.shape.withBays(5);
        choose("doorway");
        assertEquals(Shape.Type.DOOR_WALL, state.shape.type());
        assertEquals(5, state.shape.bays());
        assertEquals(13, state.shape.width());
        assertEquals(new BlockPos(-2, 67, 3), state.shapePin);
    }

    @Test
    public void architectureSearchOffersAnArchOrARepeatedArcade() {
        choose("arch");
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(Shape.Type.ARCH, state.shape.type());
        assertTrue(state.separateShapeXZ);
        choose("arches");
        assertEquals(Shape.Type.ARCADE, state.shape.type());
        assertEquals(3, state.shape.bays());
        state.shape = state.shape.withBays(4);
        choose("arcade");
        assertEquals(4, state.shape.bays());
    }

    @Test
    public void circleRelinksAnUnevenFootprint() {
        state.separateShapeXZ = true;
        state.shape = new Shape(Shape.Type.BOX, Shape.Fill.SOLID, Shape.Anchor.BASE_CENTER, 7, 4, 3);
        choose("circle");
        assertEquals(Tool.SHAPE, state.tool);
        assertEquals(Shape.Type.ELLIPSE, state.shape.type());
        assertEquals(7, state.shape.depth());
        assertFalse(state.separateShapeXZ);
    }

    @Test
    public void liquidIntentsDistinguishTheOperationFromTheLiquid() {
        choose("fill lava");
        assertEquals(EditorState.SurfaceMode.FILL, state.surfaceMode);
        assertTrue(state.surfaceLava);
        choose("pour water");
        assertEquals(EditorState.SurfaceMode.WATERFALL, state.surfaceMode);
        assertFalse(state.surfaceLava);
        choose("remove water");
        assertEquals(EditorState.SurfaceMode.DRAIN, state.surfaceMode);
        choose("fix lava");
        assertEquals(EditorState.SurfaceMode.STILL, state.surfaceMode);
        choose("remove snow");
        assertEquals(EditorState.SurfaceMode.THAW, state.surfaceMode);
    }

    @Test
    public void enterUsesTheLatestQueryEvenBeforeAnotherLayout() {
        openAndSearch("fill");
        for (char c : " nearest".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.FILL, state.tool);
        assertEquals(BuildRequest.Fill.Mode.NEAREST, state.fillMode);
    }

    @Test
    public void arrowKeysFollowRankedResultsAndReturnToSearchInBothViews() {
        openAndSearch("mirror");
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.UP, '\0', false, false);
        assertTrue(catalog.editingText());
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.CLIPBOARD, state.tool);
        assertFalse(state.pasteTransform.identity());

        ToolPalette rail = root.add(new ToolPalette(state, input, null, state::tool, preferences));
        rail.layoutMode("LIST");
        rail.search()
            .set("mirror");
        rail.layout(1280, 0, 0, 720);
        input.focus(rail.search());
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.UP, '\0', false, false);
        assertTrue(rail.editingText());
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.DOWN, '\0', false, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.CLIPBOARD, state.tool);
        assertTrue(state.pasteTransform.identity());

        rail.search()
            .set("replace");
        input.focus(rail.search());
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(Tool.FILL, state.tool);
        assertTrue(state.replacing);
    }

    private void choose(String query) {
        openAndSearch(query);
        input.key(UiKey.ENTER, '\0', false, false);
        assertFalse(query, input.popupOpen());
    }

    private void openAndSearch(String query) {
        root.bounds = new Rect(0, 0, 1280, 720);
        input.closePopup();
        catalog.open(null);
        catalog.layout(VIEWPORT);
        assertTrue(catalog.editingText());
        for (char character : query.toCharArray()) input.key(UiKey.OTHER, character, false, false);
        catalog.layout(VIEWPORT);
    }
}
