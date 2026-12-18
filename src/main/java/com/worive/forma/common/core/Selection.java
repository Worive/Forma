package com.worive.forma.common.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Parts of a selection, each one box tool rectangle or a lasso, wand or paste made of several boxes. */
public final class Selection {

    private final List<List<Cuboid>> parts = new ArrayList<>();
    private final List<Cuboid> outlines = new ArrayList<>();
    private final List<Cuboid> coverage = new ArrayList<>();
    private int activeIndex = -1;
    private long count;
    private long revision;
    private long recordedEdits;

    /** Unlike revision, this only advances when a distinct undo step was recorded. */
    public long recordedEdits() {
        return recordedEdits;
    }

    private History history;

    /** Temporary selections used for calculations need no history. */
    public Selection() {
        history = null;
    }

    private Selection(int limit) {
        history = new History(limit);
    }

    public static Selection withHistory(int limit) {
        if (limit < 1) throw new IllegalArgumentException("History limit must be positive");
        return new Selection(limit);
    }

    private record Snapshot(List<List<Cuboid>> parts, int active) {

        boolean matches(Selection selection) {
            if (active != selection.activeIndex || parts.size() != selection.parts.size()) return false;
            for (int i = 0; i < parts.size(); i++) {
                List<Cuboid> before = parts.get(i);
                List<Cuboid> after = selection.parts.get(i);
                if (before.size() != after.size()) return false;
                for (int j = 0; j < before.size(); j++) {
                    Cuboid a = before.get(j);
                    Cuboid b = after.get(j);
                    if (!a.cornerA.equals(b.cornerA) || !a.cornerB.equals(b.cornerB)) return false;
                }
            }
            return true;
        }
    }

    private record History(int limit, ArrayDeque<Snapshot> undo, ArrayDeque<Snapshot> redo) {

        History(int limit) {
            this(limit, new ArrayDeque<>(), new ArrayDeque<>());
        }
    }

    private Snapshot snapshot() {
        if (history == null) return null;
        List<List<Cuboid>> copy = new ArrayList<>(parts.size());
        for (List<Cuboid> part : parts) copy.add(new ArrayList<>(part));
        return new Snapshot(copy, activeIndex);
    }

    private void remember(Snapshot before) {
        if (before == null || before.matches(this)) return;
        if (history.undo.size() == history.limit) history.undo.removeFirst();
        recordedEdits++;
        history.undo.addLast(before);
        history.redo.clear();
    }

    /**
     * Start with an empty selection and local undo history. Run the returned action once to resume the previous
     * selection.
     */
    public Runnable beginTemporary() {
        // Detach the parts instead of re-committing their union, which loses handles and active region.
        List<List<Cuboid>> saved = new ArrayList<>(parts);
        int active = activeIndex;
        History previous = history;
        if (previous != null) history = new History(previous.limit);
        reset();
        return () -> {
            parts.clear();
            parts.addAll(saved);
            activeIndex = active;
            history = previous;
            rebuildCoverage();
        };
    }

    /** Copy the regions, active part and calculated coverage as one edit. Each selection keeps its own history. */
    public void copyFrom(Selection other) {
        if (other == this) return;
        Snapshot before = snapshot();
        if (before != null && before.matches(other)) return;
        parts.clear();
        for (List<Cuboid> part : other.parts) parts.add(new ArrayList<>(part));
        outlines.clear();
        outlines.addAll(other.outlines);
        coverage.clear();
        coverage.addAll(other.coverage);
        count = other.count;
        activeIndex = other.activeIndex;
        revision++;
        remember(before);
    }

    public boolean canUndo() {
        return history != null && !history.undo.isEmpty();
    }

    public boolean canRedo() {
        return history != null && !history.redo.isEmpty();
    }

    public void undo() {
        if (canUndo()) restore(history.undo, history.redo);
    }

    public void redo() {
        if (canRedo()) restore(history.redo, history.undo);
    }

    private void restore(ArrayDeque<Snapshot> from, ArrayDeque<Snapshot> to) {
        to.addLast(snapshot());
        Snapshot saved = from.removeLast();
        parts.clear();
        parts.addAll(saved.parts);
        activeIndex = saved.active;
        rebuildCoverage();
    }

    public void commit(Cuboid box, boolean add) {
        commit(Collections.singletonList(box), add);
    }

    /** Duplicate a whole part along +X, refusing partial copies and preserving undo on collision. */
    public boolean duplicate(int index) {
        Cuboid box = partBounds(index);
        BlockPos step = new BlockPos(box.max.x - box.min.x + 1, 0, 0);
        List<Cuboid> copy = new ArrayList<>();
        for (Cuboid part : parts.get(index)) {
            Cuboid moved = part.translated(step);
            for (Cuboid existing : coverage) if (moved.intersection(existing) != null) return false;
            copy.add(moved);
        }
        commit(copy, true);
        return true;
    }

    /** Adds the boxes as one part. Boxes adding no new blocks are dropped, and so is a part with none left. */
    public void commit(List<Cuboid> boxes, boolean add) {
        Snapshot before = snapshot();
        if (!add) reset();
        List<Cuboid> part = new ArrayList<>();
        for (Cuboid box : boxes) if (addCoverage(box)) part.add(box);
        if (!part.isEmpty()) {
            parts.add(part);
            outlines.addAll(part);
            activeIndex = parts.size() - 1;
            revision++;
        }
        remember(before);
    }

    /** Removes the blocks of the boxes from every part. Parts left empty are dropped. */
    public void subtract(List<Cuboid> cut) {
        cut(box -> {
            List<Cuboid> pieces = Collections.singletonList(box);
            for (Cuboid hole : cut) {
                List<Cuboid> remainder = new ArrayList<>();
                for (Cuboid piece : pieces) piece.subtract(hole, remainder);
                pieces = remainder;
            }
            return pieces;
        });
    }

    /** Keeps only the blocks of every part that lie inside the boxes. Parts left empty are dropped. */
    public void intersect(List<Cuboid> keep) {
        cut(box -> {
            List<Cuboid> pieces = new ArrayList<>();
            for (Cuboid other : keep) {
                Cuboid piece = box.intersection(other);
                if (piece != null) pieces.add(piece);
            }
            return pieces;
        });
    }

    /** Replaces each box with the pieces left of it, keeping the active part when it survives. */
    private void cut(Function<Cuboid, List<Cuboid>> pieces) {
        List<List<Cuboid>> next = new ArrayList<>();
        int active = -1;
        boolean changed = false;
        for (int i = 0; i < parts.size(); i++) {
            List<Cuboid> kept = new ArrayList<>();
            for (Cuboid box : parts.get(i)) {
                List<Cuboid> left = pieces.apply(box);
                changed |= left.size() != 1 || left.get(0) != box;
                kept.addAll(left);
            }
            if (kept.isEmpty()) continue;
            if (i == activeIndex) active = next.size();
            next.add(kept);
        }
        if (!changed) return;
        Snapshot before = snapshot();
        parts.clear();
        parts.addAll(next);
        activeIndex = active >= 0 ? active : parts.size() - 1;
        rebuildCoverage();
        remember(before);
    }

    public int activeIndex() {
        return activeIndex;
    }

    /** The active part when it is a single box the box tool can resize, otherwise null. */
    public Cuboid activeBox() {
        return activeIndex < 0 || parts.get(activeIndex)
            .size() != 1 ? null
                : parts.get(activeIndex)
                    .get(0);
    }

    public void activate(int index) {
        if (index < 0 || index >= parts.size()) throw new IndexOutOfBoundsException(Integer.toString(index));
        activeIndex = index;
    }

    public enum Arrange {
        MIN,
        CENTER,
        MAX,
        SPACE
    }

    private static int coordinate(BlockPos point, int axis) {
        return switch (axis) {
            case 0 -> point.x;
            case 1 -> point.y;
            case 2 -> point.z;
            default -> throw new IllegalArgumentException("Invalid axis");
        };
    }

    public boolean canSpace(int axis) {
        if (parts.size() < 3) return false;
        Cuboid span = Cuboid.span(outlines);
        long available = coordinate(span.max, axis) - coordinate(span.min, axis) + 1L;
        for (List<Cuboid> part : parts) {
            Cuboid box = Cuboid.span(part);
            available -= coordinate(box.max, axis) - coordinate(box.min, axis) + 1L;
        }
        return available >= 0;
    }

    /** Move each part as a unit inside the original span. Preserve active part and selection order. */
    public void arrange(int axis, Arrange mode) {
        if (parts.size() < 2 || mode == Arrange.SPACE && !canSpace(axis)) return;
        Cuboid span = Cuboid.span(outlines);
        int start = coordinate(span.min, axis);
        int end = coordinate(span.max, axis);
        record Part(int index, int low, int width) {}
        List<Part> order = new ArrayList<>();
        long gaps = end - start + 1L;
        for (int i = 0; i < parts.size(); i++) {
            Cuboid box = partBounds(i);
            int low = coordinate(box.min, axis);
            int width = coordinate(box.max, axis) - low + 1;
            order.add(new Part(i, low, width));
            gaps -= width;
        }
        if (mode == Arrange.SPACE) order.sort(java.util.Comparator.comparingInt(Part::low));
        Snapshot before = snapshot();
        int occupied = 0;
        for (int i = 0; i < order.size(); i++) {
            Part part = order.get(i);
            int free = end - start + 1 - part.width();
            int target = start + switch (mode) {
                case MIN -> 0;
                case CENTER -> free / 2;
                case MAX -> free;
                case SPACE -> occupied + (int) Math.round((double) gaps * i / (order.size() - 1));
            };
            occupied += part.width();
            int delta = target - part.low();
            BlockPos offset = new BlockPos(axis == 0 ? delta : 0, axis == 1 ? delta : 0, axis == 2 ? delta : 0);
            parts.get(part.index())
                .replaceAll(box -> box.translated(offset));
        }
        rebuildCoverage();
        remember(before);
    }

    /** Allow an unapplied face pull to restore both selection history stacks, including pending redo. */
    public Runnable previewResize(Cuboid box) {
        if (activeIndex < 0) return () -> {};
        int index = activeIndex;
        List<Cuboid> previous = parts.get(index);
        History saved = history;
        if (saved != null)
            history = new History(saved.limit, new ArrayDeque<>(saved.undo), new ArrayDeque<>(saved.redo));
        resizeActive(box);
        long expected = revision;
        return () -> {
            if (revision != expected) return;
            parts.set(index, previous);
            history = saved;
            rebuildCoverage();
        };
    }

    public void resizeActive(Cuboid box) {
        if (activeIndex < 0) return;
        Snapshot before = snapshot();
        parts.set(activeIndex, new ArrayList<>(Collections.singletonList(box)));
        rebuildCoverage();
        remember(before);
    }

    public void translate(BlockPos offset) {
        map(box -> box.translated(offset));
    }

    /** Moves every box with a mapping that keeps disjoint boxes disjoint, such as a turn or mirror. */
    public void map(UnaryOperator<Cuboid> move) {
        if (parts.isEmpty()) return;
        Snapshot before = snapshot();
        for (List<Cuboid> part : parts) part.replaceAll(move);
        outlines.replaceAll(move);
        coverage.replaceAll(move);
        revision++;
        remember(before);
    }

    /** Replaces every box, such as after growing or shifting them. Overlaps are counted once. */
    public void reshape(UnaryOperator<Cuboid> change) {
        if (parts.isEmpty()) return;
        Snapshot before = snapshot();
        for (List<Cuboid> part : parts) part.replaceAll(change);
        rebuildCoverage();
        remember(before);
    }

    public void remove(int index) {
        Snapshot before = snapshot();
        parts.remove(index);
        if (index == activeIndex) activeIndex = Math.min(index, parts.size() - 1);
        else if (index < activeIndex) activeIndex--;
        rebuildCoverage();
        remember(before);
    }

    private void rebuildCoverage() {
        coverage.clear();
        outlines.clear();
        count = 0;
        for (List<Cuboid> part : parts) {
            outlines.addAll(part);
            for (Cuboid box : part) addCoverage(box);
        }
        revision++;
    }

    private boolean addCoverage(Cuboid box) {
        List<Cuboid> uncovered = Collections.singletonList(box);
        for (Cuboid existing : coverage) {
            List<Cuboid> next = new ArrayList<>();
            for (Cuboid piece : uncovered) piece.subtract(existing, next);
            if (next.isEmpty()) return false;
            uncovered = next;
        }
        coverage.addAll(uncovered);
        for (Cuboid piece : uncovered) count += piece.volume();
        return true;
    }

    public void clear() {
        if (parts.isEmpty()) return;
        Snapshot before = snapshot();
        reset();
        remember(before);
    }

    private void reset() {
        if (parts.isEmpty()) return;
        parts.clear();
        outlines.clear();
        activeIndex = -1;
        coverage.clear();
        count = 0;
        revision++;
    }

    /** Every box of every part. */
    public List<Cuboid> outlines() {
        return Collections.unmodifiableList(outlines);
    }

    public List<List<Cuboid>> parts() {
        return Collections.unmodifiableList(parts);
    }

    /** The smallest box around a part. */
    public Cuboid partBounds(int index) {
        return Cuboid.span(parts.get(index));
    }

    /** A snapshot of the selected volume with each block covered exactly once. */
    public List<Cuboid> disjointSnapshot() {
        return Collections.unmodifiableList(new ArrayList<>(coverage));
    }

    /** Count each overlapping cell once, even when multiple selection parts contain it. */
    public long countInside(Cuboid region) {
        long total = 0;
        for (Cuboid box : coverage) {
            Cuboid overlap = box.intersection(region);
            if (overlap != null) total += overlap.volume();
        }
        return total;
    }

    public long count() {
        return count;
    }

    public long revision() {
        return revision;
    }

    public boolean allows(int x, int y, int z) {
        if (count == 0) return true;
        for (Cuboid box : outlines) {
            if (box.contains(x, y, z)) return true;
        }
        return false;
    }
}
