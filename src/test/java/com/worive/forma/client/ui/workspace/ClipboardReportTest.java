package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.NumberFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import org.junit.Test;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.editor.SchematicImport;
import com.worive.forma.client.editor.SchematicRepeat;
import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockClipboard.Cell;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class ClipboardReportTest {

    private final BlockPos origin = new BlockPos(0, 0, 0);
    private final BlockPos second = new BlockPos(1, 0, 0);
    private final BlockPos end = new BlockPos(2, 0, 0);
    private final BlockVariant block = new BlockVariant("mod:block", 14);

    private static byte[] tileData() throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (GZIPOutputStream stream = new GZIPOutputStream(data)) {
            stream.write(42);
        }
        return data.toByteArray();
    }

    @Test
    public void repeatedSubstitutionsCountDefaultTilesAlongsideSavedDataAndUnknownMachines() throws IOException {
        BlockVariant stone = new BlockVariant("minecraft:stone", 0);
        BlockVariant casing = new BlockVariant(SchematicImport.GT_MACHINES, 4);
        BlockClipboard original = new BlockClipboard(
            end,
            List.of(new Cell(origin, stone), new Cell(second, block, tileData()), new Cell(end, casing)));
        var file = new SchematicImport(original, List.of(), "");
        var replaced = file.replace(Map.of(), Map.of(new SchematicImport.MaterialKey(stone, 0), block));
        var grid = new SchematicRepeat.Grid(2, 1, 1, 1);
        var target = ClipboardReport.Snapshot.preview(
            replaced,
            SchematicRepeat.repeat(replaced, grid),
            2,
            file.sources(),
            Set.of(),
            Map.of(),
            variant -> !variant.equals(block));
        var current = ClipboardReport.Snapshot
            .preview(original, original, 1, file.sources(), Set.of(), Map.of(), variant -> !variant.equals(block));
        String summary = target.summary(NumberFormat.getInstance(), cell -> 0);
        assertTrue(summary.contains("configure manually · 6"));
        assertTrue(summary.contains("Non-GT tiles without saved data · 2"));
        assertTrue(summary.contains("Unresolved GT machine IDs · 2"));
        String status = "Block entity data: 2 saved, 2 without saved data";
        assertTrue(
            target.export()
                .contains("4\tmod:block\t14\t4\t" + status));
        assertTrue(
            target.changesFrom(current, cell -> 0)
                .contains("3\t0\tmod:block\t14\t1\t4\t4\t" + status));
    }

    @Test
    public void ignoredClipboardWriteDoesNotReportSuccess() {
        var input = new Input(new Widget(), new TextEdit.Clipboard() {

            public String read() {
                return "old clipboard";
            }

            public void write(String text) {}
        });
        assertFalse(ClipboardReport.copy(input, "Add\tRemove"));
    }

    @Test
    public void repeatSeparatesMissingMappingsFromGapsAndSavedHoles() throws IOException {
        BlockClipboard original = BlockClipboard
            .imported(end, List.of(new Cell(origin, block, tileData())), Set.of(second, end), List.of());
        SchematicImport file = new SchematicImport(
            original,
            List.of(new SchematicImport.Missing("missing:ore", List.of(second))),
            "");
        var grid = new SchematicRepeat.Grid(2, 1, 1, 1);
        var report = ClipboardReport.Snapshot.preview(
            original,
            SchematicRepeat.repeat(original, grid),
            2,
            file.sources(),
            Set.of(),
            Map.of(),
            variant -> true);
        assertTrue(
            report.summary(NumberFormat.getInstance(), cell -> 0)
                .contains("Cells omitted · 2\nRepeat spacing · 1 cell\n"));
        assertEquals(
            2,
            report.counts()
                .total());
        assertTrue(
            report.summary(NumberFormat.getInstance(), cell -> 0)
                .contains("Unresolved mappings"));
        assertTrue(
            report.export()
                .endsWith(
                    "2\tmod:block\t14\t2\tBlock entity data\t\n\tmissing:ore\t\t\tUnresolved mapping\t2\n\t\t\t\tOmitted\t2\n\t\t\t\tRepeat spacing\t1"));
        assertTrue(
            report
                .changesFrom(
                    ClipboardReport.Snapshot
                        .preview(original, original, 1, file.sources(), Set.of(), Map.of(), variant -> true),
                    cell -> 0)
                .contains("1\t0\tmod:block\t14\t1\t2\t2\tBlock entity data"));
        BlockClipboard remapped = file.replace(Map.of("missing:ore", new BlockVariant("mod:block", 3)));
        var resolved = ClipboardReport.Snapshot.preview(
            remapped,
            SchematicRepeat.repeat(remapped, grid),
            2,
            file.sources(),
            Set.of(
                file.sources()
                    .get(0)),
            Map.of(),
            variant -> true);
        assertFalse(
            resolved.export()
                .contains("missing:ore"));
        assertTrue(
            resolved.export()
                .contains("2\tmod:block\t3\t0\tBlock state"));
        assertEquals(
            4,
            resolved.counts()
                .total());
    }

    @Test
    public void fourCopiesReportNineSpacingCellsOnTheCorrectSideOfEachComparison() {
        var single = new BlockClipboard(
            end,
            List.of(new Cell(origin, block), new Cell(second, block), new Cell(end, block)));
        var repeated = SchematicRepeat.repeat(single, new SchematicRepeat.Grid(2, 2, 1, 1));
        var preview = ClipboardReport.Snapshot
            .preview(single, repeated, 4, List.of(), Set.of(), Map.of(), variant -> true);
        var baseline = ClipboardReport.Snapshot
            .preview(single, single, 1, List.of(), Set.of(), Map.of(), variant -> true);
        var loaded = new ClipboardReport.Snapshot(preview.counts(), repeated, Map.of(), variant -> true);
        assertEquals(0, preview.omitted());
        assertEquals(9, preview.spacing());
        assertEquals(preview.export(), loaded.export());
        String summary = preview.summary(NumberFormat.getInstance(), cell -> 0);
        assertTrue(summary.contains("Repeat spacing · 9 cells"));
        assertFalse(summary.contains("omitted"));
        String list = preview.export();
        assertTrue(list.startsWith("Build list"));
        assertTrue(list.contains("\n12\tmod:block"));
        assertTrue(list.endsWith("\n\t\t\t\tRepeat spacing\t9"));
        assertFalse(list.contains("Omitted"));
        String changes = preview.changesFrom(baseline, cell -> 0);
        assertTrue(changes.contains("Clipboard (baseline)\tPreview"));
        assertTrue(changes.contains("\n9\t0\tmod:block\t14\t3\t12"));
        assertTrue(changes.endsWith("\n\t\t\t\t\t9\t\tRepeat spacing"));
        assertTrue(
            baseline.changesFrom(loaded, cell -> 0)
                .endsWith("\n\t\t\t\t9\t\t\tRepeat spacing"));
        for (String line : list.split("\n")) assertEquals(6, line.split("\t", -1).length);
        for (String line : changes.split("\n")) assertEquals(8, line.split("\t", -1).length);
    }

    @Test
    public void machineIdsAreSeparateEvenWhenCasingMetadataMatches() {
        BlockVariant casing = new BlockVariant(SchematicImport.GT_MACHINES, 4);
        BlockClipboard source = new BlockClipboard(
            end,
            List.of(
                new Cell(origin, casing, new byte[1]),
                new Cell(second, casing, new byte[1]),
                new Cell(end, casing, new byte[1])));
        String report = ClipboardReport.Snapshot
            .preview(source, source, 1, List.of(), Set.of(), Map.of(origin, 6, second, 9), variant -> true)
            .export();
        assertTrue(report.contains("\t4\t1\tGT machine #6"));
        assertTrue(report.contains("\t4\t1\tGT machine #9"));
        assertTrue(report.contains("\t4\t1\tUnresolved GT machine ID"));
    }

    @Test
    public void upgradeSeparatesMachinesAndLeavesUnknownIdsForManualReview() {
        BlockVariant casing = new BlockVariant(SchematicImport.GT_MACHINES, 4);
        BlockClipboard source = new BlockClipboard(
            end,
            List.of(new Cell(origin, casing, new byte[1]), new Cell(second, casing), new Cell(end, block)));
        var current = ClipboardReport.Snapshot
            .preview(source, source, 1, List.of(), Set.of(), Map.of(), variant -> true);
        var target = ClipboardReport.Snapshot
            .preview(source, source, 1, List.of(), Set.of(), Map.of(origin, 9), variant -> true);
        String changes = target.changesFrom(current, cell -> 6);
        String machine = "\tgregtech:gt.blockmachines\t4\t";
        assertTrue(changes.contains("\n1\t0" + machine + "0\t1\t1\tGT machine #9"));
        assertTrue(changes.contains("\n0\t1" + machine + "1\t0\t0\tGT machine #6"));
        assertTrue(changes.contains("\n\t" + machine + "1\t1\t1\tUnresolved GT machine ID"));
        assertFalse(changes.contains("mod:block"));
        assertTrue(changes.contains("Clipboard at 0, 0, 0 (local XYZ) · GT machine #6"));
        assertTrue(changes.contains("Preview at 0, 0, 0 (local XYZ) · GT machine #9"));
    }

    @Test
    public void comparisonKeepsExcludedCellsOnTheirOwnSideAndIgnoresAir() {
        var old = BlockClipboard.imported(end, List.of(new Cell(origin, block)), Set.of(second), List.of());
        var next = BlockClipboard.imported(
            end,
            List.of(
                new Cell(origin, new BlockVariant("mod:block", 3)),
                new Cell(second, new BlockVariant("minecraft:air", 0))),
            Set.of(end),
            List.of());
        var current = new ClipboardReport.Snapshot(
            BlockCounts.count(
                old.cells.stream()
                    .map(cell -> cell.block)),
            old,
            Map.of("+bad\nname", 1),
            variant -> true);
        var target = ClipboardReport.Snapshot.preview(next, next, 1, List.of(), Set.of(), Map.of(), variant -> true);
        String changes = target.changesFrom(current, cell -> 0);
        assertTrue(changes.contains("\n0\t1\tmod:block\t14"));
        assertTrue(changes.contains("\n1\t0\tmod:block\t3"));
        assertTrue(changes.contains("\n\t\t'+bad name\t\t1\t\t\tUnresolved mapping"));
        assertTrue(changes.contains("\n\t\t\t\t\t1\t\tOmitted"));
        assertFalse(changes.contains("minecraft:air"));
        for (String line : changes.split("\n")) assertEquals(8, line.split("\t", -1).length);
    }

    @Test
    public void movedRowShowsLocalOffsetsWithoutInventingMaterialCosts() {
        var old = new BlockClipboard(end, List.of(new Cell(origin, block), new Cell(second, block)));
        var next = new BlockClipboard(end, List.of(new Cell(second, block), new Cell(end, block)));
        var current = ClipboardReport.Snapshot.preview(old, old, 1, List.of(), Set.of(), Map.of(), variant -> true);
        var target = ClipboardReport.Snapshot.preview(next, next, 1, List.of(), Set.of(), Map.of(), variant -> true);
        String changes = target.changesFrom(current, cell -> 0);
        assertTrue(changes, changes.contains("Clipboard only at 0, 0, 0"));
        assertTrue(changes, changes.contains("Preview only at 2, 0, 0"));
        assertFalse(changes.contains("at 1, 0, 0"));
        assertTrue(changes.contains("No block count changes"));
        for (String line : changes.split("\n")) assertEquals(8, line.split("\t", -1).length);
    }

    @Test
    public void largeLayoutReportsTheFullDifferenceCountAndLimitsDetail() {
        var old = new BlockClipboard(origin, List.of());
        var single = new BlockClipboard(origin, List.of(new Cell(origin, block)));
        var repeated = SchematicRepeat.repeat(single, new SchematicRepeat.Grid(6, 6, 4, 0));
        var target = ClipboardReport.Snapshot.preview(single, repeated, 144, List.of(), Set.of(), Map.of(), v -> true);
        var current = ClipboardReport.Snapshot.preview(old, old, 1, List.of(), Set.of(), Map.of(), v -> true);
        String changes = target.changesFrom(current, cell -> 0);
        assertTrue(changes.contains("Showing first 128 of 144 differing block positions"));
        assertEquals(128, changes.split("Preview only at", -1).length - 1);
    }

    @Test
    public void missingNamesStayInOneTextCell() {
        var source = BlockClipboard.imported(origin, List.of(), Set.of(origin), List.of());
        var report = new ClipboardReport.Snapshot(
            new BlockCounts(0, List.of()),
            source,
            Map.of(" =1+1\tbad\nname", 1),
            variant -> true);
        assertTrue(
            report.export()
                .contains("\n\t' =1+1 bad name\t\t\tUnresolved mapping\t1"));
    }

    @Test
    public void omissionOnlyReportCopiesWithoutPlacing() {
        Widget root = new Widget();
        root.bounds = new Rect(0, 0, 200, 30);
        TextEdit.Clipboard clipboard = new TextEdit.Clipboard() {

            private String value;

            public String read() {
                return value;
            }

            public void write(String text) {
                value = text;
            }
        };
        Input input = new Input(root, clipboard);
        var source = BlockClipboard.imported(origin, List.of(), Set.of(origin), List.of());
        var report = new ClipboardReport.Snapshot(new BlockCounts(0, List.of()), source, Map.of(), variant -> true);
        int[] placed = { 0 };
        ClipboardReport button = root
            .add(new ClipboardReport("Place", () -> placed[0]++, () -> report, NumberFormat.getInstance(), text -> {}));
        button.bounds = root.bounds;
        input.down(1, 1, 1);
        input.up(1, 1, 1);
        assertEquals(0, placed[0]);
        assertTrue(
            clipboard.read()
                .contains("Omitted\t1"));
        input.down(1, 1, 0);
        input.up(1, 1, 0);
        assertEquals(1, placed[0]);
    }
}
