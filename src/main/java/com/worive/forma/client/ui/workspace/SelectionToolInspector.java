package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.List;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.SelectionShapes;
import com.worive.forma.common.core.SelectionShapes.Match;

/** Polygon pins and the magic wand’s connected-block settings. */
final class SelectionToolInspector extends Widget {

    static final int MODE_HEIGHT = 32;

    private final EditorState state;
    private final BuildActions builds;
    private final NumberFormat numbers;
    private final NumberSlider range;
    private final NumberSlider gap;
    private final Button[] match = new Button[Match.values().length];
    private final Button[] directions = new Button[4];
    private final NumberSlider limit;
    private final Button polygonMode;
    private final Button undoPoint;
    private final Button clearPoints;
    final Button commit;

    SelectionToolInspector(EditorState state, BuildActions builds, NumberFormat numbers, Widget actions,
        Supplier<String> placementStatus, Supplier<String> applyKey) {
        this.state = state;
        this.builds = builds;
        this.numbers = numbers;
        range = add(
            new NumberSlider(SelectionShapes.MAX_RANGE, () -> state.wandRange, value -> state.wandRange = value));
        gap = add(
            new NumberSlider(
                0,
                SelectionShapes.MAX_GAP,
                () -> state.wand == null ? state.wandGap : state.wand.gap(),
                value -> state.wandGap = value,
                false));
        range.help = "Blocks from the clicked block on each axis · up to " + SelectionShapes.MAX_RANGE
            + "\nDrag over blocks to sample more matches";
        gap.help = "Air blocks a connection may jump · 0 joins touching blocks only · up to " + SelectionShapes.MAX_GAP
            + "\nScroll while holding right-click to adjust for one pick";
        String[] matchLabels = { "Exact", "Any meta", "Solid", "Non-air" };
        String[] matchHelp = { "Only blocks with the same block and metadata as the clicked block",
            "Blocks of the same type with any metadata", "Any solid block", "Any block but air" };
        for (Match choice : Match.values()) {
            Button button = add(new Button(matchLabels[choice.ordinal()], null, () -> state.wandMatch = choice));
            button.centerLabel = true;
            button.active = () -> state.wandMatch == choice;
            button.selectedColor = ToolStyle.color(Tool.WAND);
            button.help = matchHelp[choice.ordinal()];
            match[choice.ordinal()] = button;
        }
        directions[0] = add(new Button("Up", null, () -> state.wandUp = !state.wandUp));
        directions[0].active = () -> state.wandUp;
        directions[0].help = "Spread upward";
        directions[1] = add(new Button("Down", null, () -> state.wandDown = !state.wandDown));
        directions[1].active = () -> state.wandDown;
        directions[1].help = "Spread downward";
        directions[2] = add(new Button("Horizontal", null, () -> state.wandHorizontal = !state.wandHorizontal));
        directions[2].active = () -> state.wandHorizontal;
        directions[2].help = "Spread horizontally: north, south, east, and west";
        directions[3] = add(new Button("Diagonal", null, () -> state.wandDiagonal = !state.wandDiagonal));
        directions[3].active = () -> state.wandDiagonal;
        directions[3].help = "Also spread across edges and corners in the allowed directions";
        for (Button button : directions) {
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.WAND);
        }
        limit = add(
            new NumberSlider(SelectionShapes.MAX_CONNECTED, () -> state.wandLimit, value -> state.wandLimit = value));
        limit.help = "Stop each search after this many matches";
        polygonMode = add(new Button("", null, () -> {
            var modes = SelectionShapes.PolygonMode.values();
            state.polygonMode = modes[(state.polygonMode.ordinal() + 1) % modes.length];
        }));
        polygonMode.label = () -> switch (state.polygonMode) {
            case THIN -> "Thin surface";
            case CONNECTED -> "Connected surface";
            case COLUMNS -> "Solid columns";
        };
        polygonMode.help = "Click to switch depth\nThin follows the points one block thick"
            + "\nConnected bridges steps between neighboring blocks"
            + "\nColumns fill the footprint from lowest to highest point";
        undoPoint = add(new Button("Undo point", null, () -> state.removeDrawingPoints(false)));
        undoPoint.centerLabel = true;
        undoPoint.enabled = () -> !state.polygon.isEmpty();
        undoPoint.disabledHelp = () -> "Pick a polygon point first";
        clearPoints = add(new Button("Clear points", null, () -> state.removeDrawingPoints(true)));
        clearPoints.centerLabel = true;
        clearPoints.enabled = undoPoint.enabled;
        clearPoints.disabledHelp = undoPoint.disabledHelp;
        clearPoints.help = "Discard the outline and keep the selection";
        commit = actions
            .add(new Button("Select polygon", Icon.POLYGON, () -> state.commitPolygon(builds.worldHeight())));
        configureCommit(commit, state, "polygon", placementStatus, this::polygonProblem, applyKey);
    }

    static void configureCommit(Button commit, EditorState state, String shape, Supplier<String> placementStatus,
        Supplier<String> problem, Supplier<String> applyKey) {
        commit.primary = true;
        commit.centerLabel = true;
        commit.label = () -> switch (state.operation) {
            case REPLACE -> "Select " + shape;
            case ADD -> "Add " + shape;
            case SUBTRACT -> "Subtract " + shape;
            case INTERSECT -> "Keep overlap";
        };
        commit.disabledHelp = () -> !placementStatus.get()
            .isEmpty() ? placementStatus.get() : state.needsSelection() ? missingSelection(state) : problem.get();
        commit.enabled = () -> commit.disabledHelp.get()
            .isEmpty();
        commit.keycap = () -> commit.bounds.width >= 180 && commit.enabled.getAsBoolean() ? applyKey.get() : "";
    }

    static String missingSelection(EditorState state) {
        return state.operation == EditorState.Operation.INTERSECT ? "Nothing to intersect · choose Replace"
            : "Nothing to subtract from · choose Replace";
    }

    static String blocks(NumberFormat numbers, long count) {
        return count == 1 ? "1 block" : numbers.format(count) + " blocks";
    }

    static String preview(NumberFormat numbers, List<Cuboid> boxes) {
        long total = 0;
        for (Cuboid box : boxes) total += box.volume();
        return "Preview · " + blocks(numbers, total);
    }

    static String points(int count, int limit) {
        return count + (count == 1 ? " point" : " points") + (count == limit ? " · limit reached" : "");
    }

    int contentHeight() {
        return state.tool == Tool.WAND ? 262 : 126;
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect action) {
        visible = shown;
        bounds = new Rect(x, y + MODE_HEIGHT, width, contentHeight() - MODE_HEIGHT);
        boolean polygon = state.tool == Tool.POLYGON;
        polygonMode.visible = undoPoint.visible = clearPoints.visible = polygon;
        polygonMode.bounds = new Rect(x, y + 60, width, 26);
        range.visible = gap.visible = limit.visible = !polygon;
        for (Button button : match) button.visible = !polygon;
        for (Button button : directions) button.visible = !polygon;
        undoPoint.bounds = new Rect(x, y + 90, (width - 4) / 2, 26);
        clearPoints.bounds = new Rect(
            undoPoint.bounds.right() + 4,
            y + 90,
            x + width - undoPoint.bounds.right() - 4,
            26);
        range.bounds = new Rect(x + 60, y + 36, width - 60, 24);
        grid(match, x, y + 70, width);
        grid(directions, x, y + 136, width);
        gap.bounds = new Rect(x + 60, y + 202, width - 60, 24);
        limit.bounds = new Rect(x + 60, y + 234, width - 60, 24);
        commit.visible = active && polygon;
        commit.bounds = action;
        commit.icon = action.width >= 160 ? Icon.POLYGON : null;
    }

    /** Two buttons a row, right of the row labels. */
    private static void grid(Button[] buttons, int x, int y, int width) {
        int half = (width - 60 - 4) / 2;
        for (int i = 0; i < buttons.length; i++) buttons[i].bounds = new Rect(
            x + 60 + i % 2 * (half + 4),
            y + i / 2 * 28,
            i % 2 == 0 ? half : width - 64 - half,
            24);
    }

    String status(boolean guided) {
        if (state.wand != null) return "Release to select · Esc to cancel";
        if (state.needsSelection()) return missingSelection(state);
        if (state.tool == Tool.WAND) {
            int matches = state.wandMatches();
            if (state.wandLimited()) return "Last search · limit of " + blocks(numbers, matches) + " reached";
            if (!state.wandUp && !state.wandDown && !state.wandHorizontal) return "Enable a direction to spread";
            if (matches == 0) return "No match · try Non-air";
            if (matches > 0)
                return matches == state.selection.count() ? "" : "Last search · " + blocks(numbers, matches);
            return guided ? "" : "Right-drag to sample blocks";
        }
        String problem = polygonProblem();
        if (!problem.isEmpty()) return guided && state.polygon.isEmpty() ? "" : problem;
        return preview(numbers, state.polygonBoxes(builds.worldHeight()));
    }

    private String polygonProblem() {
        int points = state.polygon.size();
        if (points == 0) return "Right-click the first point";
        if (points < 3) return points == 1 ? "Add at least 2 more points" : "Add at least 1 more point";
        state.polygonBoxes(builds.worldHeight());
        if (state.polygonTooLarge) return "Too large · trace a smaller loop";
        if (state.polygonInvalid && state.polygonMode == SelectionShapes.PolygonMode.COLUMNS)
            return "Trace a footprint from above or choose a surface";
        if (state.polygonInvalid) return "Undo a point · avoid a line or crossed loop";
        return "";
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (state.tool == Tool.WAND) {
            drawFieldLabel(paint, "Range", range);
            paint.label("Match", new Rect(bounds.x, match[0].bounds.y, 57, 24), Theme.MUTED, Face.SMALL, Align.LEFT);
            paint.label(
                "Spread",
                new Rect(bounds.x, directions[0].bounds.y, 57, 24),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            drawFieldLabel(paint, "Gap", gap);
            drawFieldLabel(paint, "Limit", limit);
            return;
        }
        String summary = points(state.polygon.size(), SelectionShapes.MAX_POLYGON_POINTS);
        if (state.polygon.isEmpty()) summary = "3 points minimum";
        else if (state.polygon.size() < SelectionShapes.MAX_POLYGON_POINTS && commit.enabled.getAsBoolean())
            summary += " · Pick point 1 to close";
        paint.label(summary, new Rect(bounds.x, bounds.y, bounds.width, 25), Theme.MUTED, Face.MONO, Align.LEFT);
    }

    private void drawFieldLabel(Paint paint, String label, NumberSlider field) {
        paint.label(label, new Rect(bounds.x, field.bounds.y, 57, 24), Theme.MUTED, Face.SMALL, Align.LEFT);
    }
}
