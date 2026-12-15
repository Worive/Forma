package com.worive.forma.client.editor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.zip.GZIPInputStream;

import com.worive.forma.common.core.BlockClipboard;

/** Schematic limits and expanded data size. Repeated cells count once per destination. */
public final class SchematicPayload {

    public static final int MAX_PREVIEW_CELLS = 131_072;
    static final long REPEAT_LIMIT = 32L * 1024 * 1024;
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    // Grid controls query this every frame. Clipboards are immutable and can be dropped with the preview.
    private static final Map<BlockClipboard, Long> sizes = new WeakHashMap<>();

    private SchematicPayload() {}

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
