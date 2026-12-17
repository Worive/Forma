package com.worive.forma.client.ui.workspace;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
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
        return (context.isEmpty() ? "" : context + "\n") + report.summary(numbers);
    }

    @Override
    protected boolean down(Input input, int x, int y, int button) {
        if (button != 1) return super.down(input, x, y, button);
        Snapshot report = enabled.getAsBoolean() ? source.get() : null;
        if (input.clipboard != null && report != null) {
            notice.accept(
                copy(input, report.export(readMachine)) ? "Copied rebuild report"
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

    record Snapshot(String heading, BlockCounts counts, BlockClipboard single, int copies, int omitted,
        Map<String, Integer> unresolved, Map<BlockPos, Integer> machineIds) {

        Snapshot(BlockCounts counts, BlockClipboard clipboard, Map<String, Integer> missing) {
            this("Clipboard blocks · source", counts, clipboard, 1, clipboard.omitted.size(), missing, Map.of());
        }

        static Snapshot preview(BlockClipboard single, BlockClipboard result, int copies, List<Source> sources,
            Set<Source> replaced, Map<BlockPos, Integer> machineIds) {
            Map<String, Integer> unresolved = missing(copies, sources, replaced);
            BlockCounts counts = BlockCounts.count(
                result.cells.stream()
                    .map(cell -> cell.block));
            return new Snapshot(
                "Preview blocks",
                counts,
                single,
                copies,
                result.omitted.size(),
                unresolved,
                machineIds);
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

        String summary(NumberFormat numbers) {
            StringBuilder text = new StringBuilder("Block states only · item costs unknown\n");
            if (!unresolved.isEmpty()) text.append("Unresolved mappings · affected cells · ")
                .append(numbers.format(omitted - otherOmissions()))
                .append('\n');
            if (otherOmissions() > 0) text.append("Cells omitted · ")
                .append(numbers.format(otherOmissions()))
                .append('\n');
            if (single.blockEntities > 0) text.append("Block entities · configure manually · ")
                .append(numbers.format(single.blockEntities * copies))
                .append('\n');
            return text + MaterialAction.summary(counts, heading, numbers);
        }

        String export() {
            return export(cell -> 0);
        }

        private record Amount(int count, int manual) {

            static final Amount NONE = new Amount(0, 0);
        }

        private Map<MaterialKey, Amount> materials(ToIntFunction<BlockClipboard.Cell> readMachine) {
            Map<BlockVariant, Map<Integer, Integer>> machines = new HashMap<>();
            Map<BlockVariant, Integer> manual = new HashMap<>();
            for (BlockClipboard.Cell cell : single.cells) {
                if (SchematicImport.GT_MACHINES.equals(cell.block.registry())) {
                    int id = cell.data == null ? 0 : machineIds.getOrDefault(cell.offset, 0);
                    if (id == 0 && cell.data != null) id = readMachine.applyAsInt(cell);
                    machines.computeIfAbsent(cell.block, key -> new TreeMap<>())
                        .merge(id, copies, Integer::sum);
                } else if (cell.data != null) manual.merge(cell.block, copies, Integer::sum);
            }
            Map<MaterialKey, Amount> rows = new LinkedHashMap<>();
            counts.rows()
                .forEach(row -> {
                    BlockVariant block = row.getKey();
                    if (machines.containsKey(block)) {
                        machines.get(block)
                            .forEach((id, count) -> rows.put(new MaterialKey(block, id), new Amount(count, count)));
                    } else {
                        rows.put(new MaterialKey(block, 0), new Amount(row.getValue(), manual.getOrDefault(block, 0)));
                    }
                });
            return rows;
        }

        private static String status(MaterialKey key, int manual) {
            if (SchematicImport.GT_MACHINES.equals(
                key.variant()
                    .registry()))
                return key.machineId() == 0 ? "Unresolved GT machine ID" : "GT machine #" + key.machineId();
            return manual == 0 ? "Block state" : "Block entity data";
        }

        String changesFrom(Snapshot clipboard, ToIntFunction<BlockClipboard.Cell> readMachine) {
            Map<MaterialKey, Amount> before = clipboard.materials(readMachine);
            Map<MaterialKey, Amount> after = materials(readMachine);
            before.keySet()
                .forEach(key -> after.putIfAbsent(key, Amount.NONE));
            StringBuilder text = new StringBuilder(
                "Add\tRemove\tRegistry\tMetadata\tClipboard\tPreview\tConfigure manually (preview)\tStatus (item costs unknown)");
            after.forEach((key, target) -> {
                Amount source = before.getOrDefault(key, Amount.NONE);
                int delta = target.count - source.count;
                boolean unknown = key.machineId() == 0 && SchematicImport.GT_MACHINES.equals(
                    key.variant()
                        .registry());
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
                    .append(status(key, source.manual + target.manual));
            });
            clipboard.exclusions(text, true);
            exclusions(text, false);
            if (text.indexOf("\n") < 0) text.append("\n\t\t\t\t\t\t\tNo block count changes");
            return text.toString();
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
        }

        String export(ToIntFunction<BlockClipboard.Cell> readMachine) {
            StringBuilder text = new StringBuilder(
                "Blocks (item costs unknown)\tRegistry\tMetadata\tConfigure manually\tStatus\tExcluded cells");
            materials(readMachine).forEach(
                (key, amount) -> append(text, key.variant(), amount.count, amount.manual, status(key, amount.manual)));
            unresolved.forEach(
                (name, count) -> text.append("\n\t")
                    .append(reportName(name))
                    .append("\t\t\tUnresolved mapping\t")
                    .append(count));
            if (otherOmissions() > 0) text.append("\n\t\t\t\tOmitted\t")
                .append(otherOmissions());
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
