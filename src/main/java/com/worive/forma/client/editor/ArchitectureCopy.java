package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public final class ArchitectureCopy {

    private ArchitectureCopy() {}

    /** Keep ordinary blocks and actual air. Excluded equipment must remain a hole even with Paste air enabled. */
    public static BlockClipboard filter(BlockClipboard source, Predicate<BlockVariant> ordinaryBlock) {
        List<BlockClipboard.Cell> kept = new ArrayList<>();
        Set<BlockPos> omitted = new HashSet<>(source.omitted);
        Map<BlockVariant, Boolean> ordinary = new HashMap<>();
        for (BlockClipboard.Cell cell : source.cells) {
            if (cell.data != null || SchematicImport.GT_MACHINES.equals(cell.block.registry())
                || !ordinary.computeIfAbsent(cell.block, ordinaryBlock::test)) {
                omitted.add(cell.offset);
            } else {
                kept.add(cell);
            }
        }
        return BlockClipboard.restored(source.extent, kept, source.region, omitted, List.of())
            .withMissing(source.missing)
            .withSpacing(source.spacingCells)
            .withArchitectureOnly(true);
    }
}
