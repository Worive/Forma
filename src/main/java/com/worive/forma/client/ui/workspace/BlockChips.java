package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.MatchEntry;
import com.worive.forma.client.editor.EditorState.MixEntry;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;

/** An editable list of blocks to match, each with or without its exact metadata, for Replace and the mask. */
final class BlockChips extends Widget {

    static final int ROW = 28;

    private List<MatchEntry> entries;
    private final MaterialPalette palette;
    private final String title;
    private final Runnable afterPick;
    private final Button addBlock;
    private final List<Row> rows = new ArrayList<>();

    /** {@code afterPick} runs after the block picker chose a block, such as to reopen the popup that asked. */
    BlockChips(List<MatchEntry> entries, MaterialPalette palette, String title, Runnable afterPick) {
        this.entries = entries;
        this.palette = palette;
        this.title = title;
        this.afterPick = afterPick;
        addBlock = add(
            MaterialPalette.accepting(
                new Button("Add block", Icon.SEARCH, () -> pick(-1)),
                material -> available(material, -1),
                material -> put(-1, material)));
        addBlock.help = "Add a block to match";
    }

    static Button swapButton(EditorState state, BuildActions builds) {
        Button swap = new Button("Swap", null, () -> {
            if (state.pairOutputs()) {
                for (int i = 0; i < state.fillMix.size(); i++) {
                    MixEntry row = state.fillMix.get(i);
                    row.material = state.replaceSources.set(i, new MatchEntry(row.material)).material;
                }
                return;
            }
            MatchEntry from = state.replaceSources.set(0, new MatchEntry(state.material));
            state.material = from.material;
        });
        swap.quiet = true;
        swap.centerLabel = true;
        swap.help = "Swap the match and output blocks";
        swap.disabledHelp = () -> {
            if (builds.busy()) return "Wait for the edit to finish";
            if (state.pairOutputs()) return builds.fillOutputProblem();
            if (state.replaceSources.size() != 1) return "Choose one block to match";
            MatchEntry from = state.replaceSources.get(0);
            if (from.anyMetadata) return "Turn off Any meta to swap exact variants";
            if (state.usesFillMix()) return "Choose Single to swap blocks";
            if (state.material == null) return "Choose an output block";
            return from.material.block()
                .equals(state.material.block()) ? "Both blocks are the same" : "";
        };
        swap.enabled = () -> swap.disabledHelp.get()
            .isEmpty();
        return swap;
    }

    /** Edits another list; the rows follow on the next layout. */
    void entries(List<MatchEntry> next) {
        entries = next;
    }

    int contentHeight() {
        return entries.size() * ROW + 25;
    }

    void chooseSource() {
        pick(-1);
    }

    private void pick(int index) {
        palette.open(title, () -> index < 0 ? null : entries.get(index).material, material -> {
            put(index, material);
            afterPick.run();
        }, material -> available(material, index), index < 0 ? sets() : null);
    }

    /** Saves the list as a set, and adds a loaded set's blocks that are not listed yet. */
    private MaterialPalette.SetTarget sets() {
        return new MaterialPalette.SetTarget(() -> {
            List<MaterialSets.Entry> saved = new ArrayList<>();
            for (MatchEntry entry : entries) saved.add(new MaterialSets.Entry(entry.material.block(), 1));
            return saved;
        }, found -> {
            for (MixEntry entry : found) if (available(entry.material, -1)) entries.add(new MatchEntry(entry.material));
            afterPick.run();
        }, true);
    }

    private void put(int index, Material material) {
        if (index < 0) entries.add(new MatchEntry(material));
        else {
            MatchEntry replaced = new MatchEntry(material);
            replaced.anyMetadata = entries.get(index).anyMetadata;
            entries.set(index, replaced);
        }
    }

    private boolean available(Material material, int editing) {
        for (int i = 0; i < entries.size(); i++) {
            Material other = entries.get(i).material;
            if (i != editing && other.metadata == material.metadata && other.registry.equals(material.registry)) {
                return false;
            }
        }
        return true;
    }

    void layout(Rect area) {
        bounds = area;
        boolean stale = rows.size() != entries.size();
        for (int i = 0; !stale && i < rows.size(); i++) stale = rows.get(i).entry != entries.get(i);
        if (stale) {
            for (Row row : rows) remove(row);
            rows.clear();
            for (MatchEntry entry : entries) rows.add(add(new Row(entry)));
        }
        for (int i = 0; i < rows.size(); i++) rows.get(i)
            .layout(new Rect(area.x, area.y + i * ROW, area.width, 24));
        addBlock.bounds = new Rect(area.x, area.y + rows.size() * ROW, area.width, 25);
    }

    private final class Row extends Widget {

        private final MatchEntry entry;
        private final Button block;
        private final Button any;
        private final Button remove;

        Row(MatchEntry entry) {
            this.entry = entry;
            block = add(
                MaterialPalette.pickerButton(
                    () -> pick(entries.indexOf(entry)),
                    () -> entry.material,
                    "Change this block",
                    material -> available(material, entries.indexOf(entry)),
                    material -> put(entries.indexOf(entry), material)));
            any = add(new Button("Any meta", null, () -> entry.anyMetadata = !entry.anyMetadata));
            any.checkbox = true;
            any.active = () -> entry.anyMetadata;
            any.help = "Match every metadata variant of this block";
            remove = add(new Button("", Icon.CLOSE, () -> entries.remove(entry)));
            remove.quiet = true;
            remove.help = "Remove " + entry.material.name;
        }

        void layout(Rect area) {
            bounds = area;
            block.bounds = new Rect(area.x, area.y, area.width - 140, area.height);
            any.bounds = new Rect(area.right() - 134, area.y, 106, area.height);
            remove.bounds = new Rect(area.right() - 24, area.y, 24, area.height);
        }
    }
}
