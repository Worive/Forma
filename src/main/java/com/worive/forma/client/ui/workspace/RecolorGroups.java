package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.ScrollBar;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockVariant;

/** The building overview. Only the visible groups own widgets, even in a very large selection. */
final class RecolorGroups extends Widget {

    private int step = 62;
    private static final int HEADER = 34;
    private final RecolorSession draft;
    private final Input input;
    private final MaterialPalette palette;
    private final BooleanSupplier merging;
    private final Consumer<Role> select;
    private final Runnable edit;
    private final TextField search;
    private final Button clear, undo, reset, scan;
    private final Row[] rows = new Row[10];
    private final ScrollBar scroll;
    private final List<Role> matches = new ArrayList<>();
    private int first, capacity, requestedRows;
    private static final int GRIP = 9;
    private final Widget resize = add(new Widget() {

        private int origin, start;

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button == 1) requestedRows = 0;
            if (button != 0) return false;
            origin = y;
            start = capacity;
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            requestedRows = Math.max(1, Math.min(rows.length, start + Math.round((float) (y - origin) / step)));
        }

        @Override
        protected void draw(Paint paint, Input input) {
            paint.fill(
                new Rect(bounds.x + bounds.width / 2 - 20, bounds.y + 3, 40, 2),
                input.hovered(this) ? Theme.ACCENT : Theme.MUTED);
        }

        @Override
        public String tooltip(int x, int y) {
            return "Drag to resize groups · Right-click for automatic height";
        }
    });
    private String query = "";
    private long indexed = -1, selectionVersion;
    private Role shown;
    private Rect counter;

    RecolorGroups(RecolorSession draft, MaterialPalette palette, Input input, TextEdit.Clipboard clipboard,
        BooleanSupplier merging, Consumer<Role> select, Runnable edit, Runnable undoColor, Runnable resetDraft,
        Runnable rescan) {
        this.draft = draft;
        this.input = input;
        this.palette = palette;
        this.merging = merging;
        this.select = select;
        this.edit = edit;
        search = add(
            new TextField(
                new TextEdit("", 80, s -> true, clipboard),
                "Find group",
                Icon.SEARCH,
                this::filter,
                () -> {},
                s -> true) {

                @Override
                public String tooltip(int x, int y) {
                    return input.focused(this) ? "" : help;
                }
            });
        search.help = "Search group names, source blocks and replacements · Enter selects a match";
        search.enter = () -> {
            var list = results();
            if (list.isEmpty()) return;
            int index = list.indexOf(draft.active());
            select.accept(
                list.get(!merging.getAsBoolean() && index >= first && index < first + capacity ? index : first));
        };
        search.step = step -> selectRelative(-Integer.signum(step));
        clear = add(new Button("", Icon.CLOSE, () -> filter("")));
        clear.help = "Clear group search";
        clear.quiet = true;
        undo = add(new Button("", Icon.UNDO, undoColor));
        undo.help = "Undo last color change in this draft";
        undo.enabled = draft::canUndoColor;
        undo.iconPixels = 16;
        reset = add(new Button("Reset all", null, resetDraft));
        reset.help = "Reset all unlocked groups to the original blocks";
        reset.centerLabel = true;
        reset.face = Paint.Face.SMALL;
        reset.padding = 3;
        scan = add(new Button("Rescan", null, rescan));
        scan.help = "Scan again · Restore draft can recover unchanged groups";
        scan.face = Paint.Face.SMALL;
        scan.centerLabel = true;
        for (int i = 0; i < rows.length; i++) rows[i] = add(new Row(i));
        scroll = add(
            new ScrollBar(
                () -> first * step,
                () -> limit() * step,
                y -> scrollTo(Math.round((float) y / step)),
                2,
                5,
                true));
        scroll.keyboardStep = step;
    }

    private List<Role> results() {
        return query.isEmpty() ? draft.roles() : matches;
    }

    private void filter(String text) {
        if (!search.value()
            .equals(text)) search.set(text);
        query = text.strip()
            .toLowerCase(Locale.ROOT);
        indexed = -1;
        first = 0;
        refresh();
    }

    private void refresh() {
        if (indexed == draft.version()) return;
        indexed = draft.version();
        matches.clear();
        if (query.isEmpty()) return;
        for (Role role : draft.roles()) if (matches(role)) matches.add(role);
    }

    private boolean matches(Role role) {
        if (role.name.toLowerCase(Locale.ROOT)
            .contains(query)) return true;
        for (var band : role.bands) if (matches(band.source)) return true;
        for (int i = 0; i < role.size(); i++) if (matches(role.material(i))) return true;
        return false;
    }

    private boolean matches(BlockVariant block) {
        return block.registry()
            .toLowerCase(Locale.ROOT)
            .contains(query)
            || palette.blockName(block)
                .toLowerCase(Locale.ROOT)
                .contains(query);
    }

    private int limit() {
        return Math.max(0, results().size() - capacity);
    }

    private void scrollTo(int index) {
        first = Math.max(0, Math.min(index, limit()));
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        int before = first;
        scrollTo(first - steps);
        return first != before;
    }

    private void selectRelative(int delta) {
        var list = results();
        if (list.isEmpty() || merging.getAsBoolean()) return;
        int i = list.indexOf(draft.active());
        int target = i < 0 ? first : Math.max(0, Math.min(i + delta, list.size() - 1));
        select.accept(list.get(target));
        if (input.focusedWidget() instanceof Row) {
            reveal(target);
            input.focus(rows[target - first]);
        }
    }

    private void reveal(int index) {
        if (index < 0) return;
        if (index < first) scrollTo(index);
        else if (index >= first + capacity) scrollTo(index + 1 - capacity);
    }

    private boolean selectionChanged() {
        return shown != draft.active() || selectionVersion != draft.selectionVersion();
    }

    int height(int room) {
        refresh();
        // Keep typed searches while narrowing the inspector. A world pick can reveal a hidden group.
        if (selectionChanged() && !query.isEmpty() && !results().contains(draft.active())) filter("");
        step = room < HEADER + 2 * 62 ? 48 : 62;
        scroll.keyboardStep = step;
        int n = Math.min(rows.length, Math.max(room >= 100 ? 2 : 1, (room - HEADER) / step));
        if (requestedRows > 0) n = requestedRows;
        return HEADER + Math.min(n, Math.max(1, results().size())) * step + GRIP;
    }

    void layout(Rect area, boolean tools) {
        bounds = area;
        int x = area.x, y = area.y, w = area.width;
        int previous = capacity;
        resize.bounds = new Rect(x, area.bottom() - GRIP, w, GRIP);
        capacity = (area.height - HEADER - GRIP) / step;
        if (selectionChanged() || previous != capacity) {
            selectionVersion = draft.selectionVersion();
            shown = draft.active();
            reveal(results().indexOf(shown));
        }
        scrollTo(first);
        boolean empty = draft.active() == null;
        int resetWidth = 72;
        int actions = empty ? 68 : resetWidth + 33 + (tools ? 67 : 0);
        int countWidth = w < 362 && tools ? 0 : w < 335 || tools ? 36 : 86;
        search.bounds = new Rect(x, y, w - countWidth - actions - (query.isEmpty() ? 0 : 26), 30);
        search.visible = !empty;
        clear.visible = !query.isEmpty() && !empty;
        clear.bounds = new Rect(search.bounds.right(), y + 1, 25, 28);
        counter = new Rect(area.right() - actions - countWidth, y, countWidth, 30);
        undo.visible = reset.visible = !empty;
        undo.bounds = new Rect(area.right() - resetWidth - 29, y, 29, 30);
        scan.visible = empty || tools;
        scan.bounds = new Rect(area.right() - actions + 4, y, 63, 30);
        reset.bounds = new Rect(area.right() - resetWidth + 4, y, resetWidth - 4, 30);
        scroll.visible = limit() > 0;
        scroll.bounds = new Rect(area.right() - 9, y + HEADER, 9, capacity * step - 5);
        for (int i = 0; i < rows.length; i++) {
            var row = rows[i];
            row.visible = i < capacity && first + i < results().size();
            if (row.visible) row.layout(new Rect(x, y + HEADER + i * step, w - (scroll.visible ? 12 : 0), step - 5));
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        if (draft.active() != null && counter.width > 0) {
            int n = draft.roles()
                .size();
            String count = query.isEmpty() ? n + (counter.width < 60 ? "" : n == 1 ? " group" : " groups")
                : results().size() + " / " + n;
            paint.label(count, counter, Theme.MUTED, Paint.Face.SMALL, Paint.Align.CENTER);
        }
        if (results().isEmpty()) {
            paint.label(
                draft.active() == null ? draft.status() : "No matching groups",
                new Rect(bounds.x, bounds.y + HEADER, bounds.width, step - 5),
                Theme.MUTED,
                Paint.Face.BODY,
                Paint.Align.CENTER);
        }
    }

    private Role group(int row) {
        var list = results();
        return first + row >= list.size() ? null : list.get(first + row);
    }

    private final class Row extends Button {

        private final int index;
        private final Button open;
        private Rect tiles;

        Row(int index) {
            super("", null, () -> select.accept(group(index)));
            this.index = index;
            label = () -> role() == null ? "" : role().name;
            active = () -> draft.active() == role();
            open = add(new Button("Edit", null, () -> {
                draft.select(role());
                edit.run();
            }) {

                @Override
                protected boolean wheel(int x, int y, int steps) {
                    return RecolorGroups.this.wheel(x, y, steps);
                }
            });
            open.centerLabel = true;
            open.face = Paint.Face.SMALL;
            open.padding = 3;
            palette.recolor.addTarget(this, this::role);
        }

        private Role role() {
            return group(index);
        }

        void layout(Rect area) {
            bounds = area;
            Role r = role();
            open.visible = !merging.getAsBoolean() && !r.excluded;
            open.label = () -> r.locked ? "View" : "Edit";
            open.primary = !r.locked && r == draft.active();
            open.help = r.locked ? "View materials · Unlock in Groups to edit" : "Edit materials, mix or gradient";
            open.quiet = !open.primary;
            boolean compact = step < 62;
            open.bounds = new Rect(area.right() - 56, area.y + (compact ? 19 : 24), 49, compact ? 22 : 26);
            int start = area.x + (compact ? 45 : 55);
            int right = open.visible ? open.bounds.x - 6 : area.right() - 8;
            int available = right - start;
            int count = r.excluded ? r.bands.size() : r.size();
            int cols = Math.max(1, Math.min(count, Math.max(24, available - 86) / 26));
            tiles = new Rect(start, open.bounds.y + 1, cols * 26, open.bounds.height - 2);
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            return RecolorGroups.this.wheel(x, y, steps);
        }

        @Override
        protected boolean key(UiKey key, char c, boolean shift, boolean control) {
            if (key == UiKey.UP || key == UiKey.DOWN) {
                selectRelative(key == UiKey.UP ? -1 : 1);
                return true;
            }
            return super.key(key, c, shift, control);
        }

        @Override
        protected void up(Input in, int x, int y) {
            boolean pick = !merging.getAsBoolean() && in.hovered(this) && tiles.contains(x, y);
            super.up(in, x, y);
            if (!pick) return;
            Role r = role();
            if (r == null || r.excluded || r != draft.active()) return;
            int slot = RecolorBlocks.stripIndex(r.size(), tiles.width, x - tiles.x);
            if (slot >= 0) draft.focusMaterial(RecolorBlocks.order(r, slot));
            edit.run();
        }

        @Override
        public String tooltip(int x, int y) {
            Role r = role();
            if (r == null) return "";
            if (merging.getAsBoolean()) return "Merge " + r.name + " into " + draft.active().name;
            if (tiles.contains(x, y) && !r.excluded) {
                int slot = RecolorBlocks.stripIndex(r.size(), tiles.width, x - tiles.x);
                return slot < 0 ? "See all " + r.size() + " materials"
                    : palette.blockName(r.material(RecolorBlocks.order(r, slot)))
                        + (r.locked ? " · Locked · Click to view" : " · Click to edit");
            }
            StringBuilder text = new StringBuilder(r.name + " · Source blocks");
            for (int i = 0; i < Math.min(10, r.bands.size()); i++) {
                var band = r.bands.get(i);
                text.append("\n")
                    .append(palette.blockName(band.source))
                    .append(" · ")
                    .append(band.cells.size());
            }
            if (r.bands.size() > 10) text.append("\nSee all in Blocks");
            return text.toString();
        }

        @Override
        protected void draw(Paint paint, Input in) {
            Role r = role();
            if (r == null) return;
            boolean selected = r == draft.active();
            boolean over = in.hovered(this) || open.visible && in.hovered(open);
            if (over) draft.highlight = r;
            Theme.surface(
                paint,
                bounds,
                selected ? Theme.ACTIVE : over ? Theme.HOVER : Theme.CONTROL,
                selected ? Theme.ACCENT : Theme.LINE);
            if (in.focusVisible(this)) Theme.focus(paint, bounds);
            int x = bounds.x, y = bounds.y, right = bounds.right() - 8;
            if (selected) paint.fill(new Rect(x + 1, y + 3, 3, bounds.height - 6), Theme.ACCENT);
            Material source = palette.resolve(r.bands.get(0).source);
            int side = step < 62 ? 32 : 39;
            if (source != null) paint.image(source.icon, new Rect(x + 9, y + (bounds.height - side) / 2, side, side));
            int blocks = r.count();
            int percent = (int) Math.round(100.0 * blocks / Math.max(1, draft.total()));
            String count = Integer.toString(blocks)
                + (bounds.width < 295 ? "" : "  ·  " + (percent == 0 ? "<1" : percent) + "%");
            int width = paint.measure(count, Paint.Face.SMALL);
            paint.label(
                r.name,
                new Rect(tiles.x, y + 1, right - tiles.x - width - 6, step < 62 ? 18 : 21),
                Theme.TEXT,
                Paint.Face.BODY,
                Paint.Align.LEFT);
            paint.label(
                count,
                new Rect(right - width, y + 1, width, step < 62 ? 18 : 21),
                Theme.MUTED,
                Paint.Face.SMALL,
                Paint.Align.RIGHT);
            RecolorBlocks.strip(paint, palette, r, tiles);
            String detail = r.excluded ? "Excluded"
                : r.locked ? "Locked"
                    : r.pattern() != null ? switch (r.pattern()
                        .direction()) {
                    case MIX -> "Mix";
                    case Y -> "Y gradient";
                    case BASE -> "Follow base";
                    case X -> "X gradient";
                    case Z -> "Z gradient";
                    }
                        : r.size() > 1 ? r.size() + " mapped"
                            : r.output()
                                .equals(r.source()) ? "Original" : palette.blockName(r.output());
            int end = open.visible ? open.bounds.x - 4 : right;
            paint.label(
                detail,
                new Rect(tiles.right() + 5, tiles.y, end - tiles.right() - 5, tiles.height),
                r.excluded ? Theme.DISABLED : r.locked ? Theme.PREVIEW : Theme.MUTED,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
        }
    }
}
