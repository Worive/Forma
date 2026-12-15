package com.worive.forma.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.worive.forma.common.core.BlockVariant;

/**
 * Maps the block states of Sponge {@code .schem} files, written by Minecraft 1.13 and later, onto this game's registry
 * names and metadata. Only exact equivalents map; any other state is left for the import review.
 */
final class SpongeBlocks {

    /** Properties this game works out from the neighbors, so a state may carry any value of them. */
    private static final Set<String> DERIVED = Set
        .of("snowy", "distance", "shape", "north", "south", "east", "west", "up");
    private static final List<String> COLORS = List.of(
        "white",
        "orange",
        "magenta",
        "light_blue",
        "yellow",
        "lime",
        "pink",
        "gray",
        "light_gray",
        "cyan",
        "purple",
        "blue",
        "brown",
        "green",
        "red",
        "black");
    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak");
    /** Blocks without properties of their own. */
    private static final Map<String, BlockVariant> PLAIN = new HashMap<>();
    /** Blocks with an {@code axis}: metadata adds 4 for X and 8 for Z. */
    private static final Map<String, BlockVariant> AXIS = new HashMap<>();
    /** Stairs by modern name. */
    private static final Map<String, String> STAIRS = new HashMap<>();
    /** Slabs: the single slab, whose registry name with "double_" prefixed is the double slab. */
    private static final Map<String, BlockVariant> SLABS = new HashMap<>();
    /** Leaves: metadata adds 4 when {@code persistent}. */
    private static final Map<String, BlockVariant> LEAVES = new HashMap<>();

    static {
        String[][] plain = { { "stone", "stone" }, { "cobblestone", "cobblestone" },
            { "mossy_cobblestone", "mossy_cobblestone" }, { "dirt", "dirt" }, { "coarse_dirt", "dirt:1" },
            { "podzol", "dirt:2" }, { "grass_block", "grass" }, { "mycelium", "mycelium" }, { "sand", "sand" },
            { "red_sand", "sand:1" }, { "gravel", "gravel" }, { "clay", "clay" }, { "bedrock", "bedrock" },
            { "obsidian", "obsidian" }, { "glass", "glass" }, { "sandstone", "sandstone" },
            { "chiseled_sandstone", "sandstone:1" }, { "cut_sandstone", "sandstone:2" }, { "bricks", "brick_block" },
            { "stone_bricks", "stonebrick" }, { "mossy_stone_bricks", "stonebrick:1" },
            { "cracked_stone_bricks", "stonebrick:2" }, { "chiseled_stone_bricks", "stonebrick:3" },
            { "netherrack", "netherrack" }, { "soul_sand", "soul_sand" }, { "glowstone", "glowstone" },
            { "end_stone", "end_stone" }, { "nether_bricks", "nether_brick" }, { "quartz_block", "quartz_block" },
            { "chiseled_quartz_block", "quartz_block:1" }, { "snow_block", "snow" }, { "ice", "ice" },
            { "packed_ice", "packed_ice" }, { "bookshelf", "bookshelf" }, { "crafting_table", "crafting_table" },
            { "gold_block", "gold_block" }, { "iron_block", "iron_block" }, { "diamond_block", "diamond_block" },
            { "emerald_block", "emerald_block" }, { "lapis_block", "lapis_block" }, { "coal_block", "coal_block" },
            { "redstone_block", "redstone_block" }, { "coal_ore", "coal_ore" }, { "iron_ore", "iron_ore" },
            { "gold_ore", "gold_ore" }, { "diamond_ore", "diamond_ore" }, { "emerald_ore", "emerald_ore" },
            { "lapis_ore", "lapis_ore" }, { "nether_quartz_ore", "quartz_ore" }, { "terracotta", "hardened_clay" },
            { "glass_pane", "glass_pane" }, { "iron_bars", "iron_bars" }, { "oak_fence", "fence" },
            { "nether_brick_fence", "nether_brick_fence" }, { "cobblestone_wall", "cobblestone_wall" },
            { "mossy_cobblestone_wall", "cobblestone_wall:1" }, { "sponge", "sponge" }, { "melon", "melon_block" },
            { "torch", "torch:5" }, { "smooth_stone", "double_stone_slab:8" } };
        for (String[] entry : plain) PLAIN.put(entry[0], variant(entry[1]));
        for (int i = 0; i < COLORS.size(); i++) {
            String color = COLORS.get(i);
            PLAIN.put(color + "_wool", new BlockVariant("minecraft:wool", i));
            PLAIN.put(color + "_terracotta", new BlockVariant("minecraft:stained_hardened_clay", i));
            PLAIN.put(color + "_stained_glass", new BlockVariant("minecraft:stained_glass", i));
            PLAIN.put(color + "_stained_glass_pane", new BlockVariant("minecraft:stained_glass_pane", i));
            PLAIN.put(color + "_carpet", new BlockVariant("minecraft:carpet", i));
        }
        for (int i = 0; i < WOODS.size(); i++) {
            String wood = WOODS.get(i);
            PLAIN.put(wood + "_planks", new BlockVariant("minecraft:planks", i));
            AXIS.put(wood + "_log", new BlockVariant(i < 4 ? "minecraft:log" : "minecraft:log2", i % 4));
            LEAVES.put(wood + "_leaves", new BlockVariant(i < 4 ? "minecraft:leaves" : "minecraft:leaves2", i % 4));
            STAIRS.put(wood + "_stairs", "minecraft:" + wood + "_stairs");
            SLABS.put(wood + "_slab", new BlockVariant("minecraft:wooden_slab", i));
        }
        AXIS.put("hay_block", variant("hay_block"));
        String[][] stairs = { { "cobblestone_stairs", "stone_stairs" }, { "brick_stairs", "brick_stairs" },
            { "stone_brick_stairs", "stone_brick_stairs" }, { "nether_brick_stairs", "nether_brick_stairs" },
            { "sandstone_stairs", "sandstone_stairs" }, { "quartz_stairs", "quartz_stairs" } };
        for (String[] entry : stairs) STAIRS.put(entry[0], "minecraft:" + entry[1]);
        String[] stoneSlabs = { "smooth_stone_slab", "sandstone_slab", null, "cobblestone_slab", "brick_slab",
            "stone_brick_slab", "nether_brick_slab", "quartz_slab" };
        for (int i = 0; i < stoneSlabs.length; i++) {
            if (stoneSlabs[i] != null) SLABS.put(stoneSlabs[i], new BlockVariant("minecraft:stone_slab", i));
        }
    }

    private SpongeBlocks() {}

    private static BlockVariant variant(String entry) {
        int colon = entry.indexOf(':');
        return colon < 0 ? new BlockVariant("minecraft:" + entry, 0)
            : new BlockVariant("minecraft:" + entry.substring(0, colon), Integer.parseInt(entry.substring(colon + 1)));
    }

    /**
     * The registry name and metadata for a block state such as {@code minecraft:oak_log[axis=x]}, or null without an
     * exact equivalent. A state of another mod maps by name when it has no properties and {@code exists} knows it.
     */
    static BlockVariant map(String state, Predicate<String> exists) {
        int bracket = state.indexOf('[');
        String name = bracket < 0 ? state : state.substring(0, bracket);
        Map<String, String> properties = new LinkedHashMap<>();
        if (bracket >= 0) {
            if (!state.endsWith("]")) return null;
            for (String pair : state.substring(bracket + 1, state.length() - 1)
                .split(",")) {
                int equals = pair.indexOf('=');
                if (equals < 0) return null;
                properties.put(pair.substring(0, equals), pair.substring(equals + 1));
            }
        }
        // Water inside a block has no equivalent here.
        if ("true".equals(properties.remove("waterlogged"))) return null;
        properties.keySet()
            .removeAll(DERIVED);
        if (!name.startsWith("minecraft:")) {
            return properties.isEmpty() && exists.test(name) ? new BlockVariant(name, 0) : null;
        }
        String id = name.substring("minecraft:".length());
        BlockVariant mapped = mapVanilla(id, properties);
        return properties.isEmpty() ? mapped : null;
    }

    /** Removes each property it uses, so any left over make the state inexact. */
    private static BlockVariant mapVanilla(String id, Map<String, String> properties) {
        BlockVariant base;
        if ((base = PLAIN.get(id)) != null) return base;
        if ((base = AXIS.get(id)) != null) {
            int axis = List.of("y", "x", "z")
                .indexOf(properties.remove("axis"));
            return axis < 0 ? null : new BlockVariant(base.registry(), base.metadata() + 4 * axis);
        }
        if (id.equals("quartz_pillar")) {
            int axis = List.of("y", "x", "z")
                .indexOf(properties.remove("axis"));
            return axis < 0 ? null : new BlockVariant("minecraft:quartz_block", 2 + axis);
        }
        if ((base = LEAVES.get(id)) != null) {
            String persistent = properties.remove("persistent");
            return persistent == null ? null
                : new BlockVariant(base.registry(), base.metadata() + (persistent.equals("true") ? 4 : 0));
        }
        String stairs = STAIRS.get(id);
        if (stairs != null) {
            int facing = List.of("east", "west", "south", "north")
                .indexOf(properties.remove("facing"));
            String half = properties.remove("half");
            if (facing < 0 || !"top".equals(half) && !"bottom".equals(half)) return null;
            return new BlockVariant(stairs, facing + ("top".equals(half) ? 4 : 0));
        }
        if ((base = SLABS.get(id)) != null) {
            String type = properties.remove("type");
            if ("double".equals(type)) {
                return new BlockVariant(
                    base.registry()
                        .replace("minecraft:", "minecraft:double_"),
                    base.metadata());
            }
            if (!"top".equals(type) && !"bottom".equals(type)) return null;
            return new BlockVariant(base.registry(), base.metadata() + ("top".equals(type) ? 8 : 0));
        }
        if (id.equals("water") || id.equals("lava")) {
            int level;
            try {
                level = Integer.parseInt(properties.remove("level"));
            } catch (NumberFormatException exception) {
                return null;
            }
            if (level < 0 || level > 15) return null;
            return new BlockVariant(level == 0 ? "minecraft:" + id : "minecraft:flowing_" + id, level);
        }
        if (id.equals("wall_torch")) {
            int facing = List.of("east", "west", "south", "north")
                .indexOf(properties.remove("facing"));
            return facing < 0 ? null : new BlockVariant("minecraft:torch", facing + 1);
        }
        return null;
    }
}
