package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

/**
 * Manual CPU benchmark. Run testClasses, then from the repository root on Java 25:
 * java -Xms512m -Xmx512m -cp build/classes/java/main:build/classes/java/test
 * com.worive.forma.client.viewport.PreviewBenchmark
 * Run the same file against both revisions. No world, graphics, or timing assertions.
 */
public final class PreviewBenchmark {

    private static volatile int checksum;

    public static void main(String[] args) {
        BlockClipboard dense = clipboard(true);
        BlockClipboard sparse = clipboard(false);
        measure("dense paste air", new Aim(dense, null), 4);
        measure("sparse paste air", new Aim(sparse, null), 4);
        measure("dense stable mask", new Aim(dense, p -> (p.y & 3) != 0), 8);
        measure("dense changing mask", new Aim(dense, p -> (p.x & 3) != 0), 8);
        measure("dense selection slab", selection(15), 16384);
        measure("sparse selection strip", selection(1), 16384);
    }

    private static BlockClipboard clipboard(boolean dense) {
        BlockVariant stone = new BlockVariant("minecraft:stone", 0);
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        BlockPos extent = new BlockPos(63, 31, 63);
        for (BlockPos p : new Cuboid(new BlockPos(0, 0, 0), extent)) {
            int value = p.x + 3 * p.y + 7 * p.z;
            if (dense ? (value & 15) != 0 : (value & 31) == 0) cells.add(new BlockClipboard.Cell(p, stone));
        }
        return new BlockClipboard(extent, cells);
    }

    private static final class Aim implements IntSupplier {

        private final BlockClipboard source;
        private final Predicate<BlockPos> allows;
        private final BlockMask mask;
        private PastePreview previous;
        private int step;

        Aim(BlockClipboard source, Predicate<BlockPos> allows) {
            this.source = source;
            this.allows = allows;
            mask = allows != null ? new BlockMask(false, List.of(), false, true, false, null, null) : null;
        }

        @Override
        public int getAsInt() {
            BlockPos anchor = new BlockPos((step++ & 15) - 8, 64, 0);
            PastePreview.Key key = new PastePreview.Key(
                source,
                anchor,
                BlockTransform.NONE,
                mask == null,
                mask,
                false,
                0);
            previous = new PastePreview(key, source, previous, allows, p -> ((p.x + p.z) & 7) == 0, cell -> false);
            return previous.ghosts.cells.size() * 31 + previous.clears.size();
        }
    }

    private static IntSupplier selection(int endX) {
        SelectionSection section = new SelectionSection(new BlockPos(-16, 64, 0));
        Cuboid box = new Cuboid(section.origin, section.origin.add(new BlockPos(endX, 13, 15)));
        return () -> {
            section.mask.clear();
            section.include(box);
            return section.mask.cardinality();
        };
    }

    private static void measure(String name, IntSupplier task, int batch) {
        int sum = 0;
        long[] samples = new long[15];
        for (int i = -10; i < samples.length; i++) {
            long start = System.nanoTime();
            for (int j = 0; j < batch; j++) sum += task.getAsInt();
            if (i >= 0) samples[i] = System.nanoTime() - start;
            checksum = sum;
        }
        Arrays.sort(samples);
        System.out.printf(
            Locale.ROOT,
            "%s %.3f us/op checksum %d%n",
            name,
            samples[samples.length / 2] / (1000.0 * batch),
            checksum);
    }
}
