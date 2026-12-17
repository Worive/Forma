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

    @Test
    public void repeatSeparatesMissingMappingsFromGapsAndSavedHoles() throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (GZIPOutputStream stream = new GZIPOutputStream(data)) {
            stream.write(42);
        }
        BlockClipboard original = BlockClipboard
            .imported(end, List.of(new Cell(origin, block, data.toByteArray())), Set.of(second, end), List.of());
        SchematicImport file = new SchematicImport(
            original,
            List.of(new SchematicImport.Missing("missing:ore", List.of(second))),
            "");
        var grid = new SchematicRepeat.Grid(2, 1, 1, 1);
        var report = ClipboardReport.Snapshot
            .preview(original, SchematicRepeat.repeat(original, grid), 2, file.sources(), Set.of(), Map.of());
        assertEquals(
            2,
            report.counts()
                .total());
        assertTrue(
            report.summary(NumberFormat.getInstance())
                .contains("Unresolved mappings"));
        assertTrue(
            report.export()
                .endsWith(
                    "2\tmod:block\t14\t2\tBlock entity data\t\n\tmissing:ore\t\t\tUnresolved mapping\t2\n\t\t\t\tOmitted\t3"));
        BlockClipboard remapped = file.replace(Map.of("missing:ore", new BlockVariant("mod:block", 3)));
        var resolved = ClipboardReport.Snapshot.preview(
            remapped,
            SchematicRepeat.repeat(remapped, grid),
            2,
            file.sources(),
            Set.of(
                file.sources()
                    .get(0)),
            Map.of());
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
    public void machineIdsAreSeparateEvenWhenCasingMetadataMatches() {
        BlockVariant casing = new BlockVariant(SchematicImport.GT_MACHINES, 4);
        BlockClipboard source = new BlockClipboard(
            end,
            List.of(
                new Cell(origin, casing, new byte[1]),
                new Cell(second, casing, new byte[1]),
                new Cell(end, casing, new byte[1])));
        String report = ClipboardReport.Snapshot
            .preview(source, source, 1, List.of(), Set.of(), Map.of(origin, 6, second, 9))
            .export();
        assertTrue(report.contains("\t4\t1\tGT machine #6"));
        assertTrue(report.contains("\t4\t1\tGT machine #9"));
        assertTrue(report.contains("\t4\t1\tUnresolved GT machine ID"));
    }

    @Test
    public void missingNamesStayInOneTextCell() {
        var source = BlockClipboard.imported(origin, List.of(), Set.of(origin), List.of());
        var report = new ClipboardReport.Snapshot(new BlockCounts(0, List.of()), source, Map.of(" =1+1\tbad\nname", 1));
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
        var report = new ClipboardReport.Snapshot(new BlockCounts(0, List.of()), source, Map.of());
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
