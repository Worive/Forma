package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.BuildActions.SavedBuild;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.UiKey;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;

/** Read-only until a reopened preview is applied. */
final class SavedBuilds extends Widget {

    private static final int ROW = 28;
    private final Input input;
    private final BuildActions builds;
    private final EditorState state;
    private final List<Material> materials;
    private final Runnable select;
    private final Workspace.Host host;
    private final Button revise, copy, close;
    private final Rows rows = add(new Rows());
    private List<SavedBuild> all = List.of();
    private int selected;
    private int generation;

    SavedBuilds(Input input, BuildActions builds, EditorState state, List<Material> materials, Runnable select,
        Workspace.Host host) {
        this.input = input;
        this.builds = builds;
        this.state = state;
        this.materials = materials;
        this.select = select;
        this.host = host;
        revise = add(new Button("Reopen", Icon.SHAPE, () -> load(false)));
        copy = add(new Button("Use a copy", Icon.COPY, () -> load(true)));
        copy.help = "Move the copy before applying. Keep the original in place.";
        revise.primary = true;
        revise.enabled = copy.enabled = () -> problem().isEmpty();
        revise.disabledHelp = copy.disabledHelp = this::problem;
        close = add(new Button("", Icon.CLOSE, input::closePopup));
        close.quiet = true;
        close.help = "Close saved builds";
    }

    private String problem() {
        if (builds.busy()) return "Wait for the current edit";
        if (builds.timeline()
            .interrupted()) return "Finish Undo or Redo first";
        if (all.isEmpty()) return "No saved builds";
        if (all.get(selected)
            .anchor() == null) return "Missing material or unsupported version";
        return state.globalMask.active() || state.settleEdits ? "Turn off the mask and settling first" : "";
    }

    void open() {
        int ticket = ++generation;
        all = List.of();
        selected = rows.first = 0;
        input.openPopup(this);
        input.focus(rows);
        builds.browseSaved(materials, list -> { if (input.popupOpen(this) && generation == ticket) all = list; });
    }

    private void load(boolean duplicate) {
        if (!problem().isEmpty()) return;
        int ticket = generation;
        builds.openSaved(
            all.get(selected)
                .id(),
            materials,
            duplicate,
            () -> input.popupOpen(this) && generation == ticket,
            () -> {
                input.closePopup();
                select.run();
            },
            host::frameBox);
    }

    void layout(int width, int height) {
        int w = Math.min(420, width - 12), h = Math.min(308, height - 12);
        bounds = new Rect((width - w) / 2, (height - h) / 2, w, h);
        close.bounds = new Rect(bounds.right() - 34, bounds.y + 6, 26, 24);
        rows.bounds = new Rect(bounds.x + 12, bounds.y + 36, w - 24, h - 80);
        int half = (w - 30) / 2;
        copy.bounds = new Rect(bounds.x + 12, bounds.bottom() - 36, half, 26);
        revise.bounds = new Rect(bounds.x + 18 + half, bounds.bottom() - 36, half, 26);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        paint.text("Saved builds", bounds.x + 12, bounds.y + 12, Theme.TEXT, true);
    }

    private final class Rows extends Widget {

        private int first;

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            if (all.isEmpty()) {
                paint.label(
                    builds.busy() ? "Loading…" : "Place an unclipped shape or path to save it here.",
                    bounds,
                    Theme.MUTED,
                    Face.BODY,
                    Align.CENTER);
                return;
            }
            scrollTo(first);
            int end = Math.min(all.size(), first + page());
            for (int i = first; i < end; i++) {
                SavedBuild named = all.get(i);
                Rect row = new Rect(bounds.x + 2, bounds.y + 2 + (i - first) * ROW, bounds.width - 4, ROW);
                if (i == selected) paint.fill(row, Theme.ACTIVE);
                else if (input.hovered(this, row)) paint.fill(row, Theme.HOVER);
                String place = named.anchor() == null ? ""
                    : named.anchor()
                        .toString();
                int placeWidth = paint.monoWidth(place);
                paint.label(
                    named.label(),
                    new Rect(row.x + 8, row.y, row.width - placeWidth - 28, row.height),
                    named.anchor() != null ? Theme.TEXT : Theme.MUTED,
                    Face.BODY,
                    Align.LEFT);
                paint.label(
                    place,
                    new Rect(row.right() - 8 - placeWidth, row.y, placeWidth, row.height),
                    Theme.MUTED,
                    Face.MONO,
                    Align.RIGHT);
            }
            if (input.focused(this)) Theme.focus(paint, bounds);
        }

        private int page() {
            return Math.max(1, (bounds.height - 4) / ROW);
        }

        private void scrollTo(int row) {
            first = Math.max(0, Math.min(Math.max(0, all.size() - page()), row));
        }

        void reveal() {
            if (selected < first) scrollTo(selected);
            else if (selected >= first + page()) scrollTo(selected - page() + 1);
        }

        void choose(int row) {
            int count = all.size();
            if (count == 0) return;
            selected = Math.max(0, Math.min(count - 1, row));
            reveal();
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            int row = first + (y - bounds.y - 2) / ROW;
            if (button == 0 && row < all.size()) choose(row);
            return false;
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            scrollTo(first - steps);
            return true;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            switch (key) {
                case UP -> choose(selected - 1);
                case DOWN -> choose(selected + 1);
                case HOME -> choose(0);
                case END -> choose(all.size() - 1);
                case ENTER -> load(false);
                default -> {
                    return false;
                }
            }
            return true;
        }
    }
}
