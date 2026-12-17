package com.worive.forma.server;

import static com.worive.forma.server.WorldBlocks.air;
import static com.worive.forma.server.WorldBlocks.blockCount;
import static com.worive.forma.server.WorldBlocks.hasTile;
import static com.worive.forma.server.WorldBlocks.inBounds;
import static com.worive.forma.server.WorldBlocks.liquid;
import static com.worive.forma.server.WorldBlocks.loose;
import static com.worive.forma.server.WorldBlocks.natural;
import static com.worive.forma.server.WorldBlocks.read;
import static com.worive.forma.server.WorldBlocks.snapshot;
import static com.worive.forma.server.WorldBlocks.still;
import static com.worive.forma.server.WorldBlocks.validPlacementMaterial;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockLog;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.util.ForgeDirection;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildRequest.Fill.Mode;
import com.worive.forma.common.api.BuildRequest.Material;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.ConnectedArea;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Distort;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.LiquidColumn;
import com.worive.forma.common.core.PlanSteps;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Selection;
import com.worive.forma.common.core.SelectionBoundary;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;
import com.worive.forma.common.world.BlockOrientation;
import com.worive.forma.common.world.GregTechOrientation;
import com.worive.forma.common.world.PaintSurface;
import com.worive.forma.common.world.PartMaterials;
import com.worive.forma.common.world.ScatterPlan;
import com.worive.forma.common.world.WorldMask;
import com.worive.forma.server.BuildHistory.BiomeChange;
import com.worive.forma.server.BuildHistory.Change;
import com.worive.forma.server.BuildHistory.Changes;
import com.worive.forma.server.WorldBlocks.State;

/** Validates and stages block operations on the server thread. */
public final class BlockEdits {

    private static final int MAX_SMOOTH_CELLS = BuildRequest.SmoothSelection.MAX_CELLS;
    private BuildHistory history = new BuildHistory();
    private final String owner;
    private WorldServer boundWorld;

    /** Detached edit engine for tools and tests that explicitly own an in-memory history. */
    public BlockEdits() {
        this(null);
    }

    public BlockEdits(String owner) {
        this.owner = owner;
    }

    void release() {
        if (boundWorld != null) BuildJournal.release(boundWorld, owner, history);
        boundWorld = null;
    }

    BuildTimeline timeline() {
        return history.timeline();
    }

    public EditJob start(WorldServer world, BuildRequest request) {
        return start(world, request, false);
    }

    EditJob start(WorldServer world, BuildRequest request, boolean remote) {
        if (owner != null && boundWorld != world) {
            history = BuildJournal.open(world, owner);
            boundWorld = world;
        }
        history.useWorld(world);
        BlockMask mask = null;
        if (request instanceof BuildRequest.Masked masked) {
            mask = masked.mask();
            request = masked.edit();
        }
        boolean settle = request instanceof BuildRequest.SettleAfter;
        if (request instanceof BuildRequest.SettleAfter after) request = after.edit();
        boolean writes = !(request instanceof BuildRequest.Copy || request instanceof BuildRequest.SavedBuilds);
        EditJob job = new EditJob(world, history, writes);
        job.remote = remote;
        job.settle = settle;
        job.mask = mask;
        switch (request) {
            // Navigation resolves interrupted history itself, and Copy only reads, so neither waits on the write guards.
            case BuildRequest.SavedBuilds query -> history.browse(job, query.id(),query.at());
            case BuildRequest.Navigate navigate -> history.navigate(job, world, navigate.target());
            case BuildRequest.ClearHistory clear -> guardedWrite(job, world, () -> history.clear(job));
            case BuildRequest.Copy copy -> copy(job, world, copy.selection());
            case BuildRequest.Fill fill -> guardedWrite(job, world, () -> fill(job, world, fill));
            case BuildRequest.Recolor recolor -> guardedWrite(job, world, () -> recolor(job, world, recolor));
            case BuildRequest.Replace replace -> guardedWrite(job, world, () -> replace(job, world, replace));
            case BuildRequest.Erase erase -> guardedWrite(job, world, () -> erase(job, world, erase));
            case BuildRequest.Flood flood -> guardedWrite(job, world, () -> flood(job, world, flood));
            case BuildRequest.Liquids liquids -> guardedWrite(job, world, () -> liquids(job, world, liquids));
            case BuildRequest.Waterfall fall -> guardedWrite(job, world, () -> waterfall(job, world, fall));
            case BuildRequest.Surface surface -> guardedWrite(job, world, () -> surface(job, world, surface));
            case BuildRequest.Vegetation vegetation -> guardedWrite(job, world, () -> plant(job, world, vegetation));
            case BuildRequest.ScatterSchematics scatter -> guardedWrite(job, world,
                () -> scatter(job, world, scatter, new PlanSteps()));
            case BuildRequest.Relight relight -> guardedWrite(job, world, () -> relight(job, world, relight));
            case BuildRequest.Settle settled -> guardedWrite(job, world, () -> settle(job, world, settled));
            case BuildRequest.SmoothSelection smooth -> guardedWrite(job, world, () -> smoothSelection(job, world, smooth));
            case BuildRequest.RemoveFloatingTrees trees -> guardedWrite(job, world, () -> removeFloatingTrees(job, world, trees.selection()));
            case BuildRequest.RemoveUnsupported unsupported -> guardedWrite(job, world,
                () -> removeUnsupported(job, world, unsupported.selection()));
            case BuildRequest.SettleAfter nested -> job.finish("Settle an edit only once");
            case BuildRequest.Masked nested -> job.finish("Mask an edit only once");
            case BuildRequest.Paste paste -> guardedWrite(job, world, () -> paste(job, world, paste));
            case BuildRequest.Stack stack -> guardedWrite(job, world, () -> stack(job, world, stack));
            case BuildRequest.StackAround around -> guardedWrite(job, world, () -> stackAround(job, world, around));
            case BuildRequest.Move move -> guardedWrite(job, world, () -> move(job, world, move));
            case BuildRequest.Hollow hollow -> guardedWrite(job, world, () -> hollow(job, world, hollow));
            case BuildRequest.PaintStroke paint -> guardedWrite(job, world, () -> paint(job, world, paint));
            case BuildRequest.Sculpt sculpt -> guardedWrite(job, world, () -> sculpt(job, world, sculpt));
            case BuildRequest.Formula formula -> guardedWrite(job, world, () -> formula(job, world, formula));
            case BuildRequest.SetBiome biome -> guardedWrite(job, world, () -> setBiome(job, world, biome));
            case BuildRequest.Regenerate regenerate -> guardedWrite(job, world, () -> regenerate(job, world, regenerate));
            case BuildRequest.Cleanup cleanup -> guardedWrite(job, world, () -> {
                if (checkSelection(job, world, cleanup.selection())) EntityEdits.cleanup(job, world, history, cleanup);
            });
            case BuildRequest.DetachSection section -> guardedWrite(job, world, () -> detachSection(job, world, section));
            case BuildRequest.PlaceShape shape -> guardedWrite(job, world, () -> placeShape(job, world, shape));
        }
        return job;
    }

    /** Starts a block write once interrupted history is resolved and no other edit is running. */
    private void guardedWrite(EditJob job, WorldServer world, Runnable edit) {
        if (history.interrupted()) job.finish("Resolve the interrupted edit with Undo or Redo first");
        else if (WorldBlocks.busy(world)) job.finish("World edit in progress");
        else edit.run();
    }

    private void fill(EditJob job, WorldServer world, BuildRequest.Fill request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        if (request.mode() == Mode.NEAREST) {
            fillNearest(job, world, selection);
            return;
        }
        Function<BlockPos, State> output = resolveOutput(job, world, request.pattern());
        if (output == null) return;

        Mode mode = request.mode();
        Placement placement = new Placement(
            job,
            world,
            mode.title + " · "
                + request.pattern()
                    .label(),
            mode.title,
            "Filled");
        if (mode != Mode.OVERLAY) placement.region(selection);
        for (Cuboid box : selection) {
            if (mode == Mode.OVERLAY) {
                overlay(job, world, placement, output, box);
                continue;
            }
            // Top and Bottom visit only the box's highest or lowest layer, Center its middle cells.
            Cuboid cells = switch (mode) {
                case TOP -> new Cuboid(new BlockPos(box.min.x, box.max.y, box.min.z), box.max);
                case BOTTOM -> new Cuboid(box.min, new BlockPos(box.max.x, box.min.y, box.max.z));
                case CENTER -> SelectionBoundary.center(box);
                default -> box;
            };
            job.each(() -> placement.cells(cells), pos -> {
                if (!filled(selection, box, pos, mode)) return;
                if (!loaded(world, pos)) {
                    job.finish("Selection includes unloaded chunks");
                    return;
                }
                State before = placement.readRegion(pos);
                placement.planChange(pos, before, output.apply(pos));
            });
        }
        placement.apply(
            mode == Mode.VOLUME ? "Selection already matches the material" : "Boundary already matches the material",
            true);
    }

    /** Plans the cell above the highest non-air block of each column of a box, when it is still inside the box. */
    private static void overlay(EditJob job, WorldServer world, Placement placement, Function<BlockPos, State> output,
        Cuboid box) {
        Cuboid footprint = new Cuboid(
            new BlockPos(box.min.x, box.min.y, box.min.z),
            new BlockPos(box.max.x, box.min.y, box.max.z));
        job.each(() -> chunkOrder(footprint), column -> {
            if (!loaded(world, column)) {
                job.finish("Selection includes unloaded chunks");
                return;
            }
            int y = SelectionBoundary.overlayY(
                box,
                cy -> !read(world, new BlockPos(column.x, cy, column.z)).block.isAir(world, column.x, cy, column.z));
            if (y < 0) return;
            BlockPos pos = new BlockPos(column.x, y, column.z);
            State before = read(world, pos);
            State replacement = output.apply(pos);
            if (!before.same(replacement)) placement.planned.add(new Change(pos, before, replacement));
        });
    }

    private static boolean filled(List<Cuboid> selection, Cuboid box, BlockPos pos, Mode mode) {
        return switch (mode) {
            case VOLUME, CENTER -> true;
            case WALLS, FACES -> SelectionBoundary.exposed(selection, box, pos, mode == Mode.FACES);
            case TOP -> SelectionBoundary.exposedVertically(selection, box, pos, 1);
            case BOTTOM -> SelectionBoundary.exposedVertically(selection, box, pos, -1);
            case OVERLAY, NEAREST -> throw new IllegalArgumentException("Fill mode has its own cells");
        };
    }

    private void fillNearest(EditJob job, WorldServer world, List<Cuboid> selection) {
        if (selection.stream()
            .mapToLong(Cuboid::volume)
            .sum() > 1_000_000) {
            job.finish("Nearest fill supports up to 1,000,000 selected blocks");
            return;
        }
        Placement placement = new Placement(job, world, "Fill nearest", "Fill nearest", "Filled");
        Map<BlockPos, State> unassigned = new HashMap<>();
        Deque<Change> frontier = new ArrayDeque<>();
        for (Cuboid box : selection) job.each(() -> chunkOrder(box), pos -> {
            if (!loaded(world, pos)) {
                job.finish("Selection includes unloaded chunks");
                return;
            }
            State before = read(world, pos);
            if (!before.block.isAir(world, pos.x, pos.y, pos.z)) return;
            for (BlockPos offset : ADJACENT) {
                BlockPos neighbor = pos.add(offset);
                if (!inBounds(world, neighbor) || !loaded(world, neighbor)) continue;
                State source = read(world, neighbor);
                if (validPlacementMaterial(source) && !source.block.isAir(world, neighbor.x, neighbor.y, neighbor.z)) {
                    frontier.addLast(new Change(pos, before, source));
                    return;
                }
            }
            unassigned.put(pos, before);
        });
        // All distance-one cells are queued first. Each subsequent step spreads one layer through selected air.
        job.drain(frontier, change -> {
            placement.planned.add(change);
            for (BlockPos offset : ADJACENT) {
                BlockPos neighbor = change.pos.add(offset);
                State before = unassigned.remove(neighbor);
                if (before != null) frontier.addLast(new Change(neighbor, before, change.after));
            }
        });
        placement.apply("No selected air reaches a supported material", true);
    }

    private void recolor(EditJob job, WorldServer world, BuildRequest.Recolor request) {
        Placement placement = new Placement(job, world, "Recolor", "Recolor", "Recolored");
        placement.recoloring = true;
        Map<BlockPos, Map<BlockVariant, BlockVariant>> parts = new LinkedHashMap<>();
        for (BuildRequest.Recolor.Row row : request.rows()) {
            State source = WorldBlocks.resolve(row.source());
            State target = WorldBlocks.resolve(row.target());
            if (!validPlacementMaterial(source) || !validPlacementMaterial(target)) {
                job.finish("Recolor requires registered blocks without block entities");
                return;
            }
            if (row.parts()) {
                job.each(
                    row.positions()::iterator,
                    pos -> parts.computeIfAbsent(pos, p -> new LinkedHashMap<>())
                        .put(row.source(), row.target()));
                continue;
            }
            State after = new State(
                target.block,
                BlockOrientation.replacementMetadata(source.block, source.metadata, target.block, target.metadata));
            if (!validPlacementMaterial(after)) {
                job.finish("Unsupported oriented material");
                return;
            }
            job.each(row.positions()::iterator, pos -> {
                if (!WorldBlocks.inBounds(world, pos) || !loaded(world, pos) || !source.same(read(world, pos))) {
                    job.finish("Recolor source changed or unloaded at " + pos + " · rescan the build");
                    return;
                }
                if (!source.same(after)) placement.planned.add(new Change(pos, source, after));
            });
        }
        job.each(parts.entrySet()::iterator, entry -> {
            BlockPos pos = entry.getKey();
            if (!WorldBlocks.inBounds(world, pos) || !loaded(world, pos)) {
                job.finish("Unloaded parts at " + pos);
                return;
            }
            State current = read(world, pos);
            String container = Block.blockRegistry.getNameForObject(current.block);
            if (!PartMaterials.supported(container)) {
                job.finish("Multipart source changed at " + pos);
                return;
            }
            State before = snapshot(world, pos, current);
            var data = before.tile == null ? null : PartMaterials.replace(container, before.tile, entry.getValue());
            if (data == null) {
                job.finish("Parts changed or unsupported material at " + pos + " · check microblock registrations");
                return;
            }
            placement.planned.add(new Change(pos, before, new State(before.block, before.metadata, data)));
        });
        placement.apply("No matching blocks need recoloring", true);
    }

    private void replace(EditJob job, WorldServer world, BuildRequest.Replace request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;

        List<BlockMask.Entry> sources = request.sources();
        for (BlockMask.Entry source : sources) {
            State resolved = WorldBlocks.resolve(source.block());
            if (resolved.block == null || resolved.metadata < 0 || resolved.metadata > 15) {
                job.finish("Choose a registered block variant to match");
                return;
            }
        }
        if (sources.isEmpty()) {
            job.finish("Choose a block to match");
            return;
        }
        State[] blocks = resolveBlocks(job, request.pattern());
        if (blocks == null) return;
        PaintSurface surface = new PaintSurface(world);

        Placement placement = new Placement(
            job,
            world,
            "Replace · " + request.pattern()
                .label(),
            "Replace",
            "Replaced");
        placement.region(selection);
        for (Cuboid box : selection) {
            job.each(() -> placement.cells(box), pos -> {
                if (!loaded(world, pos)) {
                    job.finish("Edit includes an unloaded chunk at " + pos);
                    return;
                }
                State before = placement.readRegion(pos);
                int match = request.sourceRow(Block.blockRegistry.getNameForObject(before.block), before.metadata);
                if (match < 0) return;
                State after = blocks[request.paired() ? match
                    : request.pattern()
                        .index(pos, surface)];
                if (request.keepOrientation()) {
                    after = new State(
                        after.block,
                        BlockOrientation
                            .replacementMetadata(before.block, before.metadata, after.block, after.metadata));
                }
                placement.planChange(pos, before, after);
            });
        }
        placement.apply("No matching blocks need replacement", true);
    }

    private static Function<BlockPos, State> resolveOutput(EditJob job, WorldServer world, OutputPattern pattern) {
        State[] blocks = resolveBlocks(job, pattern);
        if (blocks == null) return null;
        PaintSurface surface = new PaintSurface(world);
        return pos -> blocks[pattern.index(pos, surface)];
    }

    private static State[] resolveBlocks(EditJob job, OutputPattern pattern) {
        List<OutputPattern.Entry> entries = pattern.entries();
        State[] blocks = new State[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Material material = entries.get(i)
                .material();
            State block = WorldBlocks.resolve(material.block());
            if (!validPlacementMaterial(block)) {
                job.finish("Unsupported output block · " + material.name());
                return null;
            }
            blocks[i] = block;
        }
        return blocks;
    }

    private void erase(EditJob job, WorldServer world, BuildRequest.Erase request) {
        BlockPos target = request.target();
        int radius = request.radius();
        State air = air();
        State filtered = request.filter() == null ? null : WorldBlocks.resolve(request.filter());
        if (filtered != null && filtered.block == null) {
            job.finish("Choose a registered block to match");
            return;
        }
        Predicate<State> filter = filtered == null ? null : filtered::same;

        Placement placement = new Placement(job, world, "Erase", "Erase", "Erased");
        if (request.mode() == BuildRequest.Erase.Mode.REGION) {
            if (!checkSelection(job, world, request.selection())) return;
            placement.region(request.selection());
            for (Cuboid box : request.selection()) {
                job.each(() -> placement.cells(box), pos -> placement.planFiltered(pos, filter, air));
            }
        } else {
            if (!validTarget(job, world, target, radius, BuildRequest.Erase.MAX_RADIUS)) return;
            boolean above = request.mode() == BuildRequest.Erase.Mode.ABOVE;
            if (above || request.mode() == BuildRequest.Erase.Mode.BELOW) {
                if (request.height() < 1 || request.height() > BuildRequest.Erase.MAX_HEIGHT) {
                    job.finish("Height is outside the supported range");
                    return;
                }
                Cuboid bounds = SelectionBoundary.column(target, radius, request.height(), above);
                job.each(
                    () -> chunkOrder(bounds),
                    pos -> { if (inBounds(world, pos)) placement.planFiltered(pos, filter, air); });
            } else if (request.mode() == BuildRequest.Erase.Mode.REPLACE_NEAR) {
                job.finish("Replace near is sent as a Replace");
                return;
            } else if (request.mode() == BuildRequest.Erase.Mode.CONNECTED) {
                State seed = filtered == null ? read(world, target) : filtered;
                if (seed.block != Blocks.air) {
                    connected(placement, target, radius, radius, radius, true, seed::same, air);
                }
            } else if (request.mode() == BuildRequest.Erase.Mode.SINGLE) {
                job.then(() -> placement.planFiltered(target, filter, air));
            } else {
                BlockPos lo = target.add(new BlockPos(-radius, -radius, -radius));
                BlockPos hi = target.add(new BlockPos(radius, radius, radius));
                Cuboid bounds = new Cuboid(lo, hi);
                job.each(() -> chunkOrder(bounds), pos -> {
                    if (inBounds(world, pos) && ConnectedArea.withinRadius(target, pos, radius)) {
                        placement.planFiltered(pos, filter, air);
                    }
                });
            }
        }
        placement.apply("No matching blocks to erase", false);
    }

    private void flood(EditJob job, WorldServer world, BuildRequest.Flood request) {
        BlockPos seed = request.seed();
        if (!validTarget(job, world, seed, request.radius(), BuildRequest.Flood.MAX_RANGE)) return;
        if (request.depth() < 1 || request.depth() > BuildRequest.Flood.MAX_RANGE) {
            job.finish("Depth is outside the supported range");
            return;
        }
        State replacement = placementMaterial(job, request.material());
        if (replacement == null) return;
        boolean matching = request.mode() == BuildRequest.Flood.Mode.MATCHING;
        State source = matching ? read(world, seed) : air();
        Placement placement = new Placement(
            job,
            world,
            "Flood fill · " + request.material()
                .name(),
            "Flood fill",
            "Filled");
        if (!source.same(replacement)) {
            connected(
                placement,
                seed,
                request.radius(),
                request.depth(),
                matching ? request.depth() : 0,
                request.mode() != BuildRequest.Flood.Mode.DOWNWARD,
                source::same,
                replacement);
        }
        placement.apply("No matching blocks to flood fill", false);
    }

    /** Drains liquid connected to the seed, or makes flowing liquid still, like WorldEdit's drain and fixwater. */
    private void liquids(EditJob job, WorldServer world, BuildRequest.Liquids request) {
        BlockPos seed = request.seed();
        int radius = request.radius();
        int depth = request.depth();
        boolean region = !request.selection()
            .isEmpty();
        if (region ? !checkSelection(job, world, request.selection())
            : !validTarget(job, world, seed, radius, BuildRequest.Flood.MAX_RANGE)) return;
        if (!region && (depth < 1 || depth > BuildRequest.Flood.MAX_RANGE)) {
            job.finish("Depth is outside the supported range");
            return;
        }
        State air = air();
        if (request.mode() == BuildRequest.Liquids.Mode.DRAIN) {
            Placement placement = new Placement(job, world, "Drain", "Drain", "Drained");
            State source = still(read(world, seed));
            if (!liquid(source)) {
                job.finish("Pin a liquid block to drain");
                return;
            }
            connected(placement, seed, radius, depth, depth, true, state -> still(state).block == source.block, air);
            placement.apply("No liquid to drain", false);
            return;
        }
        Placement placement = new Placement(job, world, "Make still", "Make still", "Changed");
        Consumer<BlockPos> calm = pos -> {
            if (!loaded(world, pos)) {
                job.finish("Edit includes an unloaded chunk at " + pos);
                return;
            }
            State before = read(world, pos);
            if (!liquid(before)) return;
            placement.planFiltered(pos, null, request.removeFlowing() && before.metadata != 0 ? air : still(before));
        };
        if (region) {
            for (Cuboid box : request.selection()) job.each(() -> chunkOrder(box), calm);
        } else {
            Cuboid bounds = new Cuboid(
                new BlockPos(seed.x - radius, Math.max(0, seed.y - depth), seed.z - radius),
                new BlockPos(seed.x + radius, Math.min(world.getHeight() - 1, seed.y + depth), seed.z + radius));
            job.each(
                () -> chunkOrder(bounds),
                pos -> { if (ConnectedArea.withinRadius(seed, pos, radius)) calm.accept(pos); });
        }
        placement.apply("No flowing liquid to change", false);
    }

    private void waterfall(EditJob job, WorldServer world, BuildRequest.Waterfall request) {
        BlockPos top = request.top();
        if (!validTarget(job, world, top, request.length(), LiquidColumn.MAX_LENGTH)) return;
        List<BlockPos> cells = LiquidColumn
            .cells(top, request.length(), cell -> world.isAirBlock(cell.x, cell.y, cell.z));
        if (cells.isEmpty()) {
            job.finish("Pin an air block to start the waterfall");
            return;
        }
        Block liquid = request.lava() ? Blocks.lava : Blocks.water;
        Placement placement = new Placement(job, world, "Waterfall", "Waterfall", "Placed");
        placement.requiresCompletePlan = true;
        job.each(cells::iterator, cell -> placement.plan(cell, new State(liquid, top.equals(cell) ? 0 : 8)));
        placement.apply("No room for liquid", false);
    }

    private void surface(EditJob job, WorldServer world, BuildRequest.Surface request) {
        List<Cuboid> areas = request.selection();
        boolean region = !areas.isEmpty();
        BlockPos seed = request.seed();
        int radius = request.radius();
        int depth = request.depth();
        if (region) {
            if (!checkSelection(job, world, areas)) return;
        } else {
            if (!validTarget(job, world, seed, radius, BuildRequest.Flood.MAX_RANGE)) return;
            if (depth < 1 || depth > BuildRequest.Flood.MAX_RANGE) {
                job.finish("Depth is outside the supported range");
                return;
            }
            Cuboid around = new Cuboid(
                new BlockPos(seed.x - radius, Math.max(0, seed.y - depth), seed.z - radius),
                new BlockPos(seed.x + radius, Math.min(world.getHeight() - 1, seed.y + depth), seed.z + radius));
            areas = List.of(around);
        }
        String title = request.mode().title;
        Placement placement = new Placement(job, world, title, title, "Changed");
        if (request.mode() == BuildRequest.Surface.Mode.NATURALIZE) {
            // The shared mask applies when the planned writes freeze, so the selection mask here allows every block.
            Selection everywhere = new Selection();
            for (Cuboid box : areas) {
                job.each(() -> chunkOrder(box.withHeight(0, 0)), column -> {
                    if (region || ConnectedArea.withinRadius(seed, column, radius))
                        naturalize(placement, column.x, column.z, box.min.y, box.max.y, everywhere);
                });
            }
            placement.apply("No natural ground to naturalize", false);
            return;
        }
        Consumer<BlockPos> treat = pos -> {
            if (!inBounds(world, pos)) return;
            if (!loaded(world, pos)) {
                job.finish("Edit includes an unloaded chunk at " + pos);
                return;
            }
            State before = read(world, pos);
            State after = switch (request.mode()) {
                case SNOW -> snow(world, pos, before);
                case THAW -> before.block == Blocks.snow_layer ? air()
                    : before.block == Blocks.ice ? new State(Blocks.water, 0) : null;
                case GREEN -> before.block == Blocks.dirt && before.metadata == 0
                    && pos.y + 1 < world.getHeight()
                    && world.isAirBlock(pos.x, pos.y + 1, pos.z) ? new State(Blocks.grass, 0) : null;
                case EXTINGUISH -> before.block == Blocks.fire ? air() : null;
                case NATURALIZE -> null;
            };
            if (after != null) placement.planned.add(new Change(pos, before, after));
        };
        for (Cuboid box : areas) {
            job.each(
                () -> chunkOrder(box),
                pos -> { if (region || ConnectedArea.withinRadius(seed, pos, radius)) treat.accept(pos); });
        }
        placement.apply("No eligible surface blocks to change", false);
    }

    private static State snow(WorldServer world, BlockPos pos, State before) {
        int x = pos.x, y = pos.y, z = pos.z;
        if (world.provider.hasNoSky) return null;
        if (before.block == Blocks.water && before.metadata == 0
            && y + 1 < world.getHeight()
            && world.isAirBlock(x, y + 1, z)
            && world.canBlockSeeTheSky(x, y + 1, z)) {
            return new State(Blocks.ice, 0);
        }
        return before.block == Blocks.air && y > 0
            && world.canBlockSeeTheSky(x, y, z)
            && world.getBlock(x, y - 1, z) != Blocks.snow_layer
            && Blocks.snow_layer.canPlaceBlockAt(world, x, y, z) ? new State(Blocks.snow_layer, 0) : null;
    }

    private void plant(EditJob job, WorldServer world, BuildRequest.Vegetation request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        if (request.density() < 1 || request.density() > 100) {
            job.finish("Plant density must be 1–100%");
            return;
        }
        Predicate<BlockPos> selected = pos -> selection.stream()
            .anyMatch(box -> box.contains(pos.x, pos.y, pos.z));
        String title = "Plant " + request.plant().title.toLowerCase(Locale.ROOT);
        Placement placement = new Placement(job, world, title, title, "Planted");
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> reserved = new HashSet<>();
        for (Cuboid box : selection) {
            job.each(() -> chunkOrder(box.withHeight(0, 0)), column -> {
                if (!visited.add(column)) return;
                if (!loaded(world, column)) {
                    job.finish("Planting reaches an unloaded chunk at " + column);
                    return;
                }
                BlockPos base = new BlockPos(column.x, world.getHeightValue(column.x, column.z), column.z);
                if (base.y < 1 || !inBounds(world, base) || !selected.test(base)) return;
                Block soil = world.getBlock(base.x, base.y - 1, base.z);
                if (soil != Blocks.grass && soil != Blocks.dirt) return;
                Map<BlockPos, State> plants = new LinkedHashMap<>();
                request.plantAt(base)
                    .forEach((pos, block) -> plants.put(pos, WorldBlocks.resolve(block)));
                if (!plants.isEmpty()) planPlants(placement, selected, reserved, plants);
            });
        }
        placement.apply("No space to plant within the selection", false);
    }

    void scatter(EditJob job, WorldServer world, BuildRequest.ScatterSchematics request, PlanSteps steps) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        Scatter.Settings settings = request.settings();
        List<BlockClipboard> sources = request.sources();
        if (sources.isEmpty() || sources.size() > BuildRequest.ScatterSchematics.MAX_SOURCES) {
            job.finish("Choose 1–" + BuildRequest.ScatterSchematics.MAX_SOURCES + " schematics to scatter");
            return;
        }
        if (settings.density() < 1 || settings.density() > 100) {
            job.finish("Scatter density must be 1–100%");
            return;
        }
        if (settings.spacing() < 0 || settings.spacing() > Scatter.MAX_SPACING) {
            job.finish("Scatter spacing must be 0–" + Scatter.MAX_SPACING + " blocks");
            return;
        }
        for (BlockClipboard source : sources) {
            if (source.cells.isEmpty()) {
                job.finish("A schematic to scatter holds no blocks");
                return;
            }
            steps.each(source.cells, cell -> {
                if (!WorldBlocks.placeable(WorldBlocks.resolve(cell.block))) {
                    job.finish("A schematic to scatter includes an unsupported block: " + cell.block.registry());
                }
            });
        }
        Placement placement = new Placement(job, world, "Scatter schematics", "Scatter", "Scattered");
        placement.preflightedMask = true;
        List<ScatterPlan.Copy> copies = ScatterPlan
            .plan(steps, world, selection, sources, settings, request.foundation(), pos -> {
                if (placement.allowed(pos, read(world, pos))) return true;
                placement.masked++;
                return false;
            });
        steps.sequence(copies, (copy, candidate) -> {
            candidate.each(copy.blocks(), block -> {
                BlockPos pos = block.pos();
                if (!loaded(world, pos) || !world.getBlock(pos.x, pos.y, pos.z)
                    .isAir(world, pos.x, pos.y, pos.z)) {
                    job.finish("Scatter destination changed or unloaded at " + pos + " · retry scattering");
                    return;
                }
                State resolved = WorldBlocks.resolve(block.block());
                placement.plan(
                    block.pos(),
                    block.data() == null ? resolved
                        : new State(
                            resolved.block,
                            resolved.metadata,
                            GregTechOrientation.turn(
                                block.block()
                                    .registry(),
                                WorldBlocks.unpack(block.data(), job.remote),
                                copy.copy()
                                    .transform())));
            });
            if (request.entities() != Entities.INCLUDE) return;
            BlockClipboard source = sources.get(
                copy.copy()
                    .source());
            Cuboid span = source.span(
                copy.copy()
                    .anchor());
            candidate.each(source.entities, entity -> {
                placement.entities.add(
                    () -> EntityEdits.place(
                        world,
                        WorldBlocks.unpack(entity.data(), job.remote),
                        span.min,
                        copy.copy()
                            .transform(),
                        span,
                        new BlockPos(0, 0, 0),
                        placement.applied));
            });
        });
        job.plan(steps);
        placement.apply("No room to scatter within the selection", false);
    }

    /** Preflight the complete plant so a boundary, obstruction, or destination mask cannot leave half a tree. */
    private static void planPlants(Placement placement, Predicate<BlockPos> selected, Set<BlockPos> reserved,
        Map<BlockPos, State> plants) {
        List<Change> writes = new ArrayList<>(plants.size());
        WorldServer world = placement.world;
        for (Map.Entry<BlockPos, State> entry : plants.entrySet()) {
            BlockPos pos = entry.getKey();
            if (!inBounds(world, pos) || !selected.test(pos) || !loaded(world, pos) || reserved.contains(pos)) return;
            State before = read(world, pos);
            if (before.block != Blocks.air) return;
            if (!placement.allowed(pos, before)) {
                placement.masked++;
                return;
            }
            writes.add(new Change(pos, before, entry.getValue()));
        }
        placement.planned.addAll(writes);
        reserved.addAll(plants.keySet());
    }

    private void removeFloatingTrees(EditJob job, WorldServer world, List<Cuboid> selection) {
        if (!checkSelection(job, world, selection)) return;
        Placement placement = new Placement(job, world, "Remove floating trees", "Remove floating trees", "Removed");
        Predicate<BlockPos> selected = pos -> selection.stream()
            .anyMatch(box -> box.contains(pos.x, pos.y, pos.z));
        Set<BlockPos> tree = new HashSet<>();
        for (Cuboid box : selection) job.each(() -> chunkOrder(box), pos -> {
            if (!loaded(world, pos)) {
                job.finish("Selection includes unloaded chunks");
                return;
            }
            if (treeBlock(read(world, pos))) tree.add(pos);
        });
        job.then(() -> {
            // A cluster stays when a log rests on ground, or when it touches a tree or unloaded space beyond the
            // selection.
            Predicate<BlockPos> anchored = pos -> {
                if (read(world, pos).block instanceof BlockLog
                    && (pos.y <= 0 || solidGround(world, pos.add(new BlockPos(0, -1, 0))))) return true;
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    BlockPos next = pos.add(new BlockPos(dx, dy, dz));
                    if (!selected.test(next) && inBounds(world, next)
                        && (!loaded(world, next) || treeBlock(read(world, next)))) return true;
                }
                return false;
            };
            State air = air();
            for (BlockPos pos : Terrain.floating(tree, anchored))
                placement.planned.add(new Change(pos, read(world, pos), air));
        });
        placement.apply("No floating trees", true);
    }

    private static boolean treeBlock(State state) {
        return state.block instanceof BlockLog || state.block instanceof BlockLeaves;
    }

    /** Solid ground below a log: anything but air, liquid, plants, and other tree blocks. */
    private static boolean solidGround(WorldServer world, BlockPos pos) {
        if (!loaded(world, pos)) return true;
        State state = read(world, pos);
        return !treeBlock(state) && state.block.getMaterial()
            .isSolid();
    }

    private void removeUnsupported(EditJob job, WorldServer world, List<Cuboid> selection) {
        if (!checkSelection(job, world, selection)) return;
        Placement placement = new Placement(
            job,
            world,
            "Remove unsupported blocks",
            "Remove unsupported blocks",
            "Removed");
        State air = air();
        for (Cuboid box : selection) job.each(() -> chunkOrder(box), pos -> {
            if (!loaded(world, pos)) {
                job.finish("Selection includes unloaded chunks");
                return;
            }
            State block = read(world, pos);
            if (unsupported(world, pos, block)) placement.planned.add(new Change(pos, block, air));
        });
        placement.apply("No unsupported signs, ladders, or torches", true);
    }

    private static boolean unsupported(WorldServer world, BlockPos pos, State state) {
        ForgeDirection towardSupport;
        if (state.block == Blocks.standing_sign) towardSupport = ForgeDirection.DOWN;
        else if (state.block == Blocks.wall_sign || state.block == Blocks.ladder) {
            towardSupport = switch (state.metadata) {
                case 2 -> ForgeDirection.SOUTH;
                case 3 -> ForgeDirection.NORTH;
                case 4 -> ForgeDirection.EAST;
                case 5 -> ForgeDirection.WEST;
                default -> ForgeDirection.UNKNOWN;
            };
        } else if (state.block == Blocks.torch) {
            towardSupport = switch (state.metadata & 7) {
                case 1 -> ForgeDirection.WEST;
                case 2 -> ForgeDirection.EAST;
                case 3 -> ForgeDirection.NORTH;
                case 4 -> ForgeDirection.SOUTH;
                case 5 -> ForgeDirection.DOWN;
                default -> ForgeDirection.UNKNOWN;
            };
        } else return false;
        if (towardSupport == ForgeDirection.UNKNOWN) return true;
        BlockPos support = pos.add(new BlockPos(towardSupport.offsetX, towardSupport.offsetY, towardSupport.offsetZ));
        if (!inBounds(world, support)) return true;
        if (!loaded(world, support)) return false;
        Block supporting = world.getBlock(support.x, support.y, support.z);
        if (state.block == Blocks.standing_sign || state.block == Blocks.wall_sign) return !supporting.getMaterial()
            .isSolid();
        if (state.block == Blocks.torch && towardSupport == ForgeDirection.DOWN) {
            return !World.doesBlockHaveSolidTopSurface(world, support.x, support.y, support.z)
                && !supporting.canPlaceTorchOnTop(world, support.x, support.y, support.z);
        }
        return !world.isSideSolid(support.x, support.y, support.z, towardSupport.getOpposite());
    }

    private void settle(EditJob job, WorldServer world, BuildRequest.Settle request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        Placement placement = new Placement(job, world, "Settle", "Settle", "Settled");
        Map<Long, int[]> columns = new LinkedHashMap<>();
        for (Cuboid box : selection) job.each(
            () -> chunkOrder(box.withHeight(0, 0)),
            pos -> addColumn(columns, pos.x, pos.z, box.min.y, box.max.y));
        job.each(columns.entrySet()::iterator, column -> settleColumn(placement, column));
        placement.apply("Nothing to settle", false);
    }

    private static void addColumn(Map<Long, int[]> columns, int x, int z, int low, int high) {
        columns.merge(
            (long) x & 0xFFFFFFFFL | ((long) z & 0xFFFFFFFFL) << 32,
            new int[] { x, z, low, high },
            (a, b) -> new int[] { x, z, Math.min(a[2], low), Math.max(a[3], high) });
    }

    /**
     * Lets the loose blocks in a column's window settle. The window reaches down to the support below it and up
     * through any pile resting on top, so blocks never land outside what this column reads.
     */
    private static void settleColumn(Placement placement, Map.Entry<Long, int[]> column) {
        WorldServer world = placement.world;
        int x = column.getValue()[0];
        int z = column.getValue()[1];
        int low = Math.max(0, column.getValue()[2]);
        int high = Math.min(world.getHeight() - 1, column.getValue()[3]);
        if (!loaded(world, new BlockPos(x, low, z))) {
            placement.job.finish("Settle reaches an unloaded chunk at " + new BlockPos(x, low, z));
            return;
        }
        // Finding support can require scanning the entire column below a selection.
        while (low > 0 && passable(world, new BlockPos(x, low - 1, z))) low--;
        while (high < world.getHeight() - 1 && loose(read(world, new BlockPos(x, high + 1, z)))) high++;
        State[] cells = new State[high - low + 1];
        boolean[] looseCells = new boolean[cells.length];
        boolean[] passableCells = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) {
            BlockPos pos = new BlockPos(x, low + i, z);
            cells[i] = read(world, pos);
            boolean editable = placement.allowed(pos, cells[i]);
            looseCells[i] = editable && loose(cells[i]);
            passableCells[i] = editable && passable(world, pos);
        }
        int[] sources = Terrain.settle(looseCells, passableCells);
        State air = air();
        for (int i = 0; i < cells.length; i++) {
            State after = sources[i] < 0 ? air : cells[sources[i]];
            if (!after.same(cells[i])) placement.planFiltered(new BlockPos(x, low + i, z), null, after);
        }
    }

    /** Air and liquids, which a falling block drops through. */
    private static boolean passable(WorldServer world, BlockPos pos) {
        State state = read(world, pos);
        return state.block.isAir(world, pos.x, pos.y, pos.z) || liquid(state);
    }

    private static boolean validTarget(EditJob job, WorldServer world, BlockPos pos, int radius, int maxRadius) {
        if (pos == null || !inBounds(world, pos) || radius < 1 || radius > maxRadius) {
            job.finish("Target or radius is outside the supported range");
            return false;
        }
        if (!loaded(world, pos)) {
            job.finish("Target is in an unloaded chunk at " + pos);
            return false;
        }
        return true;
    }

    private static final BlockPos[] ADJACENT = { new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, -1),
        new BlockPos(0, 0, 1), new BlockPos(0, -1, 0), new BlockPos(0, 1, 0) };

    private static void connected(Placement placement, BlockPos seed, int radius, int below, int above, boolean allowUp,
        Predicate<State> source, State replacement) {
        ConnectedArea area = new ConnectedArea(seed, radius, below, above, allowUp, placement.world.getHeight());
        placement.job.drain(area.pending(), pos -> {
            if (!loaded(placement.world, pos)) {
                placement.job.finish("Connected area reaches an unloaded chunk at " + pos);
                return;
            }
            State before = read(placement.world, pos);
            if (source.test(before) && placement.planFiltered(pos, null, replacement)) area.expand(pos);
        });
    }

    private void hollow(EditJob job, WorldServer world, BuildRequest.Hollow request) {
        int thickness = request.thickness();
        if (thickness < 1 || thickness > BuildRequest.Hollow.MAX_THICKNESS) {
            job.finish("Shell thickness must be 1–" + BuildRequest.Hollow.MAX_THICKNESS + " blocks");
            return;
        }
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;

        Material material = request.material();
        State replacement = material == null ? air() : placementMaterial(job, material);
        if (replacement == null) return;
        String label = material == null ? "Hollow · Air" : "Hollow · " + material.name();
        Placement placement = new Placement(job, world, label, "Hollow", "Changed");
        if (selection.size() == 1) {
            Cuboid interior = SelectionBoundary.inset(selection.get(0), thickness);
            if (interior == null) {
                job.finish("No interior at this shell thickness");
                return;
            }
            job.each(() -> chunkOrder(interior), pos -> placement.planFiltered(pos, null, replacement));
        } else {
            SelectionBoundary interior = peel(job, world, selection, thickness);
            job.then(() -> { if (interior.isEmpty()) job.finish("No interior at this shell thickness"); });
            for (Cuboid box : selection) {
                job.each(
                    () -> chunkOrder(box),
                    pos -> { if (interior.contains(pos)) placement.planFiltered(pos, null, replacement); });
            }
        }
        placement.apply("Interior already matches the fill", false);
    }

    private static SelectionBoundary peel(EditJob job, WorldServer world, List<Cuboid> selection, int thickness) {
        SelectionBoundary selected = new SelectionBoundary(true);
        for (Cuboid box : selection) {
            job.each(() -> chunkOrder(box), pos -> {
                if (!loaded(world, pos)) job.finish("Selection includes unloaded chunks");
                else selected.add(pos);
            });
        }
        SelectionBoundary boundary = selected;
        for (int layer = 0; layer < thickness; layer++) {
            SelectionBoundary shell = boundary;
            SelectionBoundary inner = new SelectionBoundary(true);
            job.each(shell::iterator, pos -> { if (!shell.exposed(pos)) inner.add(pos); });
            boundary = inner;
        }
        return boundary;
    }

    private void copy(EditJob job, WorldServer world, List<Cuboid> selection) {
        if (!checkSelection(job, world, selection)) return;

        Cuboid bounds = Cuboid.span(selection);
        BlockClipboard.Builder clipboard = new BlockClipboard.Builder();
        eachSource(job, world, selection, (pos, source) -> {
            if (source.block.isAir(world, pos.x, pos.y, pos.z)) return;
            String registry = Block.blockRegistry.getNameForObject(source.block);
            if (registry == null) {
                job.finish("Cannot copy an unregistered block at " + pos);
                return;
            }
            BlockPos offset = new BlockPos(pos.x - bounds.min.x, pos.y - bounds.min.y, pos.z - bounds.min.z);
            // Copy always keeps block entity data; Paste decides whether to use it.
            byte[] data = source.tile == null ? null : WorldBlocks.pack(source.tile);
            clipboard.add(new BlockClipboard.Cell(offset, new BlockVariant(registry, source.metadata), data));
        });
        // Copy always keeps entities too; Paste decides whether to place them.
        List<Entity> entities = new ArrayList<>();
        EntityEdits.collect(job, world, selection, entities);
        job.then(() -> {
            BlockPos extent = new BlockPos(
                bounds.max.x - bounds.min.x,
                bounds.max.y - bounds.min.y,
                bounds.max.z - bounds.min.z);
            List<Cuboid> region = new ArrayList<>(selection.size());
            BlockPos origin = new BlockPos(-bounds.min.x, -bounds.min.y, -bounds.min.z);
            for (Cuboid box : selection) region.add(box.translated(origin));
            BlockClipboard copied = clipboard.build(extent, region, EntityEdits.copy(entities, bounds.min));
            if (copied.cells.isEmpty() && copied.entities.isEmpty()) job.finish("Selection contains only air");
            else job.finish(
                "Copied " + blockCount(copied.cells.size())
                    + (copied.entities.isEmpty() ? "" : " · " + EntityEdits.count(copied.entities.size()))
                    + (entities.size() > EntityEdits.MAX_REMOVALS ? " (limit reached)" : ""),
                copied,
                false,
                Outcome.COMPLETED);
        });
    }

    private void stack(EditJob job, WorldServer world, BuildRequest.Stack request) {
        int copies = request.copies();
        if (copies < 1 || copies > BuildRequest.Stack.MAX_COPIES) {
            job.finish("Stack requires 1–" + BuildRequest.Stack.MAX_COPIES + " copies");
            return;
        }
        BlockPos offsetOrRun = request.offset();
        int maxStep = BuildRequest.Stack.MAX_STEP;
        if (offsetOrRun.equals(new BlockPos(0, 0, 0))) {
            job.finish("Set a stack step first");
            return;
        }
        if (!BuildRequest.Stack.withinStepLimit(offsetOrRun, request.distributed() ? copies : 1)) {
            job.finish("Stack step must be at most " + maxStep + " blocks per axis");
            return;
        }
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;

        Cuboid bounds = Cuboid.span(selection);
        List<BlockPos> offsets = request.offsets();
        // Copies lie on a line, so the first and last are the extremes.
        for (BlockPos end : List.of(offsets.get(0), offsets.get(offsets.size() - 1))) {
            if (!inBounds(world, bounds.min.add(end)) || !inBounds(world, bounds.max.add(end))) {
                job.finish("Stack would extend outside the world");
                return;
            }
        }

        List<Change> source = new ArrayList<>();
        State air = air();
        eachSource(job, world, selection, request.blockEntities(), (pos, block) -> {
            if (block.block.isAir(world, pos.x, pos.y, pos.z)) {
                if (!request.skipAir()) source.add(new Change(pos, air, air));
            } else {
                State carried = carried(block, request.blockEntities());
                if (carried != null) source.add(new Change(pos, carried, carried));
            }
        });
        List<Entity> entities = new ArrayList<>();
        if (request.entities() == Entities.INCLUDE) EntityEdits.collect(job, world, selection, entities);
        Placement placement = new Placement(job, world, "Stack", "Stack", "Stacked");
        job.then(() -> {
            if (source.isEmpty()) job.finish("Selection contains only air");
            else if (tooManyEntities(job, entities)) return;
            for (Entity entity : entities) {
                NBTTagCompound saved = new NBTTagCompound();
                if (!entity.writeToNBTOptional(saved)) continue;
                for (BlockPos offset : offsets) {
                    placement.entities.add(
                        () -> EntityEdits.place(
                            world,
                            saved,
                            new BlockPos(0, 0, 0),
                            BlockTransform.NONE,
                            bounds,
                            offset,
                            placement.applied));
                }
            }
        });
        placement.keepBlockEntities = request.blockEntities() == BlockEntities.SKIP;
        // Copies overlap when the step is smaller than the selection. Each destination is planned once, by the last
        // copy that covers it, so a later copy overwrites an earlier one instead of failing its before-check.
        // Interpolated gaps can vary by one block. The ordered line is monotonic on every axis.
        boolean separate = selection.size() == 1;
        for (int i = 1; separate && i < offsets.size(); i++) {
            BlockPos a = offsets.get(i - 1), b = offsets.get(i);
            separate = Math.abs(b.x - a.x) > bounds.max.x - bounds.min.x
                || Math.abs(b.y - a.y) > bounds.max.y - bounds.min.y
                || Math.abs(b.z - a.z) > bounds.max.z - bounds.min.z;
        }
        Set<BlockPos> claimed = separate ? null : new HashSet<>();
        for (BlockPos offset : offsets.reversed()) {
            job.each(source::iterator, cell -> {
                BlockPos destination = cell.pos.add(offset);
                if (claimed == null || claimed.add(destination)) placement.plan(destination, cell.after);
            });
        }
        placement.apply("Destinations already match the selection", false);
    }

    private void stackAround(EditJob job, WorldServer world, BuildRequest.StackAround request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        String problem = request.problem(world.getHeight());
        if (!problem.isEmpty()) {
            job.finish(problem);
            return;
        }
        Map<BlockPos, State> source = new HashMap<>();
        State air = air();
        eachSource(job, world, selection, request.blockEntities(), (pos, block) -> {
            if (block.block.isAir(world, pos.x, pos.y, pos.z)) {
                if (!request.skipAir()) source.put(pos, air);
            } else {
                State carried = carried(block, request.blockEntities());
                if (carried != null) source.put(pos, carried);
            }
        });
        String label = request.sweep() ? "Revolve" : "Stack";
        Placement placement = new Placement(job, world, label, label, request.sweep() ? "Revolved" : "Stacked");
        placement.keepBlockEntities = request.blockEntities() == BlockEntities.SKIP;
        job.each(() -> {
            if (source.isEmpty()) {
                job.finish("Selection has no blocks to copy");
            } else {
                try {
                    return request.landings(source.keySet())
                        .entrySet()
                        .iterator();
                } catch (IllegalArgumentException invalid) {
                    job.finish(invalid.getMessage());
                }
            }
            return Collections.<Map.Entry<BlockPos, Revolve.Landing>>emptyIterator();
        }, entry -> {
            BlockPos pos = entry.getKey();
            Revolve.Landing landing = entry.getValue();
            if (!inBounds(world, pos)) job.finish("Result would extend outside the world");
            else placement.plan(
                pos,
                turned(
                    source.get(landing.from()),
                    request.axis()
                        .transform(landing.turns())));
        });
        placement.apply("Destinations already match the selection", false);
    }

    private void move(EditJob job, WorldServer world, BuildRequest.Move request) {
        BlockPos offset = request.offset();
        BlockTransform transform = request.transform();
        int max = BuildRequest.Move.MAX_DISTANCE;
        if (Math.abs(offset.x) > max || Math.abs(offset.y) > max || Math.abs(offset.z) > max) {
            job.finish("Move distance must be at most " + max + " blocks per axis");
            return;
        }
        if (offset.equals(new BlockPos(0, 0, 0)) && transform.identity()) {
            job.finish("Set an offset, rotation, or mirror first");
            return;
        }
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;

        Cuboid span = Cuboid.span(selection);
        for (Cuboid box : selection) {
            Cuboid landed = transform.apply(box, span)
                .translated(offset);
            if (!inBounds(world, landed.min) || !inBounds(world, landed.max)) {
                job.finish("Move would extend outside the world");
                return;
            }
        }
        BlockPos reverse = new BlockPos(-offset.x, -offset.y, -offset.z);

        State air = air();
        Map<BlockPos, State> source = new LinkedHashMap<>();
        eachSource(job, world, selection, request.blockEntities(), (pos, before) -> {
            if (request.skipAir() && before.block.isAir(world, pos.x, pos.y, pos.z)) return;
            // Skipped block entities stay where they are; Block only moves the block and leaves the data behind.
            State carried = carried(before, request.blockEntities());
            if (carried != null) source.put(pos, carried);
        });

        List<Entity> entities = new ArrayList<>();
        if (request.entities() == Entities.INCLUDE) EntityEdits.collect(job, world, selection, entities);
        Placement placement = new Placement(job, world, "Move Blocks", "Move", "Changed");
        job.then(() -> {
            if (tooManyEntities(job, entities)) return;
            for (Entity entity : entities) {
                placement.entities
                    .add(() -> EntityEdits.move(world, entity, transform, span, offset, placement.applied));
            }
        });
        placement.keepBlockEntities = request.blockEntities() == BlockEntities.SKIP;
        placement.requiresCompletePlan = true;
        // Destinations take precedence in overlaps, and each position gets at most one history entry.
        job.each(source.entrySet()::iterator, cell -> {
            BlockPos destination = transform.apply(cell.getKey(), span)
                .add(offset);
            State incoming = turned(cell.getValue(), transform);
            placement.plan(destination, incoming);
        });
        job.each(source.entrySet()::iterator, cell -> {
            BlockPos pos = cell.getKey();
            State before = cell.getValue();
            if (!before.same(air) && !source.containsKey(transform.source(pos.add(reverse), span))) {
                placement.planned.add(new Change(pos, before, air));
            }
        });
        placement.apply("Move would leave the blocks unchanged", false);
    }

    private static boolean tooManyEntities(EditJob job, List<Entity> entities) {
        if (entities.size() <= EntityEdits.MAX_REMOVALS) return false;
        job.finish("More than " + EntityEdits.count(EntityEdits.MAX_REMOVALS) + " in the area · Skip entities");
        return true;
    }

    /** Visits each selected block in chunk order, with its block entity data, stopping at an unloaded chunk. */
    private static void eachSource(EditJob job, WorldServer world, List<Cuboid> selection,
        BiConsumer<BlockPos, State> visit) {
        eachSource(job, world, selection, BlockEntities.WITH_DATA, visit);
    }

    private static void eachSource(EditJob job, WorldServer world, List<Cuboid> selection, BlockEntities blockEntities,
        BiConsumer<BlockPos, State> visit) {
        for (Cuboid box : selection) {
            job.each(() -> chunkOrder(box), pos -> {
                if (!loaded(world, pos)) job.finish("Selection includes unloaded chunks");
                else {
                    State state = blockEntities == BlockEntities.WITH_DATA ? snapshot(world, pos) : read(world, pos);
                    if (!state.recoverable) job.finish("Cannot save the block entity at " + pos);
                    else visit.accept(pos, state);
                }
            });
        }
    }

    /** A source block as Paste, Move, or Stack places it, or null when its block entity is skipped. */
    private static State carried(State state, BlockEntities mode) {
        if (!hasTile(state)) return state;
        return switch (mode) {
            case WITH_DATA -> state;
            case BLOCK_ONLY -> state.withoutData();
            case SKIP -> null;
        };
    }

    /** Resolves a placed material, finishing the job when it is air or has block entity data. */
    private static State placementMaterial(EditJob job, Material material) {
        State state = WorldBlocks.resolve(material.block());
        if (validPlacementMaterial(state)) return state;
        job.finish("Choose a material without block entity data");
        return null;
    }

    private static boolean checkSelection(EditJob job, WorldServer world, List<Cuboid> selection) {
        if (selection.isEmpty()) {
            job.finish("Select a box first");
            return false;
        }
        for (Cuboid box : selection) {
            if (!inBounds(world, box.min) || !inBounds(world, box.max)) {
                job.finish("Selection outside the world");
                return false;
            }
        }
        return true;
    }

    private void paste(EditJob job, WorldServer world, BuildRequest.Paste request) {
        BlockClipboard clipboard = request.clipboard();
        BlockTransform transform = request.transform();
        // The same turn about the middle of the span as Move, so a turned paste lands where its preview showed.
        Cuboid span = clipboard.span(request.anchor());
        Cuboid landed = transform.apply(span, span);
        if (!inBounds(world, landed.min) || !inBounds(world, landed.max)) {
            job.finish("Placement outside the world");
            return;
        }

        Placement placement = new Placement(job, world, "Paste", "Paste", "Pasted");
        placement.reviewedClears = request.reviewedClears();
        placement.keepBlockEntities = request.blockEntities() == BlockEntities.SKIP;
        if (request.entities() == Entities.INCLUDE) {
            for (BlockClipboard.Entity entity : clipboard.entities) {
                placement.entities.add(
                    () -> EntityEdits.place(
                        world,
                        WorldBlocks.unpack(entity.data(), job.remote),
                        span.min,
                        transform,
                        span,
                        new BlockPos(0, 0, 0),
                        placement.applied));
            }
        }
        Set<BlockPos> blocks = request.pasteAir() ? new HashSet<>() : null;
        job.each(clipboard.cells::iterator, cell -> {
            BlockPos pos = span.min.add(cell.offset);
            State resolved = WorldBlocks.resolve(cell.block);
            if (!WorldBlocks.placeable(resolved)) {
                job.finish("Clipboard includes an unsupported block at " + pos);
                return;
            }
            if (blocks != null) blocks.add(cell.offset);
            State after = carried(
                cell.data == null ? resolved
                    : new State(resolved.block, resolved.metadata, WorldBlocks.unpack(cell.data, job.remote)),
                request.blockEntities());
            if (after == null) return;
            BlockPos target = transform.apply(pos, span);
            if (request.emptyOnly()
                && (!loaded(world, target) || world.getBlock(target.x, target.y, target.z) != Blocks.air)) {
                job.finish("Stamp destination changed · Check the pinned paste");
                return;
            }
            placement.plan(target, turned(after, transform));
        });
        if (blocks != null) {
            State air = air();
            for (Cuboid box : clipboard.region) {
                job.each(box::iterator, offset -> {
                    if (!blocks.contains(offset) && !clipboard.omitted.contains(offset)) {
                        placement.plan(transform.apply(span.min.add(offset), span), air);
                    }
                });
            }
        }
        placement.apply("Destination already matches the clipboard", false);
    }

    /** Rotate saved sides with the block without modifying the source or its undo snapshot. */
    private static State turned(State state, BlockTransform transform) {
        if (transform.identity()) return state;
        return new State(
            state.block,
            BlockOrientation.transform(state.block, state.metadata, transform),
            state.tile == null ? null
                : GregTechOrientation.turn(Block.blockRegistry.getNameForObject(state.block), state.tile, transform));
    }

    private void paint(EditJob job, WorldServer world, BuildRequest.PaintStroke request) {
        if (request.blocks()
            .size() > BuildRequest.PaintStroke.MAX_BLOCKS) {
            job.finish("Paint stroke is too large");
            return;
        }
        Function<BlockPos, State> output = resolveOutput(job, world, request.pattern());
        if (output == null) return;
        Placement placement = new Placement(
            job,
            world,
            "Paint · " + request.pattern()
                .label(),
            "Paint",
            "Painted");
        PaintSurface surface = new PaintSurface(world);
        job.each(request.blocks()::iterator, pos -> {
            if (!inBounds(world, pos)) return;
            boolean paintable = request.includeBuried() ? surface.at(pos.x, pos.y, pos.z)
                .paintable() : Brush.exposedFaces(pos.x, pos.y, pos.z, surface) != 0;
            if (paintable) placement.planFiltered(pos, null, output.apply(pos));
        });
        placement.apply("No blocks need painting", false);
    }

    private void sculpt(EditJob job, WorldServer world, BuildRequest.Sculpt request) {
        List<BlockPos> dabs = request.dabs();
        int size = request.size();
        int strength = request.strength();
        if (dabs.isEmpty() || dabs.size() > BuildRequest.Sculpt.MAX_DABS
            || size < 1
            || size > Brush.MAX_SIZE
            || strength < 1
            || strength > BuildRequest.Sculpt.MAX_STRENGTH
            || !dabs.stream()
                .allMatch(dab -> BuildRequest.Sculpt.reaches(dabs.get(0), dab))) {
            job.finish("Brush stroke is outside the supported range");
            return;
        }
        Terrain.Mode mode = request.mode();
        Selection mask = new Selection();
        mask.commit(request.mask(), false);
        Placement placement = new Placement(job, world, mode.label, mode.label, "Changed");
        if (mode == Terrain.Mode.SMOOTH) {
            smooth(job, world, request, placement, mask);
            placement.apply("Terrain is already smooth", false);
            return;
        }
        Terrain.Area area = Terrain.area(dabs, size, request.footprint());
        Supplier<Iterator<Integer>> columns = () -> IntStream.range(0, area.columns())
            .iterator();
        if (mode == Terrain.Mode.GRAVITY) {
            placement.preflightedMask = true;
            job.each(columns, column -> { if (area.edits(column)) fall(placement, area, column, mask); });
        } else if (mode == Terrain.Mode.NATURALIZE) {
            job.each(columns, column -> {
                if (area.edits(column))
                    naturalize(placement, area.x(column), area.z(column), area.low(column), area.high(column), mask);
            });
        } else {
            int[] heights = new int[area.columns()];
            int[][] reshaped = new int[1][];
            job.each(columns, column -> heights[column] = surface(job, world, area, column, request.naturalOnly()));
            job.then(
                () -> reshaped[0] = Terrain
                    .reshape(area, heights, mode, strength, dabs.get(0).y, request.falloff(), request.taper()));
            job.each(
                columns,
                column -> reshapeColumn(
                    placement,
                    area,
                    column,
                    heights[column],
                    reshaped[0][column],
                    request.naturalOnly(),
                    mask));
        }
        placement.apply("Terrain already matches the brush", false);
    }

    /**
     * Smooths the blocks inside the stroke's brush volume in 3D, so cliffs, overhangs and rivers inside the brush
     * take part instead of only the column tops. Plants, air and liquids count as empty and can be filled, and
     * carved cells next to liquid fill with it. Block entities, and non-natural blocks with the natural filter, stay.
     */
    private static void smooth(EditJob job, WorldServer world, BuildRequest.Sculpt request, Placement placement,
        Selection mask) {
        Set<BlockPos> inside = new HashSet<>();
        Symmetry symmetry = request.symmetry();
        PlanSteps volume = new PlanSteps();
        volume.sequence(
            request.dabs(),
            (dab, steps) -> Terrain.visitVolume(steps, request.size(), request.footprint(), dab, pos -> {
                inside.add(pos);
                if (symmetry.active()) {
                    for (int planes = 1; planes <= (Symmetry.X | Symmetry.Y | Symmetry.Z); planes++) {
                        if (!symmetry.variant(planes)) continue;
                        BlockPos reflected = symmetry.reflect(pos, planes);
                        if (inBounds(world, reflected)) inside.add(reflected);
                    }
                }
                if (inside.size() > MAX_SMOOTH_CELLS) job.finish("Brush stroke is too large to smooth at once");
            }));
        job.plan(volume);
        smoothCells(job, world, inside, request.naturalOnly(), request.strength(), request.intent(), placement, mask);
    }

    /** Smooths every block of a selection with the brush's filter. The shared mask limits the writes. */
    private void smoothSelection(EditJob job, WorldServer world, BuildRequest.SmoothSelection request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        if (request.passes() < 1 || request.passes() > BuildRequest.Sculpt.MAX_STRENGTH) {
            job.finish("Smoothing passes are outside the supported range");
            return;
        }
        if (selection.stream()
            .mapToLong(Cuboid::volume)
            .sum() > MAX_SMOOTH_CELLS) {
            job.finish("Selection is too large to smooth at once");
            return;
        }
        Placement placement = new Placement(job, world, "Smooth", "Smooth", "Changed");
        Set<BlockPos> inside = new HashSet<>();
        for (Cuboid box : selection) job.each(() -> chunkOrder(box), inside::add);
        smoothCells(
            job,
            world,
            inside,
            request.naturalOnly(),
            request.passes(),
            request.intent(),
            placement,
            new Selection());
        placement.apply("Terrain is already smooth", false);
    }

    private static void smoothCells(EditJob job, WorldServer world, Set<BlockPos> inside, boolean naturalOnly,
        int passes, Terrain.Intent intent, Placement placement, Selection mask) {
        PlanSteps steps = new PlanSteps();
        Map<BlockPos, State> before = new HashMap<>();
        steps.each(inside, pos -> {
            if (!loaded(world, pos)) {
                job.finish("Brush reaches an unloaded chunk at " + pos);
                return;
            }
            if (!inBounds(world, pos)) return;
            State state = read(world, pos);
            if (hasTile(state) || state.block.isOpaqueCube() && terrain(world, pos, naturalOnly) == null) return;
            before.put(pos, state);
        });
        Terrain.<State>smooth(
            steps,
            before.keySet(),
            pos -> terrain(world, pos, naturalOnly),
            passes,
            intent,
            (pos, after) -> {
                if (!loaded(world, pos) || !read(world, pos).same(before.get(pos))) {
                    job.finish("Terrain changed or unloaded at " + pos + " · retry smoothing");
                    return;
                }
                planTerrain(placement, mask, pos, after != null ? after : carved(world, pos));
            });
        job.plan(steps);
    }

    /** The cell's block when it is solid terrain the brushes can copy, or null. */
    private static State terrain(WorldServer world, BlockPos pos, boolean naturalOnly) {
        if (!inBounds(world, pos) || !world.blockExists(pos.x, pos.y, pos.z)) return null;
        State state = read(world, pos);
        return state.block.isOpaqueCube() && validPlacementMaterial(state) && (!naturalOnly || natural(state)) ? state
            : null;
    }

    /** Air, or a liquid source when liquid lies above or beside the carved cell, so river beds stay wet. */
    private static State carved(WorldServer world, BlockPos pos) {
        int[][] sides = { { 0, 1, 0 }, { 1, 0, 0 }, { -1, 0, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        for (int[] side : sides) {
            BlockPos next = new BlockPos(pos.x + side[0], pos.y + side[1], pos.z + side[2]);
            if (!inBounds(world, next)) continue;
            State state = read(world, next);
            if (liquid(state)) return new State(still(state).block, 0);
        }
        return air();
    }

    /** Finds the column's top terrain block inside its window, or NONE when the surface lies elsewhere. */
    private static int surface(EditJob job, WorldServer world, Terrain.Area area, int column, boolean naturalOnly) {
        int x = area.x(column);
        int z = area.z(column);
        int high = area.high(column);
        int bottom = Math.max(0, area.low(column));
        // Start one block above the window: terrain there means the surface lies higher up.
        int top = Math.min(world.getHeight() - 1, high + 1);
        if (top < bottom) return Terrain.NONE;
        if (!world.blockExists(x, top, z)) {
            job.finish("Brush reaches an unloaded chunk at " + new BlockPos(x, top, z));
            return Terrain.NONE;
        }
        for (int y = top; y >= bottom; y--) {
            State state = read(world, new BlockPos(x, y, z));
            if (state.block.getMaterial()
                .isLiquid()) return Terrain.NONE;
            // Plants and air never form the surface. The natural filter also looks through trees and buildings.
            if (!state.block.isOpaqueCube() || naturalOnly && !natural(state)) continue;
            return y <= high && validPlacementMaterial(state) ? y : Terrain.NONE;
        }
        return Terrain.NONE;
    }

    /** Grows a column with copies of its surface block, or clears it to air and keeps the surface block on top. */
    private static void reshapeColumn(Placement placement, Terrain.Area area, int column, int height, int next,
        boolean naturalOnly, Selection mask) {
        if (height == Terrain.NONE || next == height || next < 0 || next >= placement.world.getHeight()) return;
        int x = area.x(column);
        int z = area.z(column);
        WorldServer world = placement.world;
        State top = read(world, new BlockPos(x, height, z));
        if (!validPlacementMaterial(top) || top.block == Blocks.bedrock) return;
        // Surface detection can see through a chest or a tree. Stop the entire column before crossing it.
        for (int y = Math.min(height, next); y <= Math.max(height, next); y++) {
            if (y == height) continue;
            State cell = read(world, new BlockPos(x, y, z));
            if (cell.block == Blocks.air) continue;
            if (hasTile(cell) || cell.block == Blocks.bedrock
                || cell.block.getMaterial()
                    .isLiquid()
                || naturalOnly && cell.block.isOpaqueCube() && !natural(cell)) return;
        }
        for (int y = height + 1; y <= next; y++) planTerrain(placement, mask, new BlockPos(x, y, z), top);
        State air = air();
        for (int y = next + 1; y <= height; y++) planTerrain(placement, mask, new BlockPos(x, y, z), air);
        BlockPos surface = new BlockPos(x, next, z);
        if (next < height && read(world, surface).block.isOpaqueCube()) planTerrain(placement, mask, surface, top);
    }

    /** Lets the blocks in a column's window fall. Blocks outside the mask and protected blocks stay in place. */
    private static void fall(Placement placement, Terrain.Area area, int column, Selection mask) {
        WorldServer world = placement.world;
        int x = area.x(column);
        int z = area.z(column);
        int bottom = Math.max(0, area.low(column));
        int top = Math.min(world.getHeight() - 1, area.high(column));
        if (top < bottom) return;
        if (!loaded(world, new BlockPos(x, bottom, z))) {
            placement.job.finish("Brush reaches an unloaded chunk at " + new BlockPos(x, bottom, z));
            return;
        }
        State[] cells = new State[top - bottom + 1];
        boolean[] filled = new boolean[cells.length];
        boolean[] fixed = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) {
            BlockPos pos = new BlockPos(x, bottom + i, z);
            cells[i] = read(world, pos);
            filled[i] = !cells[i].block.isAir(world, pos.x, pos.y, pos.z);
            // Block entities stay put: falling would leave their data behind.
            fixed[i] = !mask.allows(pos.x, pos.y, pos.z) || filled[i] && hasTile(cells[i])
                || !placement.allowed(pos, cells[i]);
        }
        int[] sources = Terrain.fall(filled, fixed);
        State air = air();
        for (int i = 0; i < cells.length; i++) {
            State after = sources[i] < 0 ? air : cells[sources[i]];
            placement.planChange(new BlockPos(x, bottom + i, z), cells[i], after);
        }
    }

    /**
     * Rewrites a column's natural stone, dirt, and grass between two heights as grass on top, three dirt, then stone.
     * Anything else, such as air, ores, or buildings, ends a run of ground and is left alone.
     */
    private static void naturalize(Placement placement, int x, int z, int low, int high, Selection mask) {
        WorldServer world = placement.world;
        int bottom = Math.max(0, low);
        int top = Math.min(world.getHeight() - 1, high);
        if (top < bottom) return;
        if (!loaded(world, new BlockPos(x, bottom, z)) || !loaded(world, new BlockPos(x, top, z))) {
            placement.job.finish("Edit includes an unloaded chunk at " + new BlockPos(x, bottom, z));
            return;
        }
        State[] cells = new State[top - bottom + 1];
        boolean[] ground = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = read(world, new BlockPos(x, bottom + i, z));
            Block block = cells[i].block;
            ground[i] = natural(cells[i]) && (block == Blocks.grass || block == Blocks.dirt || block == Blocks.stone);
        }
        int[] levels = Terrain.naturalLevels(ground);
        for (int i = 0; i < cells.length; i++) {
            if (levels[i] < 0) continue;
            State after = new State(levels[i] == 0 ? Blocks.grass : levels[i] <= 3 ? Blocks.dirt : Blocks.stone, 0);
            if (!after.same(cells[i])) planTerrain(placement, mask, new BlockPos(x, bottom + i, z), after);
        }
    }

    private static void planTerrain(Placement placement, Selection mask, BlockPos pos, State state) {
        if (inBounds(placement.world, pos) && mask.allows(pos.x, pos.y, pos.z)) {
            placement.planFiltered(pos, null, state);
        }
    }

    private void formula(EditJob job, WorldServer world, BuildRequest.Formula request) {
        List<Cuboid> selection = request.selection();
        List<BlockPos> dabs = request.dabs();
        boolean brush = !dabs.isEmpty();
        if (brush) {
            if (dabs.size() > BuildRequest.Sculpt.MAX_DABS || request.size() < 1
                || request.size() > Brush.MAX_SIZE
                || !dabs.stream()
                    .allMatch(dab -> BuildRequest.Sculpt.reaches(dabs.get(0), dab))) {
                job.finish("Brush stroke is outside the supported range");
                return;
            }
        } else {
            if (!checkSelection(job, world, selection)) return;
            if (selection.stream()
                .mapToLong(Cuboid::volume)
                .sum() > BuildRequest.Formula.MAX_VOLUME) {
                job.finish("Selection is too large for an expression");
                return;
            }
        }
        Distort distort = request.mode() == BuildRequest.Formula.Mode.DISTORT ? request.distort() : null;
        Expression expression = null;
        if (request.mode() == BuildRequest.Formula.Mode.DISTORT) {
            if (distort == null || !distort.valid()) {
                job.finish("Distort settings are outside the supported range");
                return;
            }
        } else {
            try {
                expression = Expression.compile(request.expression());
            } catch (Expression.SyntaxError error) {
                job.finish(error.getMessage());
                return;
            }
        }
        Expression compiled = expression;
        boolean deform = request.mode() != BuildRequest.Formula.Mode.GENERATE;
        Function<BlockPos, State> output = deform ? null : resolveOutput(job, world, request.pattern());
        if (!deform && output == null) return;
        String label = deform ? request.mode().label
            : "Generate · " + request.pattern()
                .label();
        Placement placement = new Placement(job, world, label, request.mode().label, "Changed");
        State air = air();
        BiConsumer<Expression.Frame, BlockPos> visit = (frame, pos) -> {
            if (!deform) {
                if (!compiled.generates(frame, pos, request.hollow())) return;
                State after = output.apply(pos);
                if (compiled.assignsBlock()) {
                    after = legacyBlock(
                        job,
                        compiled.block(frame, pos, Block.getIdFromBlock(after.block), after.metadata),
                        pos);
                    if (after == null) return;
                }
                placement.planFiltered(pos, null, after);
                return;
            }
            // Planning only reads, and writes start after every cell is planned, so sources are the original blocks.
            BlockPos source = distort != null ? distort.source(pos) : compiled.deform(frame, pos);
            if (source == null || source.equals(pos)) return;
            if (!inBounds(world, source)) {
                placement.planFiltered(pos, null, air);
            } else if (!loaded(world, source)) {
                job.finish(request.mode().label + " samples an unloaded chunk at " + source);
            } else {
                State sampled = read(world, source);
                // Copying a block entity without its data would leave an empty machine or chest.
                if (!hasTile(sampled)) placement.planFiltered(pos, null, sampled);
                else placement.protectedBlocks++;
            }
        };
        if (brush) {
            // Each cell reads coordinates relative to its nearest dab, normalized to the brush radius by default.
            Map<BlockPos, BlockPos> nearest = new HashMap<>();
            Map<BlockPos, Expression.Frame> frames = new HashMap<>();
            Selection limit = new Selection();
            limit.commit(selection, false);
            job.each(dabs::iterator, dab -> Terrain.addNearest(nearest, request.size(), request.footprint(), dab));
            job.then(
                () -> {
                    if (nearest.size() > BuildRequest.Formula.MAX_VOLUME) job.finish("Brush stroke is too large");
                });
            job.each(
                () -> nearest.entrySet()
                    .iterator(),
                cell -> {
                    BlockPos pos = cell.getKey();
                    if (!inBounds(world, pos) || !limit.allows(pos.x, pos.y, pos.z)) return;
                    visit.accept(
                        frames.computeIfAbsent(
                            cell.getValue(),
                            dab -> new Expression.Frame(request.coordinates(), Brush.bounds(dab, request.size()))),
                        pos);
                });
        } else {
            Expression.Frame frame = new Expression.Frame(request.coordinates(), Cuboid.span(selection));
            for (Cuboid box : selection) job.each(() -> chunkOrder(box), pos -> visit.accept(frame, pos));
        }
        placement.apply("Expression leaves the blocks unchanged", true);
    }

    /** The legacy block an expression assigned to type and data, or null after reporting why it cannot be placed. */
    private static State legacyBlock(EditJob job, int[] block, BlockPos pos) {
        int id = block[0];
        int metadata = block[1];
        if (id == 0) return air();
        if (!Block.blockRegistry.containsId(id)) {
            job.finish("Unknown block ID " + id + " at " + pos);
            return null;
        }
        if (metadata < 0 || metadata > 15) {
            job.finish("Metadata must be 0–15, not " + metadata + " at " + pos);
            return null;
        }
        State state = new State(Block.getBlockById(id), metadata);
        if (!validPlacementMaterial(state)) {
            job.finish("Block ID " + id + " needs block entity data and cannot be generated");
            return null;
        }
        return state;
    }

    private static void relight(EditJob job, WorldServer world, BuildRequest.Relight request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        int level = request.level();
        if (level != BuildRequest.Relight.RECALCULATE && (level < 0 || level > BuildRequest.Relight.MAX_LEVEL)) {
            job.finish("Light level must be 0–" + BuildRequest.Relight.MAX_LEVEL);
            return;
        }
        boolean recalculate = level == BuildRequest.Relight.RECALCULATE;
        boolean block = request.channel() != BuildRequest.Relight.Channel.SKY;
        boolean sky = request.channel() != BuildRequest.Relight.Channel.BLOCK && !world.provider.hasNoSky;
        if (!block && !sky) {
            job.finish("Sky light is unavailable in this dimension");
            return;
        }
        int[] processed = { 0 };
        int[] skipped = { 0 };
        job.beginApplying(
            selection.stream()
                .mapToLong(Cuboid::volume)
                .sum());
        job.onStop(
            () -> job.finish(
                "Relight stopped · " + blockCount(processed[0]) + " checked",
                processed[0] == 0 ? Outcome.STOPPED : Outcome.PARTIAL));
        for (Cuboid box : selection) {
            job.eachWrite(() -> chunkOrder(box), pos -> {
                int x = pos.x, y = pos.y, z = pos.z;
                if (!world.doChunksNearChunkExist(x, y, z, 17)) {
                    skipped[0]++;
                    return;
                }
                boolean changed = block && light(world, pos, EnumSkyBlock.Block, level);
                if (sky) changed |= light(world, pos, EnumSkyBlock.Sky, level);
                if (changed) refreshLight(job, world, pos);
                processed[0]++;
            });
        }
        job.then(
            () -> job.finish(
                (recalculate ? "Recalculated light at " : "Set light to " + level + " at ") + blockCount(processed[0])
                    + (skipped[0] == 0 ? "" : " · " + blockCount(skipped[0]) + " near unloaded chunks"),
                skipped[0] == 0 ? Outcome.COMPLETED : processed[0] == 0 ? Outcome.BLOCKED : Outcome.PARTIAL));
    }

    private static boolean light(WorldServer world, BlockPos pos, EnumSkyBlock channel, int level) {
        int before = world.getSavedLightValue(channel, pos.x, pos.y, pos.z);
        if (level == BuildRequest.Relight.RECALCULATE) world.updateLightByType(channel, pos.x, pos.y, pos.z);
        else world.setLightValue(channel, pos.x, pos.y, pos.z, level);
        return before != world.getSavedLightValue(channel, pos.x, pos.y, pos.z);
    }

    /** The vanilla solver propagates light up to 17 blocks away, including across chunk boundaries. */
    private static void refreshLight(EditJob job, WorldServer world, BlockPos pos) {
        int minY = Math.max(0, pos.y - 17) & ~15;
        int maxY = Math.min(world.getHeight() - 1, pos.y + 17);
        for (int x = (pos.x - 17) & ~15; x <= pos.x + 17; x += 16) {
            for (int z = (pos.z - 17) & ~15; z <= pos.z + 17; z += 16) {
                for (int y = minY; y <= maxY; y += 16) {
                    job.written(new BlockPos(x, y, z), false);
                }
            }
        }
    }

    private void setBiome(EditJob job, WorldServer world, BuildRequest.SetBiome request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        BiomeGenBase[] biomes = BiomeGenBase.getBiomeGenArray();
        int biome = request.biome();
        if (biome < 0 || biome >= biomes.length || biomes[biome] == null) {
            job.finish("Choose a registered biome");
            return;
        }
        boolean formula = !request.expression()
            .isEmpty();
        Expression expression;
        try {
            expression = formula ? Expression.compile(request.expression()) : null;
        } catch (Expression.SyntaxError error) {
            job.finish(error.getMessage());
            return;
        }
        Expression.Frame frame = new Expression.Frame(request.coordinates(), Cuboid.span(selection));
        Deque<BiomeChange> planned = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Cuboid box : selection) {
            Cuboid footprint = new Cuboid(new BlockPos(box.min.x, 0, box.min.z), new BlockPos(box.max.x, 0, box.max.z));
            job.each(() -> chunkOrder(footprint), column -> {
                // Boxes stacked on the same columns share them, so only check overlaps in multi-box selections.
                if (selection.size() > 1 && !seen.add(column)) return;
                if (formula && !expression.coversColumn(frame, column.x, column.z)) return;
                if (!loaded(world, column)) {
                    job.finish("Selection includes unloaded chunks");
                    return;
                }
                int before = WorldBlocks.biome(world, column.x, column.z);
                if (before != biome) planned.add(new BiomeChange(column.x, column.z, before, biome));
            });
        }
        Changes applied = new Changes();
        String label = (formula ? "Biome formula · " : "Biome · ") + biomes[biome].biomeName;
        job.then(() -> {
            if (planned.isEmpty()) {
                job.finish(
                    formula ? "No column the expression covers needs this biome" : "Selection already has this biome",
                    Outcome.UNCHANGED);
            } else {
                job.beginApplying(planned.size());
                history.track(label, applied);
                job.onStop(() -> finishBiomes(job, label, applied, "Biome stopped early · ", Outcome.PARTIAL));
            }
        });
        job.drain(planned, change -> {
            if (!loaded(world, new BlockPos(change.x, 0, change.z))) {
                job.requestStop("column " + change.x + " " + change.z + " was unloaded");
                return;
            }
            WorldBlocks.setBiome(world, change.x, change.z, change.after);
            job.biomeWritten(change.x, change.z);
            applied.addBiome(change);
        });
        job.then(() -> finishBiomes(job, label, applied, "Set biome · ", Outcome.COMPLETED));
    }

    private void finishBiomes(EditJob job, String label, Changes applied, String message, Outcome outcome) {
        history.record(label, applied);
        int count = applied.biomes.size();
        job.finish(
            message + count + (count == 1 ? " column" : " columns") + " changed" + history.undoNotice(applied),
            null,
            count > 0,
            count == 0 ? Outcome.STOPPED : outcome);
    }

    /**
     * Generates each chunk afresh with the dimension's generator, without decoration, and copies its blocks into the
     * selection. The generated chunk is never registered with the world, so saved chunks are untouched.
     */
    private void regenerate(EditJob job, WorldServer world, BuildRequest.Regenerate request) {
        List<Cuboid> selection = request.selection();
        if (!checkSelection(job, world, selection)) return;
        IChunkProvider generator = world.theChunkProviderServer.currentChunkProvider;
        Placement placement = new Placement(job, world, "Regenerate", "Regenerate", "Regenerated");
        Chunk[] generated = new Chunk[1];
        for (Cuboid box : selection) {
            job.each(() -> chunkOrder(box), pos -> {
                if (!loaded(world, pos)) {
                    job.finish("Selection includes unloaded chunks");
                    return;
                }
                Chunk chunk = generated[0];
                if (chunk == null || chunk.xPosition != pos.x >> 4 || chunk.zPosition != pos.z >> 4) {
                    chunk = generated[0] = generator.provideChunk(pos.x >> 4, pos.z >> 4);
                }
                State after = new State(
                    chunk.getBlock(pos.x & 15, pos.y, pos.z & 15),
                    chunk.getBlockMetadata(pos.x & 15, pos.y, pos.z & 15));
                State before = read(world, pos);
                if (before.same(after)) return;
                // Replaced block entities are saved for undo. Generated ones would come without their data.
                if (!hasTile(after)) {
                    placement.planned.add(new Change(pos, before, after));
                } else {
                    placement.protectedBlocks++;
                }
            });
        }
        placement.apply("Selection already matches the generator", true);
    }

    private void detachSection(EditJob job, WorldServer world, BuildRequest.DetachSection section) {
        BuildHistory.ShapeLayer original = history.designs.get(section.revisionOf());
        if (job.mask != null || job.settle || original == null || history.hasVersion(section.shapeId())) {
            job.finish("This section cannot be detached");
            return;
        }
        Map<BlockPos, Change> cells = original.cells();
        List<BlockPos> requested = section.detached();
        if (cells.size() > BuildRequest.PlaceShape.MAX_REVISION_CELLS || requested.size() >= cells.size()) {
            job.finish("Select only part of the build");
            return;
        }
        Set<BlockPos> detached = new HashSet<>();
        job.each(
            requested::iterator,
            pos -> { if (!cells.containsKey(pos) || !detached.add(pos)) job.finish("Invalid section cell"); });
        Map<BlockPos, Change> retained = new LinkedHashMap<>();
        long[] cost = { 0 };
        job.each(cells.values()::iterator, cell -> {
            if (unchanged(job, world, cell) && !detached.contains(cell.pos)) {
                retained.put(cell.pos, cell);
                cost[0] += Changes.cost(cell);
            }
        });
        job.then(() -> {
            if (original.cost() + cost[0] > BuildJournal.MAX_COST) {
                job.finish("Section revision exceeds the saved history limit");
            } else if (history.designs.get(original.id()) != original || history.hasVersion(section.shapeId())) {
                job.finish("Build has changed");
            } else {
                history.updateDesign(
                    "Detach section",
                    original,
                    new BuildHistory.ShapeLayer(section.shapeId(), retained, section.recipe(), cost[0]));
                job.finish("Bay detached · " + blockCount(detached.size()) + " kept in place", Outcome.COMPLETED);
            }
        });
    }

    private static boolean unchanged(EditJob job, WorldServer world, Change old) {
        if (!loaded(world, old.pos)) job.blockedAt("Unloaded chunk at " + old.pos, old.pos);
        else if (!snapshot(world, old.pos).sameSaved(old.after)) job.blockedAt("Block changed at " + old.pos, old.pos);
        else return true;
        return false;
    }

    private void placeShape(EditJob job, WorldServer world, BuildRequest.PlaceShape shape) {
        List<BlockPos> blocks = shape.blocks();
        if (blocks.isEmpty() || blocks.size() > Shape.MAX_BLOCKS) {
            job.finish(blocks.isEmpty() ? "No shape blocks inside the world and selection" : "Shape is too large");
            return;
        }

        Material material = shape.material();
        State after = placementMaterial(job, material);
        if (after == null) return;
        Map<BlockVariant, State> variants = new HashMap<>();
        for (BlockVariant variant : shape.variants()
            .values()) {
            if (variants.containsKey(variant)) continue;
            State state = placementMaterial(job, new Material(variant, variant.registry()));
            if (state == null) return;
            variants.put(variant, state);
        }

        Placement placement = new Placement(
            job,
            world,
            "Shape · " + material.name(),
            "Shape placement",
            shape.revise() ? "Updated" : "Placed");
        boolean editable = shape.shapeId() != 0 && !job.settle
            && job.mask == null
            && blocks.size() <= BuildRequest.PlaceShape.MAX_REVISION_CELLS;
        BuildHistory.ShapeLayer previousLayer = shape.revise() ? history.find(shape.revisionOf()) : null;
        if (editable && history.find(shape.shapeId()) != null) {
            job.finish("Build version already exists");
            return;
        }
        if (shape.revise() && (previousLayer == null || previousLayer.id() != shape.revisionOf()
            || shape.revisionOf() == shape.shapeId()
            || !editable)) {
            job.finish("This shape can no longer be revised");
            return;
        }
        Map<BlockPos, Change> original = previousLayer == null ? null : previousLayer.cells();
        if (editable) {
            placement.shapeId = shape.shapeId();
            placement.recipe = shape.recipe();
            placement.previousLayer = previousLayer;
            placement.footprint = new HashMap<>();
        }
        int[] matching = { 0 };
        job.each(blocks::iterator, pos -> {
            BlockVariant variant = shape.variants()
                .get(pos);
            State target = variant == null ? after : variants.get(variant);
            if (!inBounds(world, pos)) job.finish("Placement outside the world");
            else if (!editable) placement.plan(pos, target);
            else if (!loaded(world, pos)) job.finish("Placement includes unloaded chunks");
            else {
                // Capture matching cells too. A later revision must not silently overwrite an external
                // edit there, or remove pre-existing terrain that happened to match the first shape.
                Change previous = original == null ? null : original.get(pos);
                State before = previous == null ? read(world, pos) : previous.after;
                State terrain = previous == null ? before : previous.before;
                Change cell = new Change(pos, terrain, still(target));
                if (previous != null && previous.after.sameSaved(cell.after)) matching[0]++;
                placement.footprintCost += Changes.cost(cell);
                if (placement.footprint.put(pos, cell) != null) {
                    job.finish("Duplicate shape cell");
                } else if (!before.same(cell.after)) placement.planned.add(new Change(pos, before, cell.after));
            }
        });
        if (original != null) {
            job.each(
                () -> original.values()
                    .iterator(),
                old -> {
                    if (unchanged(job, world, old) && !placement.footprint.containsKey(old.pos)
                        && !old.before.sameSaved(old.after)) {
                        placement.planned.add(new Change(old.pos, old.after, old.before));
                    }
                });
            // Only a new recipe for exactly the same owned cells can bypass world writes.
            // Reuse the server snapshots, including the original terrain for future revisions.
            if (!shape.recipe()
                .isEmpty()
                && !previousLayer.recipe()
                    .isEmpty()
                && !shape.recipe()
                    .equals(previousLayer.recipe())
                && blocks.size() == original.size()) {
                job.then(() -> {
                    if (matching[0] != original.size() || !placement.planned.isEmpty()) return;
                    if (history.designs.get(previousLayer.id()) != previousLayer
                        || history.hasVersion(shape.shapeId())) {
                        job.finish("Build has changed");
                    } else if (2 * previousLayer.cost() > BuildJournal.MAX_COST) {
                        job.finish("Build revision exceeds the saved history limit");
                    } else {
                        history.updateDesign(
                            "Update recipe",
                            previousLayer,
                            new BuildHistory.ShapeLayer(
                                shape.shapeId(),
                                original,
                                shape.recipe(),
                                previousLayer.cost()));
                        job.finish("Build recipe updated", Outcome.COMPLETED);
                    }
                });
            }
        }
        placement.apply("Destination already matches the shape", false);
    }

    /** Keep adjacent writes in the same chunk to limit interleaved chunk and render updates. */
    private static Iterator<BlockPos> chunkOrder(Cuboid box) {
        return box.chunkOrder();
    }

    private static boolean loaded(WorldServer world, BlockPos pos) {
        return world.blockExists(pos.x, pos.y, pos.z);
    }

    private static final Comparator<Change> BY_CHUNK = Comparator
        .comparing(change -> change.pos, BuildHistory.BY_LAYER);

    private final class Placement {

        final Deque<Change> planned = new ArrayDeque<>();
        final Changes applied = new Changes();
        final EditJob job;
        final WorldServer world;
        final String label;
        final String action;
        final String completed;
        BlockPos firstMissed;
        int missed;
        int adjusted;
        int protectedBlocks;
        int masked;
        /** Leaves destination block entities in place, for the Skip block entity option. */
        boolean keepBlockEntities;
        long shapeId;
        String recipe;
        BuildHistory.ShapeLayer previousLayer;
        Map<BlockPos, Change> footprint;
        long footprintCost;
        /** Only removals that survive device and mask filtering need to match the pinned preview. */
        Map<BlockPos, BlockVariant> reviewedClears;
        /** Moving a source and overwriting its destination are one operation. */
        boolean requiresCompletePlan;
        /** Masked sites were already excluded when planning. Losing another cell would split a move or copy. */
        boolean preflightedMask;
        boolean recoloring;
        /** Entity placements and moves run after the blocks land, into the same history entry. */
        final List<BooleanSupplier> entities = new ArrayList<>();
        int entitiesPlaced;
        int entitiesSkipped;
        private State lastRead;
        private boolean directRegion;
        private EditJob.Layers<Change> layers;

        Placement(EditJob job, WorldServer world, String label, String action, String completed) {
            this.job = job;
            this.world = world;
            this.label = label;
            this.action = action;
            this.completed = completed;
        }

        // A single unmasked box emits final writes in order. Merge multiple boxes by layer as we read them.
        // Masks still need a separate freeze stage after planning, before any changes reach the world.
        void region(List<Cuboid> selection) {
            if (job.mask != null) return;
            directRegion = true;
            if (selection.size() > 1) layers = new EditJob.Layers<>(BY_CHUNK);
        }

        Iterator<BlockPos> cells(Cuboid box) {
            return directRegion ? box.placementOrder() : box.chunkOrder();
        }

        State readRegion(BlockPos pos) {
            return lastRead = read(world, pos, lastRead);
        }

        void planChange(BlockPos pos, State before, State after) {
            if (before.same(after)) return;
            if (directRegion) after = still(after);
            if (!before.same(after)) enqueue(new Change(pos, before, after));
        }

        private void enqueue(Change change) {
            if (layers == null) planned.add(change);
            else layers.add(change);
        }

        void plan(BlockPos pos, State after) {
            if (!loaded(world, pos)) {
                job.finish("Placement includes unloaded chunks");
                return;
            }
            State before = read(world, pos);
            if (keepBlockEntities && hasTile(before)) {
                // A device explicitly excluded by the destination mask was never part of the preview.
                if (job.mask != null && job.mask.skipDevices()) masked++;
                else protectedBlocks++;
            } else if (!before.same(after) || hasTile(after)) {
                planned.add(new Change(pos, before, after));
            }
        }

        boolean planFiltered(BlockPos pos, Predicate<State> filter, State replacement) {
            if (!loaded(world, pos)) {
                job.finish("Edit includes an unloaded chunk at " + pos);
                return false;
            }
            State before = readRegion(pos);
            if (filter != null && !filter.test(before) || before.same(replacement)) return false;
            enqueue(new Change(pos, before, replacement));
            return true;
        }

        void apply(String unchanged, boolean fill) {
            // Finish one chunk at a time, top-down so upper blocks shade the column once.
            IntConsumer begin = count -> {
                if (directRegion && layers == null && !job.settle) applied.beginBox(count);
                layers = null; // Settling, if enabled, collects a new plan in the regular queue.
                if (requiresCompletePlan && (protectedBlocks != 0 || masked != 0)) {
                    job.finish(
                        action + " blocked by protected blocks"
                            + preserved()
                            + " · Adjust the mask or block entity option");
                } else if (count == 0 && entities.isEmpty()) {
                    job.finish(
                        protectedBlocks == 0 && masked == 0 ? unchanged : "No editable changes" + preserved(),
                        Outcome.UNCHANGED);
                } else {
                    job.beginApplying(count);
                    history.track(label, applied);
                    job.onStop(this::stop);
                }
            };
            Consumer<Change> apply = change -> write(change, fill);
            if (!directRegion) job.drainOrdered(planned, BY_CHUNK, this::freeze, begin, apply);
            else if (layers != null) job.drain(layers, begin, apply);
            else {
                job.then(() -> begin.accept(planned.size()));
                job.drain(planned, apply);
            }
            if (job.settle) {
                // Settling reads the edited world and records its moves in this same history entry.
                Map<Long, int[]> columns = new LinkedHashMap<>();
                job.each(
                    () -> applied.iterator(true),
                    change -> addColumn(columns, change.pos.x, change.pos.z, change.pos.y, change.pos.y));
                job.each(columns.entrySet()::iterator, column -> settleColumn(this, column));
                job.drainOrdered(planned, BY_CHUNK, Function.identity(), job::beginApplying, apply);
            }
            job.eachWrite(entities::iterator, edit -> {
                if (edit.getAsBoolean()) entitiesPlaced++;
                else entitiesSkipped++;
            });
            job.then(
                () -> finish(
                    missed == 0
                        ? completed + " "
                            + blockCount(applied.size() - applied.entities.size())
                            + (entitiesPlaced == 0 ? "" : " · " + EntityEdits.count(entitiesPlaced))
                            + (entitiesSkipped == 0 ? ""
                                : " · " + EntityEdits.count(entitiesSkipped) + " could not be placed")
                            + (adjusted == 0 ? "" : " · " + adjusted + " adjusted by placement rules")
                        : action + " incomplete · "
                            + blockCount(missed)
                            + " skipped, first at "
                            + firstMissed
                            + " · "
                            + blockCount(applied.size())
                            + " changed",
                    missed == 0 && protectedBlocks == 0 ? Outcome.COMPLETED
                        : applied.size() == 0 ? Outcome.BLOCKED : Outcome.PARTIAL));
        }

        /**
         * Drops destinations the mask protects, and writes flowing vanilla liquid as still liquid, so copied
         * waterfalls and pours do not spread.
         */
        private Change freeze(Change change) {
            // A removed shape cell restores its exact saved state, including flowing liquids.
            State after = footprint != null && !footprint.containsKey(change.pos) ? change.after : still(change.after);
            if (after.same(change.before) && !hasTile(after)) return null;
            if (!allowed(change.pos, change.before)) {
                if (preflightedMask)
                    job.blockedAt(action + " destination changed at " + change.pos + " · retry", change.pos);
                else masked++;
                return null;
            }
            if (reviewedClears != null && after.block == Blocks.air) {
                BlockVariant expected = reviewedClears.get(change.pos);
                if (expected == null || expected.metadata() != change.before.metadata
                    || !expected.registry()
                        .equals(Block.blockRegistry.getNameForObject(change.before.block))) {
                    job.blockedAt("Paste destination changed · Review the pinned paste", change.pos);
                    return null;
                }
            }
            if (requiresCompletePlan && hasTile(change.before) && !snapshot(world, change.pos).recoverable) {
                protectedBlocks++;
                return null;
            }
            return after == change.after ? change : new Change(change.pos, change.before, after);
        }

        private boolean allowed(BlockPos pos, State before) {
            return WorldMask.allows(job.mask, world, pos, before.block, before.metadata);
        }

        private void write(Change change, boolean fill) {
            BlockPos pos = change.pos;
            State current = loaded(world, pos) ? read(world, pos, change.before) : null;
            if (current != null && current.same(change.before)) {
                // Saved now rather than when planned, so undo restores the block entity as the write found it.
                State before = snapshot(world, pos, current);
                if (recoloring && change.before.tile != null && !before.sameSaved(change.before)) {
                    job.requestStop("block entity changed at " + pos);
                    return;
                }
                if (!before.recoverable) {
                    protectedBlocks++;
                    if (!fill) job.requestStop("block entity at " + pos + " cannot be saved for undo");
                    return;
                }
                State actual = WorldBlocks.write(job, world, pos, before, change.after, recoloring);
                if (actual.matchesPlacement(change.after, pos)) {
                    if (!actual.sameSaved(before)) {
                        // The verified plan already holds the exact states for ordinary region blocks.
                        if (directRegion && before == change.before && actual == change.after) applied.add(change);
                        else applied.add(new Change(pos, before, actual));
                        if (footprint != null && footprint.containsKey(pos)) {
                            Change entry = footprint.get(pos);
                            State terrain = entry.before == change.before ? before : entry.before;
                            Change updated = new Change(pos, terrain, actual);
                            footprintCost += Changes.cost(updated) - Changes.cost(entry);
                            footprint.put(pos, updated);
                        }
                    }
                    return;
                }
                if (!actual.sameSaved(before)) applied.add(new Change(pos, before, actual));
                if (fill && change.before.block != actual.block && change.after.block == actual.block) {
                    adjusted++;
                    return;
                }
            }
            if (fill) {
                missed++;
                if (firstMissed == null) firstMissed = pos;
            } else {
                job.requestStop("block at " + pos + " did not place as planned");
            }
        }

        private String preserved() {
            return (protectedBlocks == 0 ? "" : " · " + blockCount(protectedBlocks) + " protected")
                + (masked == 0 ? "" : " · " + blockCount(masked) + " masked");
        }

        private void stop() {
            finish(
                action + " stopped early · " + blockCount(applied.size()) + " available to undo",
                applied.size() == 0 ? Outcome.STOPPED : Outcome.PARTIAL);
        }

        private void finish(String message, Outcome outcome) {
            history.record(label, applied);
            if (footprint != null && outcome == Outcome.COMPLETED && applied.size() > 0)
                history.placed(previousLayer, new BuildHistory.ShapeLayer(shapeId, footprint, recipe, footprintCost));
            job.finish(message + preserved() + history.undoNotice(applied), null, applied.size() > 0, outcome);
        }
    }
}
