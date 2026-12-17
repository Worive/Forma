package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.PathStyle;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Slider;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildRequest.PlaceShape;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPath.Curve;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.PathCopies;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.PathSurface;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Anchor;
import com.worive.forma.common.core.Shape.Fill;
import com.worive.forma.common.core.Shape.Type;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.ShapeRepeat.Direction;

final class ShapeInspector extends Widget {

    private static final int ROW = 26;
    private static final int STEP = ROW + 6;
    private static final int SECTION = 26;
    private static final int LABEL_WIDTH = 76;

    private final EditorState state;
    private final SectionMaterials sectionMaterials;
    private final Input input;
    private final Button shapeMode;
    private final Button pathMode;
    private final Button clipSelection;
    private final Choice<Curve> curve;
    private final Slider slack;
    private final Button inverted;
    private final Button round;
    private final Button stepped;
    private final Button deck;
    private final Button profile;
    private final Button array, follow;
    private final Button surface;
    private final NumberSlider split;
    private final Button endA, reverseB;
    private final NumberSlider thickness;
    private final NumberSlider spacing;
    private final NumberSlider piers;
    private final Slider deckWidth;
    private final Button edge;
    private final Button matchEdge;
    private final Button trim, resetTrim;
    private final Button curbs;
    private final Button previousPin;
    private final Button nextPin;
    private final Button pinMaterial;
    private final NumberSlider incoming, outgoing;
    private final NumberSlider pinRadius;
    private final Button resetMaterial;
    private final Button resetRadius;
    private final Button deletePin;
    private final Slider radiusSlider;
    private final TextField radius;
    private final Choice<Type> type;
    private final Choice<Fill> fill;
    private final Choice<Anchor> anchor;
    private final Button separate;
    private final NumberSlider bays;
    private final NumberSlider openings;
    private final NumberSlider repeat;
    private final Choice<Direction> direction;
    private final NumberSlider gap;
    private final Button leaveOpening, keepEnds, restoreBay;
    private int detachedBay;
    private final NumberSlider lowEnd, highEnd;
    private final Button detach;
    private final NumberSlider detachNumber;
    private final NumberSlider bay;
    private final Slider[] sliders = new Slider[3];
    private final TextField[] sizes = new TextField[3];
    private final Button place;
    private boolean invalidSize;
    int availableHeight = Integer.MAX_VALUE;
    private int dimensionsY;
    private int placementY;
    private int pinY;

    ShapeInspector(EditorState state, Input input, TextEdit.Clipboard clipboard, MaterialPalette palette,
        Button placeButton) {
        this.state = state;
        this.input = input;
        sectionMaterials = add(new SectionMaterials(state, palette, clipboard));
        shapeMode = mode("Shape", false);
        pathMode = mode("Path", true);
        curve = new Choice<>(
            Curve.values(),
            () -> state.path.curve(),
            value -> state.path = state.path.withCurve(value),
            "Drag the teal handles in Smooth to adjust each bend. Sag hangs a cable between pins.");
        slack = add(
            new NumberSlider(
                0,
                BlockPath.MAX_SLACK,
                () -> state.path.slack(),
                value -> state.path = state.path.withSlack(value),
                true).format(1, "%"));
        slack.help = "How far each span hangs below its pins, as a share of its horizontal length";
        inverted = add(
            new Button("Arch upward", null, () -> state.path = state.path.withInverted(!state.path.inverted())));
        inverted.checkbox = true;
        inverted.active = () -> state.path.inverted();
        inverted.help = "Bow each span upward instead of letting it hang";
        round = style("Round", PathStyle.PATH, "Sweep the path radius along the pins");
        deck = style("Road", PathStyle.ROAD, "Build a road or bridge deck with optional edges and curbs");
        stepped = style("Stairs", PathStyle.STAIRS, "Use a one-block path with uphill stairs and slabs on humps");
        profile = style(
            "Profile",
            PathStyle.PROFILE,
            "Sweep a copied upright slice along the path. Copy it one block thick.");
        array = style("Array", PathStyle.ARRAY, "Repeat the clipboard from the first pin");
        follow = add(new Button("Follow path", null, () -> state.followPath = !state.followPath));
        follow.checkbox = true;
        follow.active = () -> state.followPath;
        follow.help = "Turn copies in quarter turns along the path. Build the original facing +Z (south).";
        surface = style(
            "Surface",
            PathStyle.SURFACE,
            "Draw two profiles. Focus the last pin of the first profile and choose End A here.");
        split = add(
            new PinSlider(
                2,
                BlockPath.MAX_POINTS - 2,
                () -> state.path.surface()
                    .split(),
                state::setSurfaceSplit));
        split.help = "First N pins form A. The remaining pins form B. Each needs at least two pins.";
        endA = add(new Button("End A here", null, () -> state.setSurfaceSplit(state.focusedPin + 1)));
        endA.enabled = () -> pin() != null && state.focusedPin >= 1
            && state.focusedPin < BlockPath.MAX_POINTS - 2
            && state.focusedPin + 1 != state.path.surface()
                .split();
        endA.help = "Use the focused pin as the last pin of A. All pins after it belong to B.";
        endA.disabledHelp = () -> state.focusedPin + 1 == state.path.surface()
            .split() ? "A already ends here" : "Choose the second pin or later and leave room for two B pins";
        reverseB = add(new Button("Reverse B", null, state::reverseProfileB));
        reverseB.enabled = state::shapeReady;
        reverseB.help = "Untwist the surface by matching the start of A to the other end of B";
        reverseB.disabledHelp = () -> "Add at least two pins to profile B";
        endA.centerLabel = reverseB.centerLabel = true;
        endA.face = reverseB.face = Face.SMALL;
        thickness = add(
            new NumberSlider(
                PathSurface.MAX_THICKNESS,
                () -> state.path.surface()
                    .thickness(),
                n -> state.path = state.path.withSurface(
                    new PathSurface(
                        state.path.surface()
                            .split(),
                        n))));
        thickness.help = "Layers across the surface. Even sizes add one extra on the positive side.";
        spacing = add(
            new NumberSlider(PathCopies.MAX_SPACING, () -> state.arraySpacing, value -> state.arraySpacing = value));
        spacing.help = "Distance between copies, measured along the path";
        piers = add(
            new NumberSlider(
                0,
                PathCopies.MAX_SPACING,
                () -> state.deck == null ? 0 : state.deck.pierSpacing(),
                value -> state.deck = new PathDeck(state.deck.radius(), state.deck.curbs(), value),
                true));
        piers.help = "Distance between piers. Zero turns them off. Piers cross air and water up to 64 blocks deep.";
        deckWidth = add(
            new Slider(
                1,
                BlockPath.MAX_RADIUS,
                () -> state.deck.radius(),
                value -> state.deck = new PathDeck(value, state.deck.curbs(), state.deck.pierSpacing()),
                true));
        deckWidth.help = "Odd widths keep the center of the road on the pins";
        trim = add(
            MaterialPalette.pickerButton(
                () -> palette.openTrim(trimLabel()),
                () -> state.shapeTrim,
                "Choose a separate block for the arch curve or wall trim",
                value -> palette.validDesignMaterial(value),
                value -> state.shapeTrim = value));
        trim.face = Face.SMALL;
        trim.label = () -> state.shapeTrim == null ? "Inherit" : state.shapeTrim.name;
        resetTrim = add(new Button("Reset", null, () -> state.shapeTrim = null));
        resetTrim.face = Face.SMALL;
        resetTrim.centerLabel = true;
        resetTrim.enabled = () -> state.shapeTrim != null;
        resetTrim.help = "Use the main block for the trim";
        resetTrim.disabledHelp = () -> "Trim already follows the main block";
        edge = add(
            MaterialPalette.pickerButton(
                () -> palette
                    .open("Edge & curbs", () -> state.deckEdge, value -> state.deckEdge = value, value -> true),
                () -> state.deckEdge,
                "Override the pin materials along both edges and raised curbs",
                value -> true,
                value -> state.deckEdge = value));
        edge.face = Face.SMALL;
        edge.label = () -> state.deckEdge == null ? "Inherit" : state.deckEdge.name;
        matchEdge = add(new Button("Reset", null, () -> state.deckEdge = null));
        matchEdge.face = Face.SMALL;
        matchEdge.centerLabel = true;
        matchEdge.enabled = () -> state.deckEdge != null;
        matchEdge.help = "Use each pin’s material for its edges and curbs";
        matchEdge.disabledHelp = () -> "Edges and curbs already follow the deck";
        curbs = add(
            new Button(
                "Raised curbs",
                null,
                () -> state.deck = new PathDeck(state.deck.radius(), !state.deck.curbs(), state.deck.pierSpacing())));
        curbs.checkbox = true;
        curbs.active = () -> state.deck != null && state.deck.curbs();
        curbs.help = "Add one block above each edge, leaving both ends open";
        previousPin = add(new Button("Previous", null, () -> state.focusPathPin(state.focusedPin - 1)));
        previousPin.enabled = () -> state.focusedPin > 0;
        previousPin.face = Face.SMALL;
        previousPin.centerLabel = true;
        previousPin.disabledHelp = () -> "Already at the first pin";
        nextPin = add(new Button("Next", null, () -> state.focusPathPin(state.focusedPin + 1)));
        nextPin.enabled = () -> state.focusedPin + 1 < state.pathPoints.size();
        nextPin.face = Face.SMALL;
        nextPin.centerLabel = true;
        nextPin.disabledHelp = () -> "Add another pin to extend the path";
        pinMaterial = add(
            MaterialPalette.pickerButton(
                () -> palette.open(
                    pinLabel() + " override",
                    () -> pin() == null ? null : pin().material(),
                    state::setFocusedPinMaterial,
                    value -> true),
                () -> state.pinMaterial(state.focusedPin),
                "Override the path block halfway to each neighboring pin",
                value -> true,
                state::setFocusedPinMaterial));
        pinMaterial.face = Face.SMALL;
        pinMaterial.label = () -> pin() == null || pin().material() == null
            ? state.deck == null ? "Use path" : "Use deck"
            : pin().material().name;
        pinMaterial.image = () -> pin() == null || pin().material() == null ? null : pin().material().icon;
        resetMaterial = pathDefault(
            "block",
            () -> pin() != null && pin().material() != null,
            () -> state.setFocusedPinMaterial(null));
        incoming = strength(true);
        outgoing = strength(false);
        pinRadius = add(
            new PinSlider(
                0,
                BlockPath.MAX_RADIUS,
                () -> pin() == null || pin().radius() < 0 ? state.path.radius() : pin().radius(),
                state::setFocusedPinRadius));
        pinRadius.help = "Blend this radius toward neighboring pins";
        resetRadius = pathDefault(
            "radius",
            () -> pin() != null && pin().radius() >= 0,
            () -> state.setFocusedPinRadius(BlockPath.Pin.INHERIT));
        deletePin = add(new Button("Delete", null, state::removeFocusedPin));
        deletePin.help = "Remove the focused pin";
        deletePin.danger = true;
        type = new Choice<>(
            Type.values(),
            () -> state.shape.type(),
            state::setShapeType,
            "Shape type",
            ShapeInspector::icon,
            value -> value.isFlat() ? "Flat" : value.roof() ? "Roofs" : value.architectural() ? "Architecture" : "3D");
        radiusSlider = add(new Slider(0, BlockPath.MAX_RADIUS, () -> state.path.radius(), this::changeRadius, false));
        radius = add(
            NumberText.showResult(
                new NumberField(
                    NumberText.edit(state.path.radius(), clipboard),
                    "",
                    value -> {},
                    () -> changeRadius(editedRadius()),
                    ShapeInspector::validRadius)));
        radius.help = "0 makes a one-block-wide path";
        radius.enter = () -> { if (validRadius(radius.value())) input.focus(null); };
        radius.step = amount -> { changeRadius(Math.max(0, Math.min(BlockPath.MAX_RADIUS, editedRadius() + amount))); };
        separate = add(new Button("Separate X/Z", null, () -> {
            state.separateShapeXZ = !state.separateShapeXZ;
            if (!state.separateShapeXZ) changeSize(0, size(0));
        }));
        separate.checkbox = true;
        separate.active = () -> state.separateShapeXZ;
        separate.help = "Size X and Z independently. Linking uses the X value for both axes.";
        bays = add(new NumberSlider(2, Shape.MAX_BAYS, () -> state.shape.bays(), this::changeBays, false));
        bays.help = "Space arches across the width. Each opening needs at least three blocks.";
        openings = add(new NumberSlider(Shape.MAX_BAYS, () -> state.shape.bays(), this::changeBays));
        openings.help = "Space openings across the wall. Existing blocks in the openings stay in place.";
        for (int i = 0; i < sizes.length; i++) {
            int axis = i;
            sliders[i] = add(new Slider(Shape.MAX_SIZE, () -> size(axis), value -> changeSize(axis, value)));
            sizes[i] = add(
                NumberText.showResult(
                    new NumberField(
                        NumberText.edit(size(axis), clipboard),
                        "",
                        value -> {},
                        () -> commitSize(axis),
                        value -> valid(axis, value))));
            sizes[i].enter = () -> { if (valid(axis, sizes[axis].value())) input.focus(null); };
            sizes[i].step = amount -> {
                String value = sizes[axis].value();
                int base = valid(axis, value) ? NumberText.value(value) : size(axis);
                changeSize(axis, Math.max(1, Math.min(Shape.MAX_SIZE, base + amount)));
            };
        }
        repeat = add(
            new NumberSlider(
                12,
                PlaceShape.MAX_REVISION_CELLS,
                () -> state.shapeRepeat.count(),
                count -> state.shapeRepeat = state.shapeRepeat.resized(count)));
        direction = new Choice<>(
            Direction.values(),
            () -> state.shapeRepeat.direction(),
            value -> { state.shapeRepeat = state.shapeRepeat.directed(value); },
            "Build from the pin along this world axis");
        gap = add(
            new NumberSlider(
                0,
                ShapeRepeat.MAX_GAP,
                () -> state.shapeRepeat.gap(),
                value -> state.shapeRepeat = new ShapeRepeat(
                    state.shapeRepeat.count(),
                    state.shapeRepeat.direction(),
                    value,
                    state.shapeRepeat.opening(),
                    state.shapeRepeat.low(),
                    state.shapeRepeat.high()),
                false));
        keepEnds = add(new Button("Keep ends", null, () -> {
            ShapeRepeat group = state.shapeRepeat;
            state.shapeRepeat = group.fixedEnds() ? group.ends(0, 0) : group.ends(1, 1);
        }));
        keepEnds.active = () -> state.shapeRepeat.fixedEnds();
        keepEnds.centerLabel = true;
        keepEnds.help = "Repeat only the middle. Keep the outside layers once, like a foundation and roof.";
        lowEnd = add(
            new NumberSlider(
                0,
                1,
                () -> state.shapeRepeat.low(),
                n -> state.shapeRepeat = state.shapeRepeat.ends(n, state.shapeRepeat.high()),
                false));
        highEnd = add(
            new NumberSlider(
                0,
                1,
                () -> state.shapeRepeat.high(),
                n -> state.shapeRepeat = state.shapeRepeat.ends(state.shapeRepeat.low(), n),
                false));
        lowEnd.help = highEnd.help = "Layers to keep once, in blocks. Set zero to repeat this end too.";
        detach = add(new Button("Detach bay…", null, () -> state.detachBay(state.suggestedBay())));
        detach.centerLabel = true;
        detach.help = "Keep one bay in place so you can edit its blocks independently.";
        detach.enabled = () -> state.detachProblem()
            .isEmpty();
        detach.disabledHelp = state::detachProblem;
        detachNumber = add(new NumberSlider(2, state::detachBay, state::detachBay));
        detachNumber.help = "Pick a bay in the viewport or count from the pin.";
        restoreBay = add(new Button("", null, () -> {
            int number = alignedDetachedBay();
            if (number != 0) state.shapeRepeat = state.shapeRepeat.withOpening(number);
        }));
        restoreBay.label = () -> "Skip detached bay " + detachedBay;
        restoreBay.help = "Move the opening back to the detached blocks. They stay in place.";
        leaveOpening = add(new Button("Leave opening", null, () -> {
            ShapeRepeat group = state.shapeRepeat;
            state.shapeRepeat = group.withOpening(group.opening() == 0 ? state.suggestedBay() : 0);
        }));
        leaveOpening.help = "Skip one bay. When revising, the original terrain returns beneath the removed blocks.";
        leaveOpening.active = () -> state.shapeRepeat.opening() != 0;
        bay = add(
            new NumberSlider(
                2,
                () -> state.shapeRepeat.opening(),
                n -> state.shapeRepeat = state.shapeRepeat.withOpening(n)));
        bay.help = "Bay to leave open, counted from the pin. The first bay is 1.";
        fill = new Choice<>(Fill.values(), this::fill, value -> {
            if (state.pathMode) {
                state.path = state.path.withHollow(value == Fill.HOLLOW);
                return;
            }
            Shape shape = state.shape;
            state.shape = new Shape(
                shape.type(),
                value,
                shape.anchor(),
                shape.width(),
                shape.height(),
                shape.depth(),
                shape.bays());
        }, "Fill · Hollow uses a one-block outline or shell");
        anchor = new Choice<>(Anchor.values(), () -> state.shape.anchor(), value -> {
            Shape shape = state.shape;
            state.shape = new Shape(
                shape.type(),
                shape.fill(),
                value,
                shape.width(),
                shape.height(),
                shape.depth(),
                shape.bays());
        }, "Align this part of the shape to the block beside the targeted face");
        clipSelection = add(new Button("Clip to selection", null, state::toggleShapeClipping));
        clipSelection.checkbox = true;
        clipSelection.active = state::clipsShape;
        clipSelection.help = "Keep the placement inside the current selection";
        place = placeButton;
        BooleanSupplier canPlace = place.enabled;
        // A click blurs the field before the button sees it. Keep invalid drafts blocked until the next layout.
        place.enabled = () -> !invalidSize && canPlace.getAsBoolean();
    }

    private Button mode(String label, boolean path) {
        Button button = add(new Button(label, null, () -> state.setPathMode(path)));
        button.active = () -> state.pathMode == path;
        button.centerLabel = true;
        button.selectedColor = ToolStyle.color(Tool.SHAPE);
        return button;
    }

    private Button style(String label, PathStyle style, String help) {
        Button button = add(new Button(label, null, () -> state.setPathStyle(style)));
        button.active = () -> state.pathStyle() == style;
        button.centerLabel = true;
        button.selectedColor = ToolStyle.color(Tool.SHAPE);
        button.help = help;
        return button;
    }

    /** Treat a drag across many values as one pin edit, just like dragging a handle in the viewport. */
    private final class PinSlider extends NumberSlider {

        PinSlider(int min, int max, IntSupplier current, IntConsumer change) {
            super(min, max, current, change, true);
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            state.beginPinDrag();
            if (super.down(input, x, y, button)) return true;
            state.finishPinDrag(false);
            return false;
        }

        @Override
        protected void up(Input input, int x, int y) {
            state.finishPinDrag(false);
        }

        @Override
        protected void cancelCapture() {
            state.finishPinDrag(true);
        }
    }

    private NumberSlider strength(boolean in) {
        NumberSlider slider = add(
            new PinSlider(
                0,
                BlockPath.MAX_STRENGTH,
                () -> pin() == null ? BlockPath.DEFAULT_STRENGTH : in ? pin().incoming() : pin().outgoing(),
                value -> state.setFocusedPinStrength(in, value)).format(1, "%"));
        slider.help = (in ? "Incoming" : "Outgoing") + " bend · 100% restores the default handle";
        return slider;
    }

    private boolean hasSpan(int end) {
        return state.path.closed() || end > 0 && end < state.pathPoints.size()
            && (state.path.surface() == null || end != state.path.surface()
                .split());
    }

    private Button pathDefault(String setting, BooleanSupplier overridden, Runnable reset) {
        Button button = add(new Button("", null, reset));
        button.label = () -> overridden.getAsBoolean() ? "Reset" : "Default";
        button.enabled = overridden;
        button.help = "Use the path " + setting + " at this pin";
        button.disabledHelp = () -> "This pin follows the path " + setting;
        button.centerLabel = true;
        button.face = Face.SMALL;
        return button;
    }

    boolean editingText() {
        if (input.focused(radius) || bays.editing()
            || openings.editing()
            || incoming.editing()
            || outgoing.editing()
            || pinRadius.editing()
            || split.editing()
            || thickness.editing()
            || spacing.editing()
            || piers.editing()) return true;
        if (detachNumber.editing() || repeat.editing() || gap.editing() || bay.editing()) return true;
        for (TextField size : sizes) {
            if (input.focused(size)) return true;
        }
        return false;
    }

    private String pinLabel() {
        return "Pin " + state.pathPinLabel(state.focusedPin);
    }

    private int profileSize() {
        int size = state.pathPoints.size();
        PathSurface surface = state.path.surface();
        if (surface == null) return size;
        return state.focusedPin < surface.split() ? Math.min(size, surface.split()) : size - surface.split();
    }

    private EditorState.PathPin pin() {
        return state.focusedPathPin();
    }

    private boolean compactPath() {
        return state.pathMode && pathHeight(false) > availableHeight;
    }

    private int pathRows() {
        int settings = switch (state.pathStyle()) {
            case PATH -> 2;
            case SURFACE -> 3;
            case ROAD -> 4;
            case ARRAY -> 2;
            case STAIRS, PROFILE -> 0;
        };
        int rows = 5 + settings + (state.path.curve() == Curve.SAG ? 2 : 0);
        int pinRows = state.copyPath() ? 1 : state.pathStyle() == PathStyle.PATH ? 3 : 2;
        if (state.path.smooth() && (hasSpan(state.focusedPin) || hasSpan(state.focusedPin + 1))) pinRows++;
        return rows + (pin() == null ? 0 : pinRows);
    }

    private int compactPathStep() {
        int room = availableHeight - (pin() == null ? 0 : SECTION);
        return Math.max(ROW + 1, Math.min(STEP, room / pathRows()));
    }

    private int pathHeight(boolean compact) {
        return pathRows() * (compact ? compactPathStep() : STEP) + (compact ? 0 : SECTION)
            + (pin() == null ? 0 : SECTION);
    }

    // Keep the entire repeat control visible on short screens, even with separate axes and bay controls.
    private boolean compactShape() {
        return !state.pathMode && availableHeight < 8 * STEP + SECTION;
    }

    private int rowStep() {
        return compactShape() ? ROW + 1 : compactPath() ? compactPathStep() : STEP;
    }

    private String trimLabel() {
        return state.shape.type()
            .arched() ? "Arch ring" : state.shape.type() == Type.DOOR_WALL ? "Lintel" : "Sill & lintel";
    }

    private int endLimit() {
        return state.shapeRepeat.coordinate(
            state.section()
                .source().extent);
    }

    private int sectionHeight() {
        return sectionMaterials.height() + SECTION
            + STEP
            + ((state.shapeRepeat.active() ? 3 : 1)
                + (state.shapeRepeat.active() && state.shapeRepeat.fixedEnds() ? 2 : 0)
                + (state.detachable() ? 1 : 0)) * STEP;
    }

    int contentHeight() {
        if (state.detaching()) return SECTION + 3 * STEP;
        if (state.editingSection()) return sectionHeight();
        if (state.pathMode) return pathHeight(compactPath());
        int axes = 1 + (state.shape.type()
            .isFlat() ? 0 : 1) + (state.separateShapeXZ ? 1 : 0);
        Type type = state.shape.type();
        int settings = type.staircase() ? 4 : type.architectural() && type != Type.ARCADE ? 5 : 6;
        return (settings + axes
            + (state.supportsTrim() ? 1 : 0)
            + (state.detachable() ? 1 : 0)
            + (state.shapeRepeat.active() ? 3 : 1)) * rowStep() + (compactShape() ? 1 : 2) * SECTION;
    }

    void layout(int x, int top, int width, Rect viewport, boolean shown, boolean active, Rect actions) {
        visible = shown;
        place.bounds = actions;
        place.visible = active;
        if (!shown) {
            invalidSize = false;
            type.menu.visible = fill.menu.visible = anchor.menu.visible = curve.menu.visible = direction.menu.visible = false;
            return;
        }

        keepEnds.visible = lowEnd.visible = highEnd.visible = false;
        sectionMaterials.visible = false;
        trim.visible = resetTrim.visible = state.supportsTrim();
        detach.visible = detachNumber.visible = restoreBay.visible = false;
        if (state.detaching()) {
            for (Widget child : childrenView()) child.visible = false;
            type.menu.visible = fill.menu.visible = anchor.menu.visible = curve.menu.visible = direction.menu.visible = false;
            invalidSize = false;
            detachNumber.visible = true;
            detachNumber.rangeTo(state.shapeRepeat.count());
            detachNumber.bounds = new Rect(x + LABEL_WIDTH, top + SECTION, width - LABEL_WIDTH, ROW);
            bounds = new Rect(x, top, width, contentHeight());
            return;
        }
        if (state.editingSection()) {
            layoutSection(x, top, width, viewport);
            return;
        }
        shapeMode.visible = pathMode.visible = clipSelection.visible = true;
        int controlX = x + LABEL_WIDTH;
        int controlWidth = width - LABEL_WIDTH;
        int half = (controlWidth - 4) / 2;
        shapeMode.bounds = new Rect(controlX, top, half, ROW);
        pathMode.bounds = new Rect(controlX + half + 4, top, controlWidth - half - 4, ROW);
        shapeMode.help = state.pathMode && state.shapePinned() ? "Switch to shapes and keep the path draft"
            : "Pin a flat or 3D shape";
        pathMode.help = state.pausedPath() ? "Resume the path and its pin history"
            : !state.pathMode && state.shapePinned() ? "Switch to paths and unpin the shape"
                : "Right-click to add pins or return to the first to close an outline. Drag a cube to move it.";
        int step = rowStep();
        top += step;
        boolean path = state.pathMode;
        boolean sag = path && state.path.curve() == Curve.SAG;
        boolean focused = path && pin() != null;
        boolean road = path && state.deck != null;
        boolean tube = path && state.pathStyle() == PathStyle.PATH;
        curve.button.visible = round.visible = deck.visible = stepped.visible = profile.visible = array.visible = surface.visible = path;
        split.visible = endA.visible = reverseB.visible = thickness.visible = path && state.path.surface() != null;
        follow.visible = spacing.visible = path && state.pathStyle() == PathStyle.ARRAY;
        piers.visible = road;
        radius.visible = radiusSlider.visible = tube;
        Type shapeType = state.shape.type();
        fill.button.visible = !path && !shapeType.wall() && !shapeType.staircase() || tube;
        fill.button.help = !path && shapeType.arched() ? "Solid fills above the arches. Hollow follows the curve."
            : !path && shapeType.roof() ? "Hollow leaves the space beneath the roof open. Solid fills it."
                : "Fill · Hollow uses a one-block outline or shell";
        deckWidth.visible = edge.visible = matchEdge.visible = curbs.visible = road;
        slack.visible = inverted.visible = sag;
        previousPin.visible = nextPin.visible = deletePin.visible = focused;
        incoming.visible = focused && state.path.smooth() && hasSpan(state.focusedPin);
        outgoing.visible = focused && state.path.smooth() && hasSpan(state.focusedPin + 1);
        pinRadius.visible = resetRadius.visible = focused && tube;
        resetMaterial.visible = pinMaterial.visible = focused && !state.copyPath();
        type.button.visible = anchor.button.visible = repeat.visible = !path;
        if (path) {
            direction.button.visible = direction.menu.visible = false;
            gap.visible = leaveOpening.visible = bay.visible = false;
        }
        separate.visible = !path && !shapeType.architectural();
        bays.visible = !path && shapeType == Type.ARCADE;
        openings.visible = !path && shapeType.wall();
        dimensionsY = top + step;
        if (path) {
            type.menu.visible = anchor.menu.visible = false;
            sync(radius, state.path.radius());
            invalidSize = tube && input.focused(radius) && !validRadius(radius.value());
            curve.layout(new Rect(controlX, top, controlWidth, ROW), viewport, null);
            int next = top + step;
            if (sag) {
                slack.bounds = new Rect(controlX, next, controlWidth, ROW);
                inverted.bounds = new Rect(controlX, next + step, controlWidth, ROW);
                next += 2 * step;
            }
            clipSelection.bounds = new Rect(x, next, width, ROW);
            dimensionsY = next + step;
            next = dimensionsY + (compactPath() ? 0 : SECTION);
            int third = (width - 8) / 3;
            round.bounds = new Rect(x, next, third, ROW);
            deck.bounds = new Rect(x + third + 4, next, width - 2 * third - 8, ROW);
            stepped.bounds = new Rect(x + width - third, next, third, ROW);
            next += step;
            profile.bounds = new Rect(x, next, third, ROW);
            array.bounds = new Rect(x + third + 4, next, width - 2 * third - 8, ROW);
            surface.bounds = new Rect(x + width - third, next, third, ROW);
            next += step;
            if (!tube) fill.menu.visible = false;
            if (road) {
                deckWidth.bounds = new Rect(controlX, next, controlWidth - 68, ROW);
                int edgeX = x + 92;
                int resetWidth = Math.min(64, Math.max(52, width - 176));
                matchEdge.bounds = new Rect(x + width - resetWidth, next + step, resetWidth, ROW);
                edge.bounds = new Rect(edgeX, next + step, matchEdge.bounds.x - edgeX - 4, ROW);
                curbs.bounds = new Rect(x, next + 2 * step, width, ROW);
                piers.bounds = new Rect(controlX, next + 3 * step, controlWidth, ROW);
                next += 4 * step;
            } else if (split.visible) {
                split.bounds = new Rect(controlX, next, controlWidth, ROW);
                int middle = (width - 4) / 2;
                endA.bounds = new Rect(x, next + step, middle, ROW);
                reverseB.bounds = new Rect(x + middle + 4, next + step, width - middle - 4, ROW);
                thickness.bounds = new Rect(controlX, next + 2 * step, controlWidth, ROW);
                next += 3 * step;
            } else if (spacing.visible) {
                spacing.bounds = new Rect(controlX, next, controlWidth, ROW);
                follow.bounds = new Rect(x, next + step, width, ROW);
                next += 2 * step;
            } else if (tube) {
                int entryWidth = 78;
                radiusSlider.bounds = new Rect(controlX, next, controlWidth - entryWidth - 3, ROW);
                radius.bounds = new Rect(controlX + controlWidth - entryWidth, next, entryWidth, ROW);
                fill.layout(new Rect(controlX, next + step, controlWidth, ROW), viewport, Fill.SIDE_WALLS);
                next += 2 * step;
            }
            pinY = next;
            if (focused) {
                int rowY = pinY + SECTION;
                int navWidth = (width - 100) / 2;
                previousPin.bounds = new Rect(x, rowY, navWidth, ROW);
                nextPin.bounds = new Rect(x + navWidth + 4, rowY, navWidth, ROW);
                deletePin.bounds = new Rect(x + width - 92, rowY, 92, ROW);
                if (incoming.visible || outgoing.visible) {
                    rowY += step;
                    if (incoming.visible && outgoing.visible) {
                        int halfRow = width / 2;
                        incoming.bounds = new Rect(x + 24, rowY, halfRow - 30, ROW);
                        outgoing.bounds = new Rect(x + halfRow + 30, rowY, width - halfRow - 30, ROW);
                    } else {
                        incoming.bounds = outgoing.bounds = new Rect(controlX, rowY, controlWidth, ROW);
                    }
                }
                pinMaterial.bounds = new Rect(controlX, rowY + step, controlWidth - 64, ROW);
                resetMaterial.bounds = new Rect(controlX + controlWidth - 60, rowY + step, 60, ROW);
                pinRadius.bounds = new Rect(controlX, rowY + 2 * step, controlWidth - 64, ROW);
                resetRadius.bounds = new Rect(controlX + controlWidth - 60, rowY + 2 * step, 60, ROW);
            }
            for (int axis = 0; axis < sizes.length; axis++) sizes[axis].visible = sliders[axis].visible = false;
            bounds = new Rect(x, pathMode.bounds.y, width, contentHeight());
            return;
        }
        type.button.icon = icon(state.shape.type());
        type.layout(new Rect(controlX, top, controlWidth, ROW), viewport, null);
        // Keep wall trim in view on short screens, even when the group expands.
        boolean earlyTrim = trim.visible && shapeType.wall() && compactShape();
        int trimTop = dimensionsY;
        if (earlyTrim) dimensionsY += step;
        separate.bounds = bays.bounds = openings.bounds = new Rect(
            controlX,
            dimensionsY + (compactShape() ? 0 : SECTION),
            controlWidth,
            ROW);

        invalidSize = false;
        int next = separate.bounds.y + (separate.visible || bays.visible || openings.visible ? step : 0);
        for (int axis = 0; axis < sizes.length; axis++) {
            boolean shownAxis = axis == 0 || (axis == 1 ? !state.shape.type()
                .isFlat() : state.separateShapeXZ);
            sizes[axis].visible = sliders[axis].visible = shownAxis;
            if (shownAxis) {
                sync(sizes[axis], size(axis));
                sizes[axis].help = sizeHint(axis) + " · Arithmetic supported";
                invalidSize |= input.focused(sizes[axis]) && !valid(axis, sizes[axis].value());
                layoutSize(axis, controlX, next, controlWidth, ROW);
                next += step;
            }
        }
        placementY = layoutRepeat(x, next, width, step, viewport, false);
        int placementRow = placementY + SECTION;
        if (trim.visible) {
            int trimY = earlyTrim ? trimTop : placementRow;
            resetTrim.bounds = new Rect(x + width - 51, trimY, 51, ROW);
            trim.bounds = new Rect(controlX, trimY, controlWidth - 55, ROW);
            if (!earlyTrim) placementRow += step;
        }
        if (fill.button.visible) {
            fill.layout(new Rect(controlX, placementRow, controlWidth, ROW), viewport, hiddenFill());
            placementRow += step;
        } else fill.menu.visible = false;
        anchor.layout(new Rect(controlX, placementRow, controlWidth, ROW), viewport, null);
        clipSelection.bounds = new Rect(x, anchor.button.bounds.y + step, width, ROW);
        bounds = new Rect(x, pathMode.bounds.y, width, contentHeight());
    }

    void layoutSection(int x, int top, int width, Rect viewport) {
        for (Widget child : childrenView()) child.visible = false;
        type.menu.visible = fill.menu.visible = anchor.menu.visible = curve.menu.visible = false;
        invalidSize = false;
        repeat.visible = true;
        int bottom = layoutRepeat(x, top + SECTION + STEP, width, STEP, viewport, true);
        sectionMaterials.layout(x, bottom, width);
        bounds = new Rect(x, top, width, sectionHeight());
    }

    // Detached blocks stay in world space. A moved group may need an unrelated opening.
    private int alignedDetachedBay() {
        Cuboid detached = state.detachedBounds();
        if (detached == null) return 0;
        int number = state.bayAt(detached.min);
        if (number == 0) return 0;
        Cuboid first = state.editingSection() ? state.section()
            .bounds(state.shapePin, ShapeRepeat.SINGLE)
            : ShapeRepeat.SINGLE.bounds(state.shape, state.shapePin, state.shapeTurn);
        Cuboid current = state.shapeRepeat.bayBounds(first, number);
        return current.min.equals(detached.min) && current.max.equals(detached.max) ? number : 0;
    }

    private int layoutRepeat(int x, int next, int width, int step, Rect viewport, boolean section) {
        repeat.help = section ? "Total sections including the first and any open bay."
            : "Total shapes including the first and any open bay. Set to 1 for a single shape.";
        gap.help = section ? "Blocks to leave untouched between sections. Zero joins their edges."
            : "Blocks to leave untouched between shapes. Zero joins their edges.";
        leaveOpening.help = section ? "Skip one section. Turn off to fill that bay again."
            : "Skip one shape for a doorway or custom detail. Turn off to fill that bay again.";
        direction.button.visible = gap.visible = state.shapeRepeat.active();
        ShapeRepeat group = state.shapeRepeat;
        keepEnds.visible = section && state.editingSection()
            && gap.visible
            && group.opening() == 0
            && state.detachedBounds() == null
            && (group.fixedEnds() || endLimit() >= 2);
        lowEnd.visible = highEnd.visible = keepEnds.visible && group.fixedEnds();
        detachedBay = alignedDetachedBay();
        restoreBay.visible = detachedBay != 0 && group.opening() != detachedBay;
        leaveOpening.visible = gap.visible && !group.fixedEnds() && detachedBay == 0;
        bay.visible = leaveOpening.visible && group.opening() != 0;
        if (bay.visible) bay.rangeTo(state.shapeRepeat.count());
        if (!gap.visible) direction.menu.visible = false;
        repeat.bounds = new Rect(x + LABEL_WIDTH, next, width - LABEL_WIDTH, ROW);
        next += step;
        if (gap.visible) {
            gap.bounds = new Rect(x + width - 78, next, 78, ROW);
            direction.layout(new Rect(x, next, width - 120, ROW), viewport, null);
            next += step;
            int buttonWidth = bay.visible ? Math.min(125, width - 90) : width;
            if (keepEnds.visible) {
                buttonWidth = (width - 4) / 2;
                int left = lowEnd.visible ? 0 : buttonWidth + 4;
                keepEnds.bounds = new Rect(x + left, next, width - left, ROW);
            }
            restoreBay.bounds = leaveOpening.bounds = new Rect(x, next, buttonWidth, ROW);
            bay.bounds = new Rect(x + buttonWidth + 4, next, width - buttonWidth - 4, ROW);
            next += step;
            if (lowEnd.visible) {
                int maxLow = endLimit() - group.high(), maxHigh = endLimit() - group.low();
                lowEnd.rangeTo(Math.max(1, maxLow));
                highEnd.rangeTo(Math.max(1, maxHigh));
                lowEnd.enabled = () -> maxLow > 0;
                highEnd.enabled = () -> maxHigh > 0;
                lowEnd.bounds = new Rect(x + LABEL_WIDTH, next, width - LABEL_WIDTH, ROW);
                next += step;
                highEnd.bounds = new Rect(x + LABEL_WIDTH, next, width - LABEL_WIDTH, ROW);
                next += step;
            }
        }
        detach.visible = state.detachable();
        if (detach.visible) {
            detach.bounds = new Rect(x, next, width, ROW);
            next += step;
        }
        return next;
    }

    // A preset can change the dimensions or radius while the inspector stays open.
    private void sync(TextField field, int value) {
        if (input.focused(field)) return;
        String text = Integer.toString(value);
        if (!text.equals(field.value())) field.set(text);
    }

    private Fill hiddenFill() {
        return state.shape.type() == Type.BOX ? null : Fill.SIDE_WALLS;
    }

    private void layoutSize(int axis, int x, int y, int width, int height) {
        int entryWidth = 78;
        sliders[axis].bounds = new Rect(x, y, width - entryWidth - 3, height);
        sizes[axis].bounds = new Rect(x + width - entryWidth, y, entryWidth, height);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (state.detaching()) {
            section(paint, "Detach bay", bounds.x, bounds.y, bounds.width);
            label(paint, "Bay", bounds.x, detachNumber.bounds);
            paint.label(
                "Blocks stay in place.",
                new Rect(bounds.x, detachNumber.bounds.y + STEP, bounds.width, ROW),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            paint.label(
                "Group edits skip this space.",
                new Rect(bounds.x, detachNumber.bounds.y + 2 * STEP, bounds.width, ROW),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            return;
        }
        if (state.editingSection()) {
            boolean overflow = bounds.height > availableHeight;
            section(paint, "Custom section", bounds.x, bounds.y, bounds.width - (overflow ? 64 : 0));
            if (overflow) paint.label(
                "Scroll ↓",
                new Rect(bounds.right() - 64, bounds.y, 64, SECTION),
                Theme.ACCENT,
                Face.SMALL,
                Align.RIGHT);
            paint.label(
                state.sectionSummary(),
                new Rect(bounds.x, bounds.y + SECTION, bounds.width, ROW),
                Theme.MUTED,
                Face.BODY,
                Align.LEFT);
            drawRepeat(paint);
            return;
        }
        label(paint, "Mode", bounds.x, pathMode.bounds);
        if (state.pathMode) {
            label(paint, "Curve", bounds.x, curve.button.bounds);
            if (!compactPath()) section(paint, "Path defaults", bounds.x, dimensionsY, bounds.width);
            if (state.deck != null) {
                label(paint, "Width", bounds.x, deckWidth.bounds);
                label(paint, state.deck.width() + " blocks", matchEdge.bounds.x, deckWidth.bounds);
                paint.label(
                    "Edge & curbs",
                    new Rect(bounds.x, edge.bounds.y, edge.bounds.x - bounds.x - 4, ROW),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
                label(paint, "Piers", bounds.x, piers.bounds);
            } else if (split.visible) {
                label(paint, "A pins", bounds.x, split.bounds);
                label(paint, "Thickness", bounds.x, thickness.bounds);
            } else if (spacing.visible) {
                label(paint, "Spacing", bounds.x, spacing.bounds);
            } else if (radius.visible) {
                label(paint, "Radius", bounds.x, radius.bounds);
                label(paint, "Fill", bounds.x, fill.button.bounds);
            }
            if (slack.visible) label(paint, "Slack", bounds.x, slack.bounds);
            EditorState.PathPin pin = pin();
            if (pin == null) return;
            section(paint, pinLabel() + " of " + profileSize(), bounds.x, pinY, bounds.width);
            if (incoming.visible) label(paint, "In", bounds.x, incoming.bounds);
            if (outgoing.visible)
                label(paint, "Out", bounds.x + (incoming.visible ? bounds.width / 2 : 0), outgoing.bounds);
            if (pinMaterial.visible) label(paint, "Override", bounds.x, pinMaterial.bounds);
            if (pinRadius.visible) label(paint, "Radius", bounds.x, pinRadius.bounds);
            return;
        }
        label(paint, "Type", bounds.x, type.button.bounds);
        if (!compactShape()) section(paint, "Dimensions", bounds.x, dimensionsY, bounds.width);
        String horizontalSize = switch (state.shape.type()) {
            case CYLINDER, ELLIPSOID, ELLIPSE -> "Diameter";
            default -> "X and Z";
        };
        boolean architectural = state.shape.type()
            .architectural();
        if (bays.visible) label(paint, "Bays", bounds.x, bays.bounds);
        if (openings.visible) label(paint, "Openings", bounds.x, openings.bounds);
        label(paint, architectural ? "Width" : state.separateShapeXZ ? "X" : horizontalSize, bounds.x, sizes[0].bounds);
        if (sizes[1].visible) label(paint, "Height", bounds.x, sizes[1].bounds);
        if (sizes[2].visible) label(paint, architectural ? "Depth" : "Z", bounds.x, sizes[2].bounds);
        drawRepeat(paint);
        String placement = trim.visible && trim.bounds.y > placementY ? "Trim & placement" : "Placement";
        section(paint, placement, bounds.x, placementY, bounds.width);
        if (trim.visible) paint.label(
            trimLabel(),
            new Rect(bounds.x, trim.bounds.y, LABEL_WIDTH, ROW),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (fill.button.visible) label(paint, "Fill", bounds.x, fill.button.bounds);
        label(paint, "Anchor", bounds.x, anchor.button.bounds);
    }

    private void drawRepeat(Paint paint) {
        label(paint, "Repeat", bounds.x, repeat.bounds);
        if (detachedBay != 0 && !restoreBay.visible) paint.label(
            "Bay " + detachedBay + " detached · Blocks stay in place",
            restoreBay.bounds,
            Theme.ACCENT,
            Face.SMALL,
            Align.LEFT);
        if (lowEnd.visible) {
            Direction axis = state.shapeRepeat.direction();
            label(paint, switch (axis) {
                case UP, DOWN -> "Bottom";
                case WEST, EAST -> "West";
                default -> "North";
            }, bounds.x, lowEnd.bounds);
            label(paint, switch (axis) {
                case UP, DOWN -> "Top";
                case WEST, EAST -> "East";
                default -> "South";
            }, bounds.x, highEnd.bounds);
        }
        if (gap.visible) paint
            .label("Gap", new Rect(gap.bounds.x - 42, gap.bounds.y, 42, ROW), Theme.MUTED, Face.BODY, Align.CENTER);
    }

    private String dimensions() {
        Shape shape = state.shape;
        return shape.width() + " × "
            + (shape.type()
                .isFlat() ? 1 : shape.height())
            + " × "
            + shape.depth();
    }

    String sectionStatus(NumberFormat numbers) {
        if (!state.repeatPreviewProblem.isEmpty()) return state.repeatPreviewProblem;
        int sections = state.shapeRepeat.occupied();
        return "Group · " + numbers.format(sections)
            + (sections == 1 ? " section · " : " sections · ")
            + numbers.format(state.affected)
            + (state.affected == 1 ? " block" : " blocks");
    }

    String actionStatus(boolean guided, NumberFormat numbers) {
        if (state.shapeConflict != null) return "Revision blocked · " + state.shapeConflict;
        if (state.detaching()) return state.detachProblem()
            .isEmpty() ? "Bay " + state.detachBay() + " of " + state.shapeRepeat.count() + " · Keep blocks"
                : state.detachProblem();
        if (state.editingSection()) return sectionStatus(numbers);
        if (state.groupingShape() && !state.repeatPreviewProblem.isEmpty()) return state.repeatPreviewProblem;
        if (invalidSize && !state.pathMode
            && state.shape.type()
                .architectural()) {
            for (int axis = 0; axis < sizes.length; axis++) if (input.focused(sizes[axis])) return sizeHint(axis);
        }
        if (invalidSize) return state.pathMode ? "Enter a radius of 0–" + BlockPath.MAX_RADIUS + " blocks"
            : "Enter 1–" + Shape.MAX_SIZE + " blocks per axis";
        if (state.pathMode && state.pathStyle() == PathStyle.STAIRS && !state.stepping()) return state.stepProblem();
        if (!state.pathProblem()
            .isEmpty()) return state.pathProblem();
        if (state.pathLimited && state.pathMode)
            return state.pathPoints.size() == BlockPath.MAX_POINTS ? "Pin limit reached · Delete a pin to add one"
                : "Path too long · Move pins closer together";
        if (!state.shapeReady()) {
            if (state.pathMode) return state.pathPoints.isEmpty() ? "Right-click to add the first pin"
                : "Right-click to add a second pin";
            return guided ? dimensions() + " blocks" : "Right-click to pin the shape";
        }
        if (state.mirroredShapeTooLarge && split.visible) return "Reduce surface span, thickness or symmetry";
        if (state.mirroredShapeTooLarge && state.copyPath()) return "Reduce copies or clipboard size";
        if (state.mirroredShapeTooLarge) return "Reduce the size or turn off symmetry";
        if (!state.copyPath() && state.material == null)
            return state.pathMode ? "Choose a path block" : "Choose a shape block";
        int count = state.affected;
        if (state.needsPathPreview()) {
            var cells = state.maskedDeckCells();
            if (cells == null)
                return state.deck == null ? "Waiting for path chunks to load" : "Waiting for deck chunks to load";
            if (cells.isEmpty() && state.copyPath()) return "Check path direction, mask and clipping";
            if (cells.isEmpty() && split.visible) return "Check surface mask and clipping";
            if (cells.isEmpty()) return "No deck blocks · Check mask and clipping";
            count = cells.size();
        }
        if (state.groupingShape() && state.shapeRepeat.active()) {
            ShapeRepeat group = state.shapeRepeat;
            return numbers.format(group.occupied()) + (group.occupied() == 1 ? " shape · " : " shapes · ")
                + numbers.format(group.length(state.shape, state.shapeTurn))
                + " long · "
                + numbers.format(count)
                + " blocks";
        }
        String geometry = state.pathMode ? state.pathPoints.size() + (state.path.closed() ? " pins · Closed" : " pins")
            : dimensions();
        if (state.pathMode && state.path.surface() != null) {
            int a = state.path.surface()
                .split();
            int gap = state.surfaceGapPin();
            if (gap >= 0 && count > 0)
                return "Gap filled near " + state.pathPinLabel(gap) + " · " + numbers.format(count) + " blocks";
            geometry = "A " + a + " · B " + (state.pathPoints.size() - a);
        }
        if (count == 0 && state.pathMode
            && state.deck != null
            && state.pathPoints.stream()
                .allMatch(
                    pin -> pin.pos().x == state.pathPoints.get(0)
                        .pos().x && pin.pos().z
                            == state.pathPoints.get(0)
                                .pos().z))
            return "Move a pin sideways to span the road";
        if (count == 0 && state.clipsShape() && state.selection.count() > 0)
            return "Empty preview · Check selection clipping";
        return geometry + " · " + numbers.format(count) + (count == 1 ? " preview block" : " preview blocks");
    }

    private static void section(Paint paint, String title, int x, int y, int width) {
        paint.label(title, new Rect(x, y, width, SECTION), Theme.TEXT, Face.TITLE, Align.LEFT);
        int start = x + paint.measure(title, Face.TITLE) + 10;
        paint.fill(new Rect(start, y + SECTION / 2, x + width - start, 1), Theme.LINE);
    }

    private static void label(Paint paint, String value, int x, Rect control) {
        paint.label(value, new Rect(x, control.y, LABEL_WIDTH - 8, control.height), Theme.MUTED, Face.BODY, Align.LEFT);
    }

    private int size(int axis) {
        return size(state.shape, axis);
    }

    static int size(Shape shape, int axis) {
        return switch (axis) {
            case 0 -> shape.width();
            case 1 -> shape.height();
            default -> shape.depth();
        };
    }

    private void commitSize(int axis) {
        TextField field = sizes[axis];
        String value = field.value();
        if (valid(axis, value)) changeSize(axis, NumberText.value(value));
        else field.set(Integer.toString(size(axis)));
    }

    private void changeSize(int axis, int size) {
        size = Math.max(minimum(axis), size);
        resize(state, axis, size);
        sizes[axis].set(Integer.toString(size));
        if (axis == 0 && !state.separateShapeXZ) sizes[2].set(Integer.toString(size));
    }

    private void changeBays(int count) {
        resize(state, state.shape.withBays(count));
    }

    static void resize(EditorState state, int axis, int size) {
        Shape shape = state.shape;
        resize(
            state,
            new Shape(
                shape.type(),
                shape.fill(),
                shape.anchor(),
                axis == 0 ? size : shape.width(),
                axis == 1 ? size : shape.height(),
                axis == 2 || axis == 0 && !state.separateShapeXZ ? size : shape.depth(),
                shape.bays()));
    }

    private static void resize(EditorState state, Shape next) {
        Shape shape = state.shape;
        state.shape = next;
        if (state.shapePin != null && !state.pathMode && state.frame.custom())
            state.frame.resized(shape.bounds(state.shapePin), state.shape.bounds(state.shapePin), state.shapeTurn);
    }

    private int minimum(int axis) {
        return minimum(state.shape, axis);
    }

    static int minimum(Shape shape, int axis) {
        return shape.minimumSize(axis);
    }

    private String sizeHint(int axis) {
        return "Enter " + minimum(axis) + "–" + Shape.MAX_SIZE + " blocks";
    }

    private boolean valid(int axis, String value) {
        return NumberText.inRange(value, minimum(axis), Shape.MAX_SIZE);
    }

    private Fill fill() {
        if (state.pathMode) return state.path.hollow() ? Fill.HOLLOW : Fill.SOLID;
        return state.shape.fill();
    }

    private static boolean validRadius(String text) {
        return NumberText.inRange(text, 0, BlockPath.MAX_RADIUS);
    }

    private int editedRadius() {
        Integer value = NumberText.value(radius.value());
        return value != null && value >= 0 && value <= BlockPath.MAX_RADIUS ? value : state.path.radius();
    }

    private void changeRadius(int size) {
        state.path = state.path.withRadius(size);
        radius.set(Integer.toString(size));
    }

    private static String label(Enum<?> value) {
        return switch (value.name()) {
            case "EAST" -> "East +X";
            case "WEST" -> "West −X";
            case "SOUTH" -> "South +Z";
            case "NORTH" -> "North −Z";
            case "UP" -> "Up +Y";
            case "DOWN" -> "Down −Y";
            case "STRAIGHT" -> "Straight";
            case "SMOOTH" -> "Smooth";
            case "SAG" -> "Sag";
            case "BOX" -> "Box";
            case "ELLIPSOID" -> "Ellipsoid";
            case "CYLINDER" -> "Cylinder";
            case "PYRAMID" -> "Pyramid";
            case "ARCH" -> "Arch";
            case "ARCADE" -> "Arcade";
            case "WINDOW_WALL" -> "Window wall";
            case "DOOR_WALL" -> "Door wall";
            case "SPIRAL" -> "Spiral stairs";
            case "SWITCHBACK" -> "Switchback";
            case "GABLE" -> "Gable roof";
            case "HIP" -> "Hip roof";
            case "BARREL" -> "Barrel roof";
            case "SHED" -> "Shed roof";
            case "RECTANGLE" -> "Rectangle";
            case "ELLIPSE" -> "Ellipse";
            case "SOLID" -> "Solid";
            case "SIDE_WALLS" -> "Side walls";
            case "HOLLOW" -> "Hollow";
            case "BASE_CENTER" -> "Base center";
            case "CENTER" -> "Center";
            case "MIN_CORNER" -> "Min corner";
            default -> throw new IllegalArgumentException(value.name());
        };
    }

    private final class Choice<T extends Enum<T>> {

        private static final int HEADING_HEIGHT = 17;

        final Widget menu = new Widget() {

            @Override
            protected void draw(Paint paint, Input input) {
                Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            }
        };
        final Button button;
        final T[] values;

        Choice(T[] values, Supplier<T> selected, Consumer<T> choose, String help) {
            this(values, selected, choose, help, value -> null, value -> "");
        }

        Choice(T[] values, Supplier<T> selected, Consumer<T> choose, String help, Function<T, Icon> icon,
            Function<T, String> group) {
            this.values = values;
            button = add(new Button("", null, () -> input.openPopup(menu)));
            button.label = () -> label(selected.get());
            button.arrow = true;
            button.help = help;
            String previousGroup = "";
            for (T value : values) {
                String heading = group.apply(value);
                if (!heading.equals(previousGroup)) {
                    menu.add(new Widget() {

                        @Override
                        protected void draw(Paint paint, Input input) {
                            paint.label(
                                heading,
                                new Rect(bounds.x + 6, bounds.y, bounds.width - 12, bounds.height),
                                Theme.MUTED,
                                Face.SMALL,
                                Align.LEFT);
                        }
                    });
                    previousGroup = heading;
                }
                Button option = menu.add(new Button(label(value), icon.apply(value), () -> {
                    choose.accept(value);
                    input.closePopup();
                }));
                option.active = () -> selected.get() == value;
            }
        }

        void layout(Rect area, Rect viewport, T hidden) {
            button.bounds = area;
            menu.visible = true;
            int headings = menu.childrenView()
                .size() - values.length;
            int rows = values.length - (hidden == null ? 0 : 1);
            int fixed = 6 + HEADING_HEIGHT * headings;
            // The grouped shape list uses paired options on short screens. Each group has an even count.
            int columns = headings > 0 && fixed + rows * 20 > viewport.height - 16 ? 2 : 1;
            int width = columns == 1 ? area.width : Math.min(viewport.width - 16, 300);
            int left = Math.max(viewport.x + 8, Math.min(area.right() - width, viewport.right() - width - 8));
            rows /= columns;
            int step = Math.max(17, Math.min(27, (viewport.height - 16 - fixed) / rows));
            int height = fixed + step * rows;
            int bottom = viewport.bottom() - 8;
            int top = area.bottom() + 4;
            if (top + height > bottom) top = area.y - height - 4;
            top = Math.max(viewport.y + 8, Math.min(top, bottom - height));
            menu.bounds = new Rect(left, top, width, height);
            int y = top + 3;
            int option = 0;
            for (Widget row : menu.childrenView()) {
                if (!(row instanceof Button)) {
                    row.bounds = new Rect(left + 3, y, width - 6, HEADING_HEIGHT);
                    y += HEADING_HEIGHT;
                    continue;
                }
                row.visible = values[option++] != hidden;
                if (!row.visible) continue;
                int column = (option - 1) % columns;
                int cell = (width - 6) / columns;
                row.bounds = new Rect(left + 3 + column * cell, y, cell, Math.min(23, step - 1));
                if (column == columns - 1) y += step;
            }
        }
    }

    private static Icon icon(Type type) {
        return switch (type) {
            case BOX -> Icon.SHAPE;
            case ELLIPSOID -> Icon.ELLIPSOID;
            case CYLINDER -> Icon.CYLINDER;
            case PYRAMID -> Icon.PYRAMID;
            case ARCH -> Icon.ARCH;
            case ARCADE -> Icon.ARCADE;
            case WINDOW_WALL, DOOR_WALL -> Icon.WALLS;
            case SPIRAL, SWITCHBACK -> Icon.STACK;
            case GABLE -> Icon.GABLE;
            case HIP -> Icon.HIP;
            case BARREL -> Icon.BARREL;
            case SHED -> Icon.SHED;
            case RECTANGLE -> Icon.RECTANGLE;
            case ELLIPSE -> Icon.ELLIPSE;
        };
    }
}
