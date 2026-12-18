package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** A hidden tab replaces the focused pane without disturbing its neighbours. */
public final class ViewportTabs extends Widget {

    public enum Layout {

        SINGLE(1, 1, "Single view"),
        COLUMNS(2, 1, "Split side by side"),
        ROWS(1, 2, "Split top and bottom"),
        QUAD(2, 2, "Four views");

        final int columns;
        final int rows;
        final String help;

        Layout(int columns, int rows, String help) {
            this.columns = columns;
            this.rows = rows;
            this.help = help;
        }
    }

    private final Map<Integer, Button> tabs = new LinkedHashMap<>();
    private final List<Integer> order = new ArrayList<>();
    private final Map<Integer, Rect> panes = new HashMap<>();
    private final Button[] layouts = new Button[Layout.values().length];
    private final Button create = add(new Button("+", null, () -> select(newTab())));
    private final Button close = add(new Button("", Icon.CLOSE, this::closeActive));
    private Layout layout = Layout.SINGLE;
    private int active;
    private int nextId;
    private int first;
    private Rect content = Rect.EMPTY;

    private TextField rename;
    private Tab editing;

    private void rename(Input input, Tab tab) {
        input.focus(null);
        String name = tab.name == null ? "View " + (tab.id + 1) : tab.name;
        editing = tab;
        rename = add(
            new TextField(
                new TextEdit(name, 40, value -> true, input.clipboard),
                "Name",
                null,
                value -> {},
                () -> finishRename(tab),
                value -> !value.trim()
                    .isEmpty()));
        rename.bounds = tab.bounds;
        rename.enter = () -> input.focus(null);
        rename.selectAll();
        input.focus(rename);
    }

    private void finishRename(Tab tab) {
        String name = rename.value()
            .trim();
        if (!name.isEmpty()) tab.name = name;
        remove(rename);
        rename = null;
        editing = null;
    }

    void cancelRename() {
        if (rename != null) rename.set("");
    }

    private int newTab() {
        int id = nextId++;
        tabs.put(id, add(new Tab(id)));
        order.add(id);
        return id;
    }

    private final class Tab extends Button {

        private final int id;
        private String name;

        Tab(int id) {
            super("", null, () -> select(id));
            this.id = id;
            help = "Activate viewport " + (id + 1) + " · Right-click to rename · Middle-click to close";
            label = () -> name != null ? name : (bounds.width >= 70 ? "View " : "") + (id + 1);
            active = () -> ViewportTabs.this.active == id;
            centerLabel = quiet = true;
            padding = 0;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button == 1) rename(input, this);
            else if (button == 2) {
                input.focus(null);
                close(id);
            } else return super.down(input, x, y, button);
            return false;
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            return ViewportTabs.this.wheel(x, y, steps);
        }
    }

    ViewportTabs() {
        newTab();
        create.help = "Add viewport";
        create.centerLabel = create.quiet = close.quiet = true;
        close.help = "Close active viewport";
        close.padding = 0;
        for (Layout mode : Layout.values()) {
            Button button = add(new Button("", null, () -> arrange(mode)) {

                @Override
                protected void draw(Paint paint, Input input) {
                    super.draw(paint, input);
                    int x = bounds.x + (bounds.width - 16) / 2;
                    int y = bounds.y + (bounds.height - 14) / 2;
                    int color = layout == mode ? Theme.ACCENT : Theme.MUTED;
                    paint.border(new Rect(x, y, 16, 14), color);
                    if (mode.columns == 2) paint.fill(new Rect(x + 7, y, 2, 14), color);
                    if (mode.rows == 2) paint.fill(new Rect(x, y + 6, 16, 2), color);
                }
            });
            button.help = mode.help;
            button.active = () -> layout == mode;
            button.quiet = true;
            layouts[mode.ordinal()] = button;
        }
    }

    /** Session data only. Widgets and render frames belong to the screen that created them. */
    public static final class Session {

        private final Map<Integer, String> names = new LinkedHashMap<>();
        private List<Integer> order = List.of();
        private Layout layout;
        private int active, nextId;

        public boolean multiple() {
            return order.size() > 1;
        }
    }

    public void save(Session session) {
        session.names.clear();
        tabs.forEach((id, button) -> session.names.put(id, ((Tab) button).name));
        session.order = List.copyOf(order);
        session.layout = layout;
        session.active = active;
        session.nextId = nextId;
    }

    public void restore(Session session) {
        if (session.order.isEmpty()) return;
        tabs.values()
            .forEach(this::remove);
        tabs.clear();
        order.clear();
        session.names.forEach((id, name) -> {
            Tab tab = add(new Tab(id));
            tab.name = name;
            tabs.put(id, tab);
        });
        order.addAll(session.order);
        layout = session.layout;
        active = session.active;
        nextId = session.nextId;
    }

    public int active() {
        return active;
    }

    public boolean open(int id) {
        return tabs.containsKey(id);
    }

    public int count() {
        return visible ? Math.min(order.size(), layout.columns * layout.rows) : 1;
    }

    public int tab(int pane) {
        return visible ? order.get(pane) : active;
    }

    public Rect pane(int id) {
        return panes.getOrDefault(id, Rect.EMPTY);
    }

    public int at(int x, int y) {
        for (int i = 0; i < count(); i++) if (pane(tab(i)).contains(x, y)) return tab(i);
        return -1;
    }

    public void select(int id) {
        int next = order.indexOf(id);
        if (next < 0) return;
        if (next >= count()) Collections.swap(order, order.indexOf(active), next);
        active = id;
        divide();
    }

    void closeActive() {
        close(active);
    }

    private void close(int id) {
        if (tabs.size() == 1) return;
        int index = order.indexOf(id);
        remove(tabs.remove(id));
        order.remove(index);
        if (order.size() == 1) layout = Layout.SINGLE;
        else if (order.size() == 2 && layout == Layout.QUAD) layout = Layout.COLUMNS;
        if (active == id) active = tab(Math.min(index, count() - 1));
        divide();
    }

    void arrange(Layout mode) {
        while (order.size() < mode.columns * mode.rows) newTab();
        layout = mode;
        int index = order.indexOf(active);
        if (index >= count()) Collections.swap(order, index, 0);
        divide();
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        List<Integer> ids = new ArrayList<>(tabs.keySet());
        select(ids.get(Math.floorMod(ids.indexOf(active) - steps, ids.size())));
        return true;
    }

    Rect layout(Rect area, boolean showTabs) {
        visible = showTabs;
        if (!visible) {
            // Keep the tab order and split layout intact while only the active camera renders.
            bounds = Rect.EMPTY;
            content = area;
            divide();
            return area;
        }
        boolean narrow = area.width < 238;
        bounds = new Rect(area.x, area.y, area.width, narrow ? 54 : 28);
        int control = Math.min(34, area.width / (narrow ? 4 : 8));
        int available = area.width - (narrow ? 0 : control * 4) - 52;
        int shown = Math.min(tabs.size(), Math.max(1, available / 48));
        int width = Math.min(92, available / shown);
        int selected = new ArrayList<>(tabs.keySet()).indexOf(active);
        first = Math.min(first, tabs.size() - shown);
        if (selected < first) first = selected;
        if (selected >= first + shown) first = selected - shown + 1;
        int index = 0;
        int x = area.x;
        close.visible = tabs.size() > 1;
        for (Button tab : tabs.values()) {
            tab.visible = index >= first && index < first + shown;
            if (tab == editing) rename.visible = tab.visible;
            if (tab.visible) {
                tab.bounds = new Rect(x, area.y + 1, width, 26);
                if (tab == editing) rename.bounds = tab.bounds;
                x += width;
                if (close.visible && index == selected) {
                    close.bounds = new Rect(x, area.y + 1, 26, 26);
                    x += 26;
                }
            }
            index++;
        }
        create.bounds = new Rect(x, area.y + 1, 26, 26);

        for (int i = 0; i < layouts.length; i++) {
            layouts[i].bounds = new Rect(
                area.right() - (layouts.length - i) * control,
                bounds.bottom() - 27,
                control,
                26);
        }
        content = new Rect(area.x, bounds.bottom(), area.width, area.bottom() - bounds.bottom());
        divide();
        return content;
    }

    private void divide() {
        panes.clear();
        if (!visible) {
            panes.put(active, content);
            return;
        }
        for (int i = 0; i < count(); i++) {
            int col = i % layout.columns;
            int row = i / layout.columns;
            int left = content.width * col / layout.columns;
            int top = content.height * row / layout.rows;
            int right = i == count() - 1 ? content.width : content.width * (col + 1) / layout.columns;
            panes.put(
                tab(i),
                new Rect(
                    content.x + left,
                    content.y + top,
                    right - left,
                    content.height * (row + 1) / layout.rows - top));
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.fill(bounds, Theme.CHROME);
    }

    void drawBorders(Paint paint) {
        if (count() == 1) return;
        for (int i = 0; i < count(); i++) {
            int id = tab(i);
            Rect pane = pane(id);
            paint.border(pane, id == active ? Theme.ACCENT : Theme.CHROME);
            Rect badge = new Rect(pane.x + 5, pane.bottom() - 25, 22, 20);
            paint.fill(badge, id == active ? Theme.PRIMARY : Theme.CHROME);
            paint.label(Integer.toString(id + 1), badge, Theme.TEXT, Paint.Face.SMALL, Paint.Align.CENTER);
        }
    }
}
