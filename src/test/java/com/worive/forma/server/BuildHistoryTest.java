package com.worive.forma.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.server.BuildHistory.Change;
import com.worive.forma.server.BuildHistory.Changes;
import com.worive.forma.server.WorldBlocks.State;

public class BuildHistoryTest {

    @Test
    public void detachingRecordsBothLayersWithoutBlockChangesAndTrimsByTheirCost() {
        BuildHistory history = new BuildHistory(4, 3);
        history.record("older", changes(1));
        State air = new State(null, 0), stone = new State(null, 1);
        Change left = new Change(new BlockPos(0, 64, 0), air, stone);
        Change right = new Change(new BlockPos(1, 64, 0), air, stone);
        var before = new BuildHistory.ShapeLayer(1, Map.of(left.pos, left, right.pos, right), "both", 2);
        var after = new BuildHistory.ShapeLayer(2, Map.of(left.pos, left), "left", 1);
        history.designs.put(before.id(), before);
        history.updateDesign("Detach section", before, after);

        assertEquals(Map.of(2L, after), history.designs);
        assertTrue(history.hasVersion(1));
        assertTrue(history.hasVersion(2));
        assertFalse(history.hasVersion(3));
        assertEquals(1, history.position);
        assertEquals(1, history.history.size());
        var edit = history.history.get(0);
        assertEquals(0, edit.changes.size());
        assertEquals(0, edit.entry.blocks);
        assertEquals(3, edit.cost());
        assertEquals(before, edit.previous);
        assertEquals(after, edit.current);
        assertTrue(
            BuildJournal.window(history)
                .contains(0));
    }

    @Test
    public void conflictInvalidatesOnlyVersionsOwningTheCell() {
        BuildHistory history = new BuildHistory();
        State air = new State(null, 0), stone = new State(null, 1);
        Change left = new Change(new BlockPos(0, 64, 0), air, stone);
        Change right = new Change(new BlockPos(1, 64, 0), air, stone);
        var both = new BuildHistory.ShapeLayer(1, Map.of(left.pos, left, right.pos, right), "both", 2);
        var kept = new BuildHistory.ShapeLayer(2, Map.of(left.pos, left), "left", 1);
        var renamed = new BuildHistory.ShapeLayer(3, both.cells(), "renamed", 2);
        history.updateDesign("Detach section", both, kept);
        history.updateDesign("Place", null, renamed);

        history.invalidateOwnership(right.pos);

        assertEquals(Map.of(2L, kept), history.designs);
        assertFalse(history.hasVersion(1));
        assertTrue(history.hasVersion(2));
        assertFalse(history.hasVersion(3));
        assertEquals(2, history.position);
    }

    @Test
    public void dropsOldestEntriesOverTheBudgetButKeepsTheNewestEdit() {
        BuildHistory history = new BuildHistory(4, 10);
        history.record("a", changes(4));
        history.record("b", changes(4));
        history.record("c", changes(4));

        BuildTimeline timeline = history.timeline();
        assertEquals(2, timeline.entries.size());
        assertEquals("b", timeline.entries.get(0).label);
        assertEquals(2, timeline.position);

        history.record("huge", changes(50));
        timeline = history.timeline();
        assertEquals(1, timeline.entries.size());
        assertEquals("huge", timeline.entries.get(0).label);
        assertEquals(1, timeline.position);
    }

    @Test
    public void capsTheNumberOfEntries() {
        BuildHistory history = new BuildHistory(3, 1000);
        for (int i = 0; i < 5; i++) history.record("edit " + i, changes(1));

        BuildTimeline timeline = history.timeline();
        assertEquals(3, timeline.entries.size());
        assertEquals("edit 2", timeline.entries.get(0).label);
        assertEquals(3, timeline.position);
    }

    @Test
    public void tracksDataOnlyTransitionsAndChecksDestinationCoordinates() {
        NBTTagCompound old = new NBTTagCompound();
        old.setString("id", "Chest");
        old.setInteger("x", 1);
        old.setInteger("y", 2);
        old.setInteger("z", 3);
        NBTTagCompound saved = (NBTTagCompound) old.copy();
        saved.setString("CustomName", "Tools");
        State before = new State(null, 0, old);
        State source = new State(null, 0, saved);
        BlockPos destination = new BlockPos(5, 6, 7);
        NBTTagCompound placed = (NBTTagCompound) saved.copy();
        placed.setInteger("x", 5);
        placed.setInteger("y", 6);
        placed.setInteger("z", 7);
        State after = new State(null, 0, placed);

        assertTrue(after.matchesPlacement(source, destination));
        assertFalse(before.matchesPlacement(source, destination));
        assertTrue(new Change(destination, before, after).needsMove(false));
    }

    @Test
    public void recordsTheBoundsOfTheChangedBlocks() {
        BuildHistory history = new BuildHistory(4, 100);
        Changes changes = new Changes();
        State air = new State(null, 0);
        State stone = new State(null, 1);
        changes.add(new Change(new BlockPos(3, 70, -2), air, stone));
        changes.add(new Change(new BlockPos(-1, 64, 9), air, stone));
        history.record("a", changes);

        Cuboid bounds = history.timeline().entries.get(0).bounds;
        assertEquals(-1, bounds.min.x);
        assertEquals(64, bounds.min.y);
        assertEquals(-2, bounds.min.z);
        assertEquals(3, bounds.max.x);
        assertEquals(70, bounds.max.y);
        assertEquals(9, bounds.max.z);
    }

    @Test
    public void boxHistoryFindsConflictsAcrossChunksAndReplaysOnlyWrittenCellsInOrder() {
        Changes changes = new Changes();
        Cuboid box = new Cuboid(new BlockPos(-17, 20, -3), new BlockPos(16, 23, 18));
        changes.beginBox((int) box.volume());
        List<BlockPos> written = new ArrayList<>();
        State air = new State(null, 0), stone = new State(null, 1);
        Iterator<BlockPos> cells = box.placementOrder();
        while (cells.hasNext()) {
            BlockPos p = cells.next();
            if ((p.z & 1) != 0 || p.y == 23) continue;
            changes.add(new Change(p, air, stone));
            written.add(p);
        }
        assertEquals(written.size(), changes.size());
        assertEquals(written.size(), changes.cost);
        assertEquals(new BlockPos(-17, 20, -2), changes.bounds().min);
        assertEquals(new BlockPos(16, 22, 18), changes.bounds().max);
        changes.discard(new BlockPos(0, 20, 1));
        for (int i = 0; i < written.size(); i += 3) changes.discard(written.get(i));
        Iterator<Change> redo = changes.iterator(true);
        Iterator<Change> undo = changes.iterator(false);
        for (int i = 0; i < written.size(); i++) {
            Change change = redo.next();
            assertEquals(written.get(i), change.pos);
            assertEquals(i % 3 == 0, change.discarded);
            assertEquals(written.get(written.size() - i - 1), undo.next().pos);
        }
        assertFalse(undo.hasNext());
        assertFalse(redo.hasNext());
    }

    @Test
    public void checkpointBoundsFollowOnlyTheWrittenPrefixAndGeneralEditsCanShrink() {
        BuildHistory history = new BuildHistory();
        Changes changes = new Changes();
        changes.beginBox(4096);
        history.track("Fill", changes);
        State air = new State(null, 0), stone = new State(null, 1);
        Change first = new Change(new BlockPos(0, 1, 0), air, stone);
        Change last = new Change(new BlockPos(32, 0, 0), air, stone);
        changes.add(first);
        Cuboid partial = history.checkpoint()
            .timeline().entries.get(0).bounds;
        changes.add(last);
        assertEquals(first.pos, partial.max);
        assertEquals(
            32,
            history.checkpoint()
                .timeline().entries.get(0).bounds.max.x);

        Changes overlapping = new Changes();
        overlapping.add(first);
        overlapping.add(last);
        assertEquals(32, overlapping.bounds().max.x);
        overlapping.add(new Change(last.pos, stone, air));
        assertEquals(first.pos, overlapping.bounds().max);
    }

    @Test
    public void sessionLabelsTrackTheSaveWindowWithoutChangingStoredLabels() {
        BuildHistory history = new BuildHistory();
        Changes large = changes(1);
        large.cost = 262144;
        history.record("Mine", large);
        assertEquals("", history.undoNotice(large));
        history.record("Wall", changes(1));
        assertEquals("Mine · Session only", history.timeline().entries.get(0).label);
        assertEquals("Wall", history.timeline().entries.get(1).label);
        history.position = 1;
        assertEquals("Mine", history.timeline().entries.get(0).label);
        history.interruptedAction = 1;
        assertEquals("Wall", history.timeline().entries.get(1).label);
        assertEquals("Mine · Session only", history.timeline().entries.get(0).label);
        history.interruptedAction = -1;
        large.cost++;
        assertEquals(" · Undo only this session", history.undoNotice(large));
        assertEquals("Mine", history.history.get(0).entry.label);
        assertEquals("", history.undoNotice(changes(0)));
    }

    private static Changes changes(int count) {
        Changes changes = new Changes();
        State state = new State(null, 0);
        for (int i = 0; i < count; i++) changes.add(new Change(new BlockPos(i, 0, 0), state, state));
        return changes;
    }
}
