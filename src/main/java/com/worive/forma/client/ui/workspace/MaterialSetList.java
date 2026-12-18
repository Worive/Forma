package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.editor.MaterialSets.Pattern;
import com.worive.forma.client.editor.MaterialSets.Set;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.core.BlockVariant;

/** Saved materials and mixes in the block picker: save the field's current blocks, load, rename, and delete. */
final class MaterialSetList extends Widget {

    static final int ROW = 34;

    private final MaterialSets sets;
    private final Function<BlockVariant, Material> resolve;
    private final Predicate<Material> supported;
    private final Toasts toasts;
    private final Runnable loaded;
    private final TextField name;
    private final Button save;
    private final Button load;
    private final Button sample, saveSelection;
    private final Button rename;
    private final Button delete;
    private final Button copy, paste;
    private Rect list = Rect.EMPTY;
    private int first;
    private Set selected, lastClick;
    private long clickedAt;
    /** The button waiting for a second click to confirm, or null. */
    private Button armed;
    MaterialPalette.SetTarget target;
    Predicate<Material> available;

    MaterialSetList(MaterialSets sets, Function<BlockVariant, Material> resolve, Predicate<Material> supported,
        TextEdit.Clipboard clipboard, Toasts toasts, Runnable loaded) {
        this.sets = sets;
        this.resolve = resolve;
        this.supported = supported;
        this.toasts = toasts;
        this.loaded = loaded;
        name = add(
            new TextField(
                new TextEdit("", MaterialSets.MAX_NAME, value -> true, clipboard),
                "Set name",
                null,
                value -> armed = null,
                () -> {},
                value -> value.isEmpty() || MaterialSets.validName(value)));
        name.help = "Name such as Oak trim or Andesite rubble 3:1";
        save = add(new Button("Save", null, () -> save(false)));
        save.centerLabel = true;
        save.label = () -> armed == save ? "Confirm overwrite" : sets.find(name.value()) != null ? "Overwrite" : "Save";
        save.enabled = () -> MaterialSets.validName(name.value()) && !current().isEmpty();
        save.disabledHelp = () -> current().isEmpty() ? "Choose a block or finish the mix"
            : "Use a name without < or >";
        name.enter = () -> { if (save.enabled.getAsBoolean()) save(false); };
        load = add(new Button("Load", null, this::load));
        load.help = "Apply the highlighted saved set. You can also double-click its row.";
        load.primary = true;
        load.centerLabel = true;
        load.enabled = () -> loadProblem().isEmpty();
        load.disabledHelp = this::loadProblem;
        sample = add(new Button("Mix from region", null, this::sample));
        sample.centerLabel = true;
        sample.help = "Replace the output with a weighted mix of selected non-air blocks.";
        sample.enabled = () -> sampleProblem().isEmpty();
        sample.disabledHelp = this::sampleProblem;
        saveSelection = add(new Button("Save selection", null, () -> save(true)));
        saveSelection.centerLabel = true;
        saveSelection.label = () -> armed == saveSelection ? "Confirm overwrite" : "Save selection";
        saveSelection.help = "Save up to 32 non-air variants by frequency without changing the output. Large ratios may be rounded.";
        saveSelection.enabled = () -> MaterialSets.validName(name.value()) && sampleProblem().isEmpty();
        saveSelection.disabledHelp = () -> {
            String problem = sampleProblem();
            return problem.isEmpty() ? "Enter a set name without < or >" : problem;
        };
        rename = add(new Button("Rename", null, this::rename));
        rename.centerLabel = true;
        rename.label = () -> armed == rename ? "Confirm rename" : "Rename";
        rename.enabled = () -> selected != null && MaterialSets.validName(name.value())
            && !name.value()
                .equals(selected.name())
            && (sets.find(name.value()) == null || sets.find(name.value()) == selected);
        rename.disabledHelp = () -> selected == null ? "Select a set" : "Type a new, unused name";
        delete = add(new Button("Delete", null, this::delete));
        delete.centerLabel = true;
        delete.danger = true;
        delete.label = () -> armed == delete ? "Confirm delete" : "Delete";
        delete.enabled = () -> selected != null;
        copy = add(new Button("Copy", null, () -> {
            armed = null;
            String text = MaterialSets.share(selected);
            if (text == null) {
                toasts.push(Toasts.Kind.WARNING, "This set cannot be shared", null, null);
                return;
            }
            clipboard.write(text);
            toasts.push(Toasts.Kind.SUCCESS, "Copied " + selected.name(), null, null);
        }));
        copy.centerLabel = true;
        copy.enabled = () -> selected != null && clipboard != null;
        copy.help = "Copy the selected set with its variants, weights and pattern.";
        copy.disabledHelp = () -> "Select a set to share";
        paste = add(new Button("Paste", null, () -> paste(clipboard.read())));
        paste.centerLabel = true;
        paste.enabled = () -> clipboard != null;
        paste.help = "Add a copied set without replacing existing sets or changing the output.";
    }

    void reset() {
        lastClick = null;
        armed = null;
        if (!sets.sets()
            .contains(selected)) selected = null;
    }

    boolean editingText(Input input) {
        return input.focused(name);
    }

    void focusName(Input input) {
        input.focus(name);
    }

    void layout(Rect area) {
        bounds = area;
        int bottom = area.bottom();
        saveSelection.visible = sample.visible = target != null && target.selection() != null
            && target.selection()
                .hasSelection();
        int gap = sample.visible ? 32 : 0;
        list = new Rect(area.x, area.y, area.width, Math.max(ROW, area.height - 70 - gap));
        int half = (area.width - 4) / 2;
        sample.bounds = new Rect(area.x, bottom - 94, half, 26);
        saveSelection.bounds = new Rect(area.right() - half, bottom - 94, half, 26);
        int third = (area.width - 8) / 3;
        load.bounds = new Rect(area.x, bottom - 62, third, 26);
        rename.bounds = new Rect(load.bounds.right() + 4, bottom - 62, third, 26);
        delete.bounds = new Rect(rename.bounds.right() + 4, bottom - 62, area.right() - rename.bounds.right() - 4, 26);
        int width = Math.min(60, area.width / 7);
        copy.bounds = new Rect(area.x, bottom - 28, width, 26);
        paste.bounds = new Rect(copy.bounds.right() + 4, bottom - 28, width, 26);
        int start = paste.bounds.right() + 4;
        int saveWidth = Math.min(150, area.width / 3);
        name.bounds = new Rect(start, bottom - 28, area.right() - start - saveWidth - 4, 26);
        save.bounds = new Rect(area.right() - saveWidth, bottom - 28, saveWidth, 26);
    }

    private List<MaterialSets.Entry> current() {
        return target == null ? List.of()
            : target.current()
                .get();
    }

    private String loadProblem() {
        if (selected == null) return "Select a set";
        Material found = null;
        for (MaterialSets.Entry entry : selected.entries()) {
            Material material = resolve.apply(entry.block());
            if (material == null) continue;
            if (found != null && !target.mixes()) return "This field takes one block, and the set is a mix";
            found = material;
        }
        if (found == null) return "Every block in this set is missing in this pack";
        if (!target.mixes() && !available.test(found)) return "This block is unavailable here";
        return "";
    }

    private boolean confirmed(Button button) {
        if (armed == button) {
            armed = null;
            return true;
        }
        armed = button;
        return false;
    }

    private void save(boolean fromSelection) {
        Button action = fromSelection ? saveSelection : save;
        if (!action.enabled.getAsBoolean()) return;
        if (sets.find(name.value()) != null && !confirmed(action)) return;
        armed = null;
        selected = fromSelection ? sets.save(
            name.value(),
            target.selection()
                .sample())
            : sets.save(
                name.value(),
                current(),
                target.pattern()
                    .get());
        reveal();
    }

    private void paste(String text) {
        armed = null;
        Set incoming = MaterialSets.shared(text);
        if (incoming == null) {
            toasts.push(Toasts.Kind.WARNING, "Copy a material set from Forma first", null, null);
            return;
        }
        selected = sets.importSet(incoming);
        name.set(selected.name());
        reveal();
    }

    private void reveal() {
        int index = sets.sets()
            .indexOf(selected);
        first = Math.max(index - page() + 1, Math.min(first, index));
        toasts.push(Toasts.Kind.SUCCESS, "Saved " + selected.name(), null, null);
    }

    private String sampleProblem() {
        if (target == null || target.selection() == null) return "Choose an output field";
        String problem = target.selection()
            .sampleProblem();
        if (!problem.isEmpty()) return problem;
        for (var entry : target.selection()
            .sample()) {
            BlockVariant block = entry.block();
            Material material = resolve.apply(block);
            if (material != null && supported.test(material)) continue;
            String reason = material == null ? "Unavailable block"
                : material.blockEntity ? "Block entity" : "Unsupported variant";
            return reason + " · " + block.registry() + ":" + block.metadata();
        }
        return "";
    }

    private void sample() {
        if (!sampleProblem().isEmpty()) return;
        apply(
            "Selection",
            target.selection()
                .sample(),
            null);
    }

    private void load() {
        if (!loadProblem().isEmpty()) return;
        apply(selected.name(), selected.entries(), selected.pattern());
    }

    private void apply(String source, List<MaterialSets.Entry> entries, Pattern pattern) {
        List<MixEntry> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (MaterialSets.Entry entry : entries) {
            Material material = resolve.apply(entry.block());
            if (material == null) missing.add(
                entry.block()
                    .registry() + ":"
                    + entry.block()
                        .metadata());
            else {
                MixEntry mix = new MixEntry(material);
                mix.weight = entry.weight();
                found.add(mix);
            }
        }
        if (!missing.isEmpty()) toasts
            .push(Toasts.Kind.WARNING, source + " · missing in this pack: " + String.join(", ", missing), null, null);
        target.load()
            .accept(found, pattern);
        sets.usedAll(
            found.stream()
                .map(entry -> entry.material.block())
                .toList());
        loaded.run();
    }

    private void rename() {
        if (!rename.enabled.getAsBoolean() || !confirmed(rename)) return;
        selected = sets.rename(selected, name.value());
    }

    private void delete() {
        if (selected == null || !confirmed(delete)) return;
        toasts.push(Toasts.Kind.INFO, "Deleted " + selected.name(), null, null);
        sets.delete(selected);
        selected = null;
    }

    private int page() {
        return Math.max(1, (list.height - 4) / ROW);
    }

    private int rowAt(int y) {
        int index = first + (y - list.y - 2) / ROW;
        return y >= list.y + 2 && index < sets.sets()
            .size() ? index : -1;
    }

    private Rect row(int index) {
        return new Rect(list.x + 2, list.y + 2 + (index - first) * ROW, list.width - 4, ROW);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        Theme.surface(paint, list, Theme.WELL, Theme.LINE);
        List<Set> all = sets.sets();
        if (all.isEmpty()) {
            paint.label(
                "No saved sets. Name the current block or mix and save it.",
                new Rect(list.x + 10, list.y + 6, list.width - 20, 22),
                Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
            return;
        }
        first = Math.max(0, Math.min(first, all.size() - page()));
        for (int i = first; i < Math.min(all.size(), first + page()); i++) {
            Set set = all.get(i);
            Rect row = row(i);
            if (set == selected) paint.fill(row, Theme.ACTIVE);
            else if (input.hovered(this, row)) paint.fill(row, Theme.HOVER);
            int missing = 0;
            int iconX = row.x + 6;
            for (MaterialSets.Entry entry : set.entries()) {
                Material material = resolve.apply(entry.block());
                if (material == null) missing++;
                else if (iconX < row.x + 6 + 3 * 20) {
                    paint.image(material.icon, new Rect(iconX, row.y + 8, 18, 18));
                    iconX += 20;
                }
            }
            int textX = row.x + 6 + 3 * 20 + 4;
            paint.label(
                set.name(),
                new Rect(textX, row.y + 2, row.right() - textX - 8, 18),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
            String detail;
            if (set.entries()
                .size() == 1) {
                BlockVariant block = set.entries()
                    .get(0)
                    .block();
                detail = block.registry() + ":" + block.metadata();
            } else {
                detail = set.ratio();
                if (set.pattern() == null) detail = set.entries()
                    .size() + " block mix · "
                    + detail;
            }
            if (set.pattern() != null) detail = set.pattern()
                .mode().label + " · "
                + detail;
            if (missing > 0) detail += " · " + missing + " missing";
            paint.label(
                detail,
                new Rect(textX, row.y + 18, row.right() - textX - 8, 16),
                missing > 0 ? Theme.INVALID : Theme.MUTED,
                Face.SMALL,
                Align.LEFT);
        }
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 0 || !list.contains(x, y)) return false;
        int index = rowAt(y);
        if (index < 0) return false;
        selected = sets.sets()
            .get(index);
        armed = null;
        name.set(selected.name());
        long now = System.nanoTime();
        if (lastClick == selected && now - clickedAt < 350_000_000L) {
            lastClick = null;
            load.press();
        } else {
            lastClick = selected;
            clickedAt = now;
        }
        return false;
    }

    @Override
    protected boolean wheel(int x, int y, int steps) {
        if (!list.contains(x, y)) return false;
        first = Math.max(
            0,
            Math.min(
                sets.sets()
                    .size() - page(),
                first - steps));
        return true;
    }

    @Override
    public String tooltip(int x, int y) {
        int index = list.contains(x, y) ? rowAt(y) : -1;
        if (index < 0) return "";
        StringBuilder text = new StringBuilder();
        Set set = sets.sets()
            .get(index);
        Pattern pattern = set.pattern();
        if (pattern != null && target.selection() != null) text.append(switch (pattern.mode()) {
            case RANDOM -> "Random";
            case DEPTH -> "Depth · " + pattern.scale() + " blocks";
            case SHADE, OCCLUSION -> pattern.mode().label + " · " + pattern.strength() + "%";
            case DAMP -> "Damp · Height " + pattern.scale() + " · " + pattern.strength() + "%";
            case WEAR -> "Wear · Scale " + pattern.scale();
            case CLUSTERED -> "Clustered · Scale " + pattern.scale();
            case GRADIENT -> (pattern.spherical() ? "Spherical" : "Planar") + " gradient · Dither "
                + pattern.dither()
                + "\nPick new start and end pins after loading";
        });
        for (MaterialSets.Entry entry : set.entries()) {
            Material material = resolve.apply(entry.block());
            if (text.length() > 0) text.append('\n');
            text.append(entry.weight())
                .append(" × ")
                .append(material == null ? "Missing" : material.name)
                .append("  ·  ")
                .append(
                    entry.block()
                        .registry())
                .append(':')
                .append(
                    entry.block()
                        .metadata());
        }
        return text.toString();
    }
}
