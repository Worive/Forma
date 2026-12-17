package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.ShapeRepeat;

/** One row per original variant, even after two outputs become identical. */
final class SectionMaterials extends Widget {

    private static final int PAGE = 5, STEP = 30;
    private final EditorState state;
    private final MaterialPalette palette;
    private final Button previous, next, reset, names;
    private boolean naming;
    private final Row[] rows = new Row[PAGE];
    private List<BlockVariant> sources = List.of();
    private BuildSection shown;
    private int page;
    private ShapeRepeat shownRepeat;

    SectionMaterials(EditorState state, MaterialPalette palette, TextEdit.Clipboard clipboard) {
        this.state = state;
        this.palette = palette;
        names = add(new Button("Names", null, () -> naming = !naming));
        names.label = () -> naming ? "Done" : "Names";
        names.active = () -> naming;
        names.face = Face.SMALL;
        names.centerLabel = true;
        names.help = "Edit material role names · Clear a name to show the block again";
        reset = add(new Button("Reset all", null, state::resetSectionMaterials));
        reset.face = Face.SMALL;
        reset.centerLabel = true;
        reset.help = "Restore every material from the original selection";
        previous = add(new Button("", Icon.PREVIOUS, () -> page--));
        next = add(new Button("", Icon.DISCLOSE, () -> page++));
        previous.help = "Previous section materials";
        next.help = "Next section materials";
        previous.enabled = () -> page > 0;
        next.enabled = () -> (page + 1) * PAGE < sources.size();
        for (int i = 0; i < PAGE; i++) rows[i] = new Row(clipboard);
    }

    int height() {
        if (!state.editingSection()) return 0;
        int n = state.section()
            .counts()
            .size();
        return STEP * (1 + Math.min(PAGE, n) + (n > PAGE ? 1 : 0));
    }

    void layout(int x, int y, int width) {
        visible = state.editingSection();
        if (!visible) return;
        bounds = new Rect(x, y, width, height());
        BuildSection section = state.section();
        boolean changed = shown != section || !state.shapeRepeat.equals(shownRepeat);
        if (shown == null || shown.source() != section.source()) {
            page = 0;
            naming = false;
            sources = new ArrayList<>(
                section.counts()
                    .keySet());
            sources.sort(
                (a, b) -> Integer.compare(
                    section.counts()
                        .get(b),
                    section.counts()
                        .get(a)));
        }
        shown = section;
        shownRepeat = state.shapeRepeat;
        reset.visible = !naming && !section.substitutions()
            .isEmpty();
        names.bounds = new Rect(x + width - 64, y, 64, 25);
        reset.bounds = new Rect(x + width - 146, y, 78, 25);
        int top = y + STEP;
        for (int i = 0; i < PAGE; i++) {
            int index = page * PAGE + i;
            Row row = rows[i];
            BlockVariant source = index < sources.size() ? sources.get(index) : null;
            if (changed || !Objects.equals(row.source, source)) row.bind(source);
            row.layout(x, top, width);
            if (source != null) top += STEP;
        }
        previous.visible = next.visible = sources.size() > PAGE;
        previous.bounds = new Rect(x, top, 32, 26);
        next.bounds = new Rect(x + width - 32, top, 32, 26);
    }

    String heading() {
        int count = sources.size();
        return count + (count == 1 ? " material" : " materials");
    }

    @Override
    protected void draw(Paint paint, Input input) {
        paint.label(
            heading(),
            new Rect(bounds.x, bounds.y, bounds.width - (reset.visible ? 150 : 68), 26),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (next.visible) paint.label(
            (page * PAGE + 1) + "–" + Math.min((page + 1) * PAGE, sources.size()) + " of " + sources.size(),
            new Rect(bounds.x + 34, next.bounds.y, bounds.width - 68, 26),
            Theme.MUTED,
            Face.SMALL,
            Align.CENTER);
        for (Row row : rows) if (row.source != null) {
            if (!input.popupOpen() && (input.hovered(row.pick) || input.focusVisible(row.pick)
                || input.hovered(row.name)
                || input.focused(row.name)
                || row.restore.visible && (input.hovered(row.restore) || input.focusVisible(row.restore))))
                state.sectionHighlight = row.source;
            if (naming) {
                paint.image(row.original.icon, new Rect(bounds.x, row.name.bounds.y + 3, 20, 20));
            } else if (row.restore.visible) {
                paint.image(row.original.icon, new Rect(bounds.x, row.pick.bounds.y + 3, 20, 20));
                paint.label(
                    "→",
                    new Rect(bounds.x + 21, row.pick.bounds.y, 16, 26),
                    Theme.MUTED,
                    Face.SMALL,
                    Align.CENTER);
            }
            paint.label(
                row.count,
                new Rect(bounds.right() - 54, row.pick.bounds.y, 54, 26),
                Theme.MUTED,
                Face.SMALL,
                Align.RIGHT);
        }
    }

    private final class Row {

        private BlockVariant source;
        private Material original, output;
        private String count;
        private final Button pick, restore;

        private final TextField name;

        Row(TextEdit.Clipboard clipboard) {
            name = add(
                new TextField(
                    new TextEdit("", BuildSection.MAX_ROLE_LENGTH, BuildSection::validRole, clipboard),
                    "Role name",
                    null,
                    value -> {},
                    this::commit,
                    BuildSection::validRole));
            pick = add(
                MaterialPalette.pickerButton(
                    () -> palette.openSectionMaterial(source),
                    () -> output,
                    "",
                    m -> palette.validDesignMaterial(m),
                    m -> state.changeSectionMaterial(source, m.block())));
            pick.face = Face.SMALL;
            pick.label = () -> shown.roles()
                .getOrDefault(source, output.name);
            restore = add(new Button("", Icon.UNDO, () -> state.changeSectionMaterial(source, source)));
        }

        void commit() {
            if (source == null || shown != state.section()) return;
            state.renameSectionRole(source, name.value());
            name.set(
                state.section()
                    .roles()
                    .getOrDefault(source, ""));
        }

        void bind(BlockVariant key) {
            source = key;
            if (key == null) return;
            original = palette.resolve(key);
            output = palette.resolve(shown.output(key));
            String block = palette.blockName(key);
            name.set(
                shown.roles()
                    .getOrDefault(key, ""));
            name.help = "Name " + block + " · Leave blank to use the block name";
            count = "×" + shown.total(shownRepeat, key);
            pick.help = "Change " + block + " across the group · " + key.registry() + " · " + key.metadata();
            if (shown.roles()
                .containsKey(key)) pick.help += " · " + name.value() + " → " + output.name;
            restore.help = "Restore " + block + " in this group";
        }

        void layout(int x, int y, int width) {
            name.visible = source != null && naming;
            name.bounds = new Rect(x + 26, y, width - 82, 26);
            pick.visible = source != null && !naming;
            restore.visible = pick.visible && shown.substitutions()
                .containsKey(source);
            restore.bounds = new Rect(x + width - 84, y, 28, 26);
            int inset = restore.visible ? 38 : 0;
            pick.bounds = new Rect(x + inset, y, width - inset - (restore.visible ? 88 : 56), 26);
        }
    }
}
