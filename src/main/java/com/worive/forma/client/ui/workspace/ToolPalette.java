package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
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

    private enum Layout {
        AUTO,
        GRID,
        LIST,
        ICONS
    }

    private static final int COLUMNS = 6;
    private static final int TILE_GAP = 3;
    private static final int CAPTION_HEIGHT = 28;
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
    private final Map<String, ToolRow> rows = new HashMap<>();
    private final Consumer<Tool> activate;
    private final Map<Family, Heading> headings = new EnumMap<>(Family.class);
    private final Heading favorites = new Heading("Favorites", Theme.PREVIEW);
    private final Heading empty = new Heading("No matching tools", Theme.MUTED);
    private final ToolList list;
    private ToolRow reveal;
    private Tool lastTool;
    private final ScrollBar scrollBar;
    private boolean collapsed;
    private Layout mode = Layout.AUTO;
    private int gridStep;
    private Rect caption = Rect.EMPTY;
    private boolean compact;
    private boolean grid;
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
        activate = tool -> {
            if (tool.available) select.accept(tool);
            else catalog.open(tool);
        };
        collapse = add(new Button("", Icon.PREVIOUS, () -> collapsed = !collapsed));
        collapse.quiet = true;
        search = add(
            new TextField(
                new TextEdit("", 72, value -> true, clipboard),
                "Find",
                Icon.SEARCH,
                value -> scroll = 0,
                () -> {},
                value -> true));
        search.help = "Search tools or actions";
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

    String layoutMode() {
        return mode.name();
    }

    void layoutMode(String name) {
        mode = Layout.AUTO;
        for (Layout value : Layout.values()) if (value.name()
            .equals(name)) mode = value;
        collapsed = false;
    }

    boolean collapsed() {
        return collapsed;
    }

    void collapsed(boolean value) {
        collapsed = value;
    }

    Rect materialArea() {
        if (!visible || !grid || bounds.bottom() - caption.bottom() < 150) return Rect.EMPTY;
        return new Rect(bounds.x, caption.bottom(), bounds.width, bounds.bottom() - caption.bottom());
    }

    void layout(int width, int margin, int y, int bottom) {
        layout(width, margin, y, bottom, false);
    }

    void layout(int width, int margin, int y, int bottom, boolean iconOnly) {
        Rect previous = bounds;
        boolean narrow = mode == Layout.AUTO && width < 840;
        boolean strip = iconOnly || collapsed || narrow || mode == Layout.ICONS;
        grid = !strip && mode == Layout.GRID;
        compact = strip || grid;
        int height = bottom - y;
        int w = strip ? ICON_WIDTH
            : grid ? Math.max(216, Math.min(264, width / 6 + 20)) : Math.min(RAIL_WIDTH, width / 5);
        bounds = new Rect(margin, y, w, height);
        collapse.visible = !iconOnly && !narrow && mode != Layout.ICONS;
        collapse.icon = collapsed ? Icon.DISCLOSE : Icon.PREVIOUS;
        collapse.help = collapsed ? "Expand tool sidebar" : "Collapse tool sidebar";
        collapse.bounds = grid ? new Rect(bounds.right() - GUTTER - 26, y + GUTTER, 26, SEARCH_HEIGHT)
            : new Rect(margin + w - 27, y + 1, 24, 23);
        search.visible = !strip;
        search.bounds = new Rect(
            margin + GUTTER,
            y + (grid ? 0 : HEADER_HEIGHT) + GUTTER,
            w - 2 * GUTTER - (grid ? 30 : 0),
            SEARCH_HEIGHT);
        int listTop = strip ? y + (collapse.visible ? 26 : GUTTER) : search.bounds.bottom() + GUTTER + 1;
        all.icon = strip ? Icon.SEARCH : Icon.CATALOG;
        if (grid) {
            // Leave at least six pixels on the right for the scroll thumb.
            gridStep = (w - 2 * GUTTER - 2 + TILE_GAP) / COLUMNS;
            int rows = Math.max(1, Math.min(4, (bottom - listTop - CAPTION_HEIGHT + TILE_GAP) / gridStep));
            list.bounds = new Rect(margin, listTop, w - 1, rows * gridStep - TILE_GAP);
            caption = new Rect(margin, list.bounds.bottom(), w - 1, CAPTION_HEIGHT);
        } else {
            all.bounds = new Rect(margin, bottom - FOOTER_HEIGHT, w - 1, FOOTER_HEIGHT);
            list.bounds = new Rect(margin, listTop, w - 1, all.bounds.y - listTop);
        }

        refreshResults();
        // Keep manual scroll until a selection or a change in the available space.
        if (reveal == null && (lastTool != state.tool || previous.width != w || previous.height != height)) {
            for (ToolRow row : matches) {
                if (row.result.tool() == state.tool) reveal = row;
                if (input.focusVisible(row.button)) {
                    reveal = row;
                    break;
                }
            }
        }
        lastTool = state.tool;
        int contentHeight = arrange();
        reveal = null;
        overflow = Math.max(0, contentHeight - list.bounds.height);
        scrollTo(scroll);
        scrollBar.visible = overflow > 0 && list.bounds.height > 0;
        scrollBar.bounds = new Rect(list.bounds.right() - 6, listTop, 6, list.bounds.height);
        for (Widget item : list.items) {
            if (!item.visible) continue;
            Rect slot = item.bounds;
            item.bounds = new Rect(slot.x, listTop + slot.y - scroll, slot.width, slot.height);
            if (item instanceof ToolRow row) row.layout();
        }
    }

    /** Lay out unscrolled slots. Headings and named actions span the grid and start a fresh line. */
    private int arrange() {
        int width = grid ? gridStep * COLUMNS - TILE_GAP : list.bounds.width - 9;
        int x = list.bounds.x + (grid ? (list.bounds.width - width) / 2 : 3);
        int top = 0;
        int column = 0;
        for (Widget item : list.items) {
            if (!item.visible) continue;
            boolean cell = grid && (item == all || item instanceof ToolRow row && !row.result.specific());
            if (!cell && column > 0) {
                column = 0;
                top += gridStep;
            }
            if (item instanceof ToolRow || item == all) {
                int h = cell ? gridStep - TILE_GAP : ROW_HEIGHT;
                item.bounds = new Rect(x + column * gridStep, top, cell ? h : width, h);
                if (item instanceof ToolRow row) {
                    row.column = column;
                    row.top = top;
                    if (row == reveal) scroll = Math.min(top, Math.max(scroll, top + h - list.bounds.height));
                }
                if (cell && ++column < COLUMNS) continue;
                column = 0;
                top += cell ? gridStep : ROW_STEP;
            } else {
                int h = compact && item != empty ? 7 : HEADING_HEIGHT;
                item.bounds = new Rect(x, top, width, h);
                top += h;
            }
        }
        return grid ? top + (column > 0 ? gridStep : 0) - TILE_GAP : top;
    }

    private void refreshResults() {
        String query = search.visible ? search.value() : "";
        list.bind(lookup.results(query), query.isBlank() ? preferences.favoriteIds() : null);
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

    /** Keep one widget per action so focus follows a pin and Tab always follows display order. */
    private final class ToolList extends Widget {

        private final List<Widget> items = new ArrayList<>();
        private List<ToolSearch.Result> results;
        private List<String> pins;
        private boolean tiled;

        @Override
        protected int scrollForFocus(int delta) {
            int before = scroll;
            scrollTo(scroll + delta);
            return scroll - before;
        }

        private ToolRow row(ToolSearch.Result result) {
            ToolRow row = rows.computeIfAbsent(result.id(), id -> new ToolRow());
            row.result = result;
            row.shortLabel = ToolStyle.shortLabel(result);
            return row;
        }

        void bind(List<ToolSearch.Result> results, List<String> pins) {
            if (this.results == results && this.pins == pins && tiled == grid) return;
            if (grid && !tiled) ToolPalette.this.remove(all);
            if (!grid && tiled) ToolPalette.this.add(all);
            tiled = grid;
            this.results = results;
            this.pins = pins;
            for (Widget item : items) remove(item);
            items.clear();
            remove(scrollBar);
            for (ToolSearch.Result result : results) row(result);
            if (pins != null && !pins.isEmpty()) {
                for (String id : pins) {
                    ToolSearch.Result result = ToolSearch.favorite(id);
                    if (result == null) continue;
                    if (grid && !result.specific()) continue;
                    if (!grid && items.isEmpty()) items.add(favorites);
                    items.add(row(result));
                }
            }
            // Named actions get their own labels above one uninterrupted pad of tools.
            if (grid && pins != null) {
                for (String id : pins) {
                    ToolSearch.Result result = ToolSearch.favorite(id);
                    if (result != null && !result.specific()) items.add(row(result));
                }
            }
            Family family = null;
            for (ToolSearch.Result result : results) {
                Tool tool = result.tool();
                if (pins != null) {
                    if (pins.contains(result.id())) continue;
                    if (!grid && family != tool.family) items.add(headings.get(tool.family));
                    family = tool.family;
                }
                items.add(rows.get(result.id()));
            }
            if (items.isEmpty()) items.add(empty);
            if (grid) items.add(all);
            for (Widget item : items) add(item);
            add(scrollBar);
        }
    }

    private void focusRow(int index) {
        if (index < 0 && search.visible) {
            input.focus(search);
            return;
        }
        ToolRow row = matches.get(Math.max(0, Math.min(index, matches.size() - 1)));
        reveal = row;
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
        if (grid) drawCaption(paint);
        else paint.fill(new Rect(bounds.x, all.bounds.y, bounds.width - 1, 1), Theme.LINE);
    }

    Tool captionTool() {
        for (ToolRow row : matches) if (input.focusVisible(row.button)) return row.result.tool();
        for (ToolRow row : matches) if (input.hovered(row.button, row.bounds)) return row.result.tool();
        return state.tool;
    }

    private void drawCaption(Paint paint) {
        Tool tool = captionTool();
        boolean catalogHint = input.focusVisible(all) || input.hovered(all);
        String name = catalogHint ? "All Tools" : tool.title;
        String group = catalogHint ? "Ctrl+Tab" : switch (tool.family) {
            case SELECTION -> "Selection";
            case BUILD -> "Build";
            case BRUSH -> "Brush";
            case WORLD -> "World";
        };
        Rect line = new Rect(caption.x + 8, caption.y, caption.width - 16, caption.height);
        int right = paint.measure(group, Face.SMALL) + 8;
        Rect title = new Rect(line.x, line.y, line.width - right, line.height);
        if (paint.measure(name, Face.TITLE) > title.width) name = tool.railLabel;
        paint.label(name, title, Theme.TEXT, Face.TITLE, Align.LEFT);
        paint.label(group, line, catalogHint ? Theme.MUTED : ToolStyle.color(tool), Face.SMALL, Align.RIGHT);
        paint.fill(new Rect(caption.x, caption.bottom() - 1, caption.width, 1), Theme.LINE);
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
            if (compact && this == empty) {
                paint.label("No results", bounds, Theme.MUTED, Face.SMALL, Align.CENTER);
            } else if (compact) {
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
        private String shortLabel;
        private final Button button;

        private int column;
        private int top;

        ToolRow() {
            button = add(new Button("", null, () -> result.activate(state, activate)) {

                @Override
                protected void draw(Paint paint, Input input) {
                    if (!grid || result.specific()) {
                        super.draw(paint, input);
                        return;
                    }
                    boolean selected = active.getAsBoolean();
                    boolean hovered = input.hovered(this);
                    int fill = selected ? (hovered ? Theme.ACCENT_HOVER : Theme.PRIMARY)
                        : hovered ? Theme.HOVER : Theme.CONTROL;
                    paint.roundedFill(bounds, Theme.CORNER, fill);
                    int size = bounds.width - (icon.size() == 20 ? 4 : 8);
                    int inset = (bounds.width - size) / 2;
                    icon.draw(paint, bounds.x + inset, bounds.y + inset, size, selected ? Theme.ON_ACCENT : Theme.TEXT);
                    if (preferences.favoriteIds()
                        .contains(result.id())) {
                        Icon.STAR_FILLED.draw(paint, bounds.right() - 11, bounds.y + 1, 10, Theme.PREVIEW);
                    }
                    if (input.focusVisible(this))
                        Theme.focus(paint, bounds, Theme.CORNER, selected ? Theme.ON_ACCENT : Theme.FOCUS);
                }

                @Override
                public String tooltip(int x, int y) {
                    return help;
                }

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
                    if (key == UiKey.UP || key == UiKey.DOWN
                        || key == UiKey.HOME
                        || key == UiKey.END
                        || grid && (key == UiKey.LEFT || key == UiKey.RIGHT)) {
                        int index = matches.indexOf(ToolRow.this);
                        if (index < 0) return false;
                        focusRow(switch (key) {
                            case HOME -> 0;
                            case END -> matches.size() - 1;
                            case UP -> vertical(index, -1);
                            case DOWN -> vertical(index, 1);
                            case LEFT -> index - 1;
                            default -> index + 1;
                        });
                        return true;
                    }
                    return super.key(key, character, shift, control);
                }
            });
            button.label = () -> !compact ? result.label() : grid && result.specific() ? shortLabel : "";
            button.active = () -> state.tool == result.tool() && (!result.specific() || list.pins == null);
            button.tool = true;
            button.iconPixels = 15;
            button.face = Face.TITLE;
            button.padding = 6;
        }

        private int vertical(int index, int direction) {
            if (!grid) return index + direction;
            int next = index + direction;
            while (next >= 0 && next < matches.size() && matches.get(next).top == top) next += direction;
            if (next < 0 || next >= matches.size()) return next;
            int target = matches.get(next).top;
            while (next > 0 && matches.get(next - 1).top == target) next--;
            while (next + 1 < matches.size() && matches.get(next + 1).top == target
                && matches.get(next).column < column) next++;
            return next;
        }

        private void toggleFavorite() {
            preferences.toggleFavorite(result.id());
            if (list.pins == null) return;
            boolean pinned = preferences.favoriteIds()
                .contains(result.id());
            boolean genericPinned = preferences.favoriteIds()
                .contains(
                    result.tool()
                        .name());
            Heading group = pinned || genericPinned ? favorites : headings.get(result.tool().family);
            group.folded = false;
            reveal = pinned ? this
                : rows.get(
                    result.tool()
                        .name());
            if (input.focused(button)) input.focus(reveal.button);
        }

        void layout() {
            Tool tool = result.tool();
            boolean named = grid && result.specific();
            button.bounds = bounds;
            button.icon = named ? null : ToolStyle.icon(result);
            button.face = named ? Face.SMALL : Face.TITLE;
            button.centerLabel = named;
            button.quiet = !named;
            button.selectedColor = ToolStyle.color(tool);
            button.iconColor = compact ? button.selectedColor : 0;
            String action = preferences.favoriteIds()
                .contains(result.id()) ? "unpin" : "pin";
            String summary = tool.available ? ToolCatalog.description(tool) : "In development";
            if (result.specific()) summary = result.label() + " · " + summary;
            button.help = tool.title + "\tRight-click to " + action + "\n" + summary;
        }
    }
}
