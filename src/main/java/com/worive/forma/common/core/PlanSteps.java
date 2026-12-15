package com.worive.forma.common.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Planning shared by synchronous previews and tick-budgeted server jobs. Iterators start only when reached. */
public final class PlanSteps {

    private final Deque<BooleanSupplier> stages = new ArrayDeque<>();

    public void until(BooleanSupplier done) {
        stages.add(done);
    }

    public void then(Runnable task) {
        until(() -> {
            task.run();
            return true;
        });
    }

    public <T> void each(Iterable<T> items, Consumer<T> visit) {
        until(new BooleanSupplier() {

            private Iterator<T> iterator;

            @Override
            public boolean getAsBoolean() {
                if (iterator == null) iterator = items.iterator();
                if (iterator.hasNext()) visit.accept(iterator.next());
                return !iterator.hasNext();
            }
        });
    }

    /** Finish a candidate's dependent work before evaluating the next one. */
    public <T> void sequence(Iterable<T> items, BiConsumer<T, PlanSteps> schedule) {
        PlanSteps child = new PlanSteps();
        until(new BooleanSupplier() {

            private Iterator<T> iterator;

            @Override
            public boolean getAsBoolean() {
                if (iterator == null) iterator = items.iterator();
                if (child.stages.isEmpty()) {
                    if (!iterator.hasNext()) return true;
                    schedule.accept(iterator.next(), child);
                }
                return child.step() && !iterator.hasNext();
            }
        });
    }

    public boolean step() {
        if (!stages.isEmpty() && stages.getFirst()
            .getAsBoolean()) stages.removeFirst();
        return stages.isEmpty();
    }

    public void complete() {
        while (!step()) {
            // Synchronous callers need the full result.
        }
    }
}
