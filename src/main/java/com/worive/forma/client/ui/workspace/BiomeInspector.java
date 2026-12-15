package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.BuildBackend.Biome;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.Expression.Coordinates;

/**
 * Biome & Regen: set the biome under the selection's footprint, where a formula covers it, or of one pinned column, or
 * regenerate the selection.
 */
final class BiomeInspector extends Widget {

    private static final int ROW = 22;
    private static final int ROWS = 6;

    private final EditorState state;
    private final BuildActions builds;
    private final NumberFormat numbers;
    private final Input input;
    private final Button setBiome;
    private final Button regenerate;
    private final TextField search;
    private final BiomeList list;
    private final Button[] targets = new Button[EditorState.BiomeTarget.values().length];
    private final Button[] coordinates = new Button[Coordinates.values().length];
    private final TextField expression;
    private final Button apply;

    BiomeInspector(EditorState state, BuildActions builds, NumberFormat numbers, Input input,
        TextEdit.Clipboard clipboard, Widget actions, Supplier<String> placementStatus) {
        this.state = state;
        this.builds = builds;
        this.numbers = numbers;
        this.input = input;
        setBiome = add(new Button("Biome", null, () -> state.regenerate = false));
        setBiome.active = () -> !state.regenerate;
        setBiome.centerLabel = true;
        setBiome.help = "Change biome data without replacing blocks";
        regenerate = add(new Button("Regenerate", null, () -> state.regenerate = true));
        setBiome.selectedColor = regenerate.selectedColor = ToolStyle.color(Tool.BIOME);
        regenerate.active = () -> state.regenerate;
        regenerate.centerLabel = true;
        regenerate.help = "Replace the selection with terrain from the world generator";
        for (EditorState.BiomeTarget target : EditorState.BiomeTarget.values()) {
            Button button = add(new Button(target.title, null, () -> state.biomeTarget = target));
            button.active = () -> state.biomeTarget == target;
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.BIOME);
            button.help = switch (target) {
                case SELECTION -> "Every column under the selection";
                case FORMULA -> "Columns under the selection where the expression of x and z is above zero";
                case COLUMN -> "Only the column you right-click";
            };
            targets[target.ordinal()] = button;
        }
        for (Coordinates mode : Coordinates.values()) {
            Button button = add(new Button(mode.label, null, () -> state.coordinates = mode));
            button.active = () -> state.coordinates == mode;
            button.centerLabel = true;
            button.selectedColor = ToolStyle.color(Tool.BIOME);
            button.face = Face.SMALL;
            button.help = switch (mode) {
                case NORMALIZED -> "Scale each axis from −1 to 1 across the selection";
                case WORLD -> "Use world block coordinates";
                case CENTER -> "Measure blocks from the selection center";
            };
            coordinates[mode.ordinal()] = button;
        }
        expression = add(
            new TextField(
                new TextEdit(state.biomeExpression, Expression.MAX_LENGTH, value -> true, clipboard),
                "x^2 + z^2 < 1",
                null,
                value -> state.biomeExpression = value,
                () -> {},
                value -> error().isEmpty()));
        expression.enter = () -> input.focus(null);
        expression.help = "Each column is tested at the selection’s middle height";
        list = new BiomeList();
        search = add(
            new TextField(
                new TextEdit("", 64, value -> true, clipboard),
                "Search name or ID",
                Icon.SEARCH,
                value -> list.first = 0,
                () -> {},
                value -> true));
        search.enter = () -> {
            List<Biome> matches = list.matches();
            if (!matches.isEmpty()) state.biome = matches.get(0)
                .id();
            input.focus(null);
        };
        add(list);
        apply = actions.add(new Button("Apply", Icon.BIOME, builds::biome));
        apply.primary = true;
        apply.centerLabel = true;
        apply.label = () -> state.regenerate ? "Regenerate terrain" : "Set biome";
        apply.disabledHelp = () -> ToolInspector.disabledReason(builds, placementStatus, builds::biomeProblem);
        apply.enabled = () -> builds.canBiome() && placementStatus.get()
            .isEmpty();
    }

    int contentHeight() {
        return state.regenerate ? 82 : 96 + ROWS * ROW + (formula() ? 90 : 0);
    }

    private boolean formula() {
        return state.biomeTarget == EditorState.BiomeTarget.FORMULA;
    }

    private String error() {
        try {
            Expression.compile(state.biomeExpression);
            return "";
        } catch (Expression.SyntaxError error) {
            return error.getMessage();
        }
    }

    boolean editingText() {
        return input.focused(search) || input.focused(expression);
    }

    boolean apply() {
        return apply.press();
    }

    void layout(int x, int y, int width, boolean shown, boolean active, Rect action) {
        visible = shown;
        bounds = new Rect(x, y, width, contentHeight());
        int half = (width - 3) / 2;
        setBiome.bounds = new Rect(x, y, half, 25);
        regenerate.bounds = new Rect(x + half + 3, y, width - half - 3, 25);
        search.visible = list.visible = !state.regenerate;
        row(targets, x, y + 30, width, !state.regenerate);
        search.bounds = new Rect(x, y + 62, width, 26);
        list.bounds = new Rect(x, y + 94, width, ROWS * ROW);
        int formulaTop = list.bounds.bottom() + 6;
        row(coordinates, x, formulaTop, width, !state.regenerate && formula());
        expression.visible = !state.regenerate && formula();
        expression.bounds = new Rect(x, formulaTop + 32, width, 26);
        if (list.visible) list.scrollTo(list.first);
        apply.bounds = action;
        apply.visible = active;
    }

    private static void row(Button[] buttons, int x, int y, int width, boolean visible) {
        Theme.row(buttons, new Rect(x, y, width, Theme.CONTROL_HEIGHT), y, 0, visible);
    }

    String status() {
        String problem = builds.biomeProblem();
        if (!problem.isEmpty()) return problem;
        if (state.regenerate) {
            long blocks = state.selection.count();
            return numbers.format(blocks) + (blocks == 1 ? " selected block" : " selected blocks");
        }
        String name = builds.biomeName();
        if (state.biomeTarget == EditorState.BiomeTarget.COLUMN) {
            return "X " + state.editPin.x + " · Z " + state.editPin.z + " · " + name;
        }
        long columns = builds.selectionColumns();
        String scope = numbers.format(columns) + (columns == 1 ? " column" : " columns");
        return (formula() ? "Formula over " + scope : scope) + " · " + name;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (state.regenerate) {
            note(paint, "Base terrain only · Liquids start still", bounds.y + 32);
            note(paint, "Undo restores replaced block entities", bounds.y + 55);
        } else if (formula()) {
            note(paint, "Only where the result is above zero", expression.bounds.bottom() + 3);
        }
    }

    private void note(Paint paint, String text, int y) {
        paint.label(text, new Rect(bounds.x, y, bounds.width, 22), Theme.MUTED, Face.SMALL, Align.LEFT);
    }

    /** Registered biomes filtered by the search field. Click or use the arrow keys to choose one. */
    private final class BiomeList extends Widget {

        int first;

        List<Biome> matches() {
            String query = search.value()
                .trim()
                .toLowerCase(Locale.ROOT);
            List<Biome> matches = new ArrayList<>();
            for (Biome biome : builds.biomes()) {
                if (biome.name()
                    .toLowerCase(Locale.ROOT)
                    .contains(query)
                    || Integer.toString(biome.id())
                        .equals(query))
                    matches.add(biome);
            }
            return matches;
        }

        void scrollTo(int row) {
            first = Math.max(0, Math.min(matches().size() - ROWS, row));
        }

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            List<Biome> matches = matches();
            if (matches.isEmpty()) {
                paint.label(
                    builds.biomes()
                        .isEmpty() ? "No biomes in this world" : "No matching biomes",
                    new Rect(bounds.x + 8, bounds.y + 4, bounds.width - 16, ROW),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
            }
            int end = Math.min(matches.size(), first + ROWS);
            for (int i = first; i < end; i++) {
                Biome biome = matches.get(i);
                Rect row = new Rect(bounds.x + 1, bounds.y + (i - first) * ROW, bounds.width - 2, ROW);
                boolean chosen = biome.id() == state.biome;
                if (chosen) paint.fill(row, Theme.ACTIVE);
                paint.label(
                    biome.name(),
                    new Rect(row.x + 8, row.y, row.width - 70, ROW),
                    chosen ? Theme.ACCENT : Theme.TEXT,
                    Face.BODY,
                    Align.LEFT);
                paint.label(
                    "ID " + biome.id(),
                    new Rect(row.right() - 60, row.y, 52, ROW),
                    Theme.MUTED,
                    Face.MONO,
                    Align.RIGHT);
            }
            if (input.focused(this)) Theme.focus(paint, bounds);
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            input.focus(this);
            int row = first + (y - bounds.y) / ROW;
            List<Biome> matches = matches();
            if (row < matches.size()) state.biome = matches.get(row)
                .id();
            return true;
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            scrollTo(first - steps);
            return true;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (key != UiKey.UP && key != UiKey.DOWN) return false;
            List<Biome> matches = matches();
            if (matches.isEmpty()) return true;
            int current = 0;
            for (int i = 0; i < matches.size(); i++) {
                if (matches.get(i)
                    .id() == state.biome) current = i;
            }
            int next = Math.max(0, Math.min(matches.size() - 1, current + (key == UiKey.UP ? -1 : 1)));
            state.biome = matches.get(next)
                .id();
            if (next < first) scrollTo(next);
            else if (next >= first + ROWS) scrollTo(next - ROWS + 1);
            return true;
        }
    }
}
