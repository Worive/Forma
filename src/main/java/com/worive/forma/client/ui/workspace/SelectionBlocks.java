package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialSets;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

/** Counts block variants in the committed selection without reading the whole region in one tick. */
final class SelectionBlocks {

    private static final int MAX_SAMPLE_TYPES = 32;
    private static final int ROW = 26;
    private static final int CELLS_PER_TICK = 8192;
    private static final int REFRESH_TICKS = 20;

    private final Selection selection;
    private final Function<BlockPos, BlockVariant> read;
    private final NumberFormat numbers;
    private final NumberFormat percent = NumberFormat.getPercentInstance(Locale.ROOT);
    private final Map<BlockVariant, String> names = new HashMap<>();
    private final Map<BlockVariant, Long> pending = new HashMap<>();
    private Map<BlockVariant, Long> counts;
    private List<Map.Entry<BlockVariant, Long>> rows = Collections.emptyList();
    private List<MaterialSets.Entry> sampled;
    private Iterator<Cuboid> boxes;
    private Iterator<BlockPos> cells;
    private long revision = -1;
    private int refresh;
    private boolean unloaded;

    SelectionBlocks(Selection selection, Function<BlockPos, BlockVariant> read, List<Material> materials,
        NumberFormat numbers) {
        this.selection = selection;
        this.read = read;
        this.numbers = numbers;
        for (Material material : materials) names.putIfAbsent(material.block(), material.name);
        names.put(new BlockVariant("minecraft:air", 0), "Air");
    }

    void tick(boolean active) {
        if (!active || revision != selection.revision()) {
            revision = active ? selection.revision() : -1;
            counts = null;
            rows = Collections.emptyList();
            boxes = null;
            cells = null;
            pending.clear();
            refresh = 0;
            unloaded = false;
        }
        if (!active || selection.count() == 0) return;
        if (boxes == null) {
            if (refresh > 0) {
                refresh--;
                return;
            }
            boxes = selection.disjointSnapshot()
                .iterator();
            cells = boxes.next()
                .iterator();
        }
        for (int i = 0; i < CELLS_PER_TICK; i++) {
            if (!cells.hasNext()) {
                if (!boxes.hasNext()) break;
                cells = boxes.next()
                    .iterator();
            }
            BlockVariant block = read.apply(cells.next());
            if (block == null) {
                unloaded = true;
                counts = null;
                rows = Collections.emptyList();
                finishScan();
                return;
            }
            pending.merge(block, 1L, Long::sum);
        }
        if (!cells.hasNext() && !boxes.hasNext()) {
            unloaded = false;
            counts = new HashMap<>(pending);
            sampled = null;
            rows = new ArrayList<>(counts.entrySet());
            rows.sort(
                Map.Entry.<BlockVariant, Long>comparingByValue()
                    .reversed()
                    .thenComparing(entry -> name(entry.getKey()))
                    .thenComparing(
                        entry -> entry.getKey()
                            .registry())
                    .thenComparingInt(
                        entry -> entry.getKey()
                            .metadata()));
            finishScan();
        }
    }

    private void finishScan() {
        boxes = null;
        cells = null;
        pending.clear();
        refresh = REFRESH_TICKS;
    }

    private boolean ready() {
        return counts != null && revision == selection.revision();
    }

    boolean hasSelection() {
        return selection.count() > 0;
    }

    String sampleProblem() {
        if (!ready()) return status();
        int variants = 0;
        for (var row : rows) {
            if (row.getKey()
                .registry()
                .equals("minecraft:air")) continue;
            if (++variants > MAX_SAMPLE_TYPES) return "Select at most " + MAX_SAMPLE_TYPES + " non-air variants";
        }
        return variants == 0 ? "Selection contains only air" : "";
    }

    /** Keep exact ratios where possible. Scale large coprime counts without dropping rare variants. */
    List<MaterialSets.Entry> sample() {
        if (!ready()) return List.of();
        if (sampled != null) return sampled;
        if (!sampleProblem().isEmpty()) return List.of();
        long divisor = 0;
        long largest = 0;
        for (var row : rows) {
            if (row.getKey()
                .registry()
                .equals("minecraft:air")) continue;
            long count = row.getValue();
            largest = Math.max(largest, count);
            while (count != 0) {
                long remainder = divisor % count;
                divisor = count;
                count = remainder;
            }
        }
        List<MaterialSets.Entry> entries = new ArrayList<>();
        for (var row : rows) {
            if (row.getKey()
                .registry()
                .equals("minecraft:air")) continue;
            long weight = largest / divisor <= OutputPattern.MAX_WEIGHT ? row.getValue() / divisor
                : Math.max(1L, Math.round((double) row.getValue() / largest * OutputPattern.MAX_WEIGHT));
            entries.add(new MaterialSets.Entry(row.getKey(), (int) weight));
        }
        sampled = List.copyOf(entries);
        return sampled;
    }

    /** Selected blocks that match any entry, or -1 before the count is ready or without entries. */
    long matches(List<BlockMask.Entry> filter) {
        if (filter.isEmpty() || !ready()) return -1;
        long matched = 0;
        for (Map.Entry<BlockVariant, Long> count : counts.entrySet()) {
            if (matches(filter, count.getKey())) matched += count.getValue();
        }
        return matched;
    }

    private static boolean matches(List<BlockMask.Entry> filter, BlockVariant block) {
        return BlockMask.Entry.matchesAny(filter, block.registry(), block.metadata());
    }

    String status() {
        if (selection.count() == 0) return "Select a region to inspect its blocks";
        if (unloaded && revision == selection.revision()) return "Selection includes unloaded blocks";
        return "Counting selected blocks…";
    }

    String types() {
        if (!ready()) return "";
        return numbers.format(rows.size()) + (rows.size() == 1 ? " type" : " types");
    }

    int height() {
        return ready() ? rows.size() * ROW + 8 : ROW + 8;
    }

    String tooltip(int y) {
        int index = y / ROW;
        if (!ready() || y < 0 || index >= rows.size()) return "";
        BlockVariant block = rows.get(index)
            .getKey();
        return block.registry() + " · Metadata " + block.metadata();
    }

    void draw(Paint paint, Rect area, Rect clip, List<BlockMask.Entry> filter, boolean showMetadata) {
        if (!ready()) {
            paint.label(status(), new Rect(area.x, area.y, area.width, ROW), Theme.MUTED, Face.SMALL, Align.LEFT);
            return;
        }
        int first = Math.max(0, (clip.y - area.y) / ROW);
        int last = Math.min(rows.size(), (clip.bottom() - area.y + ROW - 1) / ROW);
        for (int i = first; i < last; i++) {
            Map.Entry<BlockVariant, Long> entry = rows.get(i);
            int y = area.y + i * ROW;
            long count = entry.getValue();
            String value = numbers.format(count) + " (" + percent.format((double) count / selection.count()) + ")";
            int valueWidth = paint.monoWidth(value);
            BlockVariant block = entry.getKey();
            String name = name(block);
            if (showMetadata) name = "#" + block.metadata() + " · " + name;
            paint.fill(new Rect(area.x, y, area.width, ROW - 4), Theme.CONTROL);
            paint.label(
                name,
                new Rect(area.x + 8, y, area.width - valueWidth - 24, ROW - 4),
                Theme.TEXT,
                Face.SMALL,
                Align.LEFT);
            paint.label(
                value,
                new Rect(area.right() - valueWidth - 8, y, valueWidth, ROW - 4),
                matches(filter, block) ? Theme.READY : Theme.TEXT,
                Face.MONO,
                Align.RIGHT);
        }
    }

    private String name(BlockVariant block) {
        String name = names.get(block);
        if (name != null) return name;
        return block.metadata() == 0 ? block.registry() : block.registry() + " #" + block.metadata();
    }
}
