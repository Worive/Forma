package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.text.NumberFormat;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Type;
import com.worive.forma.common.core.ShapeRepeat;

public class ShapeInspectorTest {

    @Test
    public void detachedBayTracksWorldSpaceAcrossResizeAndMove() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.material = new Material("Brick", "minecraft:brick_block", 0, null);
        state.shapePin = new BlockPos(0, 4, 0);
        state.shapeRepeat = new ShapeRepeat(8, ShapeRepeat.Direction.EAST, 0);
        BuildActions actions = new BuildActions(state, new BuildBackend() {

            public String unavailable() {
                return "";
            }

            public boolean busy() {
                return false;
            }

            public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
                boolean placed = request instanceof BuildRequest.PlaceShape;
                complete.accept(new BuildResult("Done", BuildTimeline.EMPTY, null, placed));
                return true;
            }
        }, () -> 256);
        actions.placeShape();
        actions.reopenShape();
        state.detachBay(4);
        actions.placeShape();
        actions.reopenShape();
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 540);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        input.focus(
            inspector.childrenView()
                .stream()
                .filter(w -> w instanceof NumberSlider slider && slider.help.startsWith("Total shapes"))
                .findFirst()
                .orElseThrow());
        input.key(UiKey.RIGHT, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(10, state.shapeRepeat.count());
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertEquals(4, state.shapeRepeat.opening());
        assertFalse(
            inspector.childrenView()
                .stream()
                .anyMatch(
                    w -> w.visible && (w instanceof Button b && "Leave opening".equals(b.label.get())
                        || w instanceof NumberSlider slider && slider.help.startsWith("Bay to leave"))));
        state.shapeRepeat = state.shapeRepeat.resized(3)
            .resized(10);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertTrue(button(inspector, "Skip detached bay 4").press());
        assertEquals(4, state.shapeRepeat.opening());
        state.shapePin = new BlockPos(0, 4, 100);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertTrue(button(inspector, "Leave opening").press());
        assertEquals(0, state.shapeRepeat.opening());
        assertTrue(actions.canPlaceShape());
    }

    @Test
    public void compactWallShowsTrimImmediatelyBelowType() {
        EditorState state = new EditorState();
        state.setShapeType(Type.WINDOW_WALL);
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 160);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, new Input(root), null, null, new Button("", null, () -> {})));
        inspector.availableHeight = root.bounds.height;
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        Button trim = button(inspector, "Inherit");
        assertTrue(trim.bounds.bottom() <= inspector.availableHeight);
        assertEquals(trim.bounds.y, button(inspector, "Reset").bounds.y);
        assertTrue(
            inspector.childrenView()
                .stream()
                .noneMatch(
                    w -> w != trim && w.visible
                        && w.bounds.intersect(trim.bounds).height > 0
                        && w.bounds.intersect(trim.bounds).width > 0));
    }

    @Test
    public void customSectionOnlyShowsRepeatControlsAndRestoresShapeSettingsOnExit() {
        EditorState state = new EditorState();
        state.shapeRepeat = new ShapeRepeat(5, ShapeRepeat.Direction.EAST, 1);
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 180);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        Button path = button(inspector, "Path");
        Button clip = button(inspector, "Clip to selection");
        inspector.layoutSection(0, 0, 226, root.bounds);
        assertFalse(path.visible || clip.visible);
        assertTrue(button(inspector, "East +X").visible);
        assertTrue(button(inspector, "Leave opening").press());
        assertEquals(3, state.shapeRepeat.opening());
        inspector.layoutSection(0, 0, 226, root.bounds);
        var controls = inspector.childrenView()
            .stream()
            .filter(w -> w.visible)
            .toList();
        assertEquals(5, controls.size());
        assertTrue(inspector.bounds.bottom() <= root.bounds.bottom());
        for (Widget control : controls) assertTrue(control.bounds.bottom() <= inspector.bounds.bottom());
        Widget bay = controls.stream()
            .filter(w -> w instanceof NumberSlider slider && slider.help.startsWith("Bay to leave"))
            .findFirst()
            .orElseThrow();
        input.focus(bay);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(4, state.shapeRepeat.opening());
        state.affected = 80;
        NumberFormat numbers = NumberFormat.getIntegerInstance(java.util.Locale.US);
        assertEquals("Group · 4 sections · 80 blocks", inspector.sectionStatus(numbers));
        state.repeatPreviewProblem = "Move the pin";
        assertEquals("Move the pin", inspector.sectionStatus(numbers));
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertTrue(path.visible && clip.visible);
    }

    @Test
    public void compactRepeatKeepsCountDirectionAndGapTogetherAndOutOfPaths() {
        EditorState state = new EditorState();
        state.setShapeType(Type.ARCADE);
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 540);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        inspector.availableHeight = 215;
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        NumberSlider count = inspector.childrenView()
            .stream()
            .filter(w -> w instanceof NumberSlider slider && slider.help.startsWith("Total shapes"))
            .map(NumberSlider.class::cast)
            .findFirst()
            .orElseThrow();
        input.focus(count);
        input.key(UiKey.RIGHT, '\0', false, false);
        input.key(UiKey.RIGHT, '\0', false, false);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        Button direction = button(inspector, "East +X");
        assertTrue(direction.bounds.bottom() <= inspector.availableHeight);
        assertTrue(direction.press());
        tab(input, 1, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertEquals(ShapeRepeat.Direction.WEST, state.shapeRepeat.direction());
        NumberSlider gap = inspector.childrenView()
            .stream()
            .filter(w -> w instanceof NumberSlider slider && slider.help.startsWith("Blocks to leave"))
            .map(NumberSlider.class::cast)
            .findFirst()
            .orElseThrow();
        assertTrue(gap.bounds.x > direction.bounds.right());
        input.focus(gap);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(new ShapeRepeat(3, ShapeRepeat.Direction.WEST, 1), state.shapeRepeat);
        assertEquals(3, state.shape.bays());
        state.setPathMode(true);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertFalse(count.visible || gap.visible || direction.visible);
        assertFalse(state.groupingShape());
        state.setPathMode(false);
        assertTrue(state.groupingShape());
    }

    @Test
    public void arrowKeysStepLinkedAndSeparateDimensions() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 322, 490);
        Input input = new Input(root);
        Button place = new Button("Place shape", null, () -> {});
        place.enabled = () -> state.shapePin != null;
        ShapeInspector inspector = root.add(new ShapeInspector(state, input, null, null, place));
        inspector.layout(18, 100, 286, root.bounds, true, true, Rect.EMPTY);

        tab(input, 6, false);
        input.key(UiKey.UP, '\0', false, false);
        assertEquals(4, state.shape.width());
        assertEquals(4, state.shape.depth());

        tab(input, 2, true);
        input.key(UiKey.SPACE, ' ', false, false);
        inspector.layout(18, 100, 286, root.bounds, true, true, Rect.EMPTY);
        tab(input, 6, false);
        input.key(UiKey.DOWN, '\0', false, false);
        assertEquals(4, state.shape.width());
        assertEquals(3, state.shape.depth());

        tab(input, 6, true);
        input.key(UiKey.SPACE, ' ', false, false);
        assertEquals(4, state.shape.depth());
    }

    @Test
    public void shapeMenuKeepsItsLastOptionReachableInAShortViewport() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 322, 230);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("Place", null, () -> {})));
        inspector.layout(18, 122, 286, root.bounds, true, true, Rect.EMPTY);

        input.down(150, 167, 0);
        input.up(150, 167, 0);
        tab(input, Type.values().length - 1, false);
        input.key(UiKey.ENTER, '\0', false, false);

        assertEquals(Type.ELLIPSE, state.shape.type());
    }

    @Test
    public void openingCountCanGrowANarrowWallWithoutLosingItsPin() {
        EditorState state = new EditorState();
        state.setShapeType(Type.DOOR_WALL);
        state.shape = state.shape.withBays(1);
        ShapeInspector.resize(state, 0, 3);
        BlockPos pin = new BlockPos(9, 64, 5);
        state.shapePin = pin;
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 322, 420);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("Place", null, () -> {})));
        inspector.layout(0, 0, 286, root.bounds, true, true, Rect.EMPTY);
        Widget openings = inspector.childrenView()
            .stream()
            .filter(row -> row.visible && row instanceof NumberSlider)
            .findFirst()
            .orElseThrow();
        input.focus(openings);
        input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(2, state.shape.bays());
        assertEquals(5, state.shape.width());
        assertEquals(5, ShapeInspector.minimum(state.shape, 0));
        assertEquals(3, ShapeInspector.minimum(state.shape, 1));
        assertSame(pin, state.shapePin);
    }

    @Test
    public void changingBayCountKeepsThePinAndWidensNarrowArcades() {
        EditorState state = new EditorState();
        state.setShapeType(Type.ARCADE);
        BlockPos pin = new BlockPos(5, 65, 7);
        state.shapePin = pin;
        Widget root = new Widget();
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("Place", null, () -> {})));
        inspector.layout(0, 0, 286, new Rect(0, 0, 300, 540), true, true, Rect.EMPTY);
        assertTrue(
            inspector.childrenView()
                .stream()
                .noneMatch(
                    row -> row.visible && row instanceof Button button && "Separate X/Z".equals(button.label.get())));
        Widget bays = inspector.childrenView()
            .stream()
            .filter(row -> row.visible && row instanceof NumberSlider)
            .findFirst()
            .orElseThrow();
        input.focus(bays);
        for (int i = 0; i < 4; i++) input.key(UiKey.RIGHT, '\0', false, false);
        assertEquals(7, state.shape.bays());
        assertEquals(29, state.shape.width());
        assertEquals(1, state.shape.depth());
        assertSame(pin, state.shapePin);
    }

    @Test
    public void invalidDraftCannotPlaceTheOldSizeOnBlurAndPresetFieldsStayCurrent() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 322, 490);
        Input input = new Input(root);
        Button place = root.add(new Button("Place shape", null, () -> { throw new AssertionError("Placed"); }));
        ShapeInspector inspector = root.add(new ShapeInspector(state, input, null, null, place));
        Rect shelf = new Rect(10, 430, 280, 30);
        state.shape = new Shape(Type.RECTANGLE, Shape.Fill.SOLID, Shape.Anchor.CENTER, 7, 9, 7);
        inspector.layout(18, 30, 226, root.bounds, true, true, shelf);
        TextField width = inspector.childrenView()
            .stream()
            .filter(w -> w.visible && w instanceof TextField)
            .map(TextField.class::cast)
            .findFirst()
            .orElseThrow();
        assertEquals("7", width.value());
        assertEquals("7 × 1 × 7 blocks", inspector.actionStatus(true, NumberFormat.getInstance()));
        input.focus(width);
        width.set("101");
        inspector.layout(18, 30, 226, root.bounds, true, true, shelf);
        assertTrue(place.visible);
        assertFalse(place.enabled.getAsBoolean());
        assertTrue(
            inspector.actionStatus(false, NumberFormat.getInstance())
                .contains("1–100"));
        input.down(20, 440, 0);
        input.up(20, 440, 0);
        assertEquals("7", width.value());
        inspector.layout(18, 30, 226, root.bounds, true, true, shelf);
        assertTrue(place.enabled.getAsBoolean());
    }

    @Test
    public void repairedGapNamesAnEditablePinUntilTheSheetChanges() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.addPathPoint(new BlockPos(0, 10, 0));
        state.addPathPoint(new BlockPos(8, 18, 0));
        state.addPathPoint(new BlockPos(0, 10, 3));
        state.addPathPoint(new BlockPos(8, 18, 3));
        ShapeInspector inspector = new ShapeInspector(
            state,
            new Input(new Widget()),
            null,
            null,
            new Button("", null, () -> {}));
        state.affected = state.pathCells(256)
            .size();
        assertEquals("Gap filled near A1 · 68 blocks", inspector.actionStatus(false, NumberFormat.getInstance()));
        state.moveFocusedPin(new BlockPos(8, 10, 3));
        assertEquals(-1, state.surfaceGapPin());
        state.focusPathPin(1);
        state.moveFocusedPin(new BlockPos(8, 10, 0));
        state.affected = state.pathCells(256)
            .size();
        assertEquals("A 2 · B 2 · 36 preview blocks", inspector.actionStatus(false, NumberFormat.getInstance()));
    }

    @Test
    public void surfaceSeamFollowsFocusAndCanBeUndoneWithoutMovingPins() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 360);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        inspector.availableHeight = root.bounds.height;
        for (int i = 0; i < 3; i++) state.addPathPoint(new BlockPos(4 * i, 20, 0));
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        Button endA = button(inspector, "End A here");
        Button reverse = button(inspector, "Reverse B");
        assertTrue(endA.press());
        assertFalse(endA.press());
        assertFalse(reverse.press());
        assertEquals(
            3,
            state.path.surface()
                .split());
        assertEquals("A3", state.pathPinLabel(2));
        state.navigatePins(true);
        assertEquals(
            2,
            state.path.surface()
                .split());
        assertEquals("B1", state.pathPinLabel(2));
        assertEquals(3, state.pathPoints.size());
        state.navigatePins(false);
        assertEquals(
            3,
            state.path.surface()
                .split());
        state.addPathPoint(new BlockPos(8, 20, 4));
        state.addPathPoint(new BlockPos(0, 20, 4));
        assertTrue(reverse.press());
        assertEquals(3, state.focusedPin);
        assertEquals(
            45,
            state.pathCells(256)
                .size());
        state.focusPathPin(0);
        assertFalse(endA.press());
        button(inspector, "Round").press();
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertFalse(endA.visible || reverse.visible);
        assertEquals("3", state.pathPinLabel(2));
    }

    @Test
    public void smoothBendsAcceptExactValuesAndGroupDragsWithoutCrossingTheSeam() {
        EditorState state = new EditorState();
        state.tool(Tool.SHAPE);
        state.setPathStyle(EditorState.PathStyle.SURFACE);
        state.path = state.path.withCurve(BlockPath.Curve.SMOOTH);
        state.setSurfaceSplit(3);
        assertFalse(state.canUndoPin());
        for (int i = 0; i < 3; i++) state.addPathPoint(new BlockPos(4 * i, 20, 0));
        state.addPathPoint(new BlockPos(0, 20, 4));
        state.addPathPoint(new BlockPos(8, 20, 4));
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 226, 350);
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        inspector.availableHeight = root.bounds.height;
        state.focusPathPin(1);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        NumberSlider in = slider(inspector, "Incoming");
        NumberSlider out = slider(inspector, "Outgoing");
        assertTrue(in.visible && out.visible);
        assertTrue(in.bounds.right() <= out.bounds.x);
        assertTrue(inspector.bounds.bottom() <= root.bounds.bottom());
        input.down(in.bounds.x + in.bounds.width / 2, in.bounds.y + 5, 0);
        assertTrue(inspector.editingText());
        for (char c : "125".toCharArray()) input.key(UiKey.OTHER, c, false, false);
        input.key(UiKey.ENTER, '\0', false, false);
        assertFalse(inspector.editingText());
        assertEquals(
            125,
            state.focusedPathPin()
                .incoming());
        assertEquals(
            100,
            state.focusedPathPin()
                .outgoing());

        int x = out.bounds.right() - 3;
        int y = out.bounds.y + 5;
        input.down(x, y, 0);
        input.move(x + 15, y);
        input.move(x + 35, y);
        input.up(x + 35, y, 0);
        assertEquals(
            108,
            state.focusedPathPin()
                .outgoing());
        state.navigatePins(true);
        assertEquals(
            100,
            state.focusedPathPin()
                .outgoing());
        assertEquals(
            125,
            state.focusedPathPin()
                .incoming());
        state.focusPathPin(2);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertTrue(in.visible && !out.visible);
        state.focusPathPin(3);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertTrue(!in.visible && out.visible);
        state.path = state.path.withCurve(BlockPath.Curve.STRAIGHT);
        inspector.layout(0, 0, 226, root.bounds, true, true, Rect.EMPTY);
        assertFalse(in.visible || out.visible);
    }

    private static NumberSlider slider(ShapeInspector inspector, String help) {
        return inspector.childrenView()
            .stream()
            .filter(w -> w instanceof NumberSlider)
            .map(NumberSlider.class::cast)
            .filter(slider -> slider.help.startsWith(help))
            .findFirst()
            .orElseThrow();
    }

    @Test
    public void pinResetsAreIndependentAndDeckEditsPreserveHiddenRadiusAndTangents() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        Input input = new Input(root);
        ShapeInspector inspector = root
            .add(new ShapeInspector(state, input, null, null, new Button("", null, () -> {})));
        state.pathMode = true;
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        Material brick = new Material("Brick", "minecraft:brick_block", 0, null);
        state.addPathPoint(new BlockPos(0, 0, 0));
        state.addPathPoint(new BlockPos(4, 0, 0));
        state.setFocusedPinRadius(2);
        state.setFocusedPinStrength(true, 150);
        state.setFocusedPinMaterial(brick);
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        Button clip = button(inspector, "Clip to selection");
        int clipY = clip.bounds.y;
        Button resetRadius = button(inspector, b -> b.help.equals("Use the path radius at this pin"));
        Button resetBlock = button(inspector, b -> b.help.equals("Use the path block at this pin"));
        button(inspector, "Road").press();
        state.deckEdge = brick;
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        assertFalse(resetRadius.visible);
        assertEquals(clipY, clip.bounds.y);
        assertTrue(button(inspector, b -> b.help.equals("Use each pin’s material for its edges and curbs")).press());
        assertNull(state.deckEdge);
        assertSame(brick, state.pinMaterial(1));
        assertTrue(resetBlock.press());
        assertSame(state.material, state.pinMaterial(1));
        assertEquals(
            2,
            state.focusedPathPin()
                .radius());
        button(inspector, "Round").press();
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        assertTrue(resetRadius.visible);
        assertTrue(resetRadius.press());
        assertEquals(
            BlockPath.Pin.INHERIT,
            state.focusedPathPin()
                .radius());
        assertEquals(
            150,
            state.focusedPathPin()
                .incoming());
        assertFalse(resetRadius.enabled.getAsBoolean());
        button(inspector, "Previous").press();
        button(inspector, "Delete").press();
        assertEquals(
            new BlockPos(4, 0, 0),
            state.focusedPathPin()
                .pos());
    }

    @Test
    public void switchingFootprintsPreservesWidePinsAndDeckSettingsEvenWhenStairsAreUnavailable() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        ShapeInspector inspector = new ShapeInspector(
            state,
            new Input(root),
            null,
            null,
            new Button("", null, () -> {}));
        state.pathMode = true;
        state.material = new Material("Stone bricks", "minecraft:stonebrick", 0, null);
        state.path = new BlockPath(2, false, true);
        state.addPathPoint(new BlockPos(0, 5, 0));
        state.addPathPoint(new BlockPos(4, 7, 0));
        state.setFocusedPinRadius(3);
        var pins = state.pathPoints;
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        assertTrue(button(inspector, "Road").press());
        state.deck = new PathDeck(4, true);
        state.deckEdge = state.material;
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        assertTrue(button(inspector, "Stairs").press());
        inspector.layout(0, 0, 226, Rect.EMPTY, true, true, Rect.EMPTY);
        assertTrue(state.stepping());
        assertNull(state.deck);
        assertTrue(
            state.pathCells(256)
                .keySet()
                .stream()
                .allMatch(pos -> pos.z == 0));
        state.setFocusedPinMaterial(new Material("Glass", "minecraft:glass", 0, null));
        assertEquals("Glass has no vanilla stairs and slab", inspector.actionStatus(false, NumberFormat.getInstance()));
        assertTrue(button(inspector, "Round").press());
        state.setFocusedPinMaterial(null);
        assertEquals(pins, state.pathPoints);
        assertEquals(1, state.focusedPin);
        assertEquals(new BlockPath(2, false, true), state.path);
        assertTrue(button(inspector, "Road").press());
        assertEquals(new PathDeck(4, true), state.deck);
        assertSame(state.material, state.deckEdge);
    }

    @Test
    public void maskedDeckUsesOnlyCompletePreviewCounts() {
        EditorState state = new EditorState();
        Widget root = new Widget();
        ShapeInspector inspector = new ShapeInspector(
            state,
            new Input(root),
            null,
            null,
            new Button("", null, () -> {}));
        NumberFormat numbers = NumberFormat.getInstance();
        state.pathMode = true;
        state.material = new Material("Stone", "minecraft:stone", 0, null);
        state.deck = new PathDeck(1, false);
        state.globalMask.maxY = 10;
        state.affected = 200;
        BlockPos start = new BlockPos(0, 0, 0);
        state.addPathPoint(start);
        assertTrue(
            inspector.actionStatus(false, numbers)
                .contains("second pin"));
        state.addPathPoint(new BlockPos(1, 0, 0));
        assertTrue(
            inspector.actionStatus(false, numbers)
                .contains("load"));
        state.previewMaskedDeck(Map.of());
        assertTrue(
            inspector.actionStatus(false, numbers)
                .contains("mask"));
        state.previewMaskedDeck(Map.of(start, state.material.block()));
        assertEquals("2 pins · 1 preview block", inspector.actionStatus(false, numbers));
    }

    private static Button button(ShapeInspector inspector, String label) {
        return button(inspector, b -> label.equals(b.label.get()));
    }

    private static Button button(ShapeInspector inspector, Predicate<Button> matches) {
        return inspector.childrenView()
            .stream()
            .filter(w -> w.visible && w instanceof Button)
            .map(Button.class::cast)
            .filter(matches)
            .findFirst()
            .orElseThrow();
    }

    private static void tab(Input input, int count, boolean backwards) {
        for (int i = 0; i < count; i++) input.key(UiKey.TAB, '\0', backwards, false);
    }
}
