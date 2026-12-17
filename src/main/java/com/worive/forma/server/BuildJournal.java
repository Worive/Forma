package com.worive.forma.server;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;

import com.worive.forma.Forma;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.server.BuildHistory.BiomeChange;
import com.worive.forma.server.BuildHistory.Change;
import com.worive.forma.server.BuildHistory.Changes;
import com.worive.forma.server.BuildHistory.Edit;
import com.worive.forma.server.BuildHistory.ShapeLayer;
import com.worive.forma.server.WorldBlocks.State;

/** Private, per-player and per-dimension checkpoint written by the world's save cycle. */
public final class BuildJournal extends WorldSavedData {

    private static final int MAX_EDITS = 64;
    static final long MAX_COST = 262144;
    private BuildHistory history;
    private NBTTagCompound pending;
    private boolean detached;
    private boolean writable;
    private boolean retry;

    public BuildJournal(String key) {
        super(key);
    }

    static BuildHistory open(WorldServer world, String owner) {
        if (!owner.matches("[a-zA-Z0-9_-]{1,64}")) throw new IllegalArgumentException("Invalid build owner");
        String key = "forma_" + owner;
        BuildJournal journal = (BuildJournal) world.perWorldStorage.loadData(BuildJournal.class, key);
        if (journal == null) {
            journal = new BuildJournal(key);
            world.perWorldStorage.setData(key, journal);
        } else if (journal.history == null && journal.pending == null) {
            // MapStorage may return a constructed instance even after failing to read the file.
            Forma.LOG.warn("Unreadable Forma journal {}. Keeping changes in memory only", key);
            journal.history = new BuildHistory();
        }
        journal.detached = false;
        return journal.attach(world);
    }

    static void release(WorldServer world, String owner, BuildHistory history) {
        BuildJournal journal = (BuildJournal) world.perWorldStorage.loadData(BuildJournal.class, "forma_" + owner);
        if (journal != null && journal.history == history && journal.writable) {
            journal.detached = true;
            journal.markDirty();
        }
    }

    BuildHistory attach(WorldServer world) {
        if (history != null) return history;
        BuildHistory loaded = new BuildHistory();
        loaded.useWorld(world);
        if (pending != null) {
            try {
                restore(pending, loaded);
            } catch (RuntimeException invalid) {
                Forma.LOG.warn("Could not restore Forma builds. Keeping the original journal untouched", invalid);
                history = new BuildHistory();
                return history;
            }
        }
        pending = null;
        writable = true;
        loaded.dirty = this::markDirty;
        history = loaded;
        return loaded;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        pending = tag;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        if (history == null) throw new IllegalStateException("Inactive journal");
        serialize(tag, history.checkpoint());
    }

    @Override
    public boolean isDirty() {
        return retry || super.isDirty();
    }

    /**
     * Vanilla truncates the previous world data file before compressing the replacement.
     * Keep the previous checkpoint intact until a complete new file is ready.
     */
    public void saveAtomic(File file) {
        Path target = file.toPath();
        retry = true;
        try {
            NBTTagCompound data = new NBTTagCompound();
            writeToNBT(data);
            NBTTagCompound root = new NBTTagCompound();
            root.setTag("data", data);
            Path tmp = Files.createTempFile(target.getParent(), "forma-", ".tmp");
            try {
                try (var stream = Files.newOutputStream(tmp)) {
                    CompressedStreamTools.writeCompressed(root, stream);
                }
                try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                    channel.force(true);
                }
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            retry = false;
            if (detached) {
                pending = data;
                history = null;
            }
        } catch (IOException | RuntimeException error) {
            Forma.LOG.warn("Could not save Forma history at {}. Retrying on the next world save", file, error);
        }
    }

    record Window(int first, int end) {

        boolean contains(int index) {
            return first <= index && index < end;
        }
    }

    static Window window(BuildHistory history) {
        // Only a contiguous window around the cursor can be replayed safely. Live entity IDs
        // are session-local, so edits involving entities form a hard boundary on disk.
        int first = history.position, end = first;
        long cost = 0;
        // An interrupted redo belongs to the right of the cursor. Reserve it before
        // filling the entire window with older undo steps.
        if (history.interruptedAction == end) {
            Edit redo = history.history.get(end);
            if (redo.changes.entities.isEmpty() && redo.cost() <= MAX_COST) {
                cost = redo.cost();
                end++;
            }
        }
        while (first > 0 && end - first < MAX_EDITS) {
            Edit edit = history.history.get(first - 1);
            if (!edit.changes.entities.isEmpty() || cost + edit.cost() > MAX_COST) break;
            cost += edit.cost();
            first--;
        }
        while (end < history.history.size() && end - first < MAX_EDITS) {
            Edit edit = history.history.get(end);
            if (!edit.changes.entities.isEmpty() || cost + edit.cost() > MAX_COST) break;
            cost += edit.cost();
            end++;
        }
        return new Window(first, end);
    }

    private static void serialize(NBTTagCompound tag, BuildHistory history) {
        tag.setInteger("version", 1);
        tag.setBoolean("ownershipChecked", true);
        Palette palette = new Palette();
        NBTTagList layers = new NBTTagList();
        Map<ShapeLayer, Integer> ids = new IdentityHashMap<>();
        int[] active = new int[history.designs.size()];
        int next = 0;
        for (ShapeLayer layer : history.designs.values()) active[next++] = layer(layer, ids, layers, palette);
        tag.setIntArray("active", active);

        Window window = window(history);
        int first = window.first(), end = window.end();
        tag.setInteger("cursor", history.position - first);
        int interrupted = history.interruptedAction;
        tag.setInteger("interrupted", interrupted >= first && interrupted < end ? interrupted - first : -1);
        NBTTagList edits = new NBTTagList();
        for (int i = first; i < end; i++) {
            Edit edit = history.history.get(i);
            Changes changes = edit.changes;
            NBTTagCompound data = new NBTTagCompound();
            data.setString("label", edit.entry.label);
            data.setInteger("old", layer(edit.previous, ids, layers, palette));
            data.setInteger("new", layer(edit.current, ids, layers, palette));
            data.setIntArray("blocks", palette.write(changes.iterator(true), changes.size() - changes.biomes.size()));
            int[] columns = new int[changes.biomes.size() * 5];
            int j = 0;
            for (BiomeChange biome : changes.biomes) {
                columns[j++] = biome.x;
                columns[j++] = biome.z;
                columns[j++] = biome.before;
                columns[j++] = biome.after;
                columns[j++] = biome.expected;
            }
            data.setIntArray("biomes", columns);
            edits.appendTag(data);
        }
        tag.setTag("edits", edits);
        tag.setTag("layers", layers);
        tag.setTag("states", palette.states);
    }

    private static int layer(ShapeLayer layer, Map<ShapeLayer, Integer> ids, NBTTagList layers, Palette palette) {
        if (layer == null) return -1;
        return ids.computeIfAbsent(layer, value -> {
            NBTTagCompound data = new NBTTagCompound();
            data.setLong("id", value.id());
            data.setString("recipe", value.recipe());
            data.setIntArray(
                "blocks",
                palette.write(
                    value.cells()
                        .values()
                        .iterator(),
                    value.cells()
                        .size()));
            layers.appendTag(data);
            return layers.tagCount() - 1;
        });
    }

    private record Key(Block block, int metadata) {}

    private static final class Palette {

        final NBTTagList states = new NBTTagList();
        final Map<Key, Integer> plain = new HashMap<>();

        int index(State state) {
            if (state.tile != null) return add(state);
            return plain.computeIfAbsent(new Key(state.block, state.metadata), key -> add(state));
        }

        int add(State state) {
            NBTTagCompound value = new NBTTagCompound();
            value.setString("block", Block.blockRegistry.getNameForObject(state.block));
            value.setInteger("meta", state.metadata);
            if (state.tile != null) value.setTag("tile", state.tile);
            states.appendTag(value);
            return states.tagCount() - 1;
        }

        int[] write(Iterator<Change> cells, int size) {
            int[] data = new int[6 * size];
            int i = 0;
            while (cells.hasNext()) {
                Change cell = cells.next();
                data[i++] = cell.pos.x;
                data[i++] = cell.pos.y;
                data[i++] = cell.pos.z;
                int before = index(cell.before), after = index(cell.after);
                data[i++] = before;
                data[i++] = after;
                data[i++] = cell.discarded ? -1
                    : cell.expected == cell.after ? after
                        : cell.expected == cell.before ? before : index(cell.expected);
            }
            return data;
        }
    }

    private static void restore(NBTTagCompound tag, BuildHistory target) {
        if (tag.getInteger("version") != 1) throw new IllegalArgumentException("Unknown Forma journal");
        NBTTagList states = tag.getTagList("states", 10);
        List<State> palette = new ArrayList<>();
        for (int i = 0; i < states.tagCount(); i++) {
            NBTTagCompound data = states.getCompoundTagAt(i);
            String name = data.getString("block");
            Block block = Block.getBlockFromName(name);
            if (block == null || block == Blocks.air && !"minecraft:air".equals(name))
                throw new IllegalArgumentException("Unavailable block " + name);
            palette.add(
                new State(
                    block,
                    data.getInteger("meta"),
                    data.hasKey("tile", 10) ? data.getCompoundTag("tile") : null));
        }
        NBTTagList layers = tag.getTagList("layers", 10);
        List<ShapeLayer> models = new ArrayList<>();
        for (int i = 0; i < layers.tagCount(); i++) {
            NBTTagCompound data = layers.getCompoundTagAt(i);
            Map<BlockPos, Change> cells = new LinkedHashMap<>();
            read(data, palette, cell -> cells.put(cell.pos, cell));
            models.add(
                new ShapeLayer(
                    data.getLong("id"),
                    cells,
                    data.getString("recipe"),
                    cells.values()
                        .stream()
                        .mapToLong(Changes::cost)
                        .sum()));
        }
        for (int index : tag.getIntArray("active")) {
            ShapeLayer model = models.get(index);
            target.designs.put(model.id(), model);
        }
        NBTTagList edits = tag.getTagList("edits", 10);
        for (int i = 0; i < edits.tagCount(); i++) {
            NBTTagCompound data = edits.getCompoundTagAt(i);
            Changes changes = new Changes();
            read(data, palette, changes::add);
            int[] columns = data.getIntArray("biomes");
            for (int j = 0; j < columns.length; j += 5) {
                BiomeChange change = new BiomeChange(columns[j], columns[j + 1], columns[j + 2], columns[j + 3]);
                change.expected = columns[j + 4];
                changes.addBiome(change);
            }
            Edit entry = new Edit(
                new BuildTimeline.Entry(data.getString("label"), changes.size(), 0, changes.bounds()),
                changes);
            int oldId = data.getInteger("old"), newId = data.getInteger("new");
            if (oldId >= 0) entry.previous = models.get(oldId);
            if (newId >= 0) entry.current = models.get(newId);
            target.history.add(entry);
        }
        // Older journals discarded block transitions but kept the corresponding ownership.
        // Only migrate once. Later builds may legitimately reuse a previously disputed cell.
        if (!tag.getBoolean("ownershipChecked")) {
            for (Edit edit : target.history) {
                edit.changes.iterator(true)
                    .forEachRemaining(change -> { if (change.discarded) target.invalidateOwnership(change.pos); });
            }
        }
        target.position = tag.getInteger("cursor");
        target.interruptedAction = tag.getInteger("interrupted");
        if (target.position < 0 || target.position > target.history.size()
            || target.interruptedAction < -1
            || target.interruptedAction >= target.history.size())
            throw new IllegalArgumentException("Invalid edit cursor");
    }

    private static void read(NBTTagCompound data, List<State> palette, java.util.function.Consumer<Change> output) {
        int[] cells = data.getIntArray("blocks");
        for (int j = 0; j < cells.length; j += 6) {
            Change change = new Change(
                new BlockPos(cells[j], cells[j + 1], cells[j + 2]),
                palette.get(cells[j + 3]),
                palette.get(cells[j + 4]));
            if (cells[j + 5] < 0) change.discarded = true;
            else change.expected = palette.get(cells[j + 5]);
            output.accept(change);
        }
    }
}
