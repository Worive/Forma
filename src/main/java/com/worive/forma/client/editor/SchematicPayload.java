package com.worive.forma.client.editor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.zip.GZIPInputStream;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

/** Schematic limits and expanded data size. Repeated cells count once per destination. */
public final class SchematicPayload {

    public static final int MAX_PREVIEW_CELLS = 131_072;
    static final long REPEAT_LIMIT = 32L * 1024 * 1024;
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    // Grid controls query this every frame. Clipboards are immutable and can be dropped with the preview.
    private static final Map<BlockClipboard, Long> sizes = new WeakHashMap<>();

    private SchematicPayload() {}

    /** After checking volume, flatten the selection into Alpha order. Only unselected positions are gaps. */
    public static BitSet selectionGaps(BlockClipboard clipboard) {
        BlockPos size = clipboard.extent;
        int width = size.x + 1;
        int length = size.z + 1;
        BitSet gaps = new BitSet();
        Cuboid bounds = new Cuboid(new BlockPos(0, 0, 0), size);
        if (clipboard.region.size() == 1) {
            Cuboid box = clipboard.region.get(0);
            if (box.min.equals(bounds.min) && box.max.equals(size)) return gaps;
        }
        gaps.set(0, width * length * (size.y + 1));
        for (Cuboid box : clipboard.region) {
            if (!bounds.contains(box.min.x, box.min.y, box.min.z) || !bounds.contains(box.max.x, box.max.y, box.max.z))
                throw new IllegalArgumentException("Selection outside schematic");
            for (int y = box.min.y; y <= box.max.y; y++) {
                for (int z = box.min.z; z <= box.max.z; z++) {
                    int row = (y * length + z) * width;
                    gaps.clear(row + box.min.x, row + box.max.x + 1);
                }
            }
        }
        return gaps;
    }

    public static synchronized long bytes(BlockClipboard clipboard) {
        if (clipboard.blockEntities == 0 && clipboard.entities.isEmpty()) return 0;
        return sizes.computeIfAbsent(clipboard, SchematicPayload::measure);
    }

    private static long measure(BlockClipboard clipboard) {
        byte[] scratch = new byte[8192];
        Map<byte[], Long> used = new IdentityHashMap<>();
        long size = 0;
        for (var cell : clipboard.cells) {
            if (cell.data == null) continue;
            size += used.computeIfAbsent(cell.data, data -> expanded(data, scratch));
            if (size > MAX_BYTES) return size;
        }
        for (var entity : clipboard.entities) {
            size += used.computeIfAbsent(entity.data(), data -> expanded(data, scratch));
            if (size > MAX_BYTES) return size;
        }
        return size;
    }

    private static long expanded(byte[] data, byte[] scratch) {
        try (var in = new GZIPInputStream(new ByteArrayInputStream(data))) {
            long count = 0;
            int n;
            while (count <= MAX_BYTES && (n = in.read(scratch)) != -1) count += n;
            return Math.max(data.length, count);
        } catch (IOException invalid) {
            return MAX_BYTES + 1;
        }
    }
}
