package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.RecolorSession.Area;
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

/** The area belongs to the draft while the ordinary selection tools edit its boundaries. */
final class RecolorArea extends Widget {

    static final int COMPACT_HEIGHT = 184;

    private final EditorState state;
    private final RecolorSession draft;
    private final MaterialPalette palette;
    private final NumberFormat numbers;
    private final List<Button> modes, tools;
    private final Button clear, cancel, done;
    private boolean compact;

    RecolorArea(EditorState state, MaterialPalette palette, NumberFormat numbers, Consumer<Tool> select,
        Supplier<String> cancelKey, Consumer<String> notice) {
        this.state = state;
        this.draft = state.recolor;
        this.palette = palette;
        this.numbers = numbers;
        modes = List.of(
            mode("Only inside", Area.ONLY_INSIDE, "Keep the original blocks outside."),
            mode("Protect inside", Area.PROTECT_INSIDE, "Keep the original blocks inside."),
            mode("Split group", Area.SPLIT, "Edit the two groups independently."));
        tools = List.of(
            tool("Box", Tool.BOX, select),
            tool("Lasso", Tool.POLYGON, select),
            tool("Wand", Tool.WAND, select),
            tool("Shape", Tool.SHAPE_SELECT, select));
        clear = button("Clear area", () -> {
            state.clearSelection();
            state.operation = EditorState.Operation.REPLACE;
        });
        clear.enabled = () -> pending() || state.selection.count() > 0;
        clear.help = "Start the area again without changing the building";
        cancel = button("Cancel", () -> select.accept(Tool.RECOLOR));
        cancel.keycap = () -> compact ? "" : cancelKey.get();
        cancel.help = "Go back to the full building and keep the draft as it was";
        done = button("Use area", () -> {
            int inside = draft.inside(state.selection);
            if (!draft.split(state.selection, draft.area())) return;
            select.accept(Tool.RECOLOR);
            notice.accept(
                draft.area() == Area.SPLIT ? "New group selected · " + numbers.format(inside)
                    : numbers.format(
                        draft.active()
                            .count())
                        + " editable · Rest in a protected group");
        });
        done.label = () -> draft.area() == Area.SPLIT ? "Create group" : "Use area";
        done.primary = true;
        done.enabled = this::valid;
        done.disabledHelp = this::guidance;
        done.help = "Update the draft only. Apply palette writes changes to the world.";
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.padding = 3;
        b.face = Face.SMALL;
        b.centerLabel = true;
        return b;
    }

    private Button tool(String text, Tool tool, Consumer<Tool> select) {
        Button button = button(text, () -> select.accept(tool));
        button.active = () -> state.tool == tool;
        button.help = tool.title;
        return button;
    }

    private Button mode(String text, Area mode, String detail) {
        Button button = add(new Button(text, null, () -> draft.area(mode)) {

            @Override
            protected void draw(Paint paint, Input input) {
                if (compact) {
                    super.draw(paint, input);
                    return;
                }
                boolean selected = active.getAsBoolean();
                Theme.surface(
                    paint,
                    bounds,
                    selected ? Theme.ACTIVE : input.hovered(this) ? Theme.HOVER : Theme.CONTROL,
                    selected ? Theme.ACCENT : Theme.LINE);
                int x = bounds.x + 10, y = bounds.y, w = bounds.width - 20;
                if (selected) Icon.CHECK.draw(paint, bounds.right() - 24, y + 6, 14, Theme.ACCENT);
                paint.label(
                    text,
                    new Rect(x, y + 2, w - 18, 19),
                    selected ? Theme.ACCENT : Theme.TEXT,
                    Face.TITLE,
                    Align.LEFT);
                paint.label(detail, new Rect(x, y + 21, w, 20), Theme.MUTED, Face.SMALL, Align.LEFT);
                if (input.focusVisible(this)) Theme.focus(paint, bounds);
            }
        });
        button.padding = 2;
        button.face = Face.SMALL;
        button.centerLabel = true;
        button.help = detail;
        button.active = () -> draft.area() == mode;
        return button;
    }

    private boolean pending() {
        return state.wand != null || state.first != null || state.solidCenter != null || !state.polygon.isEmpty();
    }

    private boolean valid() {
        if (!draft.limiting() || pending()) return false;
        int n = draft.inside(state.selection);
        return n > 0 && n < draft.active()
            .count();
    }

    private String guidance() {
        if (state.wand != null) return "Release to set area · Esc cancels pick";
        if (state.first != null) return "Right-click the opposite corner";
        if (pending()) return "Finish the shape to update the area";
        if (state.selection.count() == 0) return switch (state.tool) {
            case POLYGON -> "Mark the corners, then finish the lasso";
            case SHAPE_SELECT -> "Select a shape in the world";
            case WAND -> "Right-drag across matching blocks";
            default -> "Right-click two corners in the world";
        };
        if (draft.inside(state.selection) == 0) return "No match · Include part of this group";
        if (!valid()) return "All selected · Leave some outside";
        if (!compact) return "Use Add to include more regions";
        return switch (draft.area()) {
            case ONLY_INSIDE -> "Only the inside stays editable";
            case PROTECT_INSIDE -> "Only the outside stays editable";
            case SPLIT -> "Both groups stay editable";
        };
    }

    private static void row(List<Button> buttons, int x, int y, int width) {
        int i = 0;
        for (Button button : buttons) {
            int left = (width + 4) * i / buttons.size();
            int right = (width + 4) * ++i / buttons.size();
            button.bounds = new Rect(x + left, y, right - left - 4, 27);
        }
    }

    void layout(Rect rect) {
        visible = rect.width > 0;
        bounds = rect;
        if (!visible) return;
        compact = rect.height <= COMPACT_HEIGHT;
        int x = rect.x + 10, w = rect.width - 20, y = rect.y;
        for (Button b : tools) b.visible = !compact;
        if (!compact) row(tools, x, y + 118, w);
        if (compact) row(modes, x, y + 57, w);
        else {
            int at = y + 208;
            for (Button b : modes) {
                b.bounds = new Rect(x, at, w, 44);
                at += 49;
            }
        }
        clear.bounds = new Rect(x + w - 76, y + (compact ? 5 : 86), 76, 25);
        int bottom = y + (compact ? 148 : 412);
        cancel.bounds = new Rect(x, bottom, w * 2 / 5 - 2, 29);
        done.bounds = new Rect(x + w * 2 / 5 + 2, bottom, w - w * 2 / 5 - 2, 29);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (!draft.limiting()) return;
        var role = draft.active();
        int x = bounds.x + 10, y = bounds.y, w = bounds.width - 20;
        paint.fill(bounds, Theme.PANEL);
        paint.fill(new Rect(bounds.x, bounds.bottom() - 1, bounds.width, 1), Theme.LINE);
        Icon.RECOLOR.draw(paint, x, y + 10, 16, Theme.ACCENT);
        paint.label(
            "Recolor · Limit area",
            new Rect(x + 22, y + 5, w - (compact ? 100 : 22), 25),
            Theme.ACCENT,
            compact ? Face.TITLE : Face.TOOL_TITLE,
            Align.LEFT);
        if (compact) {
            paint.label(role.name, new Rect(x, y + 30, w, 23), Theme.TEXT, Face.BODY, Align.LEFT);
        } else {
            Theme.surface(paint, new Rect(x, y + 35, w, 46), Theme.ACTIVE, Theme.LINE);
            var source = palette.resolve(role.source());
            if (source != null) paint.image(source.icon, new Rect(x + 7, y + 40, 35, 35));
            paint.label(role.name, new Rect(x + 48, y + 36, w - 54, 22), Theme.TEXT, Face.BODY, Align.LEFT);
            int width = Math.min((w - 56) / 2, role.size() * 24);
            RecolorBlocks.strip(paint, palette, role, new Rect(x + 48, y + 59, width, 17));
            String detail = role.size() == 1 ? palette.blockName(role.output()) : role.size() + " materials";
            paint.label(
                detail,
                new Rect(x + 54 + width, y + 56, w - 60 - width, 21),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            paint.label("Select an area", new Rect(x, y + 86, w - 80, 25), Theme.TEXT, Face.TITLE, Align.LEFT);
            paint.label("Edit this group", new Rect(x, y + 179, w, 23), Theme.TEXT, Face.TITLE, Align.LEFT);
        }
        int inside = draft.inside(state.visibleSelection()), total = role.count();
        int at = y + (compact ? 89 : 364);
        paint.label(
            numbers.format(inside) + " inside",
            new Rect(x, at, w / 2, 21),
            Theme.ACCENT,
            Face.SMALL,
            Align.LEFT);
        paint.label(
            numbers.format(total - inside) + " outside",
            new Rect(x + w / 2, at, w / 2, 21),
            Theme.TEXT,
            Face.SMALL,
            Align.RIGHT);
        paint.fill(new Rect(x, at + 22, w, 4), Theme.LINE);
        paint.fill(new Rect(x, at + 22, w * inside / total, 4), Theme.ACCENT);
        boolean warn = !valid() && !pending() && state.selection.count() > 0;
        paint.label(
            guidance(),
            new Rect(x, y + (compact ? 119 : 148), w, 24),
            warn ? Theme.PREVIEW : Theme.TEXT,
            Face.SMALL,
            Align.LEFT);
    }
}
