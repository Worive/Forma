package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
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

final class ToolCatalog extends Widget {

    private static final int WIDTH = 860;
    private static final int INSET = 12;
    private static final int GAP = 7;
    private static final int CARD_HEIGHT = 70;
    private static final int ROW_HEIGHT = CARD_HEIGHT + GAP;

    private final EditorState state;
    private final ToolPreferences preferences;
    private final Input input;
    private final Consumer<Tool> select;
    private final TextField search;
    private final ToolSearch lookup = new ToolSearch();
    private final Button close;
    private final Button clear;
    private final List<Button> filters = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();
    private final List<Card> matches = new ArrayList<>();
    private final Widget results = add(new Widget());
    private final ScrollBar scrollBar;
    private Family family;
    private Card inspected;
    private int scroll;
    private int overflow;
    private int columns = 1;
    private int filterTop;
    private int filterHeight;
    private Rect footer = Rect.EMPTY;

    ToolCatalog(EditorState state, Input input, TextEdit.Clipboard clipboard, Consumer<Tool> select,
        ToolPreferences preferences) {
        this.state = state;
        this.preferences = preferences;
        this.input = input;
        this.select = select;
        search = add(
            new TextField(
                new TextEdit("", 72, value -> true, clipboard),
                "Search tools or actions…",
                Icon.SEARCH,
                value -> resetResults(),
                () -> {},
                value -> true));
        search.enter = () -> { if (!matches.isEmpty()) activate(matches.get(0)); };
        search.step = direction -> { if (!matches.isEmpty()) focusCard(direction < 0 ? 0 : matches.size() - 1); };
        close = add(new Button("Close", null, input::closePopup));
        close.quiet = true;
        close.keycap = () -> "Esc";
        close.help = "Close All Tools";
        addFilter("All (" + ToolPreferences.CATALOG.size() + ")", null);
        for (Family category : Family.values()) addFilter(category.title, category);
        clear = add(new Button("Clear filters", Icon.SEARCH, () -> {
            search.set("");
            family = null;
            resetResults();
            input.focus(search);
        }));
        clear.centerLabel = true;
        for (int i = 0; i < ToolPreferences.CATALOG.size(); i++) cards.add(results.add(new Card(i)));
        scrollBar = results.add(new ScrollBar(() -> scroll, () -> overflow, this::scrollTo, 2, 5, true));
    }

    private void addFilter(String name, Family category) {
        Button filter = add(new Button(name, null, () -> {
            family = category;
            resetResults();
        }));
        filter.active = () -> family == category;
        if (category != null) filter.selectedColor = ToolStyle.color(category);
        filter.centerLabel = true;
        filter.face = Face.SMALL;
        filters.add(filter);
    }

    void open(Tool inspect) {
        family = inspect == null ? null : inspect.family;
        search.set("");
        resetResults();
        if (inspect != null) {
            for (Card card : matches) {
                if (card.tool == inspect) inspected = card;
            }
        }
        input.openPopup(this);
        input.focus(search);
    }

    boolean open() {
        return input.popupOpen(this);
    }

    boolean editingText() {
        return input.focused(search);
    }

    boolean scroll(int x, int y, int steps) {
        if (!open() || input.hasCapture() || !results.bounds.contains(x, y)) return false;
        scrollTo(scroll - steps * ROW_HEIGHT);
        return true;
    }

    private void scrollTo(int value) {
        scroll = Math.max(0, Math.min(overflow, value));
    }

    private void resetResults() {
        inspected = null;
        scroll = 0;
        matches.clear();
        for (ToolSearch.Result result : lookup.results(search.value())) {
            if (family != null && result.tool().family != family) continue;
            Card card = cards.get(matches.size());
            card.bind(result);
            matches.add(card);
        }
        for (Card card : cards) card.visible = card.index < matches.size();
    }

    private void activate(Card card) {
        if (card.tool.available) {
            input.closePopup();
            card.result.activate(state, select);
        } else {
            inspected = card;
            focusCard(card.index);
        }
    }

    private void focusCard(int index) {
        Card card = matches.get(index);
        int y = card.index / columns * ROW_HEIGHT;
        scrollTo(Math.min(y, Math.max(scroll, y + CARD_HEIGHT - results.bounds.height)));
        input.focus(card);
    }

    void layout(Rect viewport) {
        if (!open()) return;

        int w = Math.min(WIDTH, viewport.width - 16);
        int innerWidth = w - 2 * INSET;
        boolean wideHeader = innerWidth >= 570;
        int headerHeight = wideHeader ? 36 : 66;
        int filterColumns = innerWidth >= 590 ? 5 : innerWidth >= 415 ? 3 : 2;
        filterHeight = (filters.size() + filterColumns - 1) / filterColumns * 27 + 6;
        int bodyOffset = headerHeight + filterHeight + INSET;

        columns = innerWidth >= 660 ? 3 : innerWidth >= 410 ? 2 : 1;
        int rows = (matches.size() + columns - 1) / columns;
        int contentHeight = matches.isEmpty() ? 82 : rows * ROW_HEIGHT - GAP;
        int viewHeight = Math.min(contentHeight, Math.max(28, viewport.height - bodyOffset - 54));
        int height = bodyOffset + viewHeight + INSET + 34;
        int x = viewport.x + (viewport.width - w) / 2;
        int y = viewport.y + Math.max(3, (viewport.height - height) / 2);
        bounds = new Rect(x, y, w, height);
        filterTop = y + headerHeight;
        close.bounds = new Rect(bounds.right() - 102, y + 5, 90, 25);
        int searchX = x + (wideHeader ? 182 : INSET);
        int searchRight = wideHeader ? close.bounds.x - GAP : bounds.right() - INSET;
        search.bounds = new Rect(searchX, y + (wideHeader ? 5 : 34), searchRight - searchX, 26);

        for (int i = 0; i < filters.size(); i++) {
            Button filter = filters.get(i);
            int column = i % filterColumns;
            int left = innerWidth * column / filterColumns;
            int right = innerWidth * (column + 1) / filterColumns;
            filter.bounds = new Rect(x + INSET + left, filterTop + 3 + i / filterColumns * 27, right - left - 4, 25);
            filter.tool = true;
        }

        results.bounds = new Rect(x + INSET, y + bodyOffset, innerWidth, viewHeight);
        overflow = contentHeight - viewHeight;
        scrollTo(scroll);
        scrollBar.visible = overflow > 0;
        scrollBar.bounds = new Rect(results.bounds.right() - 9, results.bounds.y, 9, viewHeight);
        int gridWidth = innerWidth - scrollBar.bounds.width - 4;
        for (Card card : matches) {
            int column = card.index % columns;
            int left = (gridWidth + GAP) * column / columns;
            int right = (gridWidth + GAP) * (column + 1) / columns - GAP;
            card.layout(
                results.bounds.x + left,
                results.bounds.y + card.index / columns * ROW_HEIGHT - scroll,
                right - left);
        }
        clear.visible = matches.isEmpty();
        clear.bounds = new Rect(x + (w - 126) / 2, results.bounds.y + 43, 126, 25);
        footer = new Rect(x, bounds.bottom() - 34, w, 34);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, 3, Theme.PANEL, Theme.LINE);
        paint.fill(new Rect(bounds.x + 1, bounds.y + 1, bounds.width - 2, filterTop - bounds.y - 1), Theme.CONTROL);
        Icon.CATALOG.draw(paint, bounds.x + INSET, bounds.y + 10, 16, Theme.ACCENT);
        paint.label("All Tools", new Rect(bounds.x + 34, bounds.y, 66, 34), Theme.TEXT, Face.DIALOG_TITLE, Align.LEFT);
        keycap(paint, new Rect(bounds.x + 102, bounds.y + 8, 66, 18), "Ctrl+Tab");
        paint.fill(new Rect(bounds.x + 1, filterTop, bounds.width - 2, filterHeight), Theme.CHROME);
        paint.fill(new Rect(bounds.x, filterTop + filterHeight - 1, bounds.width, 1), Theme.LINE);

        if (matches.isEmpty()) {
            paint.label(
                "No matching tools",
                new Rect(results.bounds.x, results.bounds.y, results.bounds.width, 24),
                Theme.TEXT,
                Face.TITLE,
                Align.CENTER);
            paint.label(
                "Try a different search or category.",
                new Rect(results.bounds.x, results.bounds.y + 22, results.bounds.width, 18),
                Theme.MUTED,
                Face.SMALL,
                Align.CENTER);
        }
        paint.fill(new Rect(footer.x + 1, footer.y, footer.width - 2, footer.height - 1), Theme.CHROME);
        paint.fill(new Rect(footer.x, footer.y, footer.width, 1), Theme.LINE);
        Rect help = new Rect(footer.x + INSET, footer.y, footer.width - 2 * INSET, footer.height);
        if (inspected != null && inspected.visible) {
            paint.label(
                inspected.tool.title + " · " + inspected.availability,
                help,
                Theme.PREVIEW,
                Face.SMALL,
                Align.LEFT);
        } else {
            String keys = "↑ ↓ ← → Navigate   ·   Enter Select";
            String pin = "   ·   Right-click or Ctrl+Enter to pin or unpin";
            if (!matches.isEmpty() && paint.smallWidth(keys + pin) <= help.width) keys += pin;
            paint.label(keys, help, Theme.MUTED, Face.SMALL, Align.LEFT);
        }
    }

    private static void keycap(Paint paint, Rect area, String key) {
        Theme.surface(paint, area, Theme.WELL, Theme.LINE);
        paint.label(key, area, Theme.TEXT, Face.MONO, Align.CENTER);
    }

    /** One-line summary shown in the catalog and the tool rail tooltip. */
    static String description(Tool tool) {
        return switch (tool) {
            case BOX -> "Set two corners, add boxes, or resize a face.";
            case POLYGON -> "Trace a footprint with points and select it over a height range.";
            case WAND -> "Select connected blocks. Drag to sample more blocks.";
            case SHAPE_SELECT -> "Select a sphere, ellipsoid, cylinder, convex hull, or whole chunks.";
            case FILL -> "Fill a selection, its walls, faces, top, or bottom, or replace block variants.";
            case RECOLOR -> "Change a building’s palette and preview material groups.";
            case HOLLOW -> "Replace the interior and keep the shell.";
            case SHAPE -> "Place shapes or draw paths, roads, bridges and stairs.";
            case MOVE -> "Move, rotate, or mirror the selected blocks.";
            case STACK -> "Repeat a selection by any step, including diagonals.";
            case CLIPBOARD -> "Copy a selection, then pin, turn, and mirror a paste preview.";
            case PAINT -> "Brush over exposed blocks and release to paint them.";
            case SMOOTH -> "Drag over terrain, or smooth a whole selection, to soften slopes and jagged columns.";
            case SCULPT -> "Raise, terrace, erode or roughen the ground with a brush.";
            case DEFORM -> "Generate blocks or reshape a selection or brush stroke with an expression.";
            case ERASE -> "Clear a region or erase matching blocks.";
            case FLOOD -> "Fill cavities or replace connected blocks.";
            case SURFACE -> "Work with liquids, add snow, thaw ice, green dirt, naturalize ground, or extinguish fire.";
            case VEGETATION -> "Plant trees, mushrooms, grass, flowers, or pumpkins within a selection, or remove floating trees.";
            case LIGHTING -> "Recalculate sky and block light from the current blocks.";
            case BIOME -> "Set the biome under a selection, a formula, or a column, or regenerate terrain.";
            case INSPECT -> "Read block details, count every variant in a selection, or measure between pins.";
            case CLEANUP -> "Remove dropped items and experience orbs inside the selection.";
            default -> throw new IllegalArgumentException(tool.name());
        };
    }

    private final class Card extends Widget {

        private final int index;
        private ToolSearch.Result result;
        private Tool tool;
        private String description;
        private String availability;
        private boolean pressed;
        private boolean clipped;

        Card(int index) {
            this.index = index;
        }

        void bind(ToolSearch.Result result) {
            this.result = result;
            tool = result.tool();
            description = description(tool);
            availability = tool.available ? "" : "Tool is in development";
        }

        void layout(int x, int y, int width) {
            bounds = new Rect(x, y, width, CARD_HEIGHT);
        }

        @Override
        protected void draw(Paint paint, Input input) {
            boolean active = state.tool == tool;
            boolean focused = input.focused(this);
            boolean hover = input.hovered(this);
            int surface = active ? Theme.tint(ToolStyle.color(tool))
                : pressed ? Theme.PRESSED : hover ? Theme.HOVER : Theme.CONTROL;
            int border = active ? ToolStyle.color(tool) : hover ? Theme.OUTLINE : Theme.LINE;
            Theme.surface(paint, bounds, surface, border);
            boolean first = index == 0 && input.focused(search)
                && !search.value()
                    .isBlank();
            if (focused || inspected == this || first) Theme.focus(paint, bounds, Theme.CORNER, ToolStyle.color(tool));
            ToolStyle.icon(result)
                .draw(paint, bounds.x + 8, bounds.y + 7, 17, ToolStyle.color(tool));
            int titleEnd = bounds.right() - 8;
            if (preferences.favoriteIds()
                .contains(result.id())) {
                Icon.STAR_FILLED.draw(paint, titleEnd - 14, bounds.y + 8, 14, Theme.PREVIEW);
                titleEnd -= 20;
            }
            clipped = !paint.label(
                result.label(),
                new Rect(bounds.x + 31, bounds.y + 4, titleEnd - bounds.x - 31, 24),
                Theme.TEXT,
                Face.TITLE,
                Align.LEFT);
            String summary = result.label()
                .equals(tool.title) ? description : tool.title;
            int textWidth = bounds.width - 16;
            int split = summary.length();
            while (split > 0 && paint.smallWidth(summary.substring(0, split)) > textWidth) {
                split = summary.lastIndexOf(' ', split - 1);
            }
            boolean wrap = split > 0 && split < summary.length();
            if (wrap) {
                paint.label(
                    summary.substring(0, split),
                    new Rect(bounds.x + 8, bounds.y + 29, textWidth, 14),
                    active ? 0xFFBFD6FA : Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
                summary = summary.substring(split + 1);
            }
            clipped |= !paint.label(
                summary,
                new Rect(bounds.x + 8, bounds.y + (wrap ? 43 : 29), textWidth, 14),
                active ? 0xFFBFD6FA : Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            if (!tool.available) {
                paint.label(
                    "In development",
                    new Rect(bounds.x + 8, bounds.y + 55, textWidth, 12),
                    Theme.PREVIEW,
                    Face.SMALL,
                    Align.LEFT);
            }
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button == 1) preferences.toggleFavorite(result.id());
            pressed = button == 0;
            return pressed;
        }

        @Override
        protected void up(Input input, int x, int y) {
            pressed = false;
            if (input.hovered(this)) activate(this);
        }

        @Override
        protected void cancelCapture() {
            pressed = false;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            if (control && key == UiKey.ENTER) {
                preferences.toggleFavorite(result.id());
                return true;
            }
            switch (key) {
                case ENTER, SPACE -> activate(this);
                case LEFT -> focusCard(Math.max(0, index - 1));
                case RIGHT -> focusCard(Math.min(matches.size() - 1, index + 1));
                case UP -> {
                    if (index < columns) input.focus(search);
                    else focusCard(index - columns);
                }
                case DOWN -> focusCard(Math.min(matches.size() - 1, index + columns));
                case HOME -> focusCard(0);
                case END -> focusCard(matches.size() - 1);
                default -> {
                    return false;
                }
            }
            return true;
        }

        @Override
        public String tooltip(int x, int y) {
            String details = switch (tool) {
                case CLIPBOARD -> " Copies entities too; the Entities option pastes them. Saves and loads .schematic files with entities with tags and thumbnails, and loads Sponge .schem files; missing blocks can be remapped to installed variants or left out.";
                case DEFORM -> " Runs over a selection or under a brush stroke; Generate can assign type and data to place a legacy block ID and metadata.";
                case BIOME -> " Targets a selection, the columns a formula covers, or one pinned column. Regeneration skips ores, trees, and structures.";
                default -> "";
            };
            if (tool.available && !clipped
                && details.isEmpty()
                && result.label()
                    .equals(tool.title))
                return "";
            return tool.title + " · " + (tool.available ? description + details : availability);
        }
    }
}
