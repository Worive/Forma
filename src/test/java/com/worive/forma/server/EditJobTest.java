package com.worive.forma.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.PlanSteps;

public class EditJobTest {

    @Test
    public void stoppingDuringNestedPlanningSkipsRemainingStepsAndWrites() {
        AtomicLong clock = new AtomicLong();
        AtomicInteger planned = new AtomicInteger();
        AtomicInteger written = new AtomicInteger();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        PlanSteps plan = new PlanSteps();
        plan.sequence(List.of(1, 2), (item, child) -> {
            child.each(Collections.nCopies(100, item), value -> {
                planned.incrementAndGet();
                clock.addAndGet(5_000_000L);
            });
        });
        job.plan(plan);
        job.then(written::incrementAndGet);
        assertNull(job.tick(null));
        assertEquals(4, planned.get());
        job.stop();
        job.tick(null);
        assertEquals(4, planned.get());
        assertEquals(0, written.get());
    }

    @Test
    public void planningAndWritesShareTheTickBudget() {
        AtomicLong clock = new AtomicLong();
        AtomicInteger planned = new AtomicInteger();
        AtomicInteger written = new AtomicInteger();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        job.each(
            () -> Collections.nCopies(3000, 1)
                .iterator(),
            step -> {
                planned.addAndGet(step);
                clock.addAndGet(5_000L);
            });
        job.each(
            () -> Collections.nCopies(3000, 1)
                .iterator(),
            step -> {
                written.addAndGet(step);
                clock.addAndGet(5_000L);
            });
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(3000, planned.get());
        assertEquals(1000, written.get());

        BuildResult result = job.tick(null);
        assertEquals(3000, written.get());
        assertEquals("Done", result.message());
    }

    @Test
    public void inexpensiveWorkHasNoFixedBlockCountPerTick() {
        AtomicInteger visited = new AtomicInteger();
        EditJob job = new EditJob(null, new BuildHistory(), false, () -> 0L, (chunk, sections) -> {});
        job.each(
            () -> Collections.nCopies(8192, 1)
                .iterator(),
            visited::addAndGet);
        job.then(() -> job.finish("Done"));

        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(8192, visited.get());
    }

    @Test
    public void defersAnotherExpensiveStepWhenTheLastOneWouldExceedTheRemainingBudget() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        job.beginApplying(5);
        job.eachWrite(
            () -> Collections.nCopies(5, 6_000_000L)
                .iterator(),
            clock::addAndGet);
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(18_000_000L, clock.get());
        assertEquals(
            3,
            job.progress()
                .visited());
        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(
            5,
            job.progress()
                .visited());
    }

    @Test
    public void anIsolatedLightingSpikeLeavesRoomForCheapWrites() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        List<Integer> costs = new ArrayList<>(Collections.nCopies(14, 1));
        costs.addAll(List.of(4, 1, 1, 1));
        job.beginApplying(costs.size());
        job.eachWrite(costs::iterator, ms -> clock.addAndGet(ms * 1_000_000L));
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(20_000_000L, clock.get());
        assertEquals(
            17,
            job.progress()
                .visited());
        assertEquals(
            "Done",
            job.tick(null)
                .message());
    }

    @Test
    public void aVeryExpensiveStepStillReservesItsFullCostAfterCheapWork() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        List<Integer> costs = List.of(6, 6, 1, 6, 6);
        job.beginApplying(costs.size());
        job.eachWrite(costs::iterator, ms -> clock.addAndGet(ms * 1_000_000L));
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(19_000_000L, clock.get());
        assertEquals(
            4,
            job.progress()
                .visited());
        assertEquals(
            "Done",
            job.tick(null)
                .message());
    }

    @Test
    public void layerOrderingSharesTheBudgetAndKeepsEqualKeyInsertionOrder() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        List<String> applied = new ArrayList<>();
        ArrayDeque<String> pending = new ArrayDeque<>();
        job.then(() -> pending.addAll(List.of("c1", "c0", "b2", "a1", "b0", "c4", "a3")));
        job.drainOrdered(pending, (a, b) -> {
            clock.addAndGet(4_000_000L);
            return Character.compare(a.charAt(0), b.charAt(0));
        }, item -> item, job::beginApplying, applied::add);
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertNull(job.progress());
        assertEquals(List.of(), applied);
        BuildResult result = null;
        for (int i = 0; i < 10 && result == null; i++) result = job.tick(null);
        assertEquals("Done", result.message());
        assertEquals(List.of("a1", "a3", "b2", "b0", "c1", "c0", "c4"), applied);
        assertEquals(
            7,
            job.progress()
                .visited());
    }

    @Test
    public void filteredChangesDoNotEnterTheWriteCountAndPreparedValuesDetermineOrder() {
        EditJob job = new EditJob(null, new BuildHistory(), false, () -> 0L, (chunk, sections) -> {});
        ArrayDeque<Integer> pending = new ArrayDeque<>(List.of(1, 2, 3, 4));
        List<Integer> applied = new ArrayList<>();
        job.drainOrdered(
            pending,
            Integer::compare,
            value -> value % 2 == 0 ? null : -value,
            job::beginApplying,
            applied::add);
        job.then(() -> job.finish("Done"));

        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(List.of(-3, -1), applied);
        assertEquals(
            2,
            job.progress()
                .total());
        assertEquals(
            2,
            job.progress()
                .visited());
    }

    @Test
    public void orderedWritesResumeWithinALayerAndAcrossLayers() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        ArrayDeque<String> pending = new ArrayDeque<>(List.of("b0", "a0", "a1", "b1"));
        List<String> applied = new ArrayList<>();
        job.drainOrdered(
            pending,
            (a, b) -> Character.compare(a.charAt(0), b.charAt(0)),
            item -> item,
            job::beginApplying,
            item -> {
                applied.add(item);
                clock.addAndGet(20_000_000L);
            });
        job.then(() -> job.finish("Done"));

        List<String> expected = List.of("a0", "a1", "b0", "b1");
        for (int i = 1; i <= expected.size(); i++) {
            assertNull(job.tick(null));
            assertEquals(expected.subList(0, i), applied);
            assertEquals(
                i,
                job.progress()
                    .visited());
            assertEquals(
                expected.size(),
                job.progress()
                    .total());
        }
        assertEquals(
            "Done",
            job.tick(null)
                .message());
    }

    @Test
    public void cancellingOrderingNeverStartsTheWriteStage() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        List<Integer> applied = new ArrayList<>();
        ArrayDeque<Integer> pending = new ArrayDeque<>(List.of(1, 2, 3));
        job.drainOrdered(pending, (a, b) -> {
            clock.addAndGet(20_000_000L);
            return a.compareTo(b);
        }, item -> item, job::beginApplying, applied::add);
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        job.requestStop(null);
        assertEquals(
            BuildResult.Outcome.STOPPED,
            job.tick(null)
                .outcome());
        assertEquals(List.of(), applied);
    }

    @Test
    public void reportsWriteProgressAcrossTicks() {
        AtomicLong clock = new AtomicLong();
        java.util.Deque<Integer> writes = new java.util.ArrayDeque<>(Collections.nCopies(25, 1));
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        job.beginApplying(writes.size());
        job.drain(writes, item -> clock.addAndGet(2_000_000L));
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(
            10,
            job.progress()
                .visited());
        assertEquals(
            25,
            job.progress()
                .total());
        assertNull(job.tick(null));
        assertEquals(
            20,
            job.progress()
                .visited());
        assertEquals(
            "Done",
            job.tick(null)
                .message());
    }

    @Test
    public void keepsOneWriteCounterAcrossHistoryStepsAndIgnoresValidation() {
        AtomicLong clock = new AtomicLong();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        job.beginApplying(5);
        for (int count : new int[] { 2, 3 }) {
            job.each(
                () -> Collections.singletonList(1)
                    .iterator(),
                ignored -> clock.addAndGet(20_000_000L));
            job.eachWrite(
                () -> Collections.nCopies(count, 1)
                    .iterator(),
                ignored -> clock.addAndGet(10_000_000L));
        }
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(
            0,
            job.progress()
                .visited());
        assertNull(job.tick(null));
        assertEquals(
            2,
            job.progress()
                .visited());
        assertNull(job.tick(null));
        assertEquals(
            2,
            job.progress()
                .visited());
        assertNull(job.tick(null));
        assertEquals(
            4,
            job.progress()
                .visited());
        assertEquals(
            5,
            job.progress()
                .total());
        assertEquals(
            "Done",
            job.tick(null)
                .message());
    }

    @Test
    public void stoppedJobNeverResumesItsRemainingWork() {
        AtomicLong clock = new AtomicLong();
        AtomicInteger visited = new AtomicInteger();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {});
        job.each(
            () -> Collections.nCopies(100, 1)
                .iterator(),
            step -> {
                visited.addAndGet(step);
                clock.addAndGet(2_000_000L);
            });
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(10, visited.get());
        assertEquals(
            "World edit stopped before applying",
            job.stop()
                .message());
        assertEquals(
            "World edit stopped before applying",
            job.tick(null)
                .message());
        assertEquals(10, visited.get());
    }

    @Test
    public void chunksSyncOnceTheEditMovesOnAndAllSyncWhenItEnds() {
        AtomicLong clock = new AtomicLong();
        List<String> sent = new ArrayList<>();
        EditJob job = new EditJob(
            null,
            new BuildHistory(),
            false,
            clock::get,
            (chunk, sections) -> sent.add((int) (long) chunk + "," + (int) (chunk >>> 32) + ":" + sections));
        // Chunk (0,0) is written over two ticks, then (-1,2) with a block entity and (1,0).
        List<BlockPos> writes = Arrays
            .asList(new BlockPos(1, 5, 1), new BlockPos(2, 40, 3), new BlockPos(-3, 17, 40), new BlockPos(16, 0, 0));
        job.each(writes::iterator, pos -> {
            job.written(pos, pos.y == 17);
            clock.addAndGet(20_000_000L);
        });
        job.then(() -> job.finish("Done"));

        assertNull(job.tick(null));
        assertEquals(Collections.emptyList(), sent);
        assertNull(job.tick(null));
        assertEquals(Collections.emptyList(), sent);
        assertNull(job.tick(null));
        assertEquals(Collections.emptyList(), sent);
        job.tick(null);
        assertEquals(Collections.singletonList("0,0:5"), sent);
        job.tick(null);
        assertEquals(Arrays.asList("0,0:5", "-1,2:" + (2 | EditJob.FULL_CHUNK), "1,0:1"), sent);
    }

    @Test
    public void packetWorkUsesTheTickBudgetAndCanQueueMoreLightSections() {
        AtomicLong clock = new AtomicLong();
        List<Long> sent = new ArrayList<>();
        EditJob[] running = new EditJob[1];
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> {
            sent.add(chunk);
            if (chunk == 0) {
                running[0].written(new BlockPos(32, 32, 0), false);
                running[0].written(new BlockPos(48, 32, 0), false);
            }
            clock.addAndGet(20_000_000L);
        });
        running[0] = job;
        job.then(() -> {
            job.written(new BlockPos(0, 0, 0), false);
            job.written(new BlockPos(16, 0, 0), false);
            job.finish("Done");
        });

        assertNull(job.tick(null));
        assertEquals(List.of(0L), sent);
        assertNull(job.tick(null));
        assertEquals(List.of(0L, 1L), sent);
        assertNull(job.tick(null));
        assertEquals(List.of(0L, 1L, 2L), sent);
        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(List.of(0L, 1L, 2L, 3L), sent);
    }

    @Test
    public void repeatedSectionWritesKeepTheChunkActiveAcrossTicks() {
        AtomicLong clock = new AtomicLong();
        List<Long> sent = new ArrayList<>();
        EditJob job = new EditJob(null, new BuildHistory(), false, clock::get, (chunk, sections) -> sent.add(chunk));
        BlockPos first = new BlockPos(0, 0, 0);
        List<BlockPos> writes = List.of(first, first, new BlockPos(16, 0, 0));
        job.each(writes::iterator, pos -> {
            job.written(pos, false);
            job.written(pos, false);
            clock.addAndGet(20_000_000L);
        });
        job.then(() -> job.finish("Done"));

        for (int i = 0; i < writes.size(); i++) assertNull(job.tick(null));
        assertEquals(List.of(), sent);
        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(List.of(0L, 1L), sent);
    }

    @Test
    public void resendsTheSameSectionIfItChangesDuringPacketConstruction() {
        List<String> sent = new ArrayList<>();
        EditJob[] running = new EditJob[1];
        BlockPos second = new BlockPos(16, 0, 0);
        EditJob job = new EditJob(null, new BuildHistory(), false, () -> 0L, (chunk, sections) -> {
            sent.add(chunk + ":" + sections);
            if (sent.size() <= 2) running[0].written(second, false);
        });
        running[0] = job;
        job.then(() -> {
            job.written(new BlockPos(0, 0, 0), false);
            job.written(second, false);
            job.finish("Done");
        });

        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(List.of("0:1", "1:1", "1:1"), sent);
    }

    @Test
    public void mergesLightIntoAChunkPacketThatHasNotBeenBuilt() {
        List<String> sent = new ArrayList<>();
        EditJob[] running = new EditJob[1];
        EditJob job = new EditJob(null, new BuildHistory(), false, () -> 0L, (chunk, sections) -> {
            sent.add(chunk + ":" + sections);
            if (chunk == 0 && sections == 1) {
                // A light flush while packing the first chunk relights a new section in the next chunk.
                running[0].written(new BlockPos(16, 32, 0), false);
                // The in-flight chunk may need another packet if its planned mask omits the affected section.
                running[0].written(new BlockPos(0, 16, 0), false);
            }
        });
        running[0] = job;
        job.then(() -> {
            job.written(new BlockPos(0, 0, 0), false);
            job.written(new BlockPos(16, 0, 0), false);
            job.finish("Done");
        });

        assertEquals(
            "Done",
            job.tick(null)
                .message());
        assertEquals(List.of("0:1", "1:5", "0:2"), sent);
    }

}
