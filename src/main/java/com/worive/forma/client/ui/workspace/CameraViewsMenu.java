package com.worive.forma.client.ui.workspace;

import java.util.List;

import com.worive.forma.client.editor.CameraViews;
import com.worive.forma.client.editor.EditorState.CameraView;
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
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;

/** The Camera views popup: save, recall, rename, reorder, update, and delete the world's named views. */
final class CameraViewsMenu extends Widget {

    private static final int ROW = 28;

    private final CameraViews views;
    private final Workspace.Host host;
    private final Input input;
    private final TextField name;
    private final Button save;
    private final Button go;
    private final Button rename;
    private final Button update;
    private final Button up;
    private final Button down;
    private final Button delete;
    private final Button close;
    private final Rows rows = add(new Rows());
    private int selected = -1;
    private boolean confirmDelete;

    CameraViewsMenu(CameraViews views, Workspace.Host host, Input input, TextEdit.Clipboard clipboard) {
        this.views = views;
        this.host = host;
        this.input = input;
        name = add(
            new TextField(
                new TextEdit("", 40, value -> true, clipboard),
                "View name",
                null,
                value -> {},
                () -> {},
                value -> true));
        name.enter = this::save;
        name.step = delta -> rows.choose(selected - delta);
        name.help = "Names a new view, or renames the selected one";
        save = button("Save camera", this::save);
        save.enabled = () -> !host.cameraCaptured();
        save.help = "Save the current camera as a new view";
        go = button("Go", this::go);
        go.primary = true;
        go.enabled = () -> current() != null && current().view()
            .dimension() == host.dimension();
        go.disabledHelp = () -> current() == null ? "Select a view"
            : "Saved in dimension " + current().view()
                .dimension() + "; you are in " + host.dimension();
        rename = button("Rename", this::rename);
        rename.enabled = () -> current() != null && !name.value()
            .isBlank();
        rename.disabledHelp = () -> current() == null ? "Select a view" : "Type the new name first";
        update = button("Update", this::update);
        update.enabled = () -> current() != null && !host.cameraCaptured();
        update.help = "Replace the selected view with the current camera";
        up = button("Up", () -> selected = views.move(selected, -1));
        up.enabled = () -> current() != null && selected > 0;
        down = button("Down", () -> selected = views.move(selected, 1));
        down.enabled = () -> current() != null && selected < views.list()
            .size() - 1;
        delete = button("Delete", this::delete);
        delete.label = () -> confirmDelete ? "Confirm delete" : "Delete";
        delete.danger = true;
        delete.enabled = () -> current() != null;
        close = add(new Button("", Icon.CLOSE, input::closePopup));
        close.quiet = true;
        close.help = "Close camera views";
    }

    private Button button(String label, Runnable action) {
        Button button = add(new Button(label, null, () -> {
            if (!label.equals("Delete")) confirmDelete = false;
            action.run();
        }));
        button.centerLabel = true;
        return button;
    }

    void open() {
        selected = Math.min(
            selected,
            views.list()
                .size() - 1);
        confirmDelete = false;
        input.openPopup(this);
        input.focus(name);
    }

    void layout(int width, int height) {
        int menuWidth = Math.min(380, width - 12);
        int menuHeight = Math.min(400, height - 12);
        bounds = new Rect((width - menuWidth) / 2, (height - menuHeight) / 2, menuWidth, menuHeight);
        int x = bounds.x + 12;
        int inner = bounds.width - 24;
        close.bounds = new Rect(bounds.right() - 34, bounds.y + 6, 26, 24);
        name.bounds = new Rect(x, bounds.y + 36, inner - 108, 26);
        save.bounds = new Rect(bounds.right() - 12 - 104, bounds.y + 36, 104, 26);
        rows.bounds = new Rect(x, bounds.y + 68, inner, bounds.height - 68 - 72);
        int third = (inner - 8) / 3;
        int top = bounds.bottom() - 66;
        int bottom = bounds.bottom() - 34;
        Button[] first = { go, rename, update };
        Button[] second = { up, down, delete };
        for (int i = 0; i < 3; i++) {
            first[i].bounds = new Rect(x + i * (third + 4), top, third, 26);
            second[i].bounds = new Rect(x + i * (third + 4), bottom, third, 26);
        }
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        paint.text("Camera views", bounds.x + 12, bounds.y + 12, Theme.TEXT, true);
    }

    private CameraViews.Named current() {
        List<CameraViews.Named> all = views.list();
        return selected >= 0 && selected < all.size() ? all.get(selected) : null;
    }

    private void save() {
        if (host.cameraCaptured()) return;
        selected = views.add(name.value(), host.saveView());
        name.set("");
        rows.reveal();
    }

    private void go() {
        if (!go.enabled.getAsBoolean()) return;
        host.restoreView(current().view());
        input.closePopup();
    }

    private void rename() {
        if (!rename.enabled.getAsBoolean()) return;
        views.rename(selected, name.value());
        name.set("");
    }

    private void update() {
        if (update.enabled.getAsBoolean()) views.update(selected, host.saveView());
    }

    private void delete() {
        if (current() == null) return;
        confirmDelete = !confirmDelete;
        if (confirmDelete) return;
        views.remove(selected);
        selected = Math.min(
            selected,
            views.list()
                .size() - 1);
    }

    private final class Rows extends Widget {

        private int first;

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            List<CameraViews.Named> all = views.list();
            if (all.isEmpty()) {
                EmptyList.VIEWS.draw(paint, bounds);
                return;
            }
            scrollTo(first);
            int end = Math.min(all.size(), first + page());
            for (int i = first; i < end; i++) {
                CameraViews.Named named = all.get(i);
                CameraView view = named.view();
                boolean here = view.dimension() == host.dimension();
                Rect row = new Rect(bounds.x + 2, bounds.y + 2 + (i - first) * ROW, bounds.width - 4, ROW);
                if (i == selected) paint.fill(row, Theme.ACTIVE);
                else if (input.hovered(this, row)) paint.fill(row, Theme.HOVER);
                String place = (int) Math.floor(view.x()) + ", "
                    + (int) Math.floor(view.y())
                    + ", "
                    + (int) Math.floor(view.z())
                    + (here ? "" : " · dim " + view.dimension());
                int placeWidth = paint.monoWidth(place);
                paint.label(
                    named.name(),
                    new Rect(row.x + 8, row.y, row.width - placeWidth - 28, row.height),
                    here ? Theme.TEXT : Theme.MUTED,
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
            first = Math.max(
                0,
                Math.min(
                    Math.max(
                        0,
                        views.list()
                            .size() - page()),
                    row));
        }

        void reveal() {
            if (selected < first) scrollTo(selected);
            else if (selected >= first + page()) scrollTo(selected - page() + 1);
        }

        void choose(int row) {
            int count = views.list()
                .size();
            if (count == 0) return;
            selected = Math.max(0, Math.min(count - 1, row));
            confirmDelete = false;
            reveal();
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            int row = first + (y - bounds.y - 2) / ROW;
            if (button == 0 && row < views.list()
                .size()) choose(row);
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
                case END -> choose(
                    views.list()
                        .size() - 1);
                case ENTER -> go();
                default -> {
                    return false;
                }
            }
            return true;
        }
    }
}
