package com.worive.forma.server;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.worive.forma.Forma;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.world.PartMaterials;
import com.worive.forma.common.world.TerrainColumns;

final class WorldBlocks {

    private static final ClassValue<Optional<Method>> EXTENDED_BIOMES = new ClassValue<>() {

        @Override
        protected Optional<Method> computeValue(Class<?> chunkType) {
            try {
                return Optional.of(chunkType.getMethod("getBiomeShortArray"));
            } catch (NoSuchMethodException ignored) {
                return Optional.empty();
            }
        }
    };

    // No neighbor updates outside the selection, and no per-block client sync; EditJob sends finished chunks. The
    // physics mixins also keep written blocks from falling or flowing on their own.
    private static final int SILENT = 0;

    private WorldBlocks() {}

    static boolean busy(WorldServer world) {
        return world.captureBlockSnapshots || world.restoringBlockSnapshots;
    }

    static String blockCount(long count) {
        return count + (count == 1 ? " block" : " blocks");
    }

    static boolean inBounds(WorldServer world, BlockPos pos) {
        return pos.y >= 0 && pos.y < world.getHeight()
            && pos.x >= -30000000
            && pos.x < 30000000
            && pos.z >= -30000000
            && pos.z < 30000000;
    }

    /** A registered block variant other than air. */
    static boolean placeable(State state) {
        return state.block != null && state.metadata >= 0 && state.metadata <= 15 && state.block != Blocks.air;
    }

    /**
     * A block that Fill, Shape, Paint, and the terrain brushes can place everywhere. Blocks with block entities are
     * left out: their data, like a GregTech machine's type, cannot come from a material.
     */
    static boolean validPlacementMaterial(State state) {
        return placeable(state) && !hasTile(state);
    }

    /** Chests, machines, and other blocks that keep data in a block entity. */
    static boolean hasTile(State state) {
        return state.block.hasTileEntity(state.metadata);
    }

    /** Sand, gravel, and other blocks that fall when nothing holds them up. */
    static boolean loose(State state) {
        return state.block instanceof BlockFalling;
    }

    static boolean liquid(State state) {
        return state.block.getMaterial()
            .isLiquid();
    }

    /** Vanilla flowing water or lava as its still variant with the same level, so written liquid stays frozen. */
    static State still(State state) {
        if (state.block == Blocks.flowing_water) return new State(Blocks.water, state.metadata);
        if (state.block == Blocks.flowing_lava) return new State(Blocks.lava, state.metadata);
        return state;
    }

    /** Matches ground by material, like WorldEdit's natural-terrain filter, so modded stone and soil count too. */
    static boolean natural(State state) {
        return TerrainColumns.natural(state.block);
    }

    static State air() {
        return new State(Blocks.air, 0);
    }

    static State read(WorldServer world, BlockPos pos) {
        return read(world, pos, null);
    }

    /** Reuse a plain immutable state only after reading both block and metadata again. */
    static State read(WorldServer world, BlockPos pos, State hint) {
        Block block = world.getBlock(pos.x, pos.y, pos.z);
        int metadata = world.getBlockMetadata(pos.x, pos.y, pos.z);
        if (hint != null && hint.block == block && hint.metadata == metadata && hint.tile == null && hint.recoverable)
            return hint;
        return new State(block, metadata);
    }

    /** The block with its block entity's saved data, which history restores and Copy carries. */
    static State snapshot(WorldServer world, BlockPos pos) {
        return snapshot(world, pos, read(world, pos));
    }

    static State snapshot(WorldServer world, BlockPos pos, State state) {
        if (!hasTile(state)) return state;
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        if (tile == null) return state;
        NBTTagCompound data = new NBTTagCompound();
        try {
            tile.writeToNBT(data);
        } catch (RuntimeException exception) {
            Forma.LOG.warn("Could not save the block entity at {}", pos, exception);
            return new State(state.block, state.metadata, null, false);
        }
        return new State(state.block, state.metadata, data);
    }

    static byte[] pack(NBTTagCompound data) {
        try {
            return CompressedStreamTools.compress(data);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** The uncompressed size of a state's saved block entity data, or 0 without data. */
    static long dataSize(State state) {
        if (state.tile == null) return 0;
        try (DataOutputStream bytes = new DataOutputStream(OutputStream.nullOutputStream())) {
            CompressedStreamTools.write(state.tile, bytes);
            return bytes.size();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static NBTTagCompound unpack(byte[] data) {
        return unpack(data, false);
    }

    static NBTTagCompound unpack(byte[] data, boolean remote) {
        try {
            return CompressedStreamTools
                .func_152457_a(data, remote ? new NBTSizeTracker(2 * 1024 * 1024) : NBTSizeTracker.field_152451_a);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static State resolve(BlockVariant variant) {
        return new State(Block.getBlockFromName(variant.registry()), variant.metadata());
    }

    /**
     * Writes a block and, when the state carries saved data, its block entity. Returns what the world now holds, with
     * its block entity data. Replacing a chest or machine runs its breakBlock, which spills the inventory, so the
     * writing flag makes EditDropsMixin discard item spawns: the caller saved the data for undo. Clearing inventories
     * or removing the old entity first would miss mods that drop other state, and some breakBlock code needs the
     * entity.
     */
    static State write(EditJob job, WorldServer world, BlockPos pos, State before, State after, boolean recoloring) {
        return place(job, world, pos, before, after, false, recoloring);
    }

    static State restore(EditJob job, WorldServer world, BlockPos pos, State before, State after) {
        return place(job, world, pos, before, after, true, true);
    }

    private static State place(EditJob job, WorldServer world, BlockPos pos, State before, State after, boolean replay,
        boolean allowMultipart) {
        WorldEnvironment.writing(world, replay);
        try {
            TileEntity restored = null;
            if (after.tile != null) {
                restored = load(world, pos, after, allowMultipart);
                if (restored == null) return before;
            }
            if (before.block == after.block) {
                world.setBlockMetadataWithNotify(pos.x, pos.y, pos.z, after.metadata, SILENT);
            } else {
                world.setBlock(pos.x, pos.y, pos.z, after.block, after.metadata, SILENT);
            }
            State placed = read(world, pos, after);
            boolean placedTile = hasTile(placed);
            if (placedTile) {
                if (restored == null && before.block == after.block) {
                    restored = after.block.createTileEntity(world, after.metadata);
                }
                if (restored != null) {
                    world.setTileEntity(pos.x, pos.y, pos.z, restored);
                    world.markTileEntityChunkModified(pos.x, pos.y, pos.z, restored);
                    if (PartMaterials.MICRO.equals(Block.blockRegistry.getNameForObject(after.block)))
                        PartMaterials.join(restored);
                }
            }
            job.written(pos, hasTile(before) || hasTile(after));
            if (!placedTile) return placed;
        } catch (RuntimeException exception) {
            Forma.LOG.warn("Block update failed at {}", pos, exception);
            world.markBlockForUpdate(pos.x, pos.y, pos.z);
        } finally {
            WorldEnvironment.writing(null, false);
        }
        return snapshot(world, pos);
    }

    /** Loads data into the type owned by the destination block, before any world write. */
    private static TileEntity load(WorldServer world, BlockPos pos, State after, boolean allowMultipart) {
        if (PartMaterials.MICRO.equals(Block.blockRegistry.getNameForObject(after.block))) {
            // Only server-built recolors and saved history may construct a generated tile.
            if (!allowMultipart || !"savedMultipart".equals(after.tile.getString("id"))
                || PartMaterials.slots(PartMaterials.MICRO, after.tile)
                    .isEmpty())
                return null;
            TileEntity restored = PartMaterials.load(world, at(after.tile, pos));
            if (restored == null) return null;
            NBTTagCompound check = new NBTTagCompound();
            restored.writeToNBT(check);
            return check.equals(at(after.tile, pos)) ? restored : null;
        }
        TileEntity tile = after.block.createTileEntity(world, after.metadata);
        if (tile == null) return null;
        tile.setWorldObj(world);
        tile.xCoord = pos.x;
        tile.yCoord = pos.y;
        tile.zCoord = pos.z;
        NBTTagCompound blank = new NBTTagCompound();
        tile.writeToNBT(blank);
        if (!blank.hasKey("id", 8) || !blank.getString("id")
            .equals(after.tile.getString("id"))) return null;
        tile.readFromNBT(at(after.tile, pos));
        return tile;
    }

    private static NBTTagCompound at(NBTTagCompound saved, BlockPos pos) {
        NBTTagCompound data = (NBTTagCompound) saved.copy();
        data.setInteger("x", pos.x);
        data.setInteger("y", pos.y);
        data.setInteger("z", pos.z);
        return data;
    }

    /** The biome ID stored for a column, or -1 before the game assigns one. */
    static int biome(WorldServer world, int x, int z) {
        Chunk chunk = world.getChunkFromBlockCoords(x, z);
        int index = (z & 15) << 4 | x & 15;
        short[] extended = extendedBiomes(chunk);
        int id = extended == null ? chunk.getBiomeArray()[index] & 255 : extended[index] & 65535;
        return id == (extended == null ? 255 : 65535) ? -1 : id;
    }

    /** Stores a column biome and marks its chunk for saving. The edit job queues the client update. */
    static void setBiome(WorldServer world, int x, int z, int biome) {
        Chunk chunk = world.getChunkFromBlockCoords(x, z);
        int index = (z & 15) << 4 | x & 15;
        short[] extended = extendedBiomes(chunk);
        if (extended == null) chunk.getBiomeArray()[index] = (byte) biome;
        else extended[index] = (short) biome;
        chunk.setChunkModified();
    }

    private static short[] extendedBiomes(Chunk chunk) {
        Method access = EXTENDED_BIOMES.get(chunk.getClass())
            .orElse(null);
        if (access == null) return null;
        try {
            return (short[]) access.invoke(chunk);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not read the extended biome array", exception);
        }
    }

    /** Sends the sections with block or light changes to the players watching the chunk. */
    static void sendSections(WorldServer world, long chunkKey, int sections) {
        int chunkX = (int) chunkKey;
        int chunkZ = (int) (chunkKey >>> 32);
        // Unloaded since the write means its players unloaded it too, and reloading would generate it.
        if (!world.theChunkProviderServer.chunkExists(chunkX, chunkZ)) return;
        Chunk chunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        // Section packets leave stale block entities on the client and omit biome data.
        if ((sections & EditJob.FULL_CHUNK) != 0) {
            resendChunk(world, chunk);
            // Whole-chunk packets omit sections containing only air, even when they store light.
            int lightOnly = 0;
            ExtendedBlockStorage[] storage = chunk.getBlockStorageArray();
            for (int section = 0; section < storage.length; section++) {
                if (storage[section] != null && storage[section].isEmpty()) lightOnly |= 1 << section;
            }
            sections &= lightOnly;
            if (sections == 0) return;
        }
        Packet packet = null;
        for (Object entity : world.playerEntities) {
            EntityPlayerMP player = (EntityPlayerMP) entity;
            if (!world.getPlayerManager()
                .isPlayerWatchingChunk(player, chunkX, chunkZ)) continue;
            if (packet == null) packet = new S21PacketChunkData(chunk, false, sections);
            player.playerNetServerHandler.sendPacket(packet);
        }
    }

    /**
     * Block updates do not carry biomes, so resend whole chunks to the players that see them. Unloading first, as
     * when a player leaves view range, lets the client replace the chunk and its tile entities cleanly.
     */
    private static void resendChunk(WorldServer world, Chunk chunk) {
        Packet unload = null;
        Packet reload = null;
        for (Object entity : world.playerEntities) {
            EntityPlayerMP player = (EntityPlayerMP) entity;
            if (!world.getPlayerManager()
                .isPlayerWatchingChunk(player, chunk.xPosition, chunk.zPosition)) continue;
            if (unload == null) {
                unload = new S21PacketChunkData(chunk, true, 0);
                // The single-chunk packet treats a full update with no block sections as an unload.
                reload = new S26PacketMapChunkBulk(List.of(chunk));
            }
            player.playerNetServerHandler.sendPacket(unload);
            player.playerNetServerHandler.sendPacket(reload);
            for (TileEntity tile : chunk.chunkTileEntityMap.values()) {
                Packet packet = tile.getDescriptionPacket();
                if (packet != null) player.playerNetServerHandler.sendPacket(packet);
            }
        }
        // ForgeMultipart uses a separate description channel, outside the vanilla chunk packet.
        if (reload != null) for (TileEntity tile : chunk.chunkTileEntityMap.values()) {
            if (!PartMaterials.MICRO.equals(Block.blockRegistry.getNameForObject(tile.getBlockType()))) continue;
            try {
                PartMaterials.sync(world, tile);
            } catch (IllegalStateException unavailable) {
                Forma.LOG.warn(
                    "Could not resend ForgeMultipart data for chunk {}, {}",
                    chunk.xPosition,
                    chunk.zPosition,
                    unavailable);
                break;
            }
        }
    }

    static final class State {

        final Block block;
        final int metadata;
        /** Saved block entity data to restore with the block, or null for none or the block's default entity. */
        final NBTTagCompound tile;
        final boolean recoverable;

        State(Block block, int metadata) {
            this(block, metadata, null);
        }

        State(Block block, int metadata, NBTTagCompound tile) {
            this(block, metadata, tile, true);
        }

        private State(Block block, int metadata, NBTTagCompound tile, boolean recoverable) {
            this.block = block;
            this.metadata = metadata;
            this.tile = tile;
            this.recoverable = recoverable;
        }

        State withoutData() {
            return tile == null ? this : new State(block, metadata);
        }

        boolean same(State other) {
            return block == other.block && metadata == other.metadata;
        }

        boolean sameSaved(State other) {
            return same(other) && recoverable == other.recoverable && Objects.equals(tile, other.tile);
        }

        boolean matchesWorld(State expected) {
            return sameSaved(expected) || recoverable && expected.recoverable
                && tile == null
                && expected.tile == null
                && TerrainColumns.grassTransition(expected.block, expected.metadata, block, metadata);
        }

        boolean matchesPlacement(State desired, BlockPos pos) {
            return recoverable && (same(desired) || matchesWorld(desired))
                && (desired.tile == null || tile != null && tile.equals(at(desired.tile, pos)));
        }
    }

}
