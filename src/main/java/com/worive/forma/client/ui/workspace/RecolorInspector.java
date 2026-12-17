package com.worive.forma.client.ui.workspace;

import java.util.List;
import java.util.function.Consumer;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.RecolorLibrary;
import com.worive.forma.client.editor.RecolorSession;
import com.worive.forma.client.editor.RecolorSession.Area;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.client.editor.RecolorSession.Task;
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
import com.worive.forma.common.core.Cuboid;

final class RecolorInspector extends Widget {

    private final Input input;
    private final EditorState state;
    private final RecolorSession draft;
    int availableHeight;
    private final Button apply, choose, manage, limit;
    private final RecolorGroups groups;
    private final Consumer<String> notice;
    private boolean tools;
    private Rect selection = Rect.EMPTY;
    private final RecolorBlocks blocks;
    private final Button blocksTab, addBlock;
    private final TextField name;
    private final Button lock, exclude, split, merge, isolate, export, family, similar, threshold, rename, finish,
        cancel;
    private boolean merging;
    private int distance = 8;
    private final RecolorPalettes palettes;
    private final RecolorGenerator generator;
    private final Button rolesTab, palettesTab, generateTab;
    private final Button lastPalette, nextPalette, paletteName, saveAs, restore;
    private boolean naming;

    private enum Tab {
        GROUPS,
        BLOCKS,
        PALETTES,
        GENERATE
    }

    private Tab tab = Tab.GROUPS;
    private Role shown;
    private String shownName;

    RecolorInspector(EditorState state, BuildActions builds, MaterialPalette palette, Widget actions, Input input,
        TextEdit.Clipboard clipboard, Consumer<String> notice, Consumer<Tool> selectTool) {
        this.input = input;
        this.notice = notice;
        this.state = state;
        draft = state.recolor;
        rolesTab = tab("Groups", Icon.CATALOG, Tab.GROUPS);
        blocksTab = tab("Blocks", Icon.CUBE, Tab.BLOCKS);
        palettesTab = tab("Palettes", Icon.RECOLOR, Tab.PALETTES);
        generateTab = tab("Generate", Icon.GENERATE, Tab.GENERATE);
        blocksTab.enabled = () -> draft.active() != null;
        blocksTab.help = "Edit this group's individual materials, mix or gradient";
        rolesTab.help = "Choose which parts of the selection to recolor";
        palettesTab.help = "Preview saved palettes or save all groups in this building";
        generateTab.help = "Suggest colors for the building or generate a gradient for one group";
        palettes = new RecolorPalettes(state, input, palette, clipboard, notice, selectTool);
        lastPalette = button("", () -> palettes.cycle(-1));
        lastPalette.icon = Icon.PREVIOUS;
        lastPalette.help = "Previous palette";
        nextPalette = button("", () -> palettes.cycle(1));
        nextPalette.icon = Icon.DISCLOSE;
        nextPalette.help = "Next palette";
        lastPalette.enabled = nextPalette.enabled = () -> draft.active() != null && !draft.library.list()
            .isEmpty();
        paletteName = add(new Button("", null, () -> open(Tab.PALETTES)) {

            @Override
            protected void draw(Paint paint, Input in) {
                Theme.surface(paint, bounds, in.hovered(this) ? Theme.HOVER : Theme.WELL, Theme.LINE);
                if (in.focusVisible(this)) Theme.focus(paint, bounds);
                int x = bounds.x + 7, y = bounds.y + 6;
                if (compactGroups()) {
                    paint.label(
                        palettes.title(),
                        new Rect(x, bounds.y, bounds.width - 30, bounds.height),
                        Theme.TEXT,
                        Paint.Face.SMALL,
                        Paint.Align.LEFT);
                    Icon.CHEVRON.draw(paint, bounds.right() - 19, bounds.y + 7, 13, Theme.MUTED);
                    return;
                }
                int swatches = bounds.width < 162 ? 0
                    : Math.min(
                        draft.roles()
                            .size(),
                        bounds.width < 225 ? 1 : 4);
                for (int i = 0; i < swatches; i++) {
                    Role role = draft.roles()
                        .get(i);
                    var block = role.excluded ? role.source() : role.material(RecolorBlocks.order(role, 0));
                    int width = swatches == 1 ? 28 : 15;
                    RecolorBlocks.texture(paint, palette.resolve(block), new Rect(x, y, width, 28));
                    x += width + 1;
                }
                if (swatches > 0) x += 8;
                int w = bounds.right() - x - (bounds.width < 162 ? 4 : 22);
                var current = draft.currentPalette();
                String title = current == null ? "Working draft" : current.name();
                String detail = current == null
                    ? palettes.count() + (palettes.count() == 1 ? " saved palette" : " saved palettes")
                    : "Palette " + (draft.library.list()
                        .indexOf(current) + 1) + " of " + palettes.count();
                paint.label(title, new Rect(x, bounds.y + 1, w, 20), Theme.TEXT, Paint.Face.BODY, Paint.Align.LEFT);
                paint.label(detail, new Rect(x, bounds.y + 19, w, 18), Theme.MUTED, Paint.Face.SMALL, Paint.Align.LEFT);
                if (bounds.width >= 162) Icon.CHEVRON.draw(paint, bounds.right() - 19, y + 7, 13, Theme.MUTED);
            }
        });
        paletteName.label = palettes::title;
        paletteName.help = "Open saved palettes";
        saveAs = button("Save as", () -> {
            open(Tab.PALETTES);
            naming = true;
        });
        saveAs.enabled = () -> draft.active() != null;
        restore = button("Restore draft", () -> {
            if (draft.hasDraft()) palettes.restoreDraft();
            else {
                state.original = state.fillDifferences = false;
                notice.accept(draft.restoreMatchingColors() ? "Restored unchanged groups" : "No groups still match");
            }
        });
        restore.icon = Icon.UNDO;
        groups = add(new RecolorGroups(draft, palette, input, clipboard, () -> merging, group -> {
            if (!merging) draft.select(group);
            else if (draft.merge(group)) merging = false;
            else notice.accept("Choose another unlocked group");
        }, () -> open(Tab.BLOCKS), () -> palette.recolor.navigateHistory(true), () -> {
            state.original = false;
            draft.reset();
        }, () -> {
            merging = tools = state.original = false;
            draft.rescan();
        }));
        manage = button("Group tools", () -> {
            tools = !tools;
            merging = false;
        });
        manage.active = () -> tools;
        manage.label = () -> manage.bounds.width < 100 ? "" : "Group tools";
        manage.help = "Group tools · Rename, split, merge or select groups and match similar blocks";
        manage.icon = Icon.SETTINGS;
        manage.iconPixels = 14;
        name = add(
            new TextField(
                new TextEdit("", 48, v -> true, clipboard),
                "Group name",
                null,
                v -> {},
                this::rename,
                v -> true));
        rename = button("Rename", this::rename);
        lock = button("Lock", () -> {
            merging = false;
            draft.toggleLock();
        });
        lock.active = () -> draft.active() != null && draft.active().locked;
        lock.label = () -> lock.active.getAsBoolean() ? "Unlock" : "Lock";
        lock.help = "Keep this output through palette changes, generation and reset · Apply still uses it";
        exclude = button("Exclude", () -> {
            draft.active().excluded = !draft.active().excluded;
            draft.invalidate();
        });
        exclude.active = () -> draft.active() != null && draft.active().excluded;
        exclude.help = "Leave these blocks unchanged on Apply";
        Consumer<Area> drawArea = mode -> {
            merging = false;
            state.beginRecolorArea(mode);
            if (draft.limiting()) selectTool.accept(Tool.BOX);
        };
        split = button("Split", () -> drawArea.accept(Area.SPLIT));
        split.help = "Select part of this group to edit separately";
        limit = button("Limit area", () -> drawArea.accept(Area.ONLY_INSIDE));
        limit.help = "Select part of this group to recolor or protect";
        limit.enabled = () -> draft.active() != null && !draft.active().locked && !draft.active().excluded;
        merge = button("Merge", () -> merging = !merging);
        merge.label = () -> merging ? "Cancel" : "Merge";
        merge.active = () -> merging;
        merge.help = "Pick a second row to add to this group";
        isolate = button("Solo", () -> {
            draft.begin(Task.ISOLATE, state.selection);
            state.guides.cutaway.reset(Cuboid.span(state.selection.outlines()));
            state.isolated = true;
        });
        isolate.help = "Isolate this group's original blocks";
        export = button("Select", () -> {
            state.selection.commit(draft.region(), false);
            selectTool.accept(Tool.BOX);
        });
        export.help = "Use these blocks as the normal selection. This exits the draft.";
        family = button("Family", () -> notice.accept(draft.group(palette::resolve, 0) + " related groups merged"));
        family.help = "Merge similar material names, ignoring shape words";
        similar = button(
            "By color",
            () -> notice.accept(draft.group(palette::resolve, distance / 100.0) + " matching groups merged"));
        similar.help = "Merge similar source colors into this group";
        threshold = button("", () -> distance = distance >= 20 ? 4 : distance + 4);
        threshold.label = () -> "± " + distance + "%";
        threshold.help = "OKLab color distance";
        finish = button("Use reference palette", () -> {
            if (draft.reference()
                .active() == null) {
                notice.accept(
                    draft.reference()
                        .status());
                return;
            }
            var sample = RecolorLibrary.capture("Reference", draft.reference());
            draft.restore(state.selection);
            int missing = RecolorLibrary.apply(sample, draft, palette::resolve);
            notice.accept(
                "Sampled " + sample.slots()
                    .size() + " groups · " + missing + " unavailable");
            open(Tab.GROUPS);
        });
        cancel = button("Return to building", () -> {
            state.isolated = false;
            draft.restore(state.selection);
        });
        blocks = add(new RecolorBlocks(state, palette, notice));
        add(palettes);
        generator = add(new RecolorGenerator(state, palette, notice, () -> open(Tab.BLOCKS)));
        choose = button("", () -> palette.recolor.start(false));
        choose.label = () -> draft.active() == null ? "Choose a group"
            : choose.bounds.width < 162 ? "Replace"
                : "Replace · " + palette.blockName(
                    draft.active()
                        .output());
        choose.help = "Replace the selected material in the color browser";
        choose.image = () -> {
            if (draft.active() == null) return null;
            var m = palette.resolve(
                draft.active()
                    .output());
            return m == null ? null : m.icon;
        };
        palette.recolor.replaceTarget(
            choose,
            () -> draft.active()
                .focused());
        addBlock = button("+ Add block", () -> {
            open(Tab.BLOCKS);
            palette.recolor.start(true);
        });
        addBlock.help = "Add materials from the color browser or drop a block here";
        palette.recolor.addTarget(addBlock, draft::active);
        choose.enabled = addBlock.enabled = () -> draft.active() != null && !draft.active().locked
            && !draft.active().excluded;
        choose.active = () -> !draft.appending();
        addBlock.active = draft::appending;
        apply = actions.add(new Button("Apply palette", Icon.RECOLOR, builds::recolor));
        apply.enabled = builds::canRecolor;
        apply.disabledHelp = () -> state.invalidRecolor ? state.targetPreviewStatus
            : state.original ? "Show the preview before applying" : "Choose a replacement first";
        apply.primary = apply.centerLabel = true;
    }

    private void rename() {
        String value = name.value()
            .trim();
        if (draft.active() != null && !value.isEmpty() && !draft.active().name.equals(value)) {
            draft.active().name = value;
            draft.invalidate();
        }
    }

    private Button button(String text, Runnable action) {
        Button b = add(new Button(text, null, action));
        b.centerLabel = true;
        b.face = Paint.Face.SMALL;
        b.padding = 5;
        return b;
    }

    private Button tab(String text, Icon icon, Tab destination) {
        Button b = add(new Button(text, icon, () -> open(destination)) {

            @Override
            protected void draw(Paint paint, Input in) {
                boolean selected = tab == destination;
                boolean enabled = this.enabled.getAsBoolean();
                int color = selected ? Theme.ACCENT : enabled && in.hovered(this) ? Theme.TEXT : Theme.MUTED;
                if (selected || enabled && in.hovered(this))
                    paint.roundedFill(bounds, 2, selected ? Theme.ACTIVE : Theme.HOVER);
                if (selected) paint.fill(new Rect(bounds.x, bounds.bottom() - 2, bounds.width, 2), Theme.ACCENT);
                if (in.focusVisible(this)) Theme.focus(paint, bounds);
                int width = paint.measure(text, Paint.Face.SMALL);
                boolean wide = bounds.width >= 92;
                if (wide) icon.draw(paint, bounds.x + (bounds.width - width - 21) / 2, bounds.y + 8, 15, color);
                paint.label(
                    text,
                    new Rect(bounds.x + (wide ? 21 : 0), bounds.y - 1, bounds.width - (wide ? 21 : 0), bounds.height),
                    enabled ? color : Theme.DISABLED,
                    Paint.Face.SMALL,
                    Paint.Align.CENTER);
            }
        });
        b.active = () -> tab == destination;
        return b;
    }

    private void open(Tab nextTab) {
        merging = false;
        if (nextTab == Tab.PALETTES) palettes.open();
        if (nextTab != Tab.BLOCKS) draft.appendMode(false);
        tab = nextTab;
    }

    boolean apply() {
        return apply.press();
    }

    private boolean compactGroups() {
        return tab == Tab.GROUPS && availableHeight < 365;
    }

    private int headerHeight() {
        return (compactGroups() ? 62 : 88) + (draft.hasDraft() || draft.canRestoreColors() ? 32 : 0);
    }

    private int actionsHeight() {
        return draft.active() == null ? 0 : 78 + (tools ? 134 : 0);
    }

    private int listHeight() {
        return groups.height(availableHeight - headerHeight() - actionsHeight());
    }

    int contentHeight() {
        if (draft.task() != null) return 72;
        return headerHeight() + switch (tab) {
            case PALETTES -> palettes.height();
            case GENERATE -> generator.height();
            case BLOCKS -> blocks.height();
            case GROUPS -> listHeight() + actionsHeight();
        };
    }

    private long countedVersion = -1;
    private int lockedCount;

    String status() {
        if (input.dragging() != null) {
            if (tab == Tab.GENERATE && generator.droppingEndpoints()) return "Drop a block on either gradient endpoint";
            if (input.dragging()
                .payload() instanceof Material)
                return tab == Tab.BLOCKS ? "Drop on a row to replace · Drop on + to add"
                    : "Drop on a group or the selection to add";
            if (tab == Tab.BLOCKS) return "Drop on another row to move this layer";
        }
        if (state.original) return "Original building · choose After to apply";
        if (draft.browsing) return "Preview only · choose a block to keep it";
        if (draft.task() == Task.REFERENCE) return draft.reference()
            .active() == null ? draft.reference()
                .status()
                : draft.reference()
                    .roles()
                    .size() + " reference materials";
        if (draft.task() == Task.ISOLATE) return "Isolated · " + draft.active().name;
        if (merging) return "Choose a group to merge";
        if (draft.appending() && draft.active() != null)
            return "Adding to " + draft.active().name + " · Select a row to replace";
        if (!draft.status()
            .isEmpty()) return draft.status();
        if (countedVersion != draft.version()) {
            countedVersion = draft.version();
            lockedCount = 0;
            for (Role role : draft.roles()) if (role.locked) lockedCount++;
        }
        if (lockedCount > 0) {
            String detail = state.targetPreviewStatus;
            if (detail.isEmpty()) detail = lockedCount == draft.roles()
                .size() ? "Unlock in Groups to edit" : "Only unlocked groups can change";
            return lockedCount + " locked · " + detail;
        }
        if (tab == Tab.GROUPS && draft.active() != null && !apply.enabled.getAsBoolean() && !state.invalidRecolor)
            return "Right-click a block to pick its group";
        return draft.roles()
            .size()
            + (draft.roles()
                .size() == 1 ? " group · " : " groups · ")
            + (state.targetPreviewStatus.isEmpty() ? "Choose a replacement" : state.targetPreviewStatus);
    }

    void layout(int x, int y, int w, boolean show, boolean active, Rect bar) {
        bounds = new Rect(x, y, w, contentHeight());
        visible = show;
        apply.visible = active && draft.task() == null;
        apply.bounds = bar;
        if (!show) {
            draft.highlight = null;
            return;
        }
        boolean normal = draft.task() == null;
        finish.visible = draft.task() == Task.REFERENCE;
        cancel.visible = !normal;
        finish.bounds = new Rect(x, y, w, 27);
        cancel.bounds = new Rect(x, y + (finish.visible ? 32 : 0), w, 27);
        for (Widget child : childrenView())
            if (child != finish && child != cancel) child.visible = normal && tab == Tab.GROUPS;
        rolesTab.visible = blocksTab.visible = palettesTab.visible = generateTab.visible = normal;
        blocks.visible = normal && tab == Tab.BLOCKS;
        generator.visible = normal && tab == Tab.GENERATE;
        palettes.visible = normal && tab == Tab.PALETTES;
        if (!normal) return;
        paletteName.visible = saveAs.visible = true;
        lastPalette.visible = nextPalette.visible = palettes.count() > 0;
        int saveWidth = w < 300 ? 61 : 72;
        int end = x + w - saveWidth - 4;
        int h = compactGroups() ? 27 : 40;
        lastPalette.bounds = new Rect(x, y, 26, h);
        paletteName.bounds = lastPalette.visible ? new Rect(x + 29, y, end - x - 58, h) : new Rect(x, y, end - x, h);
        nextPalette.bounds = new Rect(end - 26, y, 26, h);
        saveAs.bounds = new Rect(end + 4, y, saveWidth, h);
        y += compactGroups() ? 30 : 46;
        restore.visible = draft.hasDraft() || draft.canRestoreColors();
        restore.help = draft.hasDraft() ? "Return to the materials you had before trying saved palettes"
            : "Restore groups whose original blocks and positions still match the last scan";
        if (restore.visible) {
            restore.bounds = new Rect(x, y, w, 26);
            y += 32;
        }
        int i = 0;
        for (Button b : List.of(rolesTab, blocksTab, palettesTab, generateTab)) {
            int u = w * i / 4;
            b.bounds = new Rect(x + u, y, w * ++i / 4 - u, compactGroups() ? 27 : 32);
        }
        y += compactGroups() ? 32 : 42;
        if (tab == Tab.BLOCKS) {
            blocks.layout(x, y, w);
            return;
        }
        if (tab == Tab.GENERATE) {
            generator.layout(x, y, w);
            return;
        }
        if (tab == Tab.PALETTES) {
            palettes.layout(x, y, w);
            if (naming) {
                naming = false;
                palettes.beginSave(input);
            }
            return;
        }
        if (shown != draft.active()) {
            merging = false;
            shownName = draft.active() == null ? "" : draft.active().name;
            name.set(shownName);
            shown = draft.active();
        }
        if (shown != null && !shown.name.equals(shownName) && !input.focused(name)) {
            shownName = shown.name;
            name.set(shownName);
        }
        int height = listHeight();
        groups.layout(new Rect(x, y, w, height), tools);
        y += height + 5;
        for (Button b : List.of(lock, exclude, isolate, choose, addBlock, manage, limit)) b.visible = shown != null;
        for (Widget child : List.of(name, rename, split, merge, export, family, similar, threshold))
            child.visible = tools && shown != null;
        if (shown == null) return;
        selection = new Rect(x, y, w, actionsHeight() - 9);
        int left = x + 5, width = w - 10;
        int gear = w < 324 ? 32 : 109;
        manage.bounds = new Rect(left + width - gear, y + 5, gear, 27);
        int addWidth = w < 300 ? 85 : 96;
        addBlock.bounds = new Rect(manage.bounds.x - addWidth - 4, y + 5, addWidth, 27);
        choose.bounds = new Rect(left, y + 5, addBlock.bounds.x - left - 4, 27);
        isolate.icon = width >= 280 ? Icon.PREVIEW : null;
        if (width >= 280) row(left, y + 37, width, limit, isolate, lock, exclude);
        else {
            // Reserve enough room for both long labels on the narrow inspector.
            int middle = (width - 72 - 59 - 12) / 2;
            limit.bounds = new Rect(left, y + 37, 72, 26);
            isolate.bounds = new Rect(left + 76, y + 37, middle, 26);
            lock.bounds = new Rect(isolate.bounds.right() + 4, y + 37, middle, 26);
            exclude.bounds = new Rect(left + width - 59, y + 37, 59, 26);
        }
        if (!tools) return;
        y += 71;
        name.bounds = new Rect(left, y, width - 78, 27);
        rename.bounds = new Rect(left + width - 74, y, 74, 27);
        row(left, y + 32, width, split, merge, export);
        row(left, y + 94, width, family, similar, threshold);
        for (Button b : List.of(split, merge, family, similar, threshold))
            b.enabled = () -> !shown.locked && !shown.excluded
                && (b == split || draft.roles()
                    .size() > 1);
    }

    private void row(int x, int y, int width, Button... buttons) {
        int step = (width + 4) / buttons.length;
        for (int i = 0; i < buttons.length; i++) buttons[i].bounds = new Rect(x + i * step, y, step - 4, 26);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        draft.highlight = null;
        if (!rolesTab.visible) return;
        paint.fill(new Rect(bounds.x, rolesTab.bounds.bottom() - 1, bounds.width, 1), Theme.LINE);
        if (!groups.visible || shown == null) return;
        Theme.surface(paint, selection, Theme.SECTION, Theme.LINE);
        if (tools) paint.label(
            "Group similar blocks",
            new Rect(selection.x + 8, family.bounds.y - 27, selection.width - 16, 23),
            Theme.MUTED,
            Paint.Face.SMALL,
            Paint.Align.LEFT);
    }
}
