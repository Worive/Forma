package com.worive.forma.client.ui.workspace;

import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialColors;
import com.worive.forma.client.editor.MaterialColors.Sample;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockVariant;

/** A non-modal block picker. Only choosing a tile changes the draft, never the world. */
final class RecolorBrowser extends Widget {

    private static final String[] CHANNELS = { "Hue", "Sat", "Bright" };
    private final EditorState state;
    private final Input input;
    private final MaterialPalette palette;
    private final PaletteGrid grid;
    private final TextField color, search;
    private final Button sample, hover, append, replace, close, catalog, clearSearch;
    private final NumberSlider[] sliders = new NumberSlider[3];
    private final int[] levels = new int[3];
    private final Button[] ramp = new Button[9];
    private final int[] shades = new int[9];
    private Role role;
    private Sample source;
    private BlockVariant lastOutput;
    private Material pending, shown, chosen;
    private boolean restored;
    private boolean allBlocks;
    private boolean live = true;
    private int step = 8, ticks, indexed;
    private long since;
    private final ColorFilters filters;

    RecolorBrowser(EditorState state, Input input, MaterialPalette palette, List<Material> materials,
        TextEdit.Clipboard clipboard) {
        this.state = state;
        this.input = input;
        this.palette = palette;
        grid = new PaletteGrid(materials, this::output, this::choose);
        grid.colorTiles = true;
        grid.available = m -> !m.blockEntity;
        color = add(new TextField(new TextEdit("", 32, s -> true, clipboard), "Hex, RGB or HSB", null, value -> {
            step = 8;
            readColor();
        }, () -> {}, s -> MaterialColors.parse(s) != null));
        color.help = "Paste #cd8436, 205 132 54 or hsb 31 74 80";
        sample = button("Sample", this::sampleOutput);
        sample.help = "Match the current replacement's texture";
        sample.enabled = () -> output() != null && output().sample != null;
        for (int i = 0; i < 3; i++) {
            int channel = i;
            NumberSlider slider = sliders[i] = add(
                new NumberSlider(0, i == 0 ? 360 : 100, () -> levels[channel], value -> {
                    levels[channel] = value;
                    color.set(ColorMath.hex(rgb(-1, 0)));
                    step = source != null && source.rgb() == rgb(-1, 0) ? 4 : 8;
                    refresh();
                }, true));
            slider.rail = (p, x, y, w, filled, tint) -> {
                for (int j = 0; j < w; j += 3)
                    p.fill(new Rect(x + j, y - 6, Math.min(3, w - j), 12), 0xff000000 | rgb(channel, (float) j / w));
                p.border(new Rect(x + filled - 5, y - 8, 11, 16), Theme.WELL);
                p.border(new Rect(x + filled - 4, y - 7, 9, 14), Theme.TEXT);
            };
            slider.help = i == 0 ? "Hue" : i == 1 ? "Saturation" : "Brightness";
        }
        for (int i = 0; i < ramp.length; i++) {
            int index = i;
            ramp[i] = add(new Button("", null, () -> {
                step = index;
                refresh();
            }) {

                @Override
                protected void draw(Paint paint, Input in) {
                    paint.fill(bounds, 0xff000000 | shades[index]);
                    if (step == index || in.hovered(this) || in.focusVisible(this)) {
                        paint.border(bounds, Theme.WELL);
                        paint.border(
                            new Rect(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2),
                            Theme.TEXT);
                    }
                }
            });

        }
        filters = add(new ColorFilters(palette.recolorFilters, this::refresh));
        search = add(
            new TextField(
                new TextEdit("", 80, s -> true, clipboard),
                "Find blocks",
                Icon.SEARCH,
                s -> refresh(),
                () -> {},
                s -> true));
        search.help = "Filter by block name, mod or ID";
        clearSearch = button("", () -> {
            search.set("");
            refresh();
            input.focus(search);
        });
        clearSearch.icon = Icon.CLOSE;
        clearSearch.help = "Clear block search";
        clearSearch.active = () -> true;
        color.step = search.step = direction -> {
            if (grid.count() > 0) {
                grid.previewKeyboard = true;
                input.focus(grid);
            }
        };
        color.enter = search.enter = () -> { if (grid.candidate() != null) choose(grid.candidate()); };
        hover = button("Live preview", () -> {
            live = !live;
            pending = shown = null;
        });
        hover.active = () -> live;
        hover.help = "Preview hovered blocks and keyboard choices before clicking";
        replace = button("Replace", () -> start(false));
        append = button("+ Add", () -> start(true));
        append.active = state.recolor::appending;
        replace.active = () -> !state.recolor.appending();
        append.enabled = replace.enabled = this::editable;
        append.help = "Keep adding materials to this group. Drop a block here to add it once.";
        replace.help = "Replace the selected material. Drop a block here to replace it once.";
        addTarget(append, state.recolor::active);
        replaceTarget(
            replace,
            () -> state.recolor.active()
                .focused());
        close = button("", input::closePopup);
        close.icon = Icon.CLOSE;
        close.help = "Close color browser";
        catalog = button("All blocks", () -> {
            allBlocks = !allBlocks;
            refresh();
        });
        catalog.active = () -> allBlocks;
        catalog.help = "Browse the entire block list without color or shape filters";
        add(grid);
        visible = false;
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.padding = 3;
        b.face = Paint.Face.SMALL;
        b.centerLabel = true;
        return b;
    }

    private Material output() {
        return role == null ? null : palette.resolve(role.output());
    }

    private int rgb(int channel, float position) {
        float h = channel == 0 ? position : levels[0] / 360f;
        float s = channel == 1 ? position : levels[1] / 100f;
        float b = channel == 2 ? position : levels[2] / 100f;
        return ColorMath.hsb(h, channel == 0 ? 1 : s, channel == 0 ? 1 : b);
    }

    private void sampleOutput() {
        Material m = output();
        color.set(m != null && m.sample != null ? ColorMath.hex(m.sample.rgb()) : "");
        step = 8;
        readColor();
    }

    private void readColor() {
        Integer rgb = MaterialColors.parse(color.value());
        if (rgb != null) {
            if (source != null && rgb == source.rgb()) step = 4;
            float[] hsb = ColorMath.toHsb(rgb, levels[0] / 360f);
            for (int i = 0; i < 3; i++) levels[i] = Math.round(hsb[i] * (i == 0 ? 360 : 100));
        }
        refresh();
    }

    void refresh() {
        pending = shown = null;
        Integer target = MaterialColors.parse(color.value());
        String[] terms = search.value()
            .trim()
            .toLowerCase(Locale.ROOT)
            .split("\\s+");
        if (allBlocks || target == null) {
            if (allBlocks || color.value()
                .isBlank()) grid.filter(search.value());
            else grid.ranked(List.of());
            return;
        }
        boolean tonal = source != null && target == source.rgb();
        for (int i = 0; i < 9; i++) {
            shades[i] = source == null ? target
                : tonal
                    ? (i < 4 ? MaterialColors.shade(0, target, i * 2)
                        : MaterialColors.shade(target, 0xffffff, (i - 4) * 2))
                    : MaterialColors.shade(source.rgb(), target, i);
            ramp[i].help = "Match " + ColorMath.hex(shades[i]) + (tonal ? " · Dark to light" : " · Source to target");
        }
        grid.ranked(
            MaterialColors.search(
                palette.catalog(),
                m -> grid.available.test(m) && m.matches(terms),
                source,
                tonal ? shades[step] : target,
                tonal ? 8 : step,
                filters.filters));
    }

    private boolean editable() {
        return role == state.recolor.active() && editable(role);
    }

    private boolean editable(Role group) {
        return group != null && !group.locked
            && !group.excluded
            && state.tool == Tool.RECOLOR
            && state.recolor.task() == null;
    }

    boolean accepts(Material m) {
        return editable(state.recolor.active()) && !m.blockEntity;
    }

    void start(boolean add) {
        if (!editable(state.recolor.active())) return;
        state.recolor.appendMode(add);
        pending = shown = chosen = null;
        if (!visible) input.openPopup(this);
        input.focus(search);
        search.selectAll();
    }

    /** Explicit drops override the current browsing mode. No drop writes to the world. */
    void addTarget(Widget target, Supplier<Role> destination) {
        MaterialPalette.accepting(target, m -> !m.blockEntity && editable(destination.get()), m -> {
            state.recolor.select(destination.get());
            put(m, true);
        });
    }

    void replaceTarget(Widget target, IntSupplier index) {
        MaterialPalette.accepting(target, this::accepts, m -> {
            state.recolor.focusMaterial(index.getAsInt());
            put(m, false);
        });
    }

    void put(Material m, boolean add) {
        if (!accepts(m)) return;
        state.original = state.fillDifferences = false;
        if (add) state.recolor.append(m.block());
        else state.recolor.set(m.block());
        pending = shown = null;
    }

    private void choose(Material m) {
        if (!editable() || m.blockEntity) return;
        put(m, state.recolor.appending());
        // Keep the search anchored while trying neighbors. Palette switches resample automatically.
        lastOutput = role.output();
        chosen = m;
        if (input.popupOpen(this) && !state.recolor.appending()) input.closePopup();
        else input.focus(grid);
    }

    void navigateHistory(boolean undo) {
        state.original = false;
        state.recolor.navigateColor(undo);
        pending = shown = chosen = null;
        // A history shortcut is not a request to preview the tile that still has focus.
        grid.previewKeyboard = false;
        restored = true;
    }

    Material preview(int x, int y, long now) {
        if (!visible || !grid.visible
            || !editable()
            || !live
            || state.original
            || input.popupOpen() && !input.popupOpen(this)
            || input.dragging() != null
            || input.hasCapture()
            || state.targetPreviewIncomplete) {
            pending = shown = null;
            return null;
        }
        if (restored) {
            chosen = grid.at(x, y);
            restored = false;
        }
        Material candidate = grid.previewKeyboard && input.focusVisible(grid) ? grid.candidate() : grid.at(x, y);
        // Staying on a freshly appended tile must not preview a duplicate layer.
        if (candidate != chosen) chosen = null;
        if (candidate == null || candidate == chosen
            || candidate.blockEntity
            || (!state.recolor.appending() && (role.focused() >= 0 || role.bands.size() == 1)
                && candidate.block()
                    .equals(role.output()))) {
            pending = shown = null;
        } else if (candidate != pending) {
            pending = candidate;
            shown = null;
            since = now;
        } else if (now - since >= 140) shown = candidate;
        return shown;
    }

    void tick() {
        if (++ticks % 5 != 0) return;
        int n = 0;
        for (Material m : palette.catalog()) if (m.sample != null) n++;
        if (indexed != n) {
            indexed = n;
            if (color.value()
                .isEmpty() && !input.focused(color)) sampleOutput();
            else refresh();
        }
    }

    void layout(Rect area) {
        bounds = area;
        visible = area.width > 0;
        if (!visible) {
            if (!state.recolor.limiting()) {
                role = null;
                lastOutput = null;
            }
            pending = shown = chosen = null;
            return;
        }
        Role next = state.recolor.active();
        Material original = next == null ? null : palette.resolve(next.source());
        Sample sampleFrom = original == null ? null : original.sample;
        BlockVariant output = next == null ? null : next.output();
        if (next != role || source != sampleFrom || !java.util.Objects.equals(lastOutput, output)) {
            boolean changed = next != role || !java.util.Objects.equals(lastOutput, output);
            lastOutput = output;
            chosen = null;
            role = next;
            source = sampleFrom;
            if (changed || color.value()
                .isEmpty()) sampleOutput();
            else refresh();
        }
        int x = area.x + 10, w = area.width - 20, y = area.y + 38;
        close.visible = input.popupOpen(this);
        close.bounds = new Rect(x + w - 25, area.y + 6, 25, 25);
        int right = close.visible ? close.bounds.x - 3 : x + w;
        append.bounds = new Rect(right - 58, area.y + 6, 58, 25);
        replace.bounds = new Rect(right - 132, area.y + 6, 71, 25);
        boolean shortPanel = area.height < 458;
        color.visible = sample.visible = !allBlocks && !shortPanel;
        color.bounds = new Rect(x + 34, y, w - 110, 28);
        sample.bounds = new Rect(x + w - 72, y, 72, 28);
        if (color.visible) y += 34;
        boolean compact = allBlocks || area.height < 495 || filters.expanded() && area.height < 565;
        for (NumberSlider slider : sliders) {
            slider.layout(new Rect(x + 40, y, w - 40, 25), !compact);
            if (!compact) y += 29;
        }
        boolean gradient = !compact && source != null && MaterialColors.parse(color.value()) != null;
        for (int i = 0; i < 9; i++) {
            int u = w * i / 9;
            ramp[i].bounds = new Rect(x + u, y + 3, w * (i + 1) / 9 - u - 1, 21);
            ramp[i].visible = gradient;
        }
        if (!compact) y += 31;
        clearSearch.visible = !search.value()
            .isEmpty();
        search.bounds = new Rect(x, y, w - 86 - (clearSearch.visible ? 30 : 0), 28);
        clearSearch.bounds = new Rect(search.bounds.right() + 2, y, 28, 28);
        catalog.bounds = new Rect(x + w - 82, y, 82, 28);
        y += 33;
        filters.visible = !allBlocks && !shortPanel;
        if (filters.visible) y = filters.layout(x, y, w, area.bottom() - y - 126, source != null, true);
        hover.bounds = new Rect(x + w - 102, y, 102, 25);
        y += 31;
        grid.bounds = new Rect(x, y, w, area.bottom() - y - 48);
        grid.visible = editable() && grid.bounds.height >= 40;
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.fill(bounds, Theme.PANEL);
        paint.fill(new Rect(bounds.right() - 1, bounds.y, 1, bounds.height), Theme.LINE);
        int x = bounds.x + 10, w = bounds.width - 20;
        paint.label(
            (role == null ? "Choose group"
                : role.name + (!state.recolor.appending() && role.focused() >= 0
                    ? " / " + (RecolorBlocks.order(role, role.focused()) + 1)
                    : "")),
            new Rect(x, bounds.y + 4, replace.bounds.x - x - 5, 29),
            Theme.TEXT,
            w < 260 ? Paint.Face.BODY : Paint.Face.TOOL_TITLE,
            Paint.Align.LEFT);
        Integer rgb = MaterialColors.parse(color.value());
        if (color.visible)
            paint.roundedFill(new Rect(x, color.bounds.y, 28, 28), 3, rgb == null ? Theme.WELL : 0xff000000 | rgb);
        if (sliders[0].visible) for (int i = 0; i < 3; i++) paint.label(
            CHANNELS[i],
            new Rect(x, sliders[i].bounds.y, 40, 25),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
        String status = role == null ? "Scanning…"
            : role.locked ? "Group locked"
                : role.excluded ? "Group excluded" : grid.count() + (grid.count() == 1 ? " match" : " matches");
        paint.label(status, new Rect(x, hover.bounds.y, w - 108, 25), Theme.MUTED, Paint.Face.SMALL, Paint.Align.LEFT);
        if (hover.bounds.bottom() > bounds.bottom() - 40) return;
        Material m = shown != null ? shown : output();
        if (m != null) {
            int y = bounds.bottom() - 40;
            paint.image(m.icon, new Rect(x, y, 32, 32));
            paint.label(
                shown == null ? "Selected" : state.recolor.appending() ? "Preview addition" : "Preview",
                new Rect(x + 40, y - 2, w - 40, 16),
                shown == null ? Theme.MUTED : Theme.PREVIEW,
                Paint.Face.SMALL,
                Paint.Align.LEFT);
            paint.label(m.name, new Rect(x + 40, y + 14, w - 40, 21), Theme.TEXT, Paint.Face.BODY, Paint.Align.LEFT);
        }
    }
}
