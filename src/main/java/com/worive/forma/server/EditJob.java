package com.worive.forma.server;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import com.worive.forma.Forma;
import com.worive.forma.common.api.BuildBackend.Progress;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PlanSteps;

/** Resumes one edit on successive server ticks. The clock is checked between planning steps and individual writes. */
public final class EditJob {

    // Match GTNH WorldEdit's edit budget within Minecraft's 50 ms server tick.
    private static final long TICK_BUDGET_NANOS = 20_000_000L;
    private static final ThreadLocal<EditJob> LIGHT_CAPTURE = new ThreadLocal<>();
    /** Marks a chunk whose block entities or biomes changed, so it is resent whole. */
    static final int FULL_CHUNK = 1 << 16;

    private final Deque<BooleanSupplier> stages = new ArrayDeque<>();
    private final BuildHistory history;
    private final WorldServer world;
    private final boolean writes;
    private final LongSupplier nanoTime;
    private final BiConsumer<Long, Integer> sendSections;
    // Chunk key to the 16-high sections written since the client last received them.
    private final Map<Long, Integer> unsynced = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Integer> readyToSend = new LinkedHashMap<>();
    private final Set<Long> writtenThisTick = new HashSet<>();
    // Lighting can report a section repeatedly. Skip the boxed map and set lookups until the mask changes.
    private long lastChunk;
    private int lastSections;
    /** Whether a placement edit settles loose blocks in the columns it changed before it records history. */
    boolean settle;
    boolean remote;
    /** Which destinations a placement edit may change, or null to change any. */
    BlockMask mask;
    private Runnable onStop = () -> finish("World edit stopped before applying", Outcome.STOPPED);
    private long visited;
    private long total;
    private BuildResult result;
    List<BuildTimeline.Design> designs = List.of();

    EditJob(WorldServer world, BuildHistory history, boolean writes) {
        this(
            world,
            history,
            writes,
            System::nanoTime,
            (chunk, sections) -> WorldBlocks.sendSections(world, chunk, sections));
    }

    EditJob(WorldServer world, BuildHistory history, boolean writes, LongSupplier nanoTime,
        BiConsumer<Long, Integer> sendSections) {
        this.world = world;
        this.history = history;
        this.writes = writes;
        this.nanoTime = nanoTime;
        this.sendSections = sendSections;
    }

    /**
     * Records a write made without client sync. Its chunk is sent once the edit stops writing there, instead of the
     * game resending the whole chunk column, or relighting block by block on the client, after every tick.
     */
    void written(BlockPos pos, boolean blockEntity) {
        queueSections(chunkKey(pos.x >> 4, pos.z >> 4), 1 << (pos.y >> 4) | (blockEntity ? FULL_CHUNK : 0));
    }

    void biomeWritten(int x, int z) {
        queueSections(chunkKey(x >> 4, z >> 4), FULL_CHUNK);
    }

    /** Lighting may change in a section where the edit wrote no blocks. */
    public static void lightChanged(World world, int chunkX, int chunkZ, int sections) {
        if (world.isRemote) return;
        EditJob job = LIGHT_CAPTURE.get();
        if (job == null || job.world != world) return;
        job.queueSections(chunkKey(chunkX, chunkZ), sections);
    }

    private static long chunkKey(int x, int z) {
        return (long) x & 0xFFFFFFFFL | (long) z << 32;
    }

    private void queueSections(long chunk, int sections) {
        if (lastChunk == chunk && (lastSections & sections) == sections) return;
        lastChunk = chunk;
        lastSections = unsynced.merge(chunk, sections, (a, b) -> a | b);
        writtenThisTick.add(chunk);
    }

    private void prepareSync(boolean all) {
        Iterator<Map.Entry<Long, Integer>> chunks = unsynced.entrySet()
            .iterator();
        while (chunks.hasNext()) {
            Map.Entry<Long, Integer> chunk = chunks.next();
            if (!all && writtenThisTick.contains(chunk.getKey())) continue;
            readyToSend.merge(chunk.getKey(), chunk.getValue(), (a, b) -> a | b);
            chunks.remove();
        }
        writtenThisTick.clear();
        lastSections = 0;
    }

    private void sendNext() {
        // Constructing a packet can run Phosphor, which queues more light changes in unsynced.
        Map.Entry<Long, Integer> chunk = readyToSend.pollFirstEntry();
        // Include changes captured by earlier packets in this one if it has not been built yet.
        // Changes captured while building this packet stay queued for the next send.
        Integer additional = unsynced.remove(chunk.getKey());
        lastSections = 0;
        int sections = chunk.getValue() | (additional == null ? 0 : additional);
        try {
            sendSections.accept(chunk.getKey(), sections);
        } catch (RuntimeException exception) {
            Forma.LOG.warn("Could not send edited chunk to clients", exception);
        }
    }

    private boolean synced() {
        return unsynced.isEmpty() && readyToSend.isEmpty();
    }

    <T> void each(Supplier<? extends Iterator<T>> source, Consumer<T> visit) {
        stages.add(new BooleanSupplier() {

            private Iterator<T> iterator;

            @Override
            public boolean getAsBoolean() {
                if (iterator == null) iterator = source.get();
                if (!iterator.hasNext()) return true;
                visit.accept(iterator.next());
                return !iterator.hasNext();
            }
        });
    }

    <T> void eachWrite(Supplier<? extends Iterator<T>> source, Consumer<T> visit) {
        each(source, item -> {
            visited++;
            visit.accept(item);
        });
    }

    /** Group writes by chunk and height. Preserve insertion order within each layer. */
    static final class Layers<T> {

        private final TreeMap<T, Deque<T>> layers;
        private Deque<T> last;
        private Deque<T> current;
        private int size;

        Layers(Comparator<T> order) {
            layers = new TreeMap<>(order);
        }

        void add(T change) {
            // Region edits often emit a whole chunk layer consecutively.
            if (last == null || layers.comparator()
                .compare(last.getFirst(), change) != 0)
                last = layers.computeIfAbsent(change, key -> new ArrayDeque<>(4));
            last.addLast(change);
            size++;
        }

        private T removeFirst() {
            if (current == null || current.isEmpty()) current = layers.pollFirstEntry()
                .getValue();
            size--;
            return current.removeFirst();
        }
    }

    /** Freeze the entire plan before the first write. Both stages still process one change per budget check. */
    <T> void drainOrdered(Deque<T> pending, Comparator<T> order, Function<T, T> prepare, IntConsumer begin,
        Consumer<T> write) {
        Layers<T> plan = new Layers<>(order);
        stages.add(() -> {
            if (pending.isEmpty()) return true;
            T change = prepare.apply(pending.removeFirst());
            if (change != null) plan.add(change);
            return pending.isEmpty();
        });
        drain(plan, begin, write);
    }

    /** Write directly from the layers without copying them back through the planning queue. */
    <T> void drain(Layers<T> plan, IntConsumer begin, Consumer<T> write) {
        then(() -> begin.accept(plan.size));
        stages.add(() -> {
            if (plan.size == 0) return true;
            visited++;
            write.accept(plan.removeFirst());
            return plan.size == 0;
        });
    }

    <T> void drain(Deque<T> pending, Consumer<T> visit) {
        stages.add(() -> {
            if (!pending.isEmpty()) {
                visited++;
                visit.accept(pending.removeFirst());
            }
            return pending.isEmpty();
        });
    }

    void plan(PlanSteps steps) {
        stages.add(steps::step);
    }

    void then(Runnable stage) {
        stages.add(() -> {
            stage.run();
            return true;
        });
    }

    void onStop(Runnable stop) {
        onStop = stop;
    }

    void beginApplying(long total) {
        this.total = total;
        visited = 0;
    }

    public Progress progress() {
        return total > 0 ? new Progress(visited, total) : null;
    }

    void finish(String message) {
        finish(message, Outcome.BLOCKED);
    }

    void finish(String message, Outcome outcome) {
        finish(message, null, false, outcome);
    }

    void finish(String message, BlockClipboard clipboard, boolean changed, Outcome outcome) {
        finish(message, clipboard, changed, outcome, null);
    }

    void blockedAt(String message, BlockPos pos) {
        finish(message, null, false, Outcome.BLOCKED, pos);
    }

    private void finish(String message, BlockClipboard clipboard, boolean changed, Outcome outcome, BlockPos conflict) {
        if (writes) {
            history.finishTracking();
            history.dirty.run();
        }
        result = new BuildResult(message, history.timeline(designs), clipboard, changed, outcome, conflict);
    }

    public BuildResult tick(WorldServer currentWorld) {
        if (result != null && synced()) return result;
        if (currentWorld != world) return stop("the world changed");
        if (result == null && writes && WorldBlocks.busy(world)) requestStop("another mod is changing blocks");
        long started = nanoTime.getAsLong();
        if (writes) LIGHT_CAPTURE.set(this);
        try {
            long now = nanoTime.getAsLong();
            long remaining = TICK_BUDGET_NANOS - (now - started);
            long lastCost = TICK_BUDGET_NANOS;
            while (remaining > 0) {
                if (!readyToSend.isEmpty()) sendNext();
                else if (result != null) {
                    if (unsynced.isEmpty()) return result;
                    prepareSync(true);
                } else {
                    BooleanSupplier stage = stages.peek();
                    if (stage == null) throw new IllegalStateException("Edit ended without a result");
                    if (stage.getAsBoolean()) stages.remove();
                }
                // A single lighting spike between cheap writes is a poor estimate for the next block.
                // Reserve its full cost if repeated or if it consumed at least a quarter of the slice.
                long previous = now;
                now = nanoTime.getAsLong();
                remaining = TICK_BUDGET_NANOS - (now - started);
                long cost = now - previous;
                long estimate = cost >= TICK_BUDGET_NANOS / 4 ? cost : Math.min(cost, lastCost);
                if (remaining < estimate) break;
                lastCost = cost;
            }
            prepareSync(result != null);
        } catch (RuntimeException exception) {
            Forma.LOG.warn("World edit stopped early", exception);
            requestStop("error: " + exception + " (see log)");
        } finally {
            if (writes) {
                LIGHT_CAPTURE.remove();
                if (result == null && (history.interrupted() || progress() != null)) history.dirty.run();
            }
        }
        return synced() ? result : null;
    }

    public BuildResult stop() {
        return stop(null);
    }

    /** Stops the edit; a reason, when given, is appended so the player can tell why it ended early. */
    BuildResult stop(String reason) {
        requestStop(reason);
        // The integrated session may be closing and unable to tick again.
        if (!synced()) {
            if (writes) LIGHT_CAPTURE.set(this);
            try {
                while (!synced()) {
                    prepareSync(true);
                    while (!readyToSend.isEmpty()) sendNext();
                }
            } finally {
                if (writes) LIGHT_CAPTURE.remove();
            }
        }
        return result;
    }

    /** Stops planning and writing immediately. The remaining sync stays on the tick budget. */
    void requestStop(String reason) {
        if (result == null) {
            onStop.run();
            if (reason != null && result != null) result = new BuildResult(
                result.message() + " · " + reason,
                result.timeline(),
                result.clipboard(),
                result.placementChanged(),
                result.outcome());
        }
    }
}
