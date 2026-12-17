package com.worive.forma.client.viewport;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.api.BuildRequest.StackAround;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Revolve;
import com.worive.forma.common.world.BlockOrientation;
import com.worive.forma.common.world.WorldMask;

/** Reads the live client blocks for a Stack preview, using the same landings as the server. */
record StackPreview(Map<BlockPos, BlockVariant> changes, String problem) {

    private record Source(Block block, int metadata) {}

    static StackPreview read(World world, StackAround request, BlockMask mask) {
        int height = world.getHeight();
        String problem = request.problem(height);
        if (!problem.isEmpty()) return blocked(problem);
        boolean skipTiles = request.blockEntities() == BlockEntities.SKIP;
        Map<BlockPos, Source> source = new HashMap<>();
        Source air = new Source(Blocks.air, 0);
        for (Cuboid box : request.selection()) {
            for (BlockPos pos : box) {
                if (!world.blockExists(pos.x, pos.y, pos.z)) return blocked("Selection includes unloaded chunks");
                Block block = world.getBlock(pos.x, pos.y, pos.z);
                if (block.isAir(world, pos.x, pos.y, pos.z)) {
                    if (!request.skipAir()) source.put(pos, air);
                } else {
                    int metadata = world.getBlockMetadata(pos.x, pos.y, pos.z);
                    if (!skipTiles || !block.hasTileEntity(metadata)) source.put(pos, new Source(block, metadata));
                }
            }
        }
        if (source.isEmpty()) return blocked("Selection has no blocks to copy");
        Map<BlockPos, Revolve.Landing> landings;
        try {
            landings = request.landings(source.keySet());
        } catch (IllegalArgumentException invalid) {
            return blocked(invalid.getMessage());
        }
        Map<BlockPos, BlockVariant> changes = new HashMap<>();
        for (Map.Entry<BlockPos, Revolve.Landing> entry : landings.entrySet()) {
            BlockPos pos = entry.getKey();
            if (!Stack.inWorld(pos, height)) return blocked("Result would extend outside the world");
            if (!world.blockExists(pos.x, pos.y, pos.z)) return blocked("Placement includes unloaded chunks");
            Block before = world.getBlock(pos.x, pos.y, pos.z);
            int beforeMeta = world.getBlockMetadata(pos.x, pos.y, pos.z);
            if (skipTiles && before.hasTileEntity(beforeMeta)) continue;
            Revolve.Landing landing = entry.getValue();
            Source copied = source.get(landing.from());
            Block after = copied.block == Blocks.flowing_water ? Blocks.water
                : copied.block == Blocks.flowing_lava ? Blocks.lava : copied.block;
            int afterMeta = BlockOrientation.transform(
                after,
                copied.metadata,
                request.axis()
                    .transform(landing.turns()));
            if ((before != after || beforeMeta != afterMeta || after.hasTileEntity(afterMeta))
                && WorldMask.allows(mask, world, pos, before, beforeMeta)) {
                changes.put(pos, new BlockVariant(Block.blockRegistry.getNameForObject(after), afterMeta));
            }
        }
        return new StackPreview(Map.copyOf(changes), "");
    }

    private static StackPreview blocked(String problem) {
        return new StackPreview(Map.of(), problem);
    }
}
