package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

/** A schematic awaiting material substitutions before it enters the clipboard. */
public record SchematicImport(BlockClipboard clipboard, List<Missing> missing, String report,
    Map<BlockPos, Integer> machineIds) {

    public static final String GT_MACHINES = "gregtech:gt.blockmachines";

    public record Missing(String registry, List<BlockPos> offsets) {

        public Missing {
            offsets = List.copyOf(offsets);
        }
    }

    public SchematicImport {
        missing = List.copyOf(missing);
        machineIds = Map.copyOf(machineIds);
    }

    public SchematicImport(BlockClipboard clipboard, List<Missing> missing, String report) {
        this(clipboard, missing, report, Map.of());
    }

    public BlockClipboard replace(Map<String, BlockVariant> replacements) {
        return replace(replacements, Map.of());
    }

    /** GT block metadata identifies the casing. Keep unknown machines separate from every known ID. */
    public record MaterialKey(BlockVariant variant, int machineId) {}

    public record Source(String registry, MaterialKey key, int count, boolean tileData) {

        public BlockVariant variant() {
            return key == null ? null : key.variant();
        }
    }

    private MaterialKey key(BlockClipboard.Cell cell) {
        return new MaterialKey(cell.block, machineIds.getOrDefault(cell.offset, 0));
    }

    /** Missing registries come first, followed by installed variants in their order of use. */
    public List<Source> sources() {
        List<Source> sources = new ArrayList<>();
        for (Missing entry : missing) sources.add(new Source(entry.registry, null, entry.offsets.size(), false));
        Map<MaterialKey, Integer> counts = new LinkedHashMap<>();
        Set<MaterialKey> tiles = new HashSet<>();
        for (BlockClipboard.Cell cell : clipboard.cells) {
            MaterialKey key = key(cell);
            counts.merge(key, 1, Integer::sum);
            if (cell.data != null) tiles.add(key);
        }
        counts
            .forEach((key, count) -> sources.add(new Source(key.variant.registry(), key, count, tiles.contains(key))));
        return sources;
    }

    /** One pass over the original cells makes substitutions simultaneous, including swaps A ↔ B. */
    public BlockClipboard replace(Map<String, BlockVariant> replacements, Map<MaterialKey, BlockVariant> variants) {
        if (replacements.isEmpty() && variants.isEmpty()) return clipboard;
        List<BlockClipboard.Cell> cells = new ArrayList<>(clipboard.cells.size());
        for (BlockClipboard.Cell cell : clipboard.cells) {
            BlockVariant replacement = variants.isEmpty() ? null : variants.get(key(cell));
            cells.add(
                replacement == null || replacement.equals(cell.block) ? cell
                    : new BlockClipboard.Cell(cell.offset, replacement));
        }
        Set<BlockPos> omitted = new HashSet<>(clipboard.omitted);
        for (Missing entry : missing) {
            BlockVariant replacement = replacements.get(entry.registry);
            if (replacement == null) continue;
            // Metadata and block entity NBT belong to the old registry entry.
            for (BlockPos offset : entry.offsets) {
                cells.add(new BlockClipboard.Cell(offset, replacement));
                omitted.remove(offset);
            }
        }
        Map<String, List<BlockPos>> remaining = new HashMap<>(clipboard.missing);
        remaining.keySet()
            .removeAll(replacements.keySet());
        return BlockClipboard.restored(clipboard.extent, cells, clipboard.region, omitted, clipboard.entities)
            .withMissing(remaining)
            .withSpacing(clipboard.spacingCells)
            .withArchitectureOnly(clipboard.architectureOnly);
    }
}
