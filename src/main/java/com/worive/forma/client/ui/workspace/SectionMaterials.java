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
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.BuildSection;

/** One row per original variant, even after two outputs become identical. */
final class SectionMaterials extends Widget {

    private static final int PAGE = 5, STEP = 30;
    private final EditorState state;
    private final MaterialPalette palette;
    private final Button previous, next, reset;
    private final Row[] rows = new Row[PAGE];
    private List<BlockVariant> sources = List.of();
    private BuildSection shown;
    private int page, occupied;

    SectionMaterials(EditorState state, MaterialPalette palette) {
        this.state = state;
        this.palette = palette;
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
        for (int i = 0; i < PAGE; i++) rows[i] = new Row();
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
        boolean changed = shown != section || occupied != state.shapeRepeat.occupied();
        if (shown == null || shown.source() != section.source()) {
            page = 0;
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
        occupied = state.shapeRepeat.occupied();
        reset.visible = !section.substitutions()
            .isEmpty();
        reset.bounds = new Rect(x + width - 78, y, 78, 25);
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

    @Override
    protected void draw(Paint paint, Input input) {
        paint.label(
            "Materials",
            new Rect(bounds.x, bounds.y, bounds.width - 80, 26),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
        if (next.visible) paint.label(
            (page * PAGE + 1) + "–" + Math.min((page + 1) * PAGE, sources.size()) + " of " + sources.size(),
            new Rect(bounds.x + 34, next.bounds.y, bounds.width - 68, 26),
            Theme.MUTED,
            Face.SMALL,
            Align.CENTER);
        for (Row row : rows) if (row.pick.visible) {
            if (!input.popupOpen() && (input.hovered(row.pick) || input.focusVisible(row.pick)
                || row.restore.visible && (input.hovered(row.restore) || input.focusVisible(row.restore))))
                state.sectionHighlight = row.source;
            if (row.restore.visible) {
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

        Row() {
            pick = add(
                MaterialPalette.pickerButton(
                    () -> palette.openSectionMaterial(source),
                    () -> output,
                    "",
                    m -> palette.validDesignMaterial(m),
                    m -> state.changeSectionMaterial(source, m.block())));
            pick.face = Face.SMALL;
            restore = add(new Button("", Icon.UNDO, () -> state.changeSectionMaterial(source, source)));
        }

        void bind(BlockVariant key) {
            source = key;
            if (key == null) return;
            original = palette.resolve(key);
            output = palette.resolve(shown.output(key));
            String name = palette.blockName(key);
            count = "×" + ((long) shown.counts()
                .get(key) * occupied);
            pick.help = "Change " + name + " across the group · " + key.registry() + " · " + key.metadata();
            restore.help = "Restore " + name + " in this group";
        }

        void layout(int x, int y, int width) {
            pick.visible = source != null;
            restore.visible = pick.visible && shown.substitutions()
                .containsKey(source);
            restore.bounds = new Rect(x + width - 84, y, 28, 26);
            int inset = restore.visible ? 38 : 0;
            pick.bounds = new Rect(x + inset, y, width - inset - (restore.visible ? 88 : 56), 26);
        }
    }
}
