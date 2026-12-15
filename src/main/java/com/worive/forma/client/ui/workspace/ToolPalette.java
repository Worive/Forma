package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.Tool.Family;
import com.worive.forma.client.editor.ToolPreferences;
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
import com.worive.forma.client.ui.widget.ScrollBar;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

final class ToolPalette extends Widget {

    private static final int LABELED_RAIL_WIDTH = 1040;
    private static final int RAIL_WIDTH = 212;
    static final int ICON_WIDTH = 44;
    private static final int ROW_HEIGHT = 27;
    private static final int ROW_STEP = ROW_HEIGHT + 2;
    private static final int HEADING_HEIGHT = 23;
    private static final int HEADER_HEIGHT = 28;
    private static final int SEARCH_HEIGHT = 26;
    private static final int FOOTER_HEIGHT = 29;
    private static final int GUTTER = 5;

    private final EditorState state;
    private final ToolCatalog catalog;
    private final ToolPreferences preferences;
    private final Button all;
    final Button collapse;
    private final Input input;
    private final TextField search;
    private final ToolSearch lookup = new ToolSearch();
    private final List<ToolRow> matches = new ArrayList<>();
    private final Map<Tool, ToolRow> rows = new EnumMap<>(Tool.class);
    private final Map<Family, Heading> headings = new EnumMap<>(Family.class);
    private final Heading favorites = new Heading("Favorites", Theme.PREVIEW);
    private final Heading empty = new Heading("No matching tools", Theme.MUTED);
    private final ToolList list;
    private Tool reveal;
    private Tool lastTool;
    private final ScrollBar scrollBar;
    private boolean collapsed;
    private boolean compact;
    private int scroll;
    private int overflow;

    TextField search() {
        return search;
    }

    boolean showsCatalogKey() {
        return !all.keycap.get()
            .isEmpty();
    }

    ToolPalette(EditorState state, Input input, TextEdit.Clipboard clipboard, Consumer<Tool> select,
        ToolPreferences preferences) {
        this.state = state;
        this.input = input;
        this.preferences = preferences;
        catalog = new ToolCatalog(state, input, clipboard, select, preferences);
        Consumer<Tool> activate = tool -> {
            if (tool.available) select.accept(tool);
            else catalog.open(tool);
        };
        collapse = add(new Button("", Icon.PREVIOUS, () -> collapsed = !collapsed));
        collapse.quiet = true;
        search = add(
            new TextField(
                new TextEdit("", 72, value -> true, clipboard),
                "Search tools or actions…",
                Icon.SEARCH,
                value -> scroll = 0,
                () -> {},
                value -> true));
        search.enter = () -> {
            refreshResults();
            if (!matches.isEmpty()) matches.get(0).button.press();
        };
        search.step = direction -> {
            refreshResults();
            if (!matches.isEmpty()) focusRow(direction < 0 ? 0 : matches.size() - 1);
        };
        list = add(new ToolList());
        for (Family family : Family.values()) headings.put(family, new Heading(family.title, ToolStyle.color(family)));
        for (Tool tool : ToolPreferences.CATALOG) rows.put(tool, new ToolRow(activate));
        scrollBar = new ScrollBar(() -> scroll, () -> overflow, this::scrollTo, 1, 4, false);
        all = add(new Button("", Icon.CATALOG, this::open));
        all.label = () -> compact ? "" : "All Tools";
        all.active = catalog::open;
        all.tool = true;
        all.keycap = () -> compact ? "" : "Ctrl+Tab";
        all.face = Face.TITLE;
        all.padding = 7;
        all.help = "Open All Tools (Ctrl+Tab)";
    }

    void open() {
        catalog.open(null);
    }

    void inspect(Tool tool) {
        catalog.open(tool);
    }

    boolean catalogOpen() {
        return catalog.open();
    }

    void layoutCatalog(Rect viewport) {
        catalog.layout(viewport);
    }

    boolean editingText() {
        return input.focused(search) || catalog.editingText();
    }

    boolean scroll(int x, int y, int steps) {
        if (catalog.scroll(x, y, steps)) return true;
        if (input.popupOpen() || input.hasCapture() || !list.bounds.contains(x, y)) return false;
        scrollTo(scroll - steps * ROW_STEP * 2);
        return true;
    }

    private void scrollTo(int value) {
        scroll = Math.max(0, Math.min(overflow, value));
    }

    void layout(int width, int margin, int y, int bottom) {
        layout(width, margin, y, bottom, false);
    }

    void layout(int width, int margin, int y, int bottom, boolean iconOnly) {
        boolean wasCompact = compact;
        int previousHeight = bounds.height;
        compact = iconOnly || collapsed || width < LABELED_RAIL_WIDTH;
        int w = compact ? ICON_WIDTH : Math.min(RAIL_WIDTH, 164 + (width - LABELED_RAIL_WIDTH) / 2);
        all.icon = compact ? Icon.SEARCH : Icon.CATALOG;
        bounds = new Rect(margin, y, w, bottom - y);
        collapse.visible = !iconOnly && width >= LABELED_RAIL_WIDTH;
        collapse.bounds = new Rect(margin + w - 27, y + 1, 24, 23);
        collapse.icon = compact ? Icon.DISCLOSE : Icon.PREVIOUS;
        collapse.help = compact ? "Expand tool sidebar" : "Collapse tool sidebar";
        search.visible = !compact;
        search.bounds = new Rect(margin + GUTTER, y + HEADER_HEIGHT + GUTTER, w - 2 * GUTTER, SEARCH_HEIGHT);
        int listTop = compact ? y + (collapse.visible ? 26 : GUTTER) : search.bounds.bottom() + GUTTER + 1;
        all.bounds = new Rect(margin, bottom - FOOTER_HEIGHT, w - 1, FOOTER_HEIGHT);
        list.bounds = new Rect(margin, listTop, w - 1, all.bounds.y - listTop);

        int headingHeight = compact ? 7 : HEADING_HEIGHT;
        refreshResults();
        // A catalog choice or resize can put the active tool below the fold. A manual scroll stays put.
        if (reveal == null && (lastTool != state.tool || wasCompact != compact || previousHeight != bounds.height)) {
            reveal = state.tool;
            for (ToolRow row : matches) if (input.focusVisible(row.button)) reveal = row.result.tool();
        }
        lastTool = state.tool;
        int contentHeight = 0;
        for (Widget item : list.items) {
            if (!item.visible) continue;
            if (item instanceof ToolRow row && row.result.tool() == reveal) {
                scroll = Math.min(contentHeight, Math.max(scroll, contentHeight + ROW_HEIGHT - list.bounds.height));
            }
            contentHeight += item instanceof ToolRow ? ROW_STEP : headingHeight;
        }
        reveal = null;
        overflow = Math.max(0, contentHeight - list.bounds.height);
        scrollTo(scroll);
        scrollBar.visible = overflow > 0 && list.bounds.height > 0;
        scrollBar.bounds = new Rect(list.bounds.right() - 6, listTop, 6, list.bounds.height);

        int x = margin + 3;
        int rowWidth = scrollBar.bounds.x - x;
        int next = listTop - scroll;
        for (Widget item : list.items) {
            if (!item.visible) continue;
            if (item instanceof ToolRow row) {
                row.layout(x, next, rowWidth);
                next += ROW_STEP;
            } else {
                item.bounds = new Rect(x, next, rowWidth, headingHeight);
                next += headingHeight;
            }
        }
    }

    private void refreshResults() {
        String query = compact ? "" : search.value();
        list.bind(lookup.results(query), query.isBlank() ? preferences.favorites() : null);
        matches.clear();
        boolean folded = false;
        for (Widget item : list.items) {
            if (item instanceof Heading heading) folded = !compact && heading.folded;
            if (item instanceof ToolRow row) {
                row.visible = !folded;
                if (row.visible) matches.add(row);
            }
        }
    }

    /** Keep one widget per tool so focus follows a pin and Tab always follows display order. */
    private final class ToolList extends Widget {

        private final List<Widget> items = new ArrayList<>();
        private List<ToolSearch.Result> results;
        private List<Tool> pins;

        void bind(List<ToolSearch.Result> results, List<Tool> pins) {
            if (this.results == results && this.pins == pins) return;
            this.results = results;
            this.pins = pins;
            for (Widget item : items) remove(item);
            items.clear();
            remove(scrollBar);
            for (ToolSearch.Result result : results) rows.get(result.tool()).result = result;
            if (pins != null && !pins.isEmpty()) {
                items.add(favorites);
                for (Tool tool : pins) items.add(rows.get(tool));
            }
            Family family = null;
            for (ToolSearch.Result result : results) {
                Tool tool = result.tool();
                if (pins != null) {
                    if (pins.contains(tool)) continue;
                    if (family != tool.family) items.add(headings.get(tool.family));
                    family = tool.family;
                }
                items.add(rows.get(tool));
            }
            if (items.isEmpty()) items.add(empty);
            for (Widget item : items) add(item);
            add(scrollBar);
        }
    }

    private void focusRow(int index) {
        if (index < 0 && !compact) {
            input.focus(search);
            return;
        }
        ToolRow row = matches.get(Math.max(0, Math.min(index, matches.size() - 1)));
        reveal = row.result.tool();
        input.focus(row.button);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.fill(bounds, Theme.CHROME);
        paint.fill(new Rect(bounds.right() - 1, bounds.y, 1, bounds.height), Theme.LINE);
        if (!compact) {
            paint.fill(new Rect(bounds.x, bounds.y, bounds.width - 1, HEADER_HEIGHT), Theme.PANEL);
            paint.label(
                "Tools",
                new Rect(bounds.x + 10, bounds.y, bounds.width - 48, HEADER_HEIGHT),
                Theme.TEXT,
                Face.TOOL_TITLE,
                Paint.Align.LEFT);
            paint.fill(new Rect(bounds.x, bounds.y + HEADER_HEIGHT - 1, bounds.width - 1, 1), Theme.LINE);
        }
        paint.fill(new Rect(bounds.x, all.bounds.y, bounds.width - 1, 1), Theme.LINE);
    }

    private final class Heading extends Widget {

        private final String label;
        private final int color;

        private boolean folded;

        @Override
        protected boolean focusable() {
            return this != empty && !compact
                && search.value()
                    .trim()
                    .isEmpty();
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (key != UiKey.ENTER && key != UiKey.SPACE) return false;
            folded = !folded;
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0 || !focusable()) return false;
            folded = !folded;
            return true;
        }

        Heading(String label, int color) {
            this.label = label;
            this.color = color;
        }

        @Override
        protected void draw(Paint paint, Input input) {
            if (input.focusVisible(this)) Theme.focus(paint, bounds);
            if (compact) {
                paint.fill(new Rect(bounds.x + 3, bounds.y + 3, bounds.width - 6, 1), color);
            } else {
                int left = bounds.x + 7;
                if (focusable()) {
                    Icon arrow = folded ? Icon.DISCLOSE : Icon.CHEVRON;
                    arrow.draw(paint, left, bounds.y + 6, 12, input.hovered(this) ? Theme.TEXT : color);
                    left += 20;
                }
                if (this == favorites) Icon.STAR_FILLED.draw(paint, bounds.right() - 19, bounds.y + 5, 12, color);
                paint.label(
                    label,
                    new Rect(left, bounds.y, bounds.right() - left - 22, bounds.height),
                    color,
                    Face.TITLE,
                    Align.LEFT);
            }
        }

        @Override
        public String tooltip(int x, int y) {
            return compact ? label : focusable() ? (folded ? "Expand " : "Collapse ") + label : "";
        }
    }

    private final class ToolRow extends Widget {

        private ToolSearch.Result result;
        private final Button button;

        ToolRow(Consumer<Tool> activate) {
            button = add(new Button("", null, () -> result.activate(state, activate)) {

                @Override
                protected boolean down(Input input, int x, int y, int button) {
                    if (button != 1) return super.down(input, x, y, button);
                    toggleFavorite();
                    return false;
                }

                @Override
                protected boolean key(UiKey key, char character, boolean shift, boolean control) {
                    if (control && key == UiKey.ENTER) {
                        toggleFavorite();
                        return true;
                    }
                    if (key == UiKey.UP || key == UiKey.DOWN || key == UiKey.HOME || key == UiKey.END) {
                        int index = matches.indexOf(ToolRow.this);
                        if (index < 0) return false;
                        focusRow(switch (key) {
                            case HOME -> 0;
                            case END -> matches.size() - 1;
                            case UP -> index - 1;
                            default -> index + 1;
                        });
                        return true;
                    }
                    return super.key(key, character, shift, control);
                }
            });
            button.label = () -> compact ? "" : result.label();
            button.active = () -> state.tool == result.tool();
            button.quiet = true;
            button.tool = true;
            button.iconPixels = 15;
            button.face = Face.TITLE;
            button.padding = 6;
        }

        private void toggleFavorite() {
            Tool tool = result.tool();
            preferences.toggleFavorite(tool);
            if (compact || search.value()
                .isBlank()) {
                Heading group = preferences.favorites()
                    .contains(tool) ? favorites : headings.get(tool.family);
                group.folded = false;
                reveal = tool;
            }
        }

        void layout(int x, int y, int width) {
            Tool tool = result.tool();
            bounds = new Rect(x, y, width, ROW_HEIGHT);
            button.bounds = bounds;
            button.icon = ToolStyle.icon(tool);
            button.selectedColor = ToolStyle.color(tool);
            button.iconColor = compact ? button.selectedColor : 0;
            // Title, tab, keycap, newline, description: drawn as a rich tooltip by the workspace.
            String action = preferences.favorites()
                .contains(tool) ? "unpin" : "pin";
            button.help = tool.title + "\tRight-click to "
                + action
                + "\n"
                + (tool.available ? ToolCatalog.description(tool) : "In development");
        }
    }
}
