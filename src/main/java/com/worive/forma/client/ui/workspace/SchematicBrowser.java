package com.worive.forma.client.ui.workspace;

import java.io.IOException;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SchematicImport.MaterialKey;
import com.worive.forma.client.editor.SchematicImport.Source;
import com.worive.forma.client.editor.SchematicRepeat;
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
import com.worive.forma.client.ui.workspace.Workspace.Schematic;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockVariant;

/** The Schematics popup: find, load, and delete schematic files, and save the clipboard as one. */
final class SchematicBrowser extends Widget {

    private static final int CARD_WIDTH = 124;
    private static final int CARD_HEIGHT = 132;
    private static final int THUMBNAIL = 80;
    private static final String ALL_FOLDERS = "All folders";
    private static final String ALL_TAGS = "All tags";
    private static final String ALL_MODS = "All mods";
    private static final String PROTECTION = "Architecture only · Devices protected";

    private final Workspace.Host host;
    private final BuildActions builds;
    private final Input input;
    private final Toasts toasts;
    private final NumberFormat numbers;
    private final SimpleDateFormat dates = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
    private final TextField search;
    private final TextField name;
    private final TextField tags;
    private final TextField author;
    private final TextField description;
    private final Button folders;
    private final Button favorites;
    private final Button favorite;
    private final Button preview;
    private final Button history;
    private String folder = "";
    private String reselect;
    private boolean favoritesOnly;
    private final Button tagFilter;
    private final Button modFilter;
    private final Button save;
    private final Button confirm;
    private String pendingOverwrite;
    private boolean saving;
    private final Button load;
    private final Button delete;
    private final Button close;
    private final Button openFolder;
    private final Cards rows = add(new Cards());
    private final ImportReview review;
    private List<Schematic> all = List.of();
    private List<Schematic> matches;
    private String matchedQuery;
    private Future<List<Schematic>> scan;
    private String listError = "";
    private int selected = -1;
    private Schematic pendingDelete;
    private Rect libraryBounds = Rect.EMPTY;
    private final Button trash;
    private final Button moveToTrash;
    private final Button cancelDelete;
    private boolean inTrash;
    private String tag = "";
    private String mod = "";

    /** Receives the chosen schematic instead of the clipboard, while picking one to scatter. */
    private BiConsumer<String, BlockClipboard> picking;

    SchematicBrowser(Workspace.Host host, BuildActions builds, Input input, TextEdit.Clipboard clipboard, Toasts toasts,
        NumberFormat numbers, MaterialPalette palette, Runnable returnAfterPicking) {
        this.host = host;
        this.builds = builds;
        this.input = input;
        this.toasts = toasts;
        this.numbers = numbers;
        search = add(
            new TextField(
                new TextEdit("", 64, value -> true, clipboard),
                "Search schematics",
                Icon.SEARCH,
                value -> filtered(),
                () -> {},
                value -> true));
        search.enter = this::load;
        search.step = delta -> rows.choose(selected - delta * rows.columns());
        folders = add(new Button(ALL_FOLDERS, null, () -> {
            folder = next(folders(), folder);
            filtered();
        }));
        folders.label = () -> folder.isEmpty() ? ALL_FOLDERS : folder;
        folders.arrow = true;
        folders.help = "Filter by folder, including its subfolders";
        favorites = add(new Button("Favorites", Icon.STAR, () -> {
            favoritesOnly = !favoritesOnly;
            filtered();
        }));
        favorites.active = () -> favoritesOnly;
        favorites.quiet = true;
        tagFilter = add(new Button(ALL_TAGS, null, () -> {
            tag = next(tags(), tag);
            filtered();
        }));
        tagFilter.label = () -> tag.isEmpty() ? ALL_TAGS : "#" + tag;
        tagFilter.arrow = true;
        tagFilter.help = "Show schematics with this tag";
        modFilter = add(new Button(ALL_MODS, null, () -> {
            mod = next(mods(), mod);
            filtered();
        }));
        modFilter.label = () -> mod.isEmpty() ? ALL_MODS : mod;
        modFilter.arrow = true;
        modFilter.help = "Show schematics that use blocks of this mod";
        name = add(
            new TextField(
                new TextEdit("", 256, value -> true, clipboard),
                "Folder/name",
                null,
                value -> {},
                () -> {},
                value -> value.isEmpty() || validSave(value)));
        name.enter = this::save;
        name.help = "Use / to create subfolders, for example Town/Clock tower";
        tags = add(
            new TextField(
                new TextEdit("", 128, value -> true, clipboard),
                "Tags, comma separated",
                null,
                value -> {},
                () -> {},
                value -> true));
        tags.enter = this::save;
        tags.help = "Tags to filter the library by";
        author = add(
            new TextField(
                new TextEdit("", 64, value -> true, clipboard),
                "Author",
                null,
                value -> {},
                () -> {},
                value -> true));
        author.enter = this::save;
        author.help = "Who made this schematic";
        description = add(
            new TextField(
                new TextEdit("", 256, value -> true, clipboard),
                "Description",
                null,
                value -> {},
                () -> {},
                value -> true));
        description.enter = this::save;
        description.help = "Kept in <name>.forma.json beside the schematic, with the tags, author, and a thumbnail";
        save = add(new Button("Save", Icon.COPY, this::save));
        save.centerLabel = true;
        save.primary = true;
        confirm = add(
            new Button(
                "Confirm overwrite",
                null,
                () -> {
                    if (name.value()
                        .equals(pendingOverwrite)) write(true);
                }));
        confirm.centerLabel = true;
        confirm.danger = true;
        confirm.help = "Archive this version and replace it with the clipboard";
        save.label = () -> exists(name.value()) ? "Review…" : "Save";
        save.enabled = () -> scan == null && builds.clipboard() != null && validSave(name.value());
        save.disabledHelp = () -> builds.clipboard() == null ? "Copy a selection first"
            : "Use a name or folder/name without an extension";
        favorite = add(new Button("", Icon.STAR, this::favorite));
        favorite.enabled = () -> current() != null;
        favorite.active = () -> current() != null && current().favorite();
        favorite.help = "Toggle favorite";
        preview = add(new Button("Preview", Icon.PREVIEW, () -> load(true)));
        preview.centerLabel = true;
        preview.help = "Inspect in 3D, swap materials or repeat this build";
        history = add(new Button("History", Icon.CLOCK, this::history));
        history.centerLabel = true;
        history.enabled = () -> current() != null && current().versioned() && !builds.busy();
        history.help = "Preview and recover earlier saves";
        history.disabledHelp = () -> "No earlier saves";
        load = add(new Button("Load", Icon.CLIPBOARD, this::load));
        load.primary = true;
        load.centerLabel = true;
        load.enabled = () -> current() != null && (inTrash || current().error()
            .isEmpty()) && !builds.busy();
        preview.enabled = load.enabled;
        load.label = () -> inTrash ? "Restore" : picking == null ? "Load" : "Add";
        delete = add(new Button("Delete", null, this::delete));
        delete.centerLabel = true;
        trash = add(new Button("Trash", null, () -> switchTrash(!inTrash)));
        trash.centerLabel = true;
        trash.label = () -> inTrash ? "Library" : "Trash";
        moveToTrash = add(new Button("Move to Trash", null, this::confirmDelete));
        moveToTrash.centerLabel = true;
        moveToTrash.danger = true;
        cancelDelete = add(new Button("Cancel", null, this::cancelDelete));
        cancelDelete.centerLabel = true;
        delete.danger = true;
        delete.enabled = () -> current() != null;
        review = add(new ImportReview(palette, returnAfterPicking));
        openFolder = add(new Button("Open folder", null, () -> {
            try {
                host.openSchematicsFolder();
            } catch (IOException exception) {
                toasts.push(Toasts.Kind.ERROR, "Could not open folder · " + message(exception), null, null);
            }
        }));
        openFolder.centerLabel = true;
        openFolder.help = "Open the schematics folder in your file manager";
        close = add(new Button("", Icon.CLOSE, input::closePopup));
        close.quiet = true;
        close.help = "Close schematics";
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, bounds, Theme.ISLAND_CORNER, Theme.PANEL, Theme.LINE);
        if (review.visible) return;
        paint.label(
            pendingDelete != null ? "Move to Trash?"
                : inTrash ? "Schematic trash" : saving ? "Save schematic" : "Schematics",
            new Rect(bounds.x + 12, bounds.y, bounds.width - 56, 36),
            Theme.TEXT,
            Face.DIALOG_TITLE,
            Align.LEFT);
        if (pendingDelete != null) {
            int y = cancelDelete.bounds.y - 78;
            paint.label(
                moveToTrash.help,
                new Rect(bounds.x + 14, y, bounds.width - 28, 24),
                Theme.TEXT,
                Face.BODY,
                Align.CENTER);
            paint.label(
                "Restore this build and its notes from Trash.",
                new Rect(bounds.x + 14, y + 28, bounds.width - 28, 22),
                Theme.MUTED,
                Face.SMALL,
                Align.CENTER);
            return;
        }
        if (saving) {
            for (TextField field : List.of(name, tags, author, description)) paint.smallText(
                field == name ? "Name or folder/name"
                    : field == tags ? "Tags" : field == author ? "Author" : "Description",
                field.bounds.x,
                field.bounds.y - 17,
                Theme.TEXT);
            boolean taken = exists(name.value());
            String note = !listError.isEmpty() ? listError
                : scan != null ? "Checking existing files…"
                    : builds.clipboard() == null ? "Copy a selection to save it as a schematic"
                        : taken ? "A schematic with this name exists" : "Save the clipboard as a schematic";
            paint.label(
                note,
                new Rect(name.bounds.x, bounds.y + 38, bounds.width - 24, 18),
                taken ? Theme.PREVIEW : Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            if (confirm.visible) paint.label(
                "The current schematic and notes will be kept in History.",
                new Rect(name.bounds.x, confirm.bounds.y - 28, bounds.width - 24, 24),
                Theme.INVALID,
                Face.SMALL,
                Align.LEFT);
            return;
        }
        Schematic current = current();
        if (current != null) paint.label(
            inTrash ? "Restore to " + originalName(current) + " · " + removedAt(current) : details(current),
            new Rect(bounds.x + 12, load.bounds.y - 24, bounds.width - 24, 18),
            Theme.MUTED,
            Face.SMALL,
            Align.LEFT);
    }

    /** Who made the selected schematic, its tags, and the mods its blocks come from. */
    private static String details(Schematic schematic) {
        if (!schematic.error()
            .isEmpty()) return schematic.error();
        List<String> parts = new ArrayList<>();
        if (!schematic.folder()
            .isEmpty()) parts.add(schematic.folder());
        if (!schematic.notes()
            .author()
            .isEmpty())
            parts.add(
                "by " + schematic.notes()
                    .author());
        if (!schematic.notes()
            .tags()
            .isEmpty())
            parts.add(
                "#" + String.join(
                    " #",
                    schematic.notes()
                        .tags()));
        if (!schematic.mods()
            .isEmpty()) parts.add(String.join(", ", schematic.mods()));
        return String.join(" · ", parts);
    }

    private static String next(List<String> values, String current) {
        int at = values.indexOf(current);
        return at + 1 < values.size() ? values.get(at + 1) : "";
    }

    private List<String> folders() {
        TreeSet<String> paths = new TreeSet<>();
        for (Schematic schematic : all) {
            String name = schematic.name();
            for (int i = name.indexOf('/'); i >= 0; i = name.indexOf('/', i + 1)) paths.add(name.substring(0, i));
        }
        return new ArrayList<>(paths);
    }

    private static boolean validSave(String name) {
        return Schematic.validPath(name) && !name.endsWith(".schem") && !name.endsWith(".schematic");
    }

    private List<String> tags() {
        TreeMap<String, String> tags = new TreeMap<>();
        for (Schematic schematic : all) for (String tag : schematic.notes()
            .tags()) tags.putIfAbsent(tag.toLowerCase(Locale.ROOT), tag);
        return new ArrayList<>(tags.values());
    }

    private List<String> mods() {
        TreeSet<String> mods = new TreeSet<>();
        for (Schematic schematic : all) mods.addAll(schematic.mods());
        return new ArrayList<>(mods);
    }

    private void filtered() {
        matches = null;
        selected = visible().isEmpty() ? -1 : 0;
        pendingDelete = null;
        rows.scrollTo(0, visible().size());
    }

    /** Opens the popup, focusing the name field when saving. */
    void open(boolean saving) {
        this.saving = saving;
        inTrash = false;
        reselect = null;
        pendingOverwrite = null;
        picking = null;
        discardReview();
        refresh();
        pendingDelete = null;
        input.openPopup(this);
        layout(libraryBounds);
        input.focus(saving ? name : search);
    }

    /** Opens the popup to choose a schematic for {@code chosen} rather than the clipboard. */
    void pick(BiConsumer<String, BlockClipboard> chosen) {
        open(false);
        picking = chosen;
    }

    boolean editingText() {
        return input.focused(search) || input.focused(name)
            || input.focused(tags)
            || input.focused(author)
            || input.focused(description);
    }

    void resumeReview() {
        input.openPopup(this);
        input.focus(review.replacement.visible ? review.replacement : review.place);
    }

    void discardReview() {
        if (review.visible) review.setImport("", null);
    }

    void layout(Rect area) {
        finishScan();
        if (pendingDelete == null) libraryBounds = area;
        if (pendingDelete != null) {
            int w = Math.min(468, area.width);
            area = new Rect(area.x + (area.width - w) / 2, area.y + (area.height - 188) / 2, w, 188);
        }
        if (saving && area.height > 380) area = new Rect(area.x, area.y + (area.height - 380) / 2, area.width, 380);
        bounds = area;
        int x = area.x + 12;
        int width = area.width - 24;
        close.bounds = new Rect(area.right() - 34, area.y + 5, 28, 26);
        favorites.bounds = new Rect(close.bounds.x - 112, area.y + 5, 105, 26);
        int filterWidth = Math.min(110, width / 5);
        modFilter.bounds = new Rect(area.right() - 12 - filterWidth, area.y + 36, filterWidth, 26);
        tagFilter.bounds = new Rect(modFilter.bounds.x - 4 - filterWidth, area.y + 36, filterWidth, 26);
        folders.bounds = new Rect(tagFilter.bounds.x - filterWidth - 4, area.y + 36, filterWidth, 26);
        search.bounds = new Rect(x, area.y + 36, folders.bounds.x - 4 - x, 26);
        int listBottom = area.bottom() - 64;
        rows.bounds = new Rect(x, area.y + 68, width, Math.max(CARD_HEIGHT + 4, listBottom - area.y - 68));
        int row = listBottom + 26;
        int button = Math.min(96, (width - 51) / 5);
        openFolder.bounds = new Rect(x, row, button, 26);
        delete.bounds = new Rect(openFolder.bounds.right() + 4, row, button, 26);
        load.bounds = new Rect(area.right() - 12 - button, row, button, 26);
        preview.bounds = new Rect(load.bounds.x - 4 - button, row, button, 26);
        history.bounds = new Rect(preview.bounds.x - 4 - button, row, button, 26);
        favorite.bounds = new Rect(history.bounds.x - 34, row, 30, 26);
        int y = area.y + 82;
        for (TextField field : List.of(name, tags, author, description)) {
            field.bounds = new Rect(x, y, width, 28);
            y += 54;
        }
        if (!name.value()
            .equals(pendingOverwrite)) pendingOverwrite = null;
        save.bounds = new Rect(area.right() - 128, area.bottom() - 44, 116, 32);
        confirm.bounds = new Rect(area.right() - 188, area.bottom() - 44, 176, 32);
        boolean browsing = !review.visible && !saving && pendingDelete == null;
        trash.bounds = new Rect(favorites.bounds.x - 88, area.y + 5, 82, 26);
        trash.visible = browsing && picking == null;
        cancelDelete.visible = moveToTrash.visible = pendingDelete != null;
        int middle = area.x + area.width / 2;
        cancelDelete.bounds = new Rect(middle - 146, area.bottom() - 50, 120, 32);
        moveToTrash.bounds = new Rect(middle - 16, cancelDelete.bounds.y, 162, 32);
        search.visible = rows.visible = load.visible = browsing;
        if (inTrash) {
            search.bounds = new Rect(x, area.y + 36, width, 26);
            load.bounds = new Rect(area.x + (area.width - 126) / 2, row, 126, 26);
            trash.bounds = favorites.bounds;
        }
        load.help = inTrash ? "Restore without overwriting existing files" : "Load into the clipboard and place it";
        delete.visible = openFolder.visible = browsing && !inTrash;
        tagFilter.visible = modFilter.visible = folders.visible = favorites.visible = browsing && !inTrash;
        favorite.visible = preview.visible = history.visible = browsing && !inTrash;
        name.visible = tags.visible = author.visible = description.visible = saving && !review.visible;
        save.visible = name.visible && pendingOverwrite == null;
        confirm.visible = name.visible && pendingOverwrite != null;
        review.layout(new Rect(x, area.y + 8, width, area.height - 16));
    }

    private void refresh() {
        if (scan != null) scan.cancel(true);
        all = List.of();
        matches = null;
        selected = -1;
        listError = "";
        try {
            scan = inTrash ? host.trashedSchematics() : host.schematics(saving);
        } catch (IOException exception) {
            scan = null;
            listError = message(exception);
        }
        finishScan();
    }

    private void finishScan() {
        if (scan == null || !scan.isDone()) return;
        try {
            all = scan.get();
        } catch (InterruptedException exception) {
            Thread.currentThread()
                .interrupt();
            listError = "Schematic scan interrupted";
        } catch (ExecutionException exception) {
            listError = "Could not read schematics: " + exception.getCause()
                .getMessage();
        } finally {
            scan = null;
        }
        matches = null;
        if (saving) return;
        if (!inTrash && !folders().contains(folder)) folder = "";
        if (!inTrash && !tags().contains(tag)) tag = "";
        if (!inTrash && !mods().contains(mod)) mod = "";
        selected = visible().isEmpty() ? -1 : 0;
        if (reselect != null) {
            for (int i = 0; i < visible().size(); i++) {
                if (visible().get(i)
                    .name()
                    .equals(reselect)) rows.choose(i);
            }
            reselect = null;
        }
        rows.scrollTo(Math.max(0, selected), visible().size());
    }

    private List<Schematic> visible() {
        String query = search.value()
            .trim()
            .toLowerCase(Locale.ROOT);
        if (matches != null && query.equals(matchedQuery)) return matches;
        matchedQuery = query;
        matches = new ArrayList<>();
        for (Schematic schematic : all) {
            Workspace.Notes notes = schematic.notes();
            if (inTrash) {
                if (originalName(schematic).toLowerCase(Locale.ROOT)
                    .contains(query)) matches.add(schematic);
                continue;
            }
            if (favoritesOnly && !schematic.favorite()) continue;
            if (!folder.isEmpty() && !schematic.name()
                .startsWith(folder + "/")) continue;
            if (!tag.isEmpty() && notes.tags()
                .stream()
                .noneMatch(tag::equalsIgnoreCase)) continue;
            if (!mod.isEmpty() && !schematic.mods()
                .contains(mod)) continue;
            String text = String.join(
                "\n",
                schematic.name(),
                notes.author(),
                notes.description(),
                String.join("\n", notes.tags()),
                String.join("\n", schematic.mods()));
            if (text.toLowerCase(Locale.ROOT)
                .contains(query)) matches.add(schematic);
        }
        return matches;
    }

    private Schematic current() {
        List<Schematic> shown = visible();
        return selected >= 0 && selected < shown.size() ? shown.get(selected) : null;
    }

    private boolean exists(String value) {
        for (Schematic schematic : all) if (schematic.name()
            .equalsIgnoreCase(value)) return true;
        return false;
    }

    private void save() {
        if (!save.enabled.getAsBoolean()) return;
        if (exists(name.value())) {
            pendingOverwrite = name.value();
            return;
        }
        write(false);
    }

    private void write(boolean overwrite) {
        String file = name.value();
        pendingOverwrite = null;
        try {
            String warning = host.saveSchematic(
                file,
                new Workspace.Notes(
                    author.value()
                        .trim(),
                    description.value()
                        .trim(),
                    Workspace.Notes.tags(tags.value())),
                overwrite);
            if (warning.isEmpty()) toasts.push(Toasts.Kind.SUCCESS, "Saved " + file + ".schematic", null, null);
            else toasts.push(Toasts.Kind.WARNING, warning, null, null);
            input.closePopup();
            return;
        } catch (IOException exception) {
            toasts.push(Toasts.Kind.ERROR, "Could not save: " + message(exception), null, null);
        }
        refresh();
    }

    private void favorite() {
        Schematic selected = current();
        if (selected == null) return;
        try {
            host.favoriteSchematic(selected.name(), !selected.favorite());
            reselect = selected.name();
            pendingDelete = null;
            refresh();
        } catch (IOException failure) {
            toasts.push(Toasts.Kind.ERROR, message(failure), null, null);
        }
    }

    private void history() {
        Schematic selected = current();
        if (selected == null) return;
        pendingDelete = null;
        try {
            List<Long> versions = host.schematicVersions(selected.name());
            if (versions.isEmpty()) throw new IOException("No earlier saves");
            review.version(selected.name(), versions, 0);
        } catch (IOException failure) {
            toasts.push(Toasts.Kind.ERROR, message(failure), null, null);
        }
    }

    private void load() {
        load(false);
    }

    private void load(boolean preview) {
        Schematic schematic = current();
        if (inTrash) {
            if (schematic == null || builds.busy()) return;
            try {
                host.recoverSchematic(schematic);
                reselect = originalName(schematic);
                switchTrash(false);
                toasts.push(Toasts.Kind.SUCCESS, "Restored " + originalName(schematic), null, null);
            } catch (IOException failure) {
                toasts.push(Toasts.Kind.ERROR, message(failure), null, null);
            }
            return;
        }
        if (schematic == null || !schematic.error()
            .isEmpty() || builds.busy()) return;
        pendingDelete = null;
        try {
            SchematicImport imported = host.readSchematic(schematic.name());
            if (!preview && imported.clipboard().omitted.isEmpty())
                place(schematic.name(), imported, imported.clipboard(), Map.of());
            else {
                review.setImport(schematic.name(), imported);
                layout(bounds);
                input.focus(review.replacement.visible ? review.replacement : review.place);
            }
        } catch (IOException exception) {
            toasts.push(Toasts.Kind.ERROR, "Could not load: " + message(exception), null, null);
        }
    }

    private void place(String name, SchematicImport imported, BlockClipboard clipboard, Map<String, Integer> missing) {
        input.closePopup();
        if (picking != null) {
            picking.accept(name, clipboard);
            picking = null;
            discardReview();
            return;
        }
        host.discardPaste();
        builds.loadClipboard(clipboard, missing);
        host.pasteClipboard();
        if (clipboard.architectureOnly) name += " · " + PROTECTION;
        if (imported.report()
            .isEmpty()) toasts.push(Toasts.Kind.SUCCESS, "Loaded " + name, null, null);
        else if (imported.missing()
            .isEmpty() || clipboard == imported.clipboard())
            toasts.push(Toasts.Kind.WARNING, name + " · " + imported.report(), null, null);
        else {
            int omitted = clipboard.omittedCells();
            String summary = omitted == 0 ? "All missing blocks mapped"
                : numbers.format(omitted) + (omitted == 1 ? " cell omitted" : " cells omitted");
            toasts.push(Toasts.Kind.INFO, name + " · " + summary, null, null);
        }
        discardReview();
    }

    private String removedAt(Schematic entry) {
        try {
            return "Removed " + dates.format(
                new Date(
                    Long.parseLong(
                        entry.name()
                            .split("/", 2)[0])));
        } catch (NumberFormatException unknown) {
            return "Unknown removal date";
        }
    }

    private String originalName(Schematic entry) {
        return entry.name()
            .substring(
                entry.name()
                    .indexOf('/') + 1);
    }

    private void switchTrash(boolean show) {
        inTrash = show;
        search.set("");
        refresh();
        layout(bounds);
        input.focus(search);
    }

    private void delete() {
        pendingDelete = current();
        if (pendingDelete == null) return;
        String file = pendingDelete.name();
        moveToTrash.help = file.endsWith(".schem") ? file : file + ".schematic";
        layout(bounds);
        input.focus(cancelDelete);
    }

    boolean cancelDelete() {
        if (pendingDelete == null) return false;
        pendingDelete = null;
        layout(libraryBounds);
        input.focus(rows);
        return true;
    }

    private void confirmDelete() {
        Schematic schematic = pendingDelete;
        if (schematic == null || schematic != current()) return;
        cancelDelete();
        try {
            host.deleteSchematic(schematic);
            toasts.push(Toasts.Kind.INFO, "Moved to Trash · " + schematic.name(), null, null);
        } catch (IOException exception) {
            toasts.push(Toasts.Kind.ERROR, "Could not move: " + message(exception), null, null);
        }
        refresh();
    }

    private static String message(IOException exception) {
        return exception.getMessage() == null ? exception.getClass()
            .getSimpleName() : exception.getMessage();
    }

    // Palette materials carry casing metadata only, never the machine ID needed for placement.
    static boolean canReplaceWith(Material block) {
        return !block.registry.equals("minecraft:air") && !SchematicImport.GT_MACHINES.equals(block.registry);
    }

    private final class ImportReview extends Widget {

        private final MaterialPalette palette;
        private final Runnable returnAfterPicking;
        private final Map<Source, Material> choices = new HashMap<>();
        private final Orbit orbit = add(new Orbit());
        private final Button previous;
        private final Button next;
        private final Button replacement;
        private final Button clear;
        private final Button axis;
        private final Button fewer;
        private final Button more;
        private final Button closer;
        private final Button farther;
        private final Button older;
        private final Button restore;
        private final Button back;
        private final Button changes, export;
        private String feedback = "";
        private final Button place;
        private BlockClipboard single;
        private ClipboardReport.Snapshot report;
        private SchematicImport imported;
        private List<Source> sources = List.of();
        private BlockClipboard result;
        private String fileName = "";
        private int index;
        private SchematicRepeat.Axis direction = SchematicRepeat.Axis.X;
        private SchematicRepeat.Grid grid = SchematicRepeat.Grid.SINGLE;
        private List<Long> versions = List.of();
        private int revision;
        private boolean restoring;

        ImportReview(MaterialPalette palette, Runnable returnAfterPicking) {
            this.palette = palette;
            this.returnAfterPicking = returnAfterPicking;
            previous = add(new Button("", Icon.PREVIOUS, () -> index--));
            previous.enabled = () -> index > 0;
            previous.help = "Previous material";
            next = add(new Button("", Icon.DISCLOSE, () -> index++));
            next.enabled = () -> index + 1 < sources.size();
            next.help = "Next material";
            replacement = add(
                MaterialPalette.pickerButton(
                    this::pick,
                    this::chosen,
                    "Replace this material. GT machines need an ID and cannot be selected."));
            replacement.label = () -> chosen() == null ? "Choose replacement…" : chosen().name;
            clear = add(new Button("", Icon.CLEAR, () -> update(source(), null)));
            clear.enabled = () -> chosen() != null;
            clear.help = "Remove substitution";
            axis = add(new Button("", null, () -> {
                SchematicRepeat.Axis[] axes = SchematicRepeat.Axis.values();
                direction = axes[(direction.ordinal() + 1) % axes.length];
            }));
            axis.label = () -> direction.toString();
            axis.help = "Cycle repeat axis";
            axis.arrow = true;
            fewer = add(new Button("−", null, () -> {
                grid = grid.increment(direction, -1);
                rebuild();
            }));
            fewer.enabled = () -> imported != null && grid.increment(direction, -1)
                .fits(imported.clipboard());
            fewer.centerLabel = true;
            more = add(new Button("+", null, () -> {
                grid = grid.increment(direction, 1);
                rebuild();
            }));
            more.enabled = () -> imported != null && grid.increment(direction, 1)
                .fits(imported.clipboard());
            more.disabledHelp = () -> imported != null && !imported.clipboard().entities.isEmpty()
                ? "Schematics with entities can only be placed singly"
                : "Copy count or preview volume limit reached";
            more.centerLabel = true;
            closer = add(new Button("", Icon.PREVIOUS, () -> {
                grid = grid.spacing(-1);
                rebuild();
            }));
            closer.help = "Narrow the gap between copies";
            closer.enabled = () -> grid.gap() > 0;
            farther = add(new Button("", Icon.DISCLOSE, () -> {
                grid = grid.spacing(1);
                rebuild();
            }));
            farther.help = "Widen the gap between copies";
            farther.enabled = () -> grid.copies() > 1 && grid.spacing(1)
                .fits(imported.clipboard());
            farther.disabledHelp = () -> grid.copies() == 1 ? "Add a copy first" : "Spacing or preview limit reached";
            older = add(new Button("", Icon.CLOCK, this::older));
            older.label = () -> versions.isEmpty() ? "" : dates.format(new Date(versions.get(revision)));
            older.enabled = () -> versions.size() > 1;
            older.help = "Cycle through saved versions";
            restore = add(new Button("Restore version", Icon.UNDO, this::restore));
            restore.label = () -> restoring ? "Confirm restore" : "Restore version";
            restore.help = "Restore the file, notes and thumbnail. Save the current version in History.";
            restore.enabled = () -> choices.isEmpty() && grid.copies() == 1;
            restore.disabledHelp = () -> "Only original versions can be restored";
            back = add(new Button("Back", Icon.PREVIOUS, this::back));
            back.centerLabel = true;
            changes = add(new Button("Copy differences", null, this::copyChanges));
            export = add(new Button("Copy list", null, () -> {
                feedback = ClipboardReport.copy(input, report().export(host::machineId)) ? "Copied build list"
                    : "Clipboard unavailable · Build list not copied";
            }));
            export.help = "Copy the complete build list, including manual setup and omissions";
            export.enabled = () -> result != null && !builds.busy();
            changes.centerLabel = export.centerLabel = true;
            changes.face = export.face = Face.SMALL;
            changes.enabled = () -> result != null && builds.clipboard() != null && !builds.busy();
            changes.help = "Compare counts and up to 128 changed block positions relative to each minimum corner. "
                + "Right-click Place for the full build list. World edits and item costs excluded.";
            place = add(
                new ClipboardReport(
                    "Place",
                    () -> SchematicBrowser.this.place(
                        fileName,
                        imported,
                        result,
                        ClipboardReport.Snapshot.missing(grid.copies(), sources, choices.keySet())),
                    this::report,
                    numbers,
                    text -> feedback = text,
                    host::machineId));
            place.primary = true;
            place.centerLabel = true;
            place.enabled = () -> visible && !builds.busy();
            place.label = () -> picking != null ? "Add to scatter"
                : result != null && report().omitted() > 0 ? "Place with omissions" : "Place";
            visible = false;
        }

        void setImport(String fileName, SchematicImport imported) {
            this.fileName = fileName;
            this.imported = imported;
            feedback = "";
            choices.clear();
            versions = List.of();
            restoring = false;
            index = 0;
            grid = SchematicRepeat.Grid.SINGLE;
            direction = SchematicRepeat.Axis.X;
            report = null;
            single = result = imported == null ? null : imported.clipboard();
            sources = imported == null ? List.of() : imported.sources();
            orbit.reset();
            visible = imported != null;
            if (!visible) host.closeSchematicPreview();
        }

        void version(String file, List<Long> history, int selected) throws IOException {
            // A broken build may itself have been overwritten. Keep older, readable snapshots reachable.
            List<Long> candidates = new ArrayList<>(history);
            while (!candidates.isEmpty()) {
                selected %= candidates.size();
                SchematicImport saved;
                try {
                    saved = host.readSchematicVersion(file, candidates.get(selected));
                } catch (IOException failure) {
                    candidates.remove(selected);
                    if (candidates.isEmpty()) throw failure;
                    continue;
                }
                if (candidates.size() < history.size())
                    toasts.push(Toasts.Kind.WARNING, "Skipped unreadable versions", null, null);
                setImport(file, saved);
                versions = candidates;
                revision = selected;
                SchematicBrowser.this.layout(SchematicBrowser.this.bounds);
                input.focus(older.enabled.getAsBoolean() ? older : place);
                return;
            }
        }

        private void older() {
            try {
                version(fileName, versions, (revision + 1) % versions.size());
            } catch (IOException failure) {
                toasts.push(Toasts.Kind.ERROR, message(failure), null, null);
            }
        }

        private void restore() {
            if (!restoring) {
                restoring = true;
                return;
            }
            restoring = false;
            try {
                host.restoreSchematic(fileName, versions.get(revision));
                toasts.push(Toasts.Kind.SUCCESS, "Restored " + fileName, null, null);
                reselect = fileName;
                back();
                refresh();
            } catch (IOException failure) {
                toasts.push(Toasts.Kind.ERROR, message(failure), null, null);
            }
        }

        private void back() {
            discardReview();
            SchematicBrowser.this.layout(SchematicBrowser.this.bounds);
            input.focus(search);
        }

        private Source source() {
            return sources.isEmpty() ? null : sources.get(index);
        }

        private Material chosen() {
            return choices.get(source());
        }

        private void pick() {
            Source source = source();
            if (source == null) return;
            input.closePopup();
            returnAfterPicking.run();
            boolean shell = imported.clipboard().architectureOnly;
            palette.open(
                "Choose replacement · " + source.registry(),
                () -> choices.get(source),
                block -> update(source, block),
                material -> canReplaceWith(material) && (!shell || host.ordinaryBlock(material.block())));
        }

        private void update(Source source, Material block) {
            if (block == null || block.block()
                .equals(source.variant())) choices.remove(source);
            else choices.put(source, block);
            rebuild();
        }

        private void rebuild() {
            feedback = "";
            restoring = false;
            Map<String, BlockVariant> missing = new HashMap<>();
            Map<MaterialKey, BlockVariant> variants = new HashMap<>();
            choices.forEach((source, block) -> {
                if (source.variant() == null) missing.put(source.registry(), block.block());
                else variants.put(source.key(), block.block());
            });
            single = imported.replace(missing, variants);
            result = SchematicRepeat.repeat(single, grid);
            report = null;
        }

        private void copyChanges() {
            var current = new ClipboardReport.Snapshot(
                builds.clipboardCounts(),
                builds.clipboard(),
                builds.unresolvedBlocks(),
                host::ordinaryBlock);
            var diff = report().compare(current, host::machineId);
            feedback = (ClipboardReport.copy(input, diff.text()) ? "Copied" : "Clipboard unavailable") + " · "
                + diff.positions()
                + " changed positions"
                + (diff.positions() > 128 ? " (first 128)" : "")
                + " · "
                + diff.manual()
                + " manual setup"
                + (report().omitted() > 0 ? " · " + report().omitted() + " omitted" : "");
        }

        private ClipboardReport.Snapshot report() {
            if (result == null) return null;
            if (report == null) report = ClipboardReport.Snapshot.preview(
                single,
                result,
                grid.copies(),
                sources,
                choices.keySet(),
                imported.machineIds(),
                host::ordinaryBlock);
            return report;
        }

        void layout(Rect area) {
            bounds = area;
            if (!visible) return;
            int width = Math.min(232, area.width / 2);
            int right = area.x + width;
            orbit.bounds = new Rect(right + 10, area.y + 44, area.width - width - 10, area.height - 89);
            previous.visible = next.visible = replacement.visible = clear.visible = !sources.isEmpty();
            previous.bounds = new Rect(area.x, area.y + 50, 28, 26);
            next.bounds = new Rect(right - 28, area.y + 50, 28, 26);
            replacement.bounds = new Rect(area.x, area.y + 142, width - 33, 26);
            clear.bounds = new Rect(right - 29, area.y + 142, 29, 26);
            int y = area.y + 212;
            int step = Math.min(26, (width - 56) / 6);
            axis.bounds = new Rect(area.x, y, 42, 26);
            fewer.bounds = new Rect(area.x + 46, y, step, 26);
            more.bounds = new Rect(fewer.bounds.x + 2 * step, y, step, 26);
            closer.bounds = new Rect(right - 3 * step, y, step, 26);
            farther.bounds = new Rect(right - step, y, step, 26);
            older.visible = restore.visible = !versions.isEmpty();
            older.bounds = new Rect(area.x, area.y + 275, width, 26);
            restore.bounds = new Rect(area.x, area.y + 307, width, 26);
            back.bounds = new Rect(area.x, area.bottom() - 31, 78, 26);
            export.visible = picking == null;
            changes.visible = export.visible && builds.clipboard() != null;
            changes.bounds = new Rect(back.bounds.right() + 4, back.bounds.y, 136, 26);
            int start = changes.visible ? changes.bounds.right() + 4 : changes.bounds.x;
            export.bounds = new Rect(start, back.bounds.y, 88, 26);
            if (export.visible) start += 92;
            place.bounds = new Rect(start, back.bounds.y, area.right() - start, 26);
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int titleWidth = bounds.width - 36;
            if (picking == null && result.architectureOnly) {
                paint.label(
                    PROTECTION,
                    new Rect(bounds.x, bounds.y, titleWidth, 24),
                    Theme.READY,
                    Face.SMALL,
                    Align.RIGHT);
                titleWidth = Math.max(0, titleWidth - paint.smallWidth(PROTECTION) - 8);
            }
            paint.label(
                fileName,
                new Rect(bounds.x, bounds.y, titleWidth, 24),
                Theme.TEXT,
                Face.DIALOG_TITLE,
                Align.LEFT);
            ClipboardReport.Snapshot report = report();
            int blocks = report.counts()
                .total();
            String size = (result.extent.x + 1) + "×"
                + (result.extent.y + 1)
                + "×"
                + (result.extent.z + 1)
                + " · "
                + numbers.format(blocks)
                + (blocks == 1 ? " block" : " blocks");
            if (report.omitted() > 0) size += " · " + numbers.format(report.omitted()) + " omitted";
            if (report.spacing() > 0)
                size += " · " + numbers.format(report.spacing()) + (report.spacing() == 1 ? " gap cell" : " gap cells");
            paint.label(
                feedback.isEmpty() ? size : feedback,
                new Rect(bounds.x, bounds.y + 23, bounds.width, 18),
                feedback.isEmpty() ? Theme.MUTED : feedback.startsWith("Copied") ? Theme.READY : Theme.INVALID,
                Face.SMALL,
                Align.LEFT);
            Source source = source();
            if (source != null) {
                paint.label(
                    "Material " + (index + 1) + " / " + sources.size(),
                    new Rect(previous.bounds.right(), previous.bounds.y, next.bounds.x - previous.bounds.right(), 26),
                    Theme.TEXT,
                    Face.BODY,
                    Align.CENTER);
                Material material = source.variant() == null ? null : palette.resolve(source.variant());
                String label = material == null ? source.registry() : material.name;
                String qualifier = source.variant() == null ? "Missing"
                    : source.registry() + ":"
                        + source.variant()
                            .metadata();
                boolean machine = SchematicImport.GT_MACHINES.equals(source.registry());
                int id = source.key() == null ? 0
                    : source.key()
                        .machineId();
                if (machine) {
                    label = id > 0 ? "GT machine #" + id : "GT · unknown IDs";
                    qualifier = source.variant() == null ? "Missing"
                        : "Casing " + source.variant()
                            .metadata();
                }
                int inset = 0;
                if (material != null && material.icon != null) {
                    paint.image(material.icon, new Rect(bounds.x, bounds.y + 91, 28, 28));
                    inset = 36;
                }
                paint.label(
                    label,
                    new Rect(bounds.x + inset, bounds.y + 84, controlsWidth() - inset, 20),
                    Theme.TEXT,
                    Face.BODY,
                    Align.LEFT);
                paint.label(
                    numbers.format((long) source.count() * grid.copies()) + " × " + qualifier,
                    new Rect(bounds.x + inset, bounds.y + 105, controlsWidth() - inset, 19),
                    source.variant() == null ? Theme.PREVIEW : Theme.MUTED,
                    Face.SMALL,
                    Align.LEFT);
                if (machine && id == 0 && source.tileData())
                    label(paint, "All in group lose tile data", 168, Theme.PREVIEW);
                else if (machine && id == 0) label(paint, "Swap all unknowns in this group", 168, Theme.PREVIEW);
                else if (source.tileData()) label(paint, "Replacing drops tile data", 168, Theme.PREVIEW);
                else if (!choices.isEmpty()
                    && result.blockEntities < imported.clipboard().blockEntities * grid.copies())
                    label(paint, "Changed blocks lose tile data", 168, Theme.PREVIEW);
            }
            label(paint, "Repeat · " + grid.x() + "×" + grid.y() + "×" + grid.z(), 189, Theme.TEXT);
            paint.label(
                "Gap",
                new Rect(closer.bounds.x, bounds.y + 189, 3 * closer.bounds.width, 20),
                Theme.TEXT,
                Face.SMALL,
                Align.CENTER);
            int count = switch (direction) {
                case X -> grid.x();
                case Y -> grid.y();
                case Z -> grid.z();
            };
            paint.label(
                Integer.toString(count),
                new Rect(fewer.bounds.right(), fewer.bounds.y, fewer.bounds.width, 26),
                Theme.TEXT,
                Face.MONO,
                Align.CENTER);
            paint.label(
                Integer.toString(grid.gap()),
                new Rect(closer.bounds.right(), closer.bounds.y, closer.bounds.width, 26),
                Theme.TEXT,
                Face.MONO,
                Align.CENTER);
            if (!versions.isEmpty())
                label(paint, "History · " + (revision + 1) + " / " + versions.size(), 252, Theme.TEXT);
            int y = versions.isEmpty() ? 255 : 343;
            int lines = Math.min(5, (bounds.height - y - 44) / 17);
            if (lines > 0 && !imported.report()
                .isEmpty()) {
                for (String line : Paint.wrap(imported.report(), controlsWidth(), lines, paint::smallWidth)) {
                    label(paint, line, y, Theme.MUTED);
                    y += 17;
                }
            }
        }

        private int controlsWidth() {
            return farther.bounds.right() - bounds.x;
        }

        private void label(Paint paint, String label, int y, int color) {
            paint.label(label, new Rect(bounds.x, bounds.y + y, controlsWidth(), 20), color, Face.SMALL, Align.LEFT);
        }

        @Override
        public String tooltip(int x, int y) {
            if (source() != null && y >= bounds.y + 82 && y < bounds.y + 130) return source().registry();
            return y >= bounds.y + 250 ? imported.report() : "";
        }

        private final class Orbit extends Widget {

            private float yaw;
            private float pitch;
            private float zoom;
            private int startX;
            private int startY;

            void reset() {
                yaw = 225;
                pitch = 30;
                zoom = 1;
            }

            @Override
            protected void draw(Paint paint, Input input) {
                Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
                if (!host.previewSchematic(result, bounds, yaw, pitch, zoom)) {
                    paint.label(
                        result.cells.isEmpty() ? "No mapped blocks" : "3D preview unavailable",
                        bounds,
                        Theme.MUTED,
                        Face.SMALL,
                        Align.CENTER);
                }
            }

            @Override
            protected boolean down(Input input, int x, int y, int button) {
                if (button == 1) reset();
                startX = x;
                startY = y;
                return button == 0;
            }

            @Override
            protected void move(Input input, int x, int y) {
                yaw += (x - startX) * 0.8f;
                pitch = Math.max(-90, Math.min(90, pitch + (y - startY) * 0.8f));
                startX = x;
                startY = y;
            }

            @Override
            protected boolean wheel(int x, int y, int steps) {
                zoom = (float) Math.max(0.45, Math.min(6, zoom * Math.pow(1.15, steps)));
                return true;
            }

            @Override
            public String tooltip(int x, int y) {
                return "Drag to orbit · Scroll to zoom · Right-click to reset";
            }
        }
    }

    private final class Cards extends Widget {

        private int first;

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, Theme.WELL, Theme.LINE);
            if (!inTrash && scan == null && listError.isEmpty() && all.isEmpty()) {
                EmptyList.SCHEMATICS.draw(paint, bounds);
                return;
            }
            List<Schematic> shown = visible();
            String empty = scan != null ? "Reading schematics…"
                : !listError.isEmpty() ? listError
                    : inTrash && all.isEmpty() ? "Trash is empty" : shown.isEmpty() ? "No matches" : "";
            if (!empty.isEmpty()) {
                paint.label(
                    empty,
                    new Rect(bounds.x + 10, bounds.y + 6, bounds.width - 20, 22),
                    listError.isEmpty() ? Theme.MUTED : Theme.INVALID,
                    Face.SMALL,
                    Align.LEFT);
                return;
            }
            scrollTo(first, shown.size());
            int end = Math.min(shown.size(), first + page());
            paint.pushClip(bounds);
            for (int i = first; i < end; i++) card(paint, input, shown.get(i), i, cell(i));
            paint.popClip();
            if (input.focused(this)) Theme.focus(paint, bounds);
        }

        private void card(Paint paint, Input input, Schematic schematic, int index, Rect card) {
            if (index == selected) paint.fill(card, Theme.ACTIVE);
            else if (input.hovered(this, card)) paint.fill(card, Theme.HOVER);
            Rect picture = new Rect(card.x + (card.width - THUMBNAIL) / 2, card.y + 4, THUMBNAIL, THUMBNAIL);
            if (schematic.thumbnail() != null) paint.image(schematic.thumbnail(), picture);
            else {
                paint.fill(picture, Theme.CONTROL);
                paint.label("No preview", picture, Theme.DISABLED, Face.SMALL, Align.CENTER);
            }
            if (schematic.favorite()) Icon.STAR_FILLED.draw(paint, card.right() - 21, card.y + 6, 14, Theme.PREVIEW);
            int x = card.x + 6;
            int width = card.width - 12;
            paint.label(
                schematic.title(),
                new Rect(x, picture.bottom() + 2, width, 18),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            boolean readable = schematic.error()
                .isEmpty();
            String size = readable
                ? schematic.width() + "×"
                    + schematic.height()
                    + "×"
                    + schematic.length()
                    + " · "
                    + numbers.format(schematic.blocks())
                : schematic.error();
            paint.label(
                size,
                new Rect(x, picture.bottom() + 19, width, 14),
                readable ? Theme.MUTED : Theme.INVALID,
                Face.SMALL,
                Align.LEFT);
            if (!readable) return;
            int missing = schematic.missing();
            paint.label(
                inTrash ? originalName(schematic)
                    : missing == 0 ? schematic.folder()
                        : numbers.format(missing) + (missing == 1 ? " missing entry" : " missing entries"),
                new Rect(x, picture.bottom() + 33, width, 14),
                missing == 0 ? Theme.MUTED : Theme.PREVIEW,
                Face.SMALL,
                Align.LEFT);
        }

        @Override
        public String tooltip(int x, int y) {
            int index = at(x, y);
            if (index < 0) return "";
            Schematic schematic = visible().get(index);
            if (!inTrash && !schematic.error()
                .isEmpty()) return schematic.name() + "\n" + schematic.error();
            String description = schematic.notes()
                .description();
            String body = schematic.missing() > 0 ? "Loading opens the missing-entry review"
                : description.isEmpty() ? dates.format(new Date(schematic.modified())) : description;
            return inTrash ? originalName(schematic) + "\n" + removedAt(schematic) : schematic.name() + "\n" + body;
        }

        int columns() {
            return Math.max(1, (bounds.width - 4) / CARD_WIDTH);
        }

        private Rect cell(int index) {
            int columns = columns();
            int width = (bounds.width - 4) / columns;
            int slot = index - first;
            return new Rect(
                bounds.x + 2 + slot % columns * width,
                bounds.y + 2 + slot / columns * CARD_HEIGHT,
                width,
                CARD_HEIGHT);
        }

        private int at(int x, int y) {
            int columns = columns();
            int column = (x - bounds.x - 2) / ((bounds.width - 4) / columns);
            int row = (y - bounds.y - 2) / CARD_HEIGHT;
            int index = first + row * columns + column;
            return x < bounds.x + 2 || y < bounds.y + 2
                || column >= columns
                || row >= page() / columns
                || index >= visible().size() ? -1 : index;
        }

        private int page() {
            return columns() * Math.max(1, (bounds.height - 4) / CARD_HEIGHT);
        }

        private void scrollTo(int index, int count) {
            int columns = columns();
            int lastRow = Math.max(0, (count - 1) / columns - (page() / columns - 1));
            first = Math.max(0, Math.min(lastRow, index / columns)) * columns;
        }

        private void choose(int index) {
            int count = visible().size();
            if (count == 0) return;
            selected = Math.max(0, Math.min(count - 1, index));
            if (selected < first) scrollTo(selected, count);
            else if (selected >= first + page()) scrollTo(selected - page() + columns(), count);
        }

        @Override
        protected boolean focusable() {
            return true;
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            int index = at(x, y);
            if (index >= 0) choose(index);
            return false;
        }

        @Override
        protected boolean wheel(int x, int y, int steps) {
            scrollTo(first - steps * columns(), visible().size());
            return true;
        }

        @Override
        protected boolean key(UiKey key, char character, boolean shift, boolean control) {
            switch (key) {
                case LEFT -> choose(selected - 1);
                case RIGHT -> choose(selected + 1);
                case UP -> choose(selected - columns());
                case DOWN -> choose(selected + columns());
                case HOME -> choose(0);
                case END -> choose(visible().size() - 1);
                case ENTER -> load();
                default -> {
                    return false;
                }
            }
            return true;
        }
    }
}
