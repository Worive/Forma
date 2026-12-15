package com.worive.forma.common.world;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.worive.forma.common.core.BlockVariant;

/** Material slots in decorative tiles. Never accept tile data from an editor request. */
public final class PartMaterials {

    public static final String MICRO = "ForgeMultipart:block";
    public static final String LITTLE = "littletiles:BlockLittleTiles";

    private PartMaterials() {}

    public static boolean supported(String name) {
        return MICRO.equals(name) || LITTLE.equals(name);
    }

    public record Slot(int index, BlockVariant source, NBTTagCompound tag) {}

    /** Keep functional multipart assemblies and LittleTiles structures out of decorative edits. */
    public static List<Slot> slots(String container, NBTTagCompound data) {
        List<Slot> result = new ArrayList<>();
        if (MICRO.equals(container)) {
            NBTTagList parts = data.getTagList("parts", 10);
            for (int i = 0; i < parts.tagCount(); i++) {
                NBTTagCompound part = parts.getCompoundTagAt(i);
                switch (part.getString("id")) {
                    case "mcr_face", "mcr_edge", "mcr_cnr", "mcr_post" -> {
                        String material = part.getString("material");
                        int split = material.lastIndexOf('_');
                        int meta = 0;
                        if (Block.getBlockFromName(material) == null && split > 0) {
                            try {
                                meta = Integer.parseInt(material.substring(split + 1));
                            } catch (NumberFormatException ignored) {
                                return List.of();
                            }
                            material = material.substring(0, split);
                        }
                        if (meta < 0 || meta > 15 || Block.getBlockFromName(material) == null) return List.of();
                        result.add(new Slot(i, new BlockVariant(material, meta), part));
                    }
                    default -> {
                        return List.of();
                    }
                }
            }
        } else if (LITTLE.equals(container)) {
            int count = data.getInteger("tilesCount");
            if (count > 4096) return List.of();
            for (int i = 0; i < count; i++) {
                NBTTagCompound part = data.getCompoundTag("t" + i);
                if (!"BlockTileBlock".equals(part.getString("tID")) || part.getBoolean("isStructure")) return List.of();
                if (part.hasKey("cutoutType") || part.getInteger("bSize") != 1) continue;
                String block = part.getString("block");
                int meta = part.getInteger("meta");
                if (meta < 0 || meta > 15 || Block.getBlockFromName(block) == null) continue;
                result.add(new Slot(i, new BlockVariant(block, meta), part));
            }
        }
        return result;
    }

    private static String key(BlockVariant block) {
        return block.registry() + (block.metadata() == 0 ? "" : "_" + block.metadata());
    }

    public static boolean accepts(String container, BlockVariant output) {
        Block block = Block.getBlockFromName(output.registry());
        if (block == null || output.metadata() < 0
            || output.metadata() > 15
            || block.hasTileEntity(output.metadata())
            || !block.isOpaqueCube()) return false;
        if (LITTLE.equals(container)) return true;
        if (!MICRO.equals(container)) return false;
        try {
            return ForgeParts.material.invoke(null, key(output)) != null;
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }

    /** Simultaneous substitution, including swaps and repeated materials in the same cell. */
    public static NBTTagCompound replace(String container, NBTTagCompound original,
        Map<BlockVariant, BlockVariant> changes) {
        for (BlockVariant output : changes.values()) if (!accepts(container, output)) return null;
        NBTTagCompound copy = (NBTTagCompound) original.copy();
        Set<BlockVariant> found = new HashSet<>();
        for (Slot slot : slots(container, copy)) {
            BlockVariant target = changes.get(slot.source);
            if (target == null) continue;
            found.add(slot.source);
            if (MICRO.equals(container)) slot.tag.setString("material", key(target));
            else {
                slot.tag.setString("block", target.registry());
                slot.tag.setInteger("meta", target.metadata());
            }
        }
        return found.size() == changes.size() ? copy : null;
    }

    /**
     * ForgeMultipart generates the tile class for a particular set of parts, so Block.createTileEntity cannot load it.
     */
    public static TileEntity load(World world, NBTTagCompound data) {
        try {
            return (TileEntity) ForgeParts.load.invoke(null, world, data);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    public static void join(TileEntity tile) {
        try {
            ForgeParts.join.invoke(tile);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not join multipart tile", error);
        }
    }

    public static void sync(World world, TileEntity tile) {
        try {
            ForgeParts.sync.invoke(null, world, tile);
        } catch (ReflectiveOperationException | LinkageError error) {
            throw new IllegalStateException("Could not sync multipart tile", error);
        }
    }

    /** Lazy optional integration. A vanilla Forge client or server does not load these classes. */
    private static final class ForgeParts {

        static final Method material, load, join, sync;
        static {
            try {
                Class<?> registry = Class.forName("codechicken.microblock.MicroMaterialRegistry");
                Class<?> helper = Class.forName("codechicken.multipart.MultipartHelper");
                material = registry.getMethod("getMaterial", String.class);
                load = helper.getMethod("createTileFromNBT", World.class, NBTTagCompound.class);
                join = Class.forName("codechicken.multipart.TileMultipart")
                    .getMethod("onChunkLoad");
                sync = helper.getMethod("sendDescPacket", World.class, TileEntity.class);
            } catch (ReflectiveOperationException unavailable) {
                throw new ExceptionInInitializerError(unavailable);
            }
        }
    }
}
