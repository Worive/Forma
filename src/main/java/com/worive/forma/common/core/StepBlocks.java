package com.worive.forma.common.core;

import java.util.Map;

/** The vanilla 1.7.10 stairs and bottom slab cut from a full block, for materials that have both. */
public record StepBlocks(String stairs, BlockVariant slab) {

    private static final Map<BlockVariant, StepBlocks> FAMILIES = Map.ofEntries(
        family("minecraft:cobblestone", 0, "minecraft:stone_stairs", "minecraft:stone_slab", 3),
        family("minecraft:planks", 0, "minecraft:oak_stairs", "minecraft:wooden_slab", 0),
        family("minecraft:planks", 1, "minecraft:spruce_stairs", "minecraft:wooden_slab", 1),
        family("minecraft:planks", 2, "minecraft:birch_stairs", "minecraft:wooden_slab", 2),
        family("minecraft:planks", 3, "minecraft:jungle_stairs", "minecraft:wooden_slab", 3),
        family("minecraft:planks", 4, "minecraft:acacia_stairs", "minecraft:wooden_slab", 4),
        family("minecraft:planks", 5, "minecraft:dark_oak_stairs", "minecraft:wooden_slab", 5),
        family("minecraft:brick_block", 0, "minecraft:brick_stairs", "minecraft:stone_slab", 4),
        family("minecraft:stonebrick", 0, "minecraft:stone_brick_stairs", "minecraft:stone_slab", 5),
        family("minecraft:nether_brick", 0, "minecraft:nether_brick_stairs", "minecraft:stone_slab", 6),
        family("minecraft:sandstone", 0, "minecraft:sandstone_stairs", "minecraft:stone_slab", 1),
        family("minecraft:quartz_block", 0, "minecraft:quartz_stairs", "minecraft:stone_slab", 7));

    /** The family cut from this block, or null when it has no verified stairs and slab. */
    public static StepBlocks of(BlockVariant block) {
        return FAMILIES.get(block);
    }

    /**
     * Bottom stairs that ascend toward a horizontal Forge side. Vanilla stores the rising side in the low two bits:
     * 0 east, 1 west, 2 south, 3 north.
     */
    public BlockVariant stairs(int facing) {
        if (facing < 2 || facing > 5) throw new IllegalArgumentException("Stairs face a horizontal side");
        return new BlockVariant(stairs, 5 - facing);
    }

    public BlockVariant step(BlockPath.Cell cell, BlockVariant full) {
        return switch (cell.step()) {
            case BLOCK -> full;
            case SLAB -> slab;
            case STAIRS -> stairs(cell.facing());
        };
    }

    private static Map.Entry<BlockVariant, StepBlocks> family(String block, int meta, String stairs, String slab,
        int slabMeta) {
        return Map.entry(new BlockVariant(block, meta), new StepBlocks(stairs, new BlockVariant(slab, slabMeta)));
    }
}
