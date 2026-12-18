package com.worive.forma.client.viewport;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Flood;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.ConnectedArea;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Expression;
import com.worive.forma.common.core.LiquidColumn;
import com.worive.forma.common.core.SelectionBoundary;
import com.worive.forma.common.core.Terrain;
import com.worive.forma.common.world.BlockOrientation;
import com.worive.forma.common.world.FillCells;
import com.worive.forma.common.world.PaintSurface;
import com.worive.forma.common.world.TerrainColumns;
import com.worive.forma.common.world.WorldMask;

/** Reads the block changes for previews that depend on the target world. Never changes the world. */
final class TargetPreview {

    private static final BlockVariant AIR = new BlockVariant("minecraft:air", 0);
    private static final int MAX_VISITED = WorldViewport.MAX_MODELED_CLIPBOARD_CELLS;

    /** A single opaque material filling known air needs no per-cell map or replacement markers. */
    record SolidFill(BlockPos min, BlockPos max, BlockVariant block) {

        Cuboid box() {
            return new Cuboid(min, max);
        }

        int size() {
            return (max.x - min.x + 1) * (max.y - min.y + 1) * (max.z - min.z + 1);
        }

        boolean contains(BlockPos p) {
            return p.x >= min.x && p.x <= max.x && p.y >= min.y && p.y <= max.y && p.z >= min.z && p.z <= max.z;
        }
    }

    /** Replacements are a subset of the incoming blocks. The same output over newly empty space changes the view. */
    record Changes(Map<BlockPos, BlockVariant> incoming, Set<BlockPos> removals, Set<BlockPos> replacements,
        List<PartPreview> parts, Set<BlockPos> partPositions, SolidFill solid) {

        Changes(Map<BlockPos, BlockVariant> incoming, Set<BlockPos> removals, Set<BlockPos> replacements) {
            this(incoming, removals, replacements, List.of(), Set.of(), null);
        }

        static final Changes EMPTY = new Changes(Map.of(), Set.of(), Set.of());

        int size() {
            return solid != null ? solid.size() : incoming.size() + removals.size() + partPositions.size();
        }

        Iterable<BlockPos> incomingPositions() {
            return solid != null ? solid.box() : incoming.keySet();
        }

        BlockCounts incomingCounts(boolean exact) {
            if (!exact) return null;
            if (solid != null) return new BlockCounts(size(), List.of(Map.entry(solid.block(), size())));
            if (incoming.isEmpty() && parts.isEmpty()) return null;
            if (!parts.isEmpty()) return BlockCounts.count(
                Stream.concat(
                    incoming.values()
                        .stream(),
                    parts.stream()
                        .map(PartPreview::target)));
            // A uniform fill needs a single row, without a hash lookup and boxed counter per cell.
            BlockVariant first = incoming.values()
                .iterator()
                .next();
            for (BlockVariant block : incoming.values()) {
                if (block != first && !block.equals(first)) return BlockCounts.count(
                    incoming.values()
                        .stream());
            }
            if (first.registry()
                .equals("minecraft:air")) return new BlockCounts(0, List.of());
            return new BlockCounts(incoming.size(), List.of(Map.entry(first, incoming.size())));
        }

        boolean contains(BlockPos pos) {
            if (solid != null) return solid.contains(pos);
            return incoming.containsKey(pos) || removals.contains(pos) || partPositions.contains(pos);
        }

        BlockPos first() {
            if (solid != null) return solid.min();
            if (incoming.isEmpty() && removals.isEmpty()) return parts.get(0)
                .pos();
            Set<BlockPos> positions = incoming.isEmpty() ? removals : incoming.keySet();
            return positions.iterator()
                .next();
        }
    }

    private final Map<BlockPos, BlockVariant> incoming = new LinkedHashMap<>();
    private final Set<BlockPos> removals = new LinkedHashSet<>();
    private final Set<BlockPos> replacements = new HashSet<>();
    private final boolean fill;
    int matched, masked;
    boolean limited;
    boolean unloaded;
    private boolean uncertain;
    private final Runnable missingMaskColumn = () -> unloaded = true;
    private final World world;
    private final PaintSurface surface;
    private final BlockMask mask;
    private int visited;
    private FormulaScan formulaScan;
    private Predicate<BlockPos> allowed;
    private Iterator<Cuboid> fillBoxes;
    private Iterator<BlockPos> fillCells = Collections.emptyIterator();
    private Cuboid fillBox;
    private long fillVolume;
    private SolidFill solid;
    private NearestScan nearest;
    // Never carry a cached chunk across frames.
    private Chunk chunk;
    private Block lastBlock;
    private BlockVariant lastVariant;
    BlockPos invalidPart;
    private final List<PartPreview> parts = new ArrayList<>();
    private final Set<BlockPos> partPositions = new LinkedHashSet<>();
    SculptTerrain sculptTerrain;

    TargetPreview(World world, BlockMask mask, boolean fill) {
        this(world, mask, fill, null);
    }

    TargetPreview(World world, BlockMask mask, boolean fill, SculptTerrain sculptTerrain) {
        this.world = world;
        this.surface = new PaintSurface(world);
        this.mask = mask;
        this.fill = fill;
        this.sculptTerrain = sculptTerrain;
    }

    /** Resume the same edit while scanning. Never expose a prefix of a region as the result. */
    Changes read(BuildRequest edit) {
        chunk = null;
        if (mask != null) allowed = WorldMask.batch(world, mask, missingMaskColumn);
        sample(edit);
        if (scanning() || (fill || formulaScan != null) && (unloaded || limited)) return Changes.EMPTY;
        if (invalidPart != null) return Changes.EMPTY;
        return new Changes(incoming, removals, replacements, parts, partPositions, solid);
    }

    boolean exact() {
        return !scanning() && !limited && !unloaded && !uncertain;
    }

    boolean scanning() {
        return !limited && !unloaded
            && (formulaScan != null && visited < formulaScan.volume || fillBoxes != null
                && (fillCells.hasNext() || fillBoxes.hasNext() || nearest != null && !nearest.queue.isEmpty()));
    }

    String progress() {
        return "Scanning selection · " + (100L * visited / (formulaScan == null ? fillVolume : formulaScan.volume))
            + "%";
    }

    String formulaProblem() {
        return formulaScan == null ? null : formulaScan.problem;
    }

    private void sample(BuildRequest edit) {
        switch (edit) {
            case BuildRequest.Sculpt request -> sculpt(request);
            case BuildRequest.PaintStroke request -> {
                for (BlockPos pos : request.blocks()) {
                    if (!inWorld(pos)) continue;
                    BlockVariant before = read(pos);
                    if (before == null || lastBlock == Blocks.bedrock && request.volume()
                        || lastBlock.hasTileEntity(before.metadata())) continue;
                    add(pos, before, request.pattern().entries().get(request.pattern().index(pos, surface)).material().block());
                }
            }
            case BuildRequest.Formula request -> formula(request);
            case BuildRequest.Fill request -> fill(request);
            case Flood request -> {
                boolean matching = request.mode() == Flood.Mode.MATCHING;
                connected(request.seed(), request.radius(), request.depth(), matching ? request.depth() : 0,
                    request.mode() != Flood.Mode.DOWNWARD, matching ? read(request.seed()) : AIR,
                    request.material().block());
            }
            case Erase request -> erase(request);
            case BuildRequest.Recolor request -> {
                Map<BlockPos, Map<BlockVariant, BlockVariant>> substitutions = new LinkedHashMap<>();
                for (BuildRequest.Recolor.Row row : request.rows()) {
                    BlockVariant from = row.source(), to = row.target();
                    Block source = Block.getBlockFromName(from.registry()), target = Block.getBlockFromName(to.registry());
                    if (source == null || target == null) {
                        uncertain = true;
                        return;
                    }
                    BlockVariant after = new BlockVariant(to.registry(), BlockOrientation.replacementMetadata(
                        source, from.metadata(), target, to.metadata()));
                    for (BlockPos pos : row.positions()) {
                        if (atLimit()) return;
                        if (row.parts()) {
                            if (read(pos) != null && (mask == null || allowed.test(pos)))
                                substitutions.computeIfAbsent(pos, p -> new LinkedHashMap<>()).put(from, to);
                            continue;
                        }
                        BlockVariant current = read(pos);
                        if (current == null || !from.equals(current)
                            && (current == AIR || !TerrainColumns.grassTransition(
                                source, from.metadata(), lastBlock, current.metadata()))) {
                            uncertain = true;
                            continue;
                        }
                        add(pos, current, after);
                    }
                }
                for (var entry : substitutions.entrySet()) {
                    List<PartPreview> boxes = PartPreview.collect(world, entry.getKey(), entry.getValue());
                    if (boxes.isEmpty()) {
                        invalidPart = entry.getKey();
                        uncertain = true;
                        break;
                    }
                    partPositions.add(entry.getKey());
                    parts.addAll(boxes);
                }
            }
            case BuildRequest.Replace request -> {
                if (tooLarge(request.selection())) return;
                for (Cuboid box : request.selection()) for (BlockPos pos : box) {
                    if (atLimit()) return;
                    BlockVariant before = read(pos);
                    if (before == null) continue;
                    int match = request.sourceRow(before.registry(), before.metadata());
                    if (match < 0) continue;
                    int row = request.paired() ? match : request.pattern().index(pos, surface);
                    BlockVariant after = request.pattern().entries().get(row).material().block();
                    if (request.keepOrientation()) {
                        Block old = Block.getBlockFromName(before.registry());
                        Block replacement = Block.getBlockFromName(after.registry());
                        if (old != null && replacement != null) after = new BlockVariant(after.registry(),
                            BlockOrientation.replacementMetadata(old, before.metadata(), replacement, after.metadata()));
                    }
                    add(pos, before, after);
                }
            }
            case BuildRequest.Waterfall request -> {
                List<BlockPos> cells = LiquidColumn.cells(request.top(), request.length(), pos -> AIR.equals(read(pos)));
                String liquid = request.lava() ? "minecraft:lava" : "minecraft:water";
                for (BlockPos pos : cells) add(pos, AIR, new BlockVariant(liquid, pos.equals(request.top()) ? 0 : 8));
                // Waterfalls require an uninterrupted column. A masked segment blocks the entire placement.
                if (masked != 0) uncertain = true;
            }
            default -> {}
        }
    }

    private boolean emptyBox(Cuboid box) {
        if (!inWorld(box.min) || !inWorld(box.max)) return false;
        for (int cx = box.min.x >> 4; cx <= box.max.x >> 4; cx++) {
            for (int cz = box.min.z >> 4; cz <= box.max.z >> 4; cz++) {
                int x = cx << 4, z = cz << 4;
                if (!world.blockExists(x, box.min.y, z)) return false;
                Chunk column = world.getChunkFromBlockCoords(x, z);
                if (column == null || column.isEmpty()) return false;
                // A section can contain terrain below or beside the selection.
                for (int y = box.min.y & ~15; y <= box.max.y; y += 16) {
                    if (column.getAreLevelsEmpty(y, y + 15)) continue;
                    Cuboid overlap = new Cuboid(
                        new BlockPos(Math.max(x, box.min.x), Math.max(y, box.min.y), Math.max(z, box.min.z)),
                        new BlockPos(
                            Math.min(x + 15, box.max.x),
                            Math.min(y + 15, box.max.y),
                            Math.min(z + 15, box.max.z)));
                    for (BlockPos p : overlap) {
                        if (column.getBlock(p.x & 15, p.y, p.z & 15) != Blocks.air) return false;
                    }
                }
            }
        }
        return true;
    }

    private void fill(BuildRequest.Fill request) {
        List<Cuboid> boxes = request.selection();
        if (tooLarge(boxes)) return;
        if (fillBoxes == null) {
            if (fill && mask == null
                && boxes.size() == 1
                && request.mode() == BuildRequest.Fill.Mode.VOLUME
                && request.pattern()
                    .entries()
                    .size() == 1) {
                Cuboid box = boxes.get(0);
                BlockVariant output = request.pattern()
                    .entries()
                    .get(0)
                    .material()
                    .block();
                Block block = Block.getBlockFromName(output.registry());
                if (block != null && PreviewAccess.simpleCube(block)
                    && block.isOpaqueCube()
                    && block.getRenderType() == 0
                    && emptyBox(box)) {
                    solid = new SolidFill(box.min, box.max, output);
                    matched = solid.size();
                    return;
                }
            }
            fillBoxes = boxes.iterator();
            for (Cuboid box : boxes) fillVolume += fillBounds(request, box).volume();
            if (request.mode() == BuildRequest.Fill.Mode.NEAREST) {
                nearest = new NearestScan();
                // One pass to find seeds, then at most one visit per cell to spread them.
                fillVolume *= 2;
            }
        }
        boolean sliced = nearest != null || mask != null && mask.proximity() != null;
        long deadline = System.nanoTime() + 4_000_000L;
        int steps = 0;
        while (scanning()) {
            if (sliced && (++steps > 4096 || (steps & 127) == 0 && System.nanoTime() >= deadline)) break;
            visited++;
            if (!fillCells.hasNext() && !fillBoxes.hasNext()) {
                nearest.spread();
                continue;
            }
            if (!fillCells.hasNext()) {
                fillBox = fillBoxes.next();
                fillCells = nearest == null ? fillBounds(request, fillBox).iterator() : fillBox.chunkOrder();
            }
            BlockPos cell = fillCells.next();
            if (nearest != null) nearest.seed(cell);
            else if (request.mode() == BuildRequest.Fill.Mode.OVERLAY) {
                if (read(cell) != null) {
                    int y = FillCells.overlayY(world, fillBox, cell);
                    if (y >= 0) output(request, new BlockPos(cell.x, y, cell.z));
                }
            } else if (switch (request.mode()) {
                case WALLS, FACES -> SelectionBoundary
                    .exposed(boxes, fillBox, cell, request.mode() == BuildRequest.Fill.Mode.FACES);
                case TOP -> SelectionBoundary.exposedVertically(boxes, fillBox, cell, 1);
                case BOTTOM -> SelectionBoundary.exposedVertically(boxes, fillBox, cell, -1);
                default -> true;
            }) output(request, cell);
        }
    }

    private static Cuboid fillBounds(BuildRequest.Fill request, Cuboid box) {
        return switch (request.mode()) {
            case CENTER -> SelectionBoundary.center(box);
            case TOP -> box.withHeight(box.max.y, box.max.y);
            case BOTTOM, OVERLAY -> box.withHeight(box.min.y, box.min.y);
            default -> box;
        };
    }

    private void output(BuildRequest.Fill request, BlockPos pos) {
        BlockVariant before = read(pos);
        if (before != null) add(
            pos,
            before,
            request.pattern()
                .entries()
                .get(
                    request.pattern()
                        .index(pos, surface))
                .material()
                .block());
    }

    // Preserve the server's chunk order and neighbor priority for equidistant sources.
    private static final BlockPos[] SIDES = { new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, -1),
        new BlockPos(0, 0, 1), new BlockPos(0, -1, 0), new BlockPos(0, 1, 0) };

    private record Step(BlockPos pos, BlockVariant source) {}

    /** Carry the breadth-first frontier across frames. Seed all boxes before spreading into the interior. */
    private final class NearestScan {

        final Set<BlockPos> pending = new HashSet<>();
        final ArrayDeque<Step> queue = new ArrayDeque<>();

        void seed(BlockPos pos) {
            if (!inWorld(pos)) return;
            BlockVariant before = read(pos);
            if (before == null || !FillCells.open(world, pos, lastBlock) || lastBlock.hasTileEntity(before.metadata()))
                return;
            for (BlockPos offset : SIDES) {
                BlockPos n = pos.add(offset);
                if (!inWorld(n)) continue;
                BlockVariant source = read(n);
                if (source != null && !FillCells.open(world, n, lastBlock)
                    && !lastBlock.hasTileEntity(source.metadata())) {
                    queue.add(new Step(pos, source));
                    return;
                }
            }
            pending.add(pos);
        }

        void spread() {
            Step step = queue.remove();
            BlockVariant before = read(step.pos());
            if (before != null) add(step.pos(), before, step.source());
            for (BlockPos offset : SIDES) {
                BlockPos next = step.pos()
                    .add(offset);
                if (pending.remove(next)) queue.add(new Step(next, step.source()));
            }
        }
    }

    /** Region edits must never show the first slice as if it were the entire edit. */
    private boolean tooLarge(List<Cuboid> boxes) {
        long remaining = MAX_VISITED;
        for (Cuboid box : boxes) {
            remaining -= box.volume();
            if (remaining < 0) {
                limited = true;
                return true;
            }
        }
        return false;
    }

    private void erase(Erase request) {
        int radius = request.radius();
        BlockPos pin = request.target();
        BlockVariant filter = request.filter();
        if (request.mode() == Erase.Mode.CONNECTED) {
            connected(pin, radius, radius, radius, true, filter == null ? read(pin) : filter, AIR);
            return;
        }
        List<Cuboid> boxes = switch (request.mode()) {
            case REGION -> throw new IllegalStateException("Region erases use RegionErasePreview");
            case SINGLE -> List.of(new Cuboid(pin, pin));
            case ABOVE, BELOW -> List
                .of(SelectionBoundary.column(pin, radius, request.height(), request.mode() == Erase.Mode.ABOVE));
            default -> List.of(
                new Cuboid(
                    pin.add(new BlockPos(-radius, -radius, -radius)),
                    pin.add(new BlockPos(radius, radius, radius))));
        };
        for (Cuboid box : boxes) for (BlockPos pos : box) {
            if (request.mode() == Erase.Mode.RADIUS && !ConnectedArea.withinRadius(pin, pos, radius)) continue;
            if (atLimit()) return;
            BlockVariant before = read(pos);
            if (before != null && (filter == null || filter.equals(before))) add(pos, before, AIR);
        }
    }

    private void connected(BlockPos seed, int radius, int below, int above, boolean up, BlockVariant source,
        BlockVariant output) {
        if (source == null || source.equals(output)) return;
        ConnectedArea area = new ConnectedArea(seed, radius, below, above, up, world.getHeight());
        BlockPos pos;
        while ((pos = area.pending()
            .pollFirst()) != null) {
            if (atLimit()) return;
            BlockVariant before = read(pos);
            if (!source.equals(before)) continue;
            add(pos, before, output);
            // The mask filters writes after traversal on the server, so a masked cell can still connect both sides.
            area.expand(pos);
        }
    }

    /** Selection formulas may test many empty positions for every block that needs a model. */
    private final class FormulaScan {

        private final Expression expression;
        private final Expression.Frame frame;
        private final long volume;
        private final Iterator<Cuboid> boxes;
        private Iterator<BlockPos> cells = Collections.emptyIterator();
        private String problem;

        FormulaScan(BuildRequest.Formula request) {
            expression = request.distort() == null ? Expression.compile(request.expression()) : null;
            List<Cuboid> region = request.selection();
            frame = new Expression.Frame(request.coordinates(), Cuboid.span(region));
            volume = region.stream()
                .mapToLong(Cuboid::volume)
                .sum();
            boxes = region.iterator();
        }

        void advance(BuildRequest.Formula request) {
            long deadline = System.nanoTime() + 4_000_000L;
            while (scanning()) {
                if (!cells.hasNext()) cells = boxes.next()
                    .iterator();
                formulaCell(request, expression, frame, cells.next());
                visited++;
                if (limited) problem = "Cannot preview generated block";
                if (incoming.size() + removals.size() > WorldViewport.MAX_MODELED_CLIPBOARD_CELLS) {
                    limited = true;
                    problem = "Too many changes · preview limit " + WorldViewport.MAX_MODELED_CLIPBOARD_CELLS;
                }
                if ((visited & 511) == 0 && System.nanoTime() >= deadline) break;
            }
        }
    }

    record SculptTerrain(World world, List<BlockPos> dabs, int size, Brush.Footprint footprint, boolean naturalOnly,
        Terrain.Area area, int[] heights) {

        boolean matches(World world, BuildRequest.Sculpt request) {
            return this.world == world && size == request.size()
                && footprint == request.footprint()
                && naturalOnly == request.naturalOnly()
                && dabs.equals(request.dabs());
        }

        // A new dab may extend either end of the vertical search, even on an already covered column.
        int matchingColumn(Terrain.Area next, int column) {
            int x = next.x(column) - area.minX;
            int z = next.z(column) - area.minZ;
            if (x < 0 || z < 0 || x >= area.width || z >= area.depth) return -1;
            int previous = x + z * area.width;
            return area.low(previous) == next.low(column) && area.high(previous) == next.high(column) ? previous : -1;
        }

        boolean intersects(int x0, int z0, int x1, int z1) {
            return x1 >= area.minX && x0 < area.minX + area.width && z1 >= area.minZ && z0 < area.minZ + area.depth;
        }
    }

    private void sculpt(BuildRequest.Sculpt request) {
        if (sculptTerrain == null || !sculptTerrain.matches(world, request)) {
            Terrain.Area area = Terrain.area(request.dabs(), request.size(), request.footprint());
            int[] heights = new int[area.columns()];
            boolean reuse = sculptTerrain != null && sculptTerrain.world() == world
                && sculptTerrain.naturalOnly() == request.naturalOnly();
            for (int i = 0; i < heights.length; i++) {
                int previous = reuse ? sculptTerrain.matchingColumn(area, i) : -1;
                heights[i] = previous >= 0 ? sculptTerrain.heights()[previous]
                    : TerrainColumns.surface(world, area, i, request.naturalOnly(), pos -> unloaded = true);
            }
            sculptTerrain = null;
            if (unloaded) return;
            sculptTerrain = new SculptTerrain(
                world,
                request.dabs(),
                request.size(),
                request.footprint(),
                request.naturalOnly(),
                area,
                heights);
        }
        Terrain.Area area = sculptTerrain.area();
        int[] heights = sculptTerrain.heights();
        int[] next = Terrain.reshape(
            area,
            heights,
            request.mode(),
            request.strength(),
            request.dabs()
                .get(0).y,
            request.falloff(),
            request.taper());
        for (int i = 0; i < heights.length; i++) {
            TerrainColumns.reshape(world, area, i, heights[i], next[i], request.naturalOnly(), (pos, source) -> {
                if (!request.mask()
                    .isEmpty() && request.mask()
                        .stream()
                        .noneMatch(box -> box.contains(pos.x, pos.y, pos.z)))
                    return;
                BlockVariant before = read(pos);
                BlockVariant after = source == null ? AIR : read(source);
                if (before != null && after != null) add(pos, before, after);
            });
        }
    }

    private void formula(BuildRequest.Formula request) {
        if (request.dabs()
            .isEmpty()) {
            if (formulaScan == null) formulaScan = new FormulaScan(request);
            formulaScan.advance(request);
            return;
        }
        Expression expression = request.distort() == null ? Expression.compile(request.expression()) : null;
        List<Cuboid> region = request.selection();
        Map<BlockPos, BlockPos> nearest = new LinkedHashMap<>();
        Map<BlockPos, Expression.Frame> frames = new HashMap<>();
        for (BlockPos dab : request.dabs()) {
            Terrain.addNearest(nearest, request.size(), request.footprint(), dab);
            if (nearest.size() >= MAX_VISITED) {
                limited = true;
                break;
            }
        }
        for (Map.Entry<BlockPos, BlockPos> cell : nearest.entrySet()) {
            if (atLimit()) return;
            BlockPos pos = cell.getKey();
            if (!region.isEmpty() && region.stream()
                .noneMatch(box -> box.contains(pos.x, pos.y, pos.z))) continue;
            Expression.Frame frame = frames.computeIfAbsent(
                cell.getValue(),
                dab -> new Expression.Frame(request.coordinates(), Brush.bounds(dab, request.size())));
            formulaCell(request, expression, frame, pos);
        }
    }

    private void formulaCell(BuildRequest.Formula request, Expression expression, Expression.Frame frame,
        BlockPos pos) {
        if (!inWorld(pos)) return;
        if (request.mode() == BuildRequest.Formula.Mode.GENERATE) {
            if (!expression.generates(frame, pos, request.hollow())) return;
            BlockVariant after = request.pattern()
                .entries()
                .get(
                    request.pattern()
                        .index(pos, surface))
                .material()
                .block();
            if (expression.assignsBlock()) {
                Block base = Block.getBlockFromName(after.registry());
                int[] block = expression.block(frame, pos, Block.getIdFromBlock(base), after.metadata());
                if (block[0] == 0) after = AIR;
                else {
                    if (!Block.blockRegistry.containsId(block[0]) || block[1] < 0 || block[1] > 15) {
                        limited = true;
                        return;
                    }
                    Block generated = Block.getBlockById(block[0]);
                    if (generated.hasTileEntity(block[1])) {
                        limited = true;
                        return;
                    }
                    after = new BlockVariant(Block.blockRegistry.getNameForObject(generated), block[1]);
                }
            }
            BlockVariant before = read(pos);
            if (before != null) add(pos, before, after);
            return;
        }
        BlockPos source = request.distort() != null ? request.distort()
            .source(pos) : expression.deform(frame, pos);
        if (source == null || source.equals(pos)) return;
        BlockVariant before = read(pos);
        BlockVariant after = read(source);
        if (before == null || after == null) return;
        Block sampled = Block.getBlockFromName(after.registry());
        if (sampled != null && !sampled.hasTileEntity(after.metadata())) add(pos, before, after);
    }

    private boolean atLimit() {
        if (visited++ < MAX_VISITED) return false;
        limited = true;
        return true;
    }

    private BlockVariant read(BlockPos pos) {
        if (!inWorld(pos)) return AIR;
        if (chunk == null || chunk.xPosition != pos.x >> 4 || chunk.zPosition != pos.z >> 4) {
            Chunk next = world.blockExists(pos.x, pos.y, pos.z) ? world.getChunkFromBlockCoords(pos.x, pos.z) : null;
            if (next == null || next.isEmpty()) {
                unloaded = true;
                return null;
            }
            chunk = next;
        }
        Block block = chunk.getBlock(pos.x & 15, pos.y, pos.z & 15);
        int metadata = chunk.getBlockMetadata(pos.x & 15, pos.y, pos.z & 15);
        if (lastBlock == block && lastVariant != null && lastVariant.metadata() == metadata) return lastVariant;
        String registry = Block.blockRegistry.getNameForObject(block);
        if (registry == null) {
            uncertain = true;
            return null;
        }
        lastBlock = block;
        lastVariant = new BlockVariant(registry, metadata);
        return lastVariant;
    }

    private boolean inWorld(BlockPos pos) {
        return pos.y >= 0 && pos.y < world.getHeight()
            && pos.x >= -30_000_000
            && pos.x < 30_000_000
            && pos.z >= -30_000_000
            && pos.z < 30_000_000;
    }

    private void add(BlockPos pos, BlockVariant before, BlockVariant after) {
        matched++;
        if (before.equals(after) || !inWorld(pos)) return;
        if (after.registry()
            .equals("minecraft:flowing_water")
            || after.registry()
                .equals("minecraft:flowing_lava"))
            after = new BlockVariant(
                after.registry()
                    .replace("flowing_", ""),
                after.metadata());
        if (before.equals(after)) return;
        if (mask != null && !allowed.test(pos)) {
            masked++;
            return;
        }
        Block existing = AIR.equals(before) ? null
            : before == lastVariant ? lastBlock : Block.getBlockFromName(before.registry());
        // Only the server knows whether a block entity can be preserved for undo.
        if (!fill && existing != null && existing.hasTileEntity(before.metadata())) uncertain = true;
        if (AIR.equals(after)) removals.add(pos);
        else {
            incoming.put(pos, after);
            if (existing != null && !existing.isAir(world, pos.x, pos.y, pos.z)) replacements.add(pos);
        }
    }
}
