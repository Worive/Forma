package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.GroupPattern;
import com.worive.forma.client.editor.GroupPattern.Direction;
import com.worive.forma.client.editor.GroupPattern.Extent;
import com.worive.forma.client.editor.GroupPattern.Stop;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.client.ui.core.Drag;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** Edit one group's source mappings or ordered textures, keeping the building in view. */
final class RecolorBlocks extends Widget {

    private final EditorState state;
    private final RecolorSession draft;
    private final MaterialPalette palette;
    private final Consumer<String> notice;
    private final Button previous, next, mapped, mix, gradient, add, sort, reverse, replace, up, down;
    private final Button height, base, across, depth, straight, stagger, shuffle, back, forward, all;
    private final Button[] entries = new Button[8], remove = new Button[8];
    private final NumberSlider[] weights = new NumberSlider[8];

    private record Layer(GroupPattern pattern, int index) {}

    private Role role;
    private GroupPattern recipe;
    private final NumberSlider spread, fade;
    private Extent extent;
    private int page;
    private int lastFocus = -1;
    private boolean narrow;
    private Rect sample = Rect.EMPTY, caption = Rect.EMPTY, options = Rect.EMPTY;
    private final Widget ribbon = add(new Widget() {

        private int index(int x) {
            return order(role, stripIndex(role.size(), bounds.width, x - bounds.x));
        }

        @Override
        protected boolean down(Input in, int x, int y, int button) {
            if (button != 0) return false;
            int index = index(x);
            if (index >= 0) {
                draft.focusMaterial(index);
                page = order(role, index) / entries.length;
            }
            return true;
        }

        @Override
        protected void draw(Paint paint, Input in) {
            strip(paint, palette, role, bounds);
            int i = order(role, role.focused()), n = columns(role.size(), bounds.width);
            if (i < 0 || role.excluded || i >= n || (i == n - 1 && role.size() > n)) return;
            int u = i * bounds.width / n, w = (i + 1) * bounds.width / n - u - 1;
            paint.border(new Rect(bounds.x + u, bounds.y, w, bounds.height), Theme.TEXT);
            paint.border(new Rect(bounds.x + u + 1, bounds.y + 1, w - 2, bounds.height - 2), Theme.WELL);
        }

        @Override
        public String tooltip(int x, int y) {
            int i = index(x);
            return i < 0 ? "See all materials below" : palette.blockName(role.material(i)) + " · Click to edit";
        }
    });

    RecolorBlocks(EditorState state, MaterialPalette palette, Consumer<String> notice) {
        this.state = state;
        this.palette = palette;
        this.notice = notice;
        draft = state.recolor;
        previous = arrow(Icon.PREVIOUS, "Previous group", () -> navigate(-1));
        next = arrow(Icon.DISCLOSE, "Next group", () -> navigate(1));
        mapped = button("Mapped", () -> {
            draft.useMapped();
            showResult();
        });
        mapped.help = "Edit each source separately. Keep the mix or gradient while inspecting mappings.";
        mix = button("Mix", () -> direction(Direction.MIX));
        mix.help = "Scatter blocks in weighted proportions";
        gradient = button("Gradient", () -> direction(isGradient() ? recipe.direction() : Direction.Y));
        gradient.help = "Lay the ordered materials across this group";
        height = button("Y", () -> direction(Direction.Y));
        height.help = "Height · Top layer listed first";
        base = button("Follow base", () -> direction(Direction.BASE));
        base.help = "Start at the lowest block of this group in each column. Follows slopes and steps.";
        fade = add(
            new NumberSlider(
                2,
                GroupPattern.MAX_FADE,
                () -> recipe.fadeHeight(),
                value -> change(
                    new GroupPattern(
                        recipe.stops(),
                        recipe.direction(),
                        recipe.clustered(),
                        recipe.seed(),
                        recipe.spread(),
                        value),
                    focus()),
                true));
        fade.help = "Height of the fade in blocks, including the base. Above it the top material continues.";
        across = button("X", () -> direction(Direction.X));
        across.help = "Width · West to east";
        depth = button("Z", () -> direction(Direction.Z));
        depth.help = "Depth · North to south";
        straight = button("", () -> style(false));
        straight.label = () -> isGradient() ? "Straight" : "Scatter";
        stagger = button("", () -> style(true));
        stagger.label = () -> isGradient() ? "Staggered" : "Clusters";
        stagger.help = "Blend adjacent shades in irregular patches, or cluster a weighted mix";
        spread = add(
            new NumberSlider(
                0,
                GroupPattern.MAX_SPREAD,
                () -> recipe.spread(),
                value -> change(
                    new GroupPattern(
                        recipe.stops(),
                        recipe.direction(),
                        true,
                        recipe.seed(),
                        value,
                        recipe.fadeHeight()),
                    focus()),
                true));
        spread.help = "How many blocks neighboring shades can cross a boundary. Zero keeps straight edges.";
        shuffle = button(
            "Shuffle",
            () -> change(
                new GroupPattern(
                    recipe.stops(),
                    recipe.direction(),
                    recipe.clustered(),
                    recipe.seed() + 1,
                    recipe.spread(),
                    recipe.fadeHeight()),
                focus()));
        shuffle.help = "Try another arrangement with the same materials";
        add = button("+ Add block", () -> palette.recolor.start(true));
        add.active = draft::appending;
        add.help = "Add materials from the color browser or drop a block here";
        palette.recolor.addTarget(add, draft::active);
        palette.recolor.addTarget(ribbon, draft::active);
        sort = button("", this::sort);
        sort.label = () -> recipe != null && recipe.direction()
            .vertical() ? "Dark base" : "Dark to light";
        sort.help = "Order by lightness, with the darkest blocks at the bottom of a vertical gradient";
        reverse = button("Reverse", () -> {
            var stops = copy();
            Collections.reverse(stops);
            change(recipe.withStops(stops), stops.size() - 1 - focus());
        });
        replace = button("Replace", () -> palette.recolor.start(false));
        replace.icon = Icon.SAMPLE;
        replace.active = () -> !draft.appending();
        palette.recolor.replaceTarget(replace, () -> role.focused());
        replace.help = "Choose a replacement for the selected row. The color browser also edits this row.";
        up = arrow(Icon.UP, "Move selected layer up", () -> moveBy(-1));
        down = arrow(Icon.DOWN, "Move selected layer down", () -> moveBy(1));
        all = button("Target all", () -> draft.focusMaterial(-1));
        all.help = "The next material choice affects all mapped sources in this group";
        back = arrow(Icon.PREVIOUS, "Previous materials", () -> page--);
        forward = arrow(Icon.DISCLOSE, "Next materials", () -> page++);
        for (int i = 0; i < entries.length; i++) {
            int index = i;
            entries[i] = add(new Button("", null, () -> draft.focusMaterial(slot(index))) {

                @Override
                protected boolean down(Input in, int x, int y, int button) {
                    if (button != 2) return super.down(in, x, y, button);
                    if (recipe != null) remove[index].press();
                    return false;
                }

                @Override
                protected void draw(Paint paint, Input in) {
                    if (role == null) return;
                    int j = slot(index);
                    if (j < 0) return;
                    boolean active = !draft.appending() && (role.focused() == j || role.size() == 1);
                    Theme.surface(
                        paint,
                        bounds,
                        active ? Theme.ACTIVE : in.hovered(this) ? Theme.HOVER : Theme.CONTROL,
                        active ? Theme.ACCENT : Theme.LINE);
                    if (in.focusVisible(this)) Theme.focus(paint, bounds);
                    int left = bounds.x + 5;
                    BlockVariant block = role.material(j);
                    face(paint, palette.resolve(block), new Rect(left, bounds.y + 4, 34, 34));
                    int w = bounds.width - (recipe == null ? 52 : 171);
                    paint.label(
                        palette.blockName(block),
                        new Rect(left + 42, bounds.y + 2, w, 19),
                        Theme.TEXT,
                        Paint.Face.BODY,
                        Paint.Align.LEFT);
                    String detail;
                    if (recipe == null) {
                        var band = role.bands.get(j);
                        detail = band.cells.size() + " from " + palette.blockName(band.source);
                    } else {
                        int weight = recipe.stops()
                            .get(j)
                            .weight();
                        String end = switch (recipe.direction()) {
                            case Y, BASE -> j == 0 ? "Bottom" : j == role.size() - 1 ? "Top" : "";
                            case X -> j == 0 ? "West" : j == role.size() - 1 ? "East" : "";
                            case Z -> j == 0 ? "North" : j == role.size() - 1 ? "South" : "";
                            case MIX -> "";
                        };
                        int total = recipe.totalWeight();
                        long percent = Math.round(100.0 * weight / total);
                        detail = (end.isEmpty() ? Integer.toString(order(role, j) + 1) : end) + "  ·  "
                            + (percent == 0 ? "<1" : percent == 100 && weight < total ? ">99" : percent)
                            + "%";
                        // A separate well keeps the controls legible on both selected and hovered rows.
                        paint.roundedFill(new Rect(bounds.right() - 119, bounds.y + 4, 115, 34), 4, Theme.WELL);
                        int bar = Math.max(1, (int) Math.round((bounds.width - 126) * (double) weight / total));
                        paint.fill(new Rect(bounds.x + 3, bounds.bottom() - 3, bar, 2), Theme.ACCENT);
                    }
                    paint.label(
                        detail,
                        new Rect(left + 42, bounds.y + 21, w, 18),
                        Theme.MUTED,
                        Paint.Face.SMALL,
                        Paint.Align.LEFT);
                }
            });
            Button entry = entries[i];
            entry.dragSource = () -> {
                if (recipe == null || role.locked || role.excluded) return null;
                int j = slot(index);
                Material m = palette.resolve(role.material(j));
                return new Drag(new Layer(recipe, j), m == null ? null : m.icon, palette.blockName(role.material(j)));
            };
            entry.dropAccepts = drag -> drag.payload() instanceof Layer layer
                ? layer.pattern == recipe && layer.index != slot(index) && !role.locked && !role.excluded
                : drag.payload() instanceof Material m && palette.recolor.accepts(m);
            entry.dropped = drag -> {
                int j = slot(index);
                if (drag.payload() instanceof Layer layer) move(layer.index, j);
                else {
                    draft.focusMaterial(j);
                    palette.recolor.put((Material) drag.payload(), false);
                }
            };
            weights[i] = add(
                new NumberSlider(
                    1,
                    99,
                    () -> recipe.stops()
                        .get(slot(index))
                        .weight(),
                    value -> weight(slot(index), value),
                    false));
            weights[i].help = "Relative weight";
            remove[i] = arrow(Icon.CLOSE, "Remove this layer · Middle-click its row", () -> delete(slot(index)));
            remove[i].disabledHelp = () -> role.size() == 1 ? "A pattern needs at least one block"
                : "Group unavailable";
        }
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.face = Paint.Face.SMALL;
        b.padding = 3;
        b.centerLabel = true;
        return b;
    }

    private Button arrow(Icon icon, String help, Runnable action) {
        Button b = button("", action);
        b.icon = icon;
        b.help = help;
        return b;
    }

    private static void face(Paint paint, Material m, Rect area) {
        if (m == null) {
            paint.fill(area, Theme.DISABLED);
            return;
        }
        paint.materialFace(m.icon, area);
    }

    private static int columns(int count, int width) {
        return Math.max(1, Math.min(count, width / 24));
    }

    static int stripIndex(int count, int width, int offset) {
        if (offset < 0 || offset >= width) return -1;
        int n = columns(count, width);
        int i = ((offset + 1) * n - 1) / width;
        return n < count && i == n - 1 ? -1 : i;
    }

    static void strip(Paint paint, MaterialPalette palette, Role role, Rect area) {
        int count = role.excluded ? role.bands.size() : role.size();
        int n = columns(count, area.width);
        for (int i = 0; i < n; i++) {
            int start = area.width * i / n;
            Rect tile = new Rect(area.x + start, area.y, area.width * (i + 1) / n - start - 1, area.height);
            if (i == n - 1 && n < count) {
                paint.label("+" + (count - i), tile, Theme.TEXT, Paint.Face.SMALL, Paint.Align.CENTER);
                break;
            }
            Material m = palette.resolve(role.excluded ? role.bands.get(i).source : role.material(order(role, i)));
            texture(paint, m, tile);
        }
    }

    static void texture(Paint paint, Material m, Rect tile) {
        paint.pushClip(tile);
        for (int x = tile.x; x < tile.right(); x += tile.height)
            face(paint, m, new Rect(x, tile.y, tile.height, tile.height));
        paint.popClip();
        if (m != null && m.sample != null)
            paint.fill(new Rect(tile.x, tile.bottom() - 4, tile.width, 4), 0xff000000 | m.sample.rgb());
    }

    private boolean isGradient() {
        return recipe != null && recipe.direction() != Direction.MIX;
    }

    private int focus() {
        return Math.max(0, role.focused());
    }

    /** Converts either way between screen order and recipe order. Y recipes are stored bottom first. */
    static int order(Role group, int index) {
        if (index < 0 || index >= group.size()) return -1;
        return group.pattern() != null && group.pattern()
            .direction()
            .vertical() ? group.size() - 1 - index : index;
    }

    private int slot(int row) {
        return order(role, page * entries.length + row);
    }

    private List<Stop> copy() {
        return new ArrayList<>(recipe.stops());
    }

    private void navigate(int delta) {
        int index = Math.floorMod(
            draft.roles()
                .indexOf(role) + delta,
            draft.roles()
                .size());
        draft.select(
            draft.roles()
                .get(index));
    }

    private void showResult() {
        state.original = state.fillDifferences = false;
    }

    private void change(GroupPattern pattern, int index) {
        if (role != draft.active()) return;
        showResult();
        draft.pattern(pattern, index);
    }

    private void direction(Direction direction) {
        GroupPattern base = draft.lastPattern();
        if (base == null) base = GroupPattern.from(role, direction);
        change(
            new GroupPattern(base.stops(), direction, base.clustered(), base.seed(), base.spread(), base.fadeHeight()),
            Math.min(
                focus(),
                base.stops()
                    .size() - 1));
    }

    private void style(boolean clustered) {
        change(
            new GroupPattern(
                recipe.stops(),
                recipe.direction(),
                clustered,
                recipe.seed(),
                recipe.spread(),
                recipe.fadeHeight()),
            focus());
    }

    private void weight(int index, int value) {
        var stops = copy();
        stops.set(
            index,
            new Stop(
                stops.get(index)
                    .block(),
                value));
        change(recipe.withStops(stops), index);
    }

    private void delete(int index) {
        var stops = copy();
        stops.remove(index);
        int next = focus();
        if (index < next || index == next && next == stops.size()) next--;
        change(recipe.withStops(stops), next);
    }

    private void moveBy(int offset) {
        int row = order(role, focus());
        move(focus(), order(role, row + offset));
    }

    private void move(int from, int to) {
        var stops = copy();
        stops.add(to, stops.remove(from));
        change(recipe.withStops(stops), to);
    }

    private void sort() {
        var stops = copy();
        for (Stop stop : stops) {
            Material m = palette.resolve(stop.block());
            if (m == null || m.sample == null) {
                notice.accept("Wait for texture colors or move unindexed blocks manually");
                return;
            }
        }
        Stop selected = stops.get(focus());
        stops.sort(Comparator.comparingDouble(s -> palette.resolve(s.block()).sample.lab()[0]));
        change(recipe.withStops(stops), stops.indexOf(selected));
    }

    int height() {
        Role group = draft.active();
        if (group == null) return 32;
        int n = group.size();
        GroupPattern pattern = group.pattern();
        int height = 145 + Math.min(entries.length, n) * 46 + (n > entries.length ? 32 : 0);
        if (n > 1) height += 31;
        if (pattern == null) return height;
        boolean gradient = pattern.direction() != Direction.MIX;
        if (pattern.direction() == Direction.BASE) height += 32;
        return height + (n > 1 ? 34 : 0) + (gradient ? 142 : 112) + (gradient && pattern.clustered() ? 32 : 0);
    }

    private void row(int x, int y, int w, Button... items) {
        for (int i = 0; i < items.length; i++) {
            int u = (w + 4) * i / items.length;
            items[i].bounds = new Rect(x + u, y, (w + 4) * (i + 1) / items.length - u - 4, 26);
        }
    }

    void layout(int x, int y, int w) {
        bounds = new Rect(x, y, w, height());
        Role current = draft.active();
        if (current == null) {
            visible = false;
            return;
        }
        if (role != current || recipe != current.pattern()) {
            role = current;
            recipe = role.pattern();
            extent = recipe == null ? null : recipe.extent(role);
            page = order(role, focus()) / entries.length;
            if (recipe == null && !draft.appending() && role.focused() < 0 && role.size() > 1) draft.focusMaterial(0);
        }
        if (lastFocus != role.focused()) page = order(role, focus()) / entries.length;
        lastFocus = role.focused();
        narrow = w < 310;
        boolean editable = !role.locked && !role.excluded;
        previous.visible = next.visible = draft.roles()
            .size() > 1;
        previous.bounds = new Rect(x + w - 61, y + 6, 28, 29);
        next.bounds = new Rect(x + w - 29, y + 6, 28, 29);
        y += 48;
        row(x, y, w, mapped, mix, gradient);
        mapped.active = () -> recipe == null;
        mix.active = () -> recipe != null && !isGradient();
        gradient.active = this::isGradient;
        for (Button b : List
            .of(mapped, mix, gradient, add, straight, stagger, height, base, across, depth, replace, all))
            b.enabled = () -> editable;
        y += 32;
        all.visible = recipe == null && role.size() > 1;
        all.active = () -> !draft.appending() && role.focused() < 0;
        if (all.visible) row(x, y, w, replace, add, all);
        else row(x, y, w, replace, add);
        y += 33;
        ribbon.visible = !role.excluded && role.size() > 1;
        if (role.size() > 1) {
            ribbon.bounds = new Rect(x, y, w, 25);
            y += 31;
        }
        caption = new Rect(x, y, w, 25);
        y += 26;
        back.visible = forward.visible = role.size() > entries.length;
        page = Math.min(page, (role.size() - 1) / entries.length);
        if (back.visible) {
            back.bounds = new Rect(x, y, 29, 26);
            forward.bounds = new Rect(x + w - 29, y, 29, 26);
            back.enabled = () -> page > 0;
            forward.enabled = () -> (page + 1) * entries.length < role.size();
            y += 32;
        }
        for (int i = 0; i < entries.length; i++) {
            int j = slot(i);
            entries[i].visible = j >= 0;
            weights[i].visible = remove[i].visible = entries[i].visible && recipe != null;
            if (j < 0) continue;
            entries[i].bounds = new Rect(x, y, w, 42);
            entries[i].label = () -> palette.blockName(role.material(j));
            entries[i].help = palette.blockName(role.material(j)) + (recipe == null ? " · Click to target this material"
                : " · Click to replace · Drag to reorder · Middle-click to remove");
            weights[i].layout(new Rect(x + w - 117, y + 7, 81, 28), recipe != null);
            weights[i].enabled = () -> editable;
            remove[i].bounds = new Rect(x + w - 33, y + 7, 27, 28);
            remove[i].iconColor = editable && role.size() > 1 ? Theme.INVALID : Theme.DISABLED;
            remove[i].enabled = () -> editable && role.size() > 1;
            y += 46;
        }
        base.visible = height.visible = across.visible = depth.visible = isGradient();
        straight.visible = stagger.visible = shuffle.visible = recipe != null;
        sort.visible = reverse.visible = up.visible = down.visible = recipe != null && role.size() > 1;
        fade.visible = false;
        spread.visible = isGradient() && recipe.clustered();
        if (recipe == null) return;
        if (sort.visible) {
            row(x, y + 2, w - 64, sort, reverse);
            reverse.enabled = sort.enabled = () -> editable;
            up.enabled = () -> editable && order(role, focus()) > 0;
            down.enabled = () -> editable && order(role, focus()) + 1 < role.size();
            up.bounds = new Rect(x + w - 60, y + 2, 28, 26);
            down.bounds = new Rect(x + w - 28, y + 2, 28, 26);
            y += 34;
        }
        options = new Rect(x, y + 3, w, bounds.bottom() - y - 10);
        int sw = narrow ? 63 : Math.min(148, w / 3);
        y += 34;
        int side = x + sw + 15, right = w - sw - 22;
        sample = new Rect(x + 7, y, sw, isGradient() ? 90 : 59);
        if (isGradient()) {
            int baseWidth = Math.min(106, right / 2);
            row(side, y, right - baseWidth - 4, height, across, depth);
            base.bounds = new Rect(side + right - baseWidth, y, baseWidth, 26);
            base.label = () -> baseWidth < 86 ? "Base" : "Follow base";
            base.active = () -> recipe.direction() == Direction.BASE;
            height.label = () -> right < 340 ? "Y" : "Height Y";
            across.label = () -> right < 340 ? "X" : "Width X";
            depth.label = () -> right < 340 ? "Z" : "Depth Z";
            height.active = () -> recipe.direction() == Direction.Y;
            across.active = () -> recipe.direction() == Direction.X;
            depth.active = () -> recipe.direction() == Direction.Z;
            y += 31;
        }
        row(side, y, right, straight, stagger);
        straight.active = () -> !recipe.clustered();
        stagger.active = () -> recipe.clustered();
        shuffle.bounds = new Rect(side, y + 32, right, 26);
        shuffle.visible = !isGradient() || recipe.clustered();
        shuffle.enabled = () -> editable;
        spread.enabled = () -> editable;
        fade.visible = recipe.direction() == Direction.BASE;
        fade.enabled = () -> editable;
        if (fade.visible) {
            fade.layout(new Rect(x + 110, y + 65, w - 117, 26), true);
            y += 32;
        }
        if (spread.visible) spread.layout(new Rect(x + 110, y + 65, w - 117, 26), true);
    }

    private String span() {
        return switch (recipe.direction()) {
            case MIX -> "Weighted mix";
            case Y -> "Top to bottom";
            case BASE -> "From each column base";
            case X -> "West to east";
            case Z -> "North to south";
        };
    }

    @Override
    protected void draw(Paint paint, Input in) {
        if (role == null) return;
        int x = bounds.x, y = bounds.y, w = bounds.width;
        int right = previous.visible ? w - 112 : w - 48;
        Material source = palette.resolve(role.source());
        if (source != null) paint.image(source.icon, new Rect(x + 2, y + 1, 38, 38));
        paint.label(role.name, new Rect(x + 47, y, right, 21), Theme.TEXT, Paint.Face.TOOL_TITLE, Paint.Align.LEFT);
        String context = previous.visible ? "Group " + (draft.roles()
            .indexOf(role) + 1)
            + " of "
            + draft.roles()
                .size()
            + "  ·  " : "";
        paint.label(
            context + role.count() + " blocks",
            new Rect(x + 47, y + 20, right, 21),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);

        if (recipe != null) {
            Theme.surface(paint, options, Theme.SECTION, Theme.LINE);
            drawSample(paint);
            int length = extent.max() - extent.min() + 1;
            String detail = !isGradient() ? "Weighted mix"
                : length == 1 ? "One layer · try a different axis" : span() + "  ·  " + length + " layers";
            paint.label(
                detail,
                new Rect(x + 9, options.y + 2, w - 18, 24),
                isGradient() && length == 1 ? Theme.PREVIEW : Theme.TEXT,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            if (fade.visible) paint.label(
                "Fade (blocks)",
                new Rect(x + 8, fade.bounds.y, 100, 26),
                Theme.TEXT,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            if (spread.visible) paint.label(
                "Spread (blocks)",
                new Rect(x + 8, spread.bounds.y, 100, 26),
                Theme.TEXT,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            if (!shuffle.visible)
                paint.label("Even bands", shuffle.bounds, Theme.MUTED, Paint.Face.SMALL, Paint.Align.CENTER);
        }
        String label = recipe == null ? "Source mappings" : isGradient() ? "Layers" : "Materials";
        label += "  ·  " + role.size();
        if (role.size() == 1 && (draft.appending() || recipe != null)) label = "Pick another block";
        if (role.excluded || role.locked)
            label = role.excluded ? "Excluded · enable in Groups" : "Locked · unlock in Groups";
        boolean weighted = recipe != null && !role.excluded && !role.locked;
        paint.label(
            label,
            weighted ? new Rect(x, caption.y, w - 120, caption.height) : caption,
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
        if (weighted) paint.label(
            "Weight",
            new Rect(x + w - 117, caption.y, 81, caption.height),
            Theme.TEXT,
            Paint.Face.SMALL,
            Paint.Align.CENTER);
        if (back.visible) paint.label(
            (page * entries.length + 1) + "–"
                + Math.min((page + 1) * entries.length, role.size())
                + " of "
                + role.size(),
            new Rect(x + 32, back.bounds.y, w - 64, 26),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.CENTER);
    }

    private void drawSample(Paint paint) {
        int columns = Math.max(6, sample.width / 11), rows = 8;
        boolean vertical = recipe.direction()
            .vertical();
        boolean sloped = recipe.direction() == Direction.BASE;
        int layers = sloped ? recipe.fadeHeight() : vertical ? rows : columns;
        var sampler = recipe.sampler(new Extent(0, layers - 1));
        for (int j = 0; j < rows; j++) for (int i = 0; i < columns; i++) {
            int x = i * sample.width / columns, y = j * sample.height / rows;
            int level = rows - j - 1;
            if (sloped) {
                level -= 3 * i / columns;
                if (level < 0) continue;
                level = Math.round(level * (layers - 1) / 5f);
            }
            BlockPos point = recipe.direction() == Direction.Z ? new BlockPos(0, rows - j - 1, i)
                : new BlockPos(i, level, 0);
            int k = sampler.applyAsInt(point);
            face(
                paint,
                palette.resolve(role.material(k)),
                new Rect(
                    sample.x + x,
                    sample.y + y,
                    (i + 1) * sample.width / columns - x,
                    (j + 1) * sample.height / rows - y));
        }
    }
}
