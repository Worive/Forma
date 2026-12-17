package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SchematicImport.MaterialKey;
import com.worive.forma.client.editor.SchematicImport.Source;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** Source states only. Neither block metadata nor tile data establishes a survival item cost. */
final class ClipboardReport extends Button {

    private final Supplier<Snapshot> source;
    private final ToIntFunction<BlockClipboard.Cell> readMachine;
    private final NumberFormat numbers;
    private final Consumer<String> notice;
    private BlockCounts lastCounts;
    private Map<String, Integer> lastMissing;
    private String summary;

    ClipboardReport(String label, Runnable action, Supplier<Snapshot> source, NumberFormat numbers,
        Consumer<String> notice) {
        this(label, action, source, numbers, notice, cell -> 0);
    }

    ClipboardReport(String label, Runnable action, Supplier<Snapshot> source, NumberFormat numbers,
        Consumer<String> notice, ToIntFunction<BlockClipboard.Cell> readMachine) {
        super(label, Icon.CLIPBOARD, action);
        this.readMachine = readMachine;
        this.source = source;
        this.numbers = numbers;
        this.notice = notice;
    }

    @Override
    public String tooltip(int x, int y) {
        String context = super.tooltip(x, y);
        Snapshot report = enabled.getAsBoolean() ? source.get() : null;
        if (report == null) return context;
        // Both preview and clipboard rebuild their counts on each change.
        if (lastCounts != report.counts || lastMissing != report.unresolved) {
            summary = report.summary(numbers, readMachine);
            lastCounts = report.counts;
            lastMissing = report.unresolved;
        }
        return (context.isEmpty() ? "" : context + "\n") + summary;
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 1) return super.down(input, x, y, button);
        Snapshot report = enabled.getAsBoolean() ? source.get() : null;
        if (input.clipboard != null && report != null) {
            notice.accept(
                copy(input, report.export(readMachine)) ? "Copied build list"
                    : "Clipboard unavailable · Report not copied");
        }
        // Never capture a secondary click. Button.up would start placement.
        return false;
    }

    /** Minecraft may silently ignore a write when the desktop clipboard is busy. */
    static boolean copy(Input input, String text) {
        try {
            if (input.clipboard == null) return false;
            input.clipboard.write(text);
            String read = input.clipboard.read();
            return read != null && text.equals(read.replace("\r\n", "\n"));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    record Snapshot(String heading, BlockCounts counts, BlockClipboard single, BlockClipboard layout, int copies,
        int omitted, int spacing, Map<String, Integer> unresolved, Map<BlockPos, Integer> machineIds,
        Predicate<BlockVariant> ordinary) {

        Snapshot(BlockCounts counts, BlockClipboard clipboard, Map<String, Integer> missing,
            Predicate<BlockVariant> ordinary) {
            this(
                "Clipboard blocks · source",
                counts,
                clipboard,
                clipboard,
                1,
                clipboard.omittedCells(),
                clipboard.spacingCells,
                missing,
                Map.of(),
                ordinary);
        }

        static Snapshot preview(BlockClipboard single, BlockClipboard result, int copies, List<Source> sources,
            Set<Source> replaced, Map<BlockPos, Integer> machineIds, Predicate<BlockVariant> ordinary) {
            Map<String, Integer> unresolved = missing(copies, sources, replaced);
            BlockCounts counts = BlockCounts.count(
                result.cells.stream()
                    .map(cell -> cell.block));
            return new Snapshot(
                "Preview blocks",
                counts,
                single,
                result,
                copies,
                result.omittedCells(),
                result.spacingCells,
                unresolved,
                machineIds,
                ordinary);
        }

        static Map<String, Integer> missing(int copies, List<Source> sources, Set<Source> replaced) {
            Map<String, Integer> unresolved = new TreeMap<>();
            for (Source source : sources) {
                if (source.variant() == null && !replaced.contains(source))
                    unresolved.merge(source.registry(), source.count() * copies, Integer::sum);
            }
            return unresolved;
        }

        private int otherOmissions() {
            return omitted - unresolved.values()
                .stream()
                .mapToInt(Integer::intValue)
                .sum();
        }

        String summary(NumberFormat numbers, ToIntFunction<BlockClipboard.Cell> readMachine) {
            StringBuilder text = new StringBuilder("Build list · block states only · item costs unknown\n");
            if (!unresolved.isEmpty()) text.append("Unresolved mappings · affected cells · ")
                .append(numbers.format(omitted - otherOmissions()))
                .append('\n');
            if (otherOmissions() > 0) text.append("Cells omitted · ")
                .append(numbers.format(otherOmissions()))
                .append('\n');
            if (spacing > 0) text.append("Repeat spacing · ")
                .append(numbers.format(spacing))
                .append(spacing == 1 ? " cell\n" : " cells\n");
            int manual = 0;
            int defaults = 0;
            int unknown = 0;
            for (var row : materials(readMachine).entrySet()) {
                Amount amount = row.getValue();
                manual += amount.manual;
                defaults += amount.defaults;
                if (unknownMachine(row.getKey())) unknown += amount.count;
            }
            if (manual > 0) text.append("Block entities · configure manually · ")
                .append(numbers.format(manual))
                .append('\n');
            if (defaults > 0) text.append("Non-GT tiles without saved data · ")
                .append(numbers.format(defaults))
                .append('\n');
            if (unknown > 0) text.append("Unresolved GT machine IDs · ")
                .append(numbers.format(unknown))
                .append('\n');
            return text + MaterialAction.summary(counts, heading, numbers);
        }

        String export() {
            return export(cell -> 0);
        }

        private record Amount(int count, int manual, int defaults) {

            static final Amount NONE = new Amount(0, 0, 0);
        }

        private Map<MaterialKey, Amount> materials(ToIntFunction<BlockClipboard.Cell> readMachine) {
            Map<BlockVariant, Map<Integer, Integer>> machines = new HashMap<>();
            Map<BlockVariant, Integer> stored = new HashMap<>();
            for (BlockClipboard.Cell cell : single.cells) {
                if (SchematicImport.GT_MACHINES.equals(cell.block.registry())) {
                    int id = machineId(cell, readMachine);
                    machines.computeIfAbsent(cell.block, key -> new TreeMap<>())
                        .merge(id, copies, Integer::sum);
                } else if (cell.data != null) stored.merge(cell.block, copies, Integer::sum);
            }
            Map<MaterialKey, Amount> rows = new LinkedHashMap<>();
            counts.rows()
                .forEach(row -> {
                    BlockVariant block = row.getKey();
                    if (machines.containsKey(block)) {
                        machines.get(block)
                            .forEach((id, count) -> rows.put(new MaterialKey(block, id), new Amount(count, count, 0)));
                    } else {
                        int saved = stored.getOrDefault(block, 0);
                        int manual = saved == row.getValue() || ordinary.test(block) ? saved : row.getValue();
                        rows.put(new MaterialKey(block, 0), new Amount(row.getValue(), manual, manual - saved));
                    }
                });
            return rows;
        }

        private int machineId(BlockClipboard.Cell cell, ToIntFunction<BlockClipboard.Cell> readMachine) {
            if (cell.data == null || !SchematicImport.GT_MACHINES.equals(cell.block.registry())) return 0;
            Integer id = machineIds.get(cell.offset);
            return id == null || id == 0 ? readMachine.applyAsInt(cell) : id;
        }

        private static boolean unknownMachine(MaterialKey key) {
            return key.machineId() == 0 && SchematicImport.GT_MACHINES.equals(
                key.variant()
                    .registry());
        }

        private static String status(MaterialKey key, Amount amount) {
            if (SchematicImport.GT_MACHINES.equals(
                key.variant()
                    .registry()))
                return key.machineId() == 0 ? "Unresolved GT machine ID" : "GT machine #" + key.machineId();
            if (amount.defaults > 0) {
                if (amount.defaults == amount.manual) return "Block entity without saved data";
                return "Block entity data: " + (amount.manual - amount.defaults)
                    + " saved, "
                    + amount.defaults
                    + " without saved data";
            }
            return amount.manual == 0 ? "Block state" : "Block entity data";
        }

        record Comparison(String text, int positions, int manual) {}

        String changesFrom(Snapshot clipboard, ToIntFunction<BlockClipboard.Cell> readMachine) {
            return compare(clipboard, readMachine).text();
        }

        Comparison compare(Snapshot clipboard, ToIntFunction<BlockClipboard.Cell> readMachine) {
            Map<MaterialKey, Amount> before = clipboard.materials(readMachine);
            Map<MaterialKey, Amount> after = materials(readMachine);
            before.keySet()
                .forEach(key -> after.putIfAbsent(key, Amount.NONE));
            StringBuilder text = new StringBuilder(
                "Add\tRemove\tRegistry\tMetadata\tClipboard (baseline)\tPreview\tConfigure manually (preview)\tStatus (item costs unknown)");
            after.forEach((key, target) -> {
                Amount source = before.getOrDefault(key, Amount.NONE);
                int delta = target.count - source.count;
                boolean unknown = unknownMachine(key);
                if (delta == 0 && target.manual == 0 && source.manual == 0) return;
                text.append('\n');
                if (unknown) text.append('\t');
                else text.append(Math.max(delta, 0))
                    .append('\t')
                    .append(Math.max(-delta, 0));
                text.append('\t')
                    .append(
                        reportName(
                            key.variant()
                                .registry()))
                    .append('\t')
                    .append(
                        key.variant()
                            .metadata())
                    .append('\t')
                    .append(source.count)
                    .append('\t')
                    .append(target.count)
                    .append('\t')
                    .append(target.manual)
                    .append('\t')
                    .append(status(key, target.count == 0 ? source : target));
            });
            if (text.indexOf("\n") < 0) text.append("\n\t\t\t\t\t\t\tNo block count changes");
            int positions = appendLayout(text, clipboard, readMachine);
            clipboard.exclusions(text, true);
            exclusions(text, false);
            return new Comparison(
                text.toString(),
                positions,
                after.values()
                    .stream()
                    .mapToInt(Amount::manual)
                    .sum());
        }

        /** Compare placed states relative to each copy's minimum corner. Missing cells do not imply a world clear. */
        private int appendLayout(StringBuilder text, Snapshot clipboard,
            ToIntFunction<BlockClipboard.Cell> readMachine) {
            Map<BlockPos, MaterialKey> remaining = new LinkedHashMap<>();
            clipboard.positions(readMachine, remaining::put);
            int[] changed = { 0 };
            positions(readMachine, (pos, key) -> {
                MaterialKey old = remaining.remove(pos);
                if (key.equals(old)) return;
                if (++changed[0] <= MAX_OFFSETS) {
                    if (old != null) location(text, old, "Clipboard", pos);
                    location(text, key, old == null ? "Preview only" : "Preview", pos);
                }
            });
            int differences = changed[0];
            for (var entry : remaining.entrySet()) {
                if (++differences <= MAX_OFFSETS) location(text, entry.getValue(), "Clipboard only", entry.getKey());
            }
            if (differences > MAX_OFFSETS) text.append("\n\t\t\t\t\t\t\tShowing first ")
                .append(MAX_OFFSETS)
                .append(" of ")
                .append(differences)
                .append(" differing block positions");
            return differences;
        }

        private static final int MAX_OFFSETS = 128;

        private void positions(ToIntFunction<BlockClipboard.Cell> readMachine,
            BiConsumer<BlockPos, MaterialKey> visit) {
            // SchematicRepeat emits each copy in source order. Resolve each machine once for the whole grid.
            var keys = single.cells.stream()
                .map(cell -> new MaterialKey(cell.block, machineId(cell, readMachine)))
                .toList();
            int index = 0;
            for (var cell : layout.cells) {
                MaterialKey key = keys.get(index++ % keys.size());
                if (!cell.block.registry()
                    .equals("minecraft:air")) visit.accept(cell.offset, key);
            }
        }

        private static void location(StringBuilder text, MaterialKey key, String side, BlockPos offset) {
            BlockVariant block = key.variant();
            text.append("\n\t\t")
                .append(reportName(block.registry()))
                .append('\t')
                .append(block.metadata())
                .append("\t\t\t\t")
                .append(side)
                .append(" at ")
                .append(offset)
                .append(" (local XYZ)");
            if (key.machineId() != 0) text.append(" · GT machine #")
                .append(key.machineId());
            else if (unknownMachine(key)) text.append(" · Unresolved GT machine ID");
        }

        private void exclusions(StringBuilder text, boolean clipboard) {
            String column = clipboard ? "\t\t" : "\t\t\t";
            String remaining = clipboard ? "\t\t\t" : "\t\t";
            unresolved.forEach(
                (name, count) -> text.append("\n\t\t")
                    .append(reportName(name))
                    .append(column)
                    .append(count)
                    .append(remaining)
                    .append("Unresolved mapping"));
            if (otherOmissions() > 0) text.append("\n\t\t")
                .append(column)
                .append(otherOmissions())
                .append(remaining)
                .append("Omitted");
            if (spacing > 0) text.append("\n\t\t")
                .append(column)
                .append(spacing)
                .append(remaining)
                .append("Repeat spacing");
        }

        String export(ToIntFunction<BlockClipboard.Cell> readMachine) {
            StringBuilder text = new StringBuilder(
                "Build list · blocks (item costs unknown)\tRegistry\tMetadata\tConfigure manually\tStatus\tExcluded cells");
            materials(readMachine).forEach(
                (key, amount) -> append(text, key.variant(), amount.count, amount.manual, status(key, amount)));
            unresolved.forEach(
                (name, count) -> text.append("\n\t")
                    .append(reportName(name))
                    .append("\t\t\tUnresolved mapping\t")
                    .append(count));
            if (otherOmissions() > 0) text.append("\n\t\t\t\tOmitted\t")
                .append(otherOmissions());
            if (spacing > 0) text.append("\n\t\t\t\tRepeat spacing\t")
                .append(spacing);
            return text.toString();
        }

        // A schematic may supply arbitrary names. Keep each one in a single spreadsheet text cell.
        private static String reportName(String name) {
            String value = name.replace('\t', ' ')
                .replace('\r', ' ')
                .replace('\n', ' ');
            String first = value.trim();
            return !first.isEmpty() && "=+-@".indexOf(first.charAt(0)) >= 0 ? "'" + value : value;
        }

        private static void append(StringBuilder text, BlockVariant block, int count, int manual, String status) {
            text.append('\n')
                .append(count)
                .append('\t')
                .append(reportName(block.registry()))
                .append('\t')
                .append(block.metadata())
                .append('\t')
                .append(manual)
                .append('\t')
                .append(status)
                .append('\t');
        }
    }
}
