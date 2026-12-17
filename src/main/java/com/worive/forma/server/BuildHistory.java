package com.worive.forma.server;

import static com.worive.forma.server.WorldBlocks.blockCount;
import static com.worive.forma.server.WorldBlocks.snapshot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;

import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.server.WorldBlocks.State;

/** Records the actual changes and resolves undo and redo on the server thread. */
final class BuildHistory {

    private static final int MAX_ENTRIES = 256;
    /** About four million block changes, with block entity data weighed by its saved size. */
    private static final long MAX_COST = 4_000_000L;

    private final int maxEntries;
    private final long maxCost;
    final List<Edit> history = new ArrayList<>();
    private WorldServer historyWorld;
    int position;
    // A recipe is never authoritative for writes. The server owns every original terrain snapshot.
    static final int MAX_DESIGNS = 32;
    static final int MAX_DESIGN_CELLS = 262144;
    final LinkedHashMap<Long, ShapeLayer> designs = new LinkedHashMap<>();
    private ShapeLayer lastShape;
    Runnable dirty = () -> {};
    private Changes inFlight;
    private String pendingLabel;

    void track(String label, Changes applied) {
        pendingLabel = label;
        inFlight = applied;
    }

    void finishTracking() {
        inFlight = null;
        pendingLabel = null;
    }

    /**
     * A save between ticks must include exactly the changes already made. Keep the live cursor
     * and redo branch untouched until the operation finishes.
     */
    BuildHistory checkpoint() {
        if (inFlight == null || inFlight.size() == 0) return this;
        BuildHistory copy = new BuildHistory();
        copy.history.addAll(history.subList(0, position));
        copy.position = position;
        copy.designs.putAll(designs);
        copy.record(pendingLabel + " (partial)", inFlight);
        return copy;
    }

    record ShapeLayer(long id, Map<BlockPos, Change> cells, String recipe, long cost) {}

    ShapeLayer find(long id) {
        return lastShape != null && id == lastShape.id ? lastShape : designs.get(id);
    }

    boolean hasVersion(long id) {
        if (find(id) != null) return true;
        for (Edit edit : history) {
            if (edit.previous != null && edit.previous.id == id || edit.current != null && edit.current.id == id)
                return true;
        }
        return false;
    }

    void placed(ShapeLayer before, ShapeLayer after) {
        lastShape = after;
        if (after.recipe.isEmpty() && (before == null || before.recipe.isEmpty())) return;
        Edit edit = history.get(position - 1);
        edit.previous = before;
        edit.current = after;
        activate(before, after);
        trim();
    }

    private void activate(ShapeLayer remove, ShapeLayer add) {
        if (remove != null) designs.remove(remove.id);
        if (add == null || add.recipe.isEmpty()) return;
        designs.put(add.id, add);
        long cells = designs.values()
            .stream()
            .mapToLong(ShapeLayer::cost)
            .sum();
        while (designs.size() > MAX_DESIGNS || cells > MAX_DESIGN_CELLS) {
            cells -= designs.remove(
                designs.keySet()
                    .iterator()
                    .next())
                .cost();
        }
    }

    // A recipe cannot describe a hole in its footprint. Drop every version that would reclaim
    // this cell, including inactive versions reachable through undo, redo or a recipe-only edit.
    boolean invalidateOwnership(BlockPos pos) {
        if (lastShape != null && lastShape.cells.containsKey(pos)) lastShape = null;
        boolean released = designs.values()
            .removeIf(layer -> layer.cells.containsKey(pos));
        for (Edit edit : history) {
            if (edit.previous != null && edit.previous.cells.containsKey(pos)) {
                edit.previous = null;
                released = true;
            }
            if (edit.current != null && edit.current.cells.containsKey(pos)) {
                edit.current = null;
                released = true;
            }
        }
        return released;
    }

    void browse(EditJob job, long id, BlockPos at) {
        if (at != null) {
            // Only exact owned cells count. Gaps, detached bays and bounding-box interiors do not.
            for (ShapeLayer layer : designs.values()) {
                if (!layer.cells.containsKey(at)) continue;
                if (id != 0) {
                    job.finish("Several builds overlap here · Choose one in Saved builds", Outcome.BLOCKED);
                    return;
                }
                id = layer.id;
            }
            if (id == 0) {
                job.finish("No saved build on this block", Outcome.UNCHANGED);
                return;
            }
        }
        if (id == com.worive.forma.common.api.BuildRequest.SavedBuilds.HISTORY_ONLY) {
            job.finish("", Outcome.UNCHANGED);
            return;
        }
        List<BuildTimeline.Design> result = new ArrayList<>();
        for (ShapeLayer layer : designs.values()) {
            if (id != 0 && layer.id != id) continue;
            List<BlockPos> air = new ArrayList<>();
            if (id != 0) {
                for (Change cell : layer.cells.values()) if (cell.before.block == Blocks.air) air.add(cell.pos);
            }
            result.add(new BuildTimeline.Design(layer.id, layer.recipe, air));
        }
        job.designs = result;
        job.finish(
            result.isEmpty() ? (id == 0 ? "No saved builds in this dimension" : "Build has changed") : "",
            Outcome.UNCHANGED);
    }

    // A failed write can leave an action partly applied. Resolve it before crossing another action.
    int interruptedAction = -1;

    BuildHistory() {
        this(MAX_ENTRIES, MAX_COST);
    }

    BuildHistory(int maxEntries, long maxCost) {
        this.maxEntries = maxEntries;
        this.maxCost = maxCost;
    }

    boolean interrupted() {
        return interruptedAction >= 0;
    }

    void record(String label, Changes applied) {
        if (applied.size() == 0) return;
        append(label, applied);
    }

    void updateDesign(String label, ShapeLayer before, ShapeLayer after) {
        append(label, new Changes());
        placed(before, after);
    }

    private void append(String label, Changes applied) {
        lastShape = null;
        history.subList(position, history.size())
            .clear();
        int entities = applied.entities.size();
        history.add(
            new Edit(new BuildTimeline.Entry(label, applied.size() - entities, entities, applied.bounds()), applied));
        trim();
    }

    private void trim() {
        long cost = 0;
        for (Edit edit : history) cost += edit.cost();
        // Oldest first, and never the edit just recorded, however large.
        while (history.size() > 1 && (history.size() > maxEntries || cost > maxCost)) {
            cost -= history.remove(0)
                .cost();
        }
        position = history.size();
    }

    String undoNotice(Changes applied) {
        return position > 0 && history.get(position - 1).changes == applied
            && !BuildJournal.window(this)
                .contains(position - 1) ? " · Undo only this session" : "";
    }

    void clear(EditJob job) {
        lastShape = null;
        int cleared = history.size();
        history.clear();
        position = 0;
        job.finish(
            cleared == 0 ? "History is already empty" : "Cleared " + cleared + (cleared == 1 ? " edit" : " edits"),
            cleared == 0 ? Outcome.UNCHANGED : Outcome.COMPLETED);
    }

    void navigate(EditJob job, WorldServer world, int target) {
        lastShape = null;
        BuildTimeline timeline = timeline();
        if (!timeline.canNavigate(target)) {
            job.finish("History position is already current or unavailable");
        } else if (WorldBlocks.busy(world)) {
            job.finish("World edit in progress");
        } else {
            new Navigation(job, world, target, timeline.replaysForward(target)).next();
        }
    }

    private final class Navigation {

        final EditJob job;
        final WorldServer world;
        final int target;
        final int steps;
        final boolean forward;
        final String action;
        final String designChange;
        long changed;
        long entitiesChanged;
        long conflicts;
        boolean releasedDesign;
        final List<Change> deferred = new ArrayList<>();
        int refused;
        String firstRefusal;

        Navigation(EditJob job, WorldServer world, int target, boolean forward) {
            this.job = job;
            this.world = world;
            this.target = target;
            steps = Math.abs(target - position);
            this.forward = forward;
            int first = Math.min(position, target);
            int end = Math.max(position, target);
            if (interrupted()) {
                first = Math.min(first, interruptedAction);
                end = Math.max(end, interruptedAction + 1);
            }
            long total = 0;
            for (int i = first; i < end; i++) total += history.get(i).changes.size();
            designChange = steps == 1 && total == 0 && !interrupted()
                ? ("Detach section".equals(history.get(first).entry.label) ? "bay detachment" : "recipe update")
                : null;
            job.beginApplying(total);
            action = forward ? "Redo" : "Undo";
            job.onStop(
                () -> job.finish(
                    action + " stopped early · " + changeCount() + " changed",
                    interrupted() || changed + entitiesChanged > 0 ? Outcome.PARTIAL : Outcome.STOPPED));
        }

        void next() {
            if (position == target && !interrupted()) {
                String summary = designChange != null ? designChange
                    : steps > 1
                        ? steps + " edits · " + (entitiesChanged == 0 ? changed + " block updates" : changeCount())
                        : changeCount();
                job.finish(
                    (forward ? "Redid " : "Undid ") + summary
                        + (conflicts == 0 ? ""
                            : " · " + conflicts + (forward ? " changed since undo" : " changed since edit"))
                        + (releasedDesign ? " · Conflicting saved versions removed" : ""),
                    conflicts == 0 ? Outcome.COMPLETED : Outcome.PARTIAL);
                return;
            }

            int index = interrupted() ? interruptedAction : forward ? position : position - 1;
            Changes edit = history.get(index).changes;
            job.each(() -> edit.iterator(true), change -> { if (change.needsMove(forward)) checkLoaded(change.pos); });
            job.eachWrite(() -> edit.iterator(forward), change -> replay(change, index, false));
            // An attachment can need a support that occurs later in this edit. Retry only affected cells,
            // still under the job budget. Never automatically repeat a block entity callback.
            job.each(deferred::iterator, change -> replay(change, index, true));
            job.then(() -> {
                deferred.clear();
                if (refused > 0) job.finish(
                    action + " paused · "
                        + changeCount()
                        + " changed · "
                        + blockCount(refused)
                        + " refused · "
                        + firstRefusal,
                    Outcome.PARTIAL);
            });
            job.each(edit.biomes::iterator, change -> {
                if (change.expected != BiomeChange.DISCARDED
                    && change.expected != (forward ? change.after : change.before)) {
                    checkLoaded(new BlockPos(change.x, 0, change.z));
                }
            });
            job.eachWrite(edit.biomes::iterator, change -> {
                int desired = forward ? change.after : change.before;
                if (change.expected == BiomeChange.DISCARDED || change.expected == desired
                    || !checkLoaded(new BlockPos(change.x, 0, change.z))) return;
                if (WorldBlocks.biome(world, change.x, change.z) != change.expected) {
                    for (Edit entry : history) entry.changes.discardColumn(change.x, change.z);
                    conflicts++;
                    return;
                }
                interruptedAction = index;
                WorldBlocks.setBiome(world, change.x, change.z, desired);
                job.biomeWritten(change.x, change.z);
                change.expected = desired;
                changed++;
            });
            job.each(
                edit.entities::iterator,
                change -> { if (change.spawns(forward) && change.needsReplay(forward)) checkLoaded(change.position); });
            job.eachWrite(edit.entities::iterator, change -> {
                if (!change.needsReplay(forward) || change.spawns(forward) && !checkLoaded(change.position)) return;
                interruptedAction = index;
                switch (change.replay(world, forward)) {
                    case CHANGED -> entitiesChanged++;
                    case CONFLICT -> conflicts++;
                    case BLOCKED -> job
                        .finish("Could not restore a saved drop · " + changeCount() + " changed", Outcome.PARTIAL);
                }
            });
            job.then(() -> {
                Edit step = history.get(index);
                if (forward) activate(step.previous, step.current);
                else activate(step.current, step.previous);
                position = index + (forward ? 1 : 0);
                interruptedAction = -1;
                next();
            });
        }

        private void replay(Change change, int index, boolean retry) {
            if (!change.needsMove(forward) || !checkLoaded(change.pos)) return;
            BlockPos pos = change.pos;
            if (!snapshot(world, pos).sameSaved(change.expected)) {
                conflict(pos);
                return;
            }
            State desired = forward ? change.after : change.before;
            interruptedAction = index;
            State previous = change.expected;
            State actual = WorldBlocks.restore(job, world, pos, previous, desired);
            change.expected = actual;
            if (actual.matchesPlacement(desired, pos)) {
                changed++;
                return;
            }
            if (!retry && actual.recoverable && !hasData(previous) && !hasData(actual) && !hasData(desired)) {
                deferred.add(change);
                return;
            }
            if (refused++ == 0) firstRefusal = Block.blockRegistry.getNameForObject(desired.block) + " at " + pos;
        }

        private boolean hasData(State state) {
            return state.tile != null || WorldBlocks.hasTile(state);
        }

        boolean checkLoaded(BlockPos pos) {
            if (world.blockExists(pos.x, pos.y, pos.z)) return true;
            job.finish(
                action + " paused · Load the edited chunks · " + changeCount() + " changed",
                interrupted() || changed + entitiesChanged > 0 ? Outcome.PARTIAL : Outcome.BLOCKED);
            return false;
        }

        private String changeCount() {
            if (entitiesChanged == 0) return blockCount(changed);
            return (changed == 0 ? "" : blockCount(changed) + " and ") + EntityEdits.count(entitiesChanged);
        }

        void conflict(BlockPos pos) {
            // An external edit breaks all recorded transitions at this position.
            for (Edit edit : history) edit.changes.discard(pos);
            releasedDesign |= invalidateOwnership(pos);
            conflicts++;
        }
    }

    void useWorld(WorldServer world) {
        if (historyWorld == world) return;
        history.clear();
        lastShape = null;
        designs.clear();
        historyWorld = world;
        position = 0;
        interruptedAction = -1;
    }

    BuildTimeline timeline() {
        return timeline(List.of());
    }

    BuildTimeline timeline(List<BuildTimeline.Design> models) {
        List<BuildTimeline.Entry> entries = new ArrayList<>(history.size());
        BuildJournal.Window window = BuildJournal.window(this);
        for (int i = 0; i < history.size(); i++) {
            BuildTimeline.Entry entry = history.get(i).entry;
            entries.add(window.contains(i) ? entry : entry.forSession());
        }
        return new BuildTimeline(entries, position, interruptedAction, models);
    }

    /** A block transition. Each state keeps the block entity data it had when written, so playback restores it. */
    static final class Change {

        final BlockPos pos;
        final State before;
        final State after;
        State expected;
        boolean discarded;

        Change(BlockPos pos, State before, State after) {
            this.pos = pos;
            this.before = before;
            this.after = after;
            expected = after;
        }

        boolean needsMove(boolean forward) {
            return !discarded && !expected.sameSaved(forward ? after : before);
        }

    }

    /** A column biome change. Biomes are stored per XZ column, so they sit beside the block changes. */
    static final class BiomeChange {

        static final int DISCARDED = -2; // -1 is an unassigned biome.

        final int x;
        final int z;
        final int before;
        final int after;
        int expected;

        BiomeChange(int x, int z, int before, int after) {
            this.x = x;
            this.z = z;
            this.before = before;
            this.after = after;
            expected = after;
        }
    }

    static final Comparator<BlockPos> BY_LAYER = Comparator.<BlockPos>comparingInt(p -> p.x >> 4)
        .thenComparingInt(p -> p.z >> 4)
        .thenComparingInt(p -> -p.y);

    static final class Changes {

        private final LinkedHashMap<BlockPos, Change> byPosition = new LinkedHashMap<>();
        private List<Change> ordered;
        private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        final List<BiomeChange> biomes = new ArrayList<>();
        final List<EntityEdits.Removal> entities = new ArrayList<>();
        /** One per block change, plus block entity data at about a change per 100 saved bytes. */
        long cost;
        private Map<Long, BiomeChange> columns;

        void discardColumn(int x, int z) {
            if (biomes.isEmpty()) return;
            if (columns == null) {
                columns = new java.util.HashMap<>();
                for (BiomeChange b : biomes) columns.put(column(b.x, b.z), b);
            }
            BiomeChange change = columns.get(column(x, z));
            if (change != null) change.expected = BiomeChange.DISCARDED;
        }

        private static long column(int x, int z) {
            return ((long) x << 32) | (z & 0xffffffffL);
        }

        /** A single box without settling visits each destination once, in Cuboid.placementOrder(). */
        void beginBox(int planned) {
            ordered = new ArrayList<>(Math.min(planned, 262144));
        }

        private void include(BlockPos pos) {
            minX = Math.min(minX, pos.x);
            minY = Math.min(minY, pos.y);
            minZ = Math.min(minZ, pos.z);
            maxX = Math.max(maxX, pos.x);
            maxY = Math.max(maxY, pos.y);
            maxZ = Math.max(maxZ, pos.z);
        }

        void add(Change change) {
            if (ordered != null) {
                ordered.add(change);
                include(change.pos);
                cost += cost(change);
                return;
            }
            Change previous = byPosition.putIfAbsent(change.pos, change);
            if (previous != null) {
                cost -= cost(previous);
                if (previous.before.sameSaved(change.after)) {
                    byPosition.remove(change.pos);
                    return;
                }
                change = new Change(change.pos, previous.before, change.after);
                byPosition.put(change.pos, change);
            }
            cost += cost(change);
        }

        static long cost(Change change) {
            return 1 + (WorldBlocks.dataSize(change.before) + WorldBlocks.dataSize(change.after)) / 100;
        }

        void addBiome(BiomeChange change) {
            biomes.add(change);
            cost++;
        }

        void addEntity(EntityEdits.Removal change) {
            entities.add(change);
            cost += change.cost();
        }

        private static final Comparator<BlockPos> BOX_ORDER = BY_LAYER.thenComparingInt(p -> p.x)
            .thenComparingInt(p -> p.z);

        private Change find(BlockPos pos) {
            if (ordered == null) return byPosition.get(pos);
            int low = 0, high = ordered.size() - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                Change change = ordered.get(mid);
                int cmp = BOX_ORDER.compare(change.pos, pos);
                if (cmp == 0) return change;
                if (cmp < 0) low = mid + 1;
                else high = mid - 1;
            }
            return null;
        }

        void discard(BlockPos pos) {
            Change change = find(pos);
            if (change != null) change.discarded = true;
        }

        Iterator<Change> iterator(boolean forward) {
            if (ordered != null) return (forward ? ordered : ordered.reversed()).iterator();
            return (forward ? byPosition.sequencedValues()
                : byPosition.sequencedValues()
                    .reversed()).iterator();
        }

        /** The box around every changed block, or null when none changed. */
        Cuboid bounds() {
            if (ordered == null) {
                // A later write can cancel an earlier one, shrinking the bounds of a general edit.
                if (byPosition.isEmpty()) return null;
                minX = minY = minZ = Integer.MAX_VALUE;
                maxX = maxY = maxZ = Integer.MIN_VALUE;
                for (BlockPos pos : byPosition.keySet()) include(pos);
            } else if (ordered.isEmpty()) return null;
            return new Cuboid(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
        }

        int size() {
            return (ordered == null ? byPosition.size() : ordered.size()) + biomes.size() + entities.size();
        }
    }

    static final class Edit {

        final BuildTimeline.Entry entry;
        final Changes changes;
        ShapeLayer previous, current;

        long cost() {
            return changes.cost + (previous == null ? 0 : previous.cost()) + (current == null ? 0 : current.cost());
        }

        Edit(BuildTimeline.Entry entry, Changes changes) {
            this.entry = entry;
            this.changes = changes;
        }
    }
}
