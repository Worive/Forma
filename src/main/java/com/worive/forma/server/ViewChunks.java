package com.worive.forma.server;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/** Additional vanilla chunk watches for one editor. All access is on the server thread. */
public final class ViewChunks {

    private static final Map<EntityPlayerMP, ViewChunks> ACTIVE = new HashMap<>();

    public static boolean tracked(EntityPlayerMP player) {
        return ACTIVE.containsKey(player);
    }

    /** Transfer a departing vanilla watch directly to a pane without an unload/reload round trip. */
    public static boolean keep(EntityPlayerMP player, ChunkCoordIntPair pos) {
        ViewChunks tracker = ACTIVE.get(player);
        if (tracker == null) return false;
        for (ChunkCoordIntPair center : tracker.centers) {
            if (Math.abs(pos.chunkXPos - center.chunkXPos) > tracker.radius
                || Math.abs(pos.chunkZPos - center.chunkZPos) > tracker.radius) continue;
            if (tracker.extra.add(pos)) tracker.lighting.addLast(pos);
            return true;
        }
        return false;
    }

    public static void restore(EntityPlayerMP player, List<ChunkCoordIntPair> queued) {
        ViewChunks tracker = ACTIVE.get(player);
        if (tracker == null) return;
        Set<ChunkCoordIntPair> retained = new HashSet<>(player.loadedChunks);
        for (ChunkCoordIntPair pos : queued) {
            if (tracker.extra.contains(pos) && retained.add(pos)) player.loadedChunks.add(pos);
        }
    }

    public static void detach(EntityPlayerMP player) {
        ViewChunks tracker = ACTIVE.get(player);
        if (tracker != null) tracker.clear();
    }

    private final ArrayDeque<ChunkCoordIntPair> lighting = new ArrayDeque<>();
    private final Set<ChunkCoordIntPair> extra = new HashSet<>();
    private final Set<ChunkCoordIntPair> pending = new LinkedHashSet<>();
    private List<ChunkCoordIntPair> centers = List.of();
    private EntityPlayerMP owner;
    private PlayerManager manager;
    private int x;
    private int z;
    private int radius;

    public void update(EntityPlayerMP player, List<ChunkCoordIntPair> views) {
        PlayerManager next = player == null ? null
            : player.getServerForPlayer()
                .getPlayerManager();
        if (owner != player || manager != next || views.isEmpty()) clear();
        if (player == null || views.isEmpty()) return;
        // Match PlayerManager's cast before shifting, including for negative coordinates.
        int px = (int) player.managedPosX >> 4;
        int pz = (int) player.managedPosZ >> 4;
        if (owner == null || x != px || z != pz || radius != next.playerViewRadius || !centers.equals(views)) {
            owner = player;
            ACTIVE.put(player, this);
            manager = next;
            x = px;
            z = pz;
            radius = next.playerViewRadius;
            centers = views;
            rebuild();
        }
        // Bound new requests per tick, interleaving the cameras from their centers outwards.
        Iterator<ChunkCoordIntPair> iterator = pending.iterator();
        for (int i = 0; i < 8 && iterator.hasNext(); i++) {
            ChunkCoordIntPair pos = iterator.next();
            iterator.remove();
            manager.getOrCreateChunkWatcher(pos.chunkXPos, pos.chunkZPos, true)
                .addPlayer(owner);
            extra.add(pos);
            lighting.addLast(pos);
        }
        prepareChunks(player.getServerForPlayer());
    }

    // Outside the player tick radius new chunks never finish lighting, so vanilla won't send them.
    // Run only the chunk readiness step, without extending random block ticks or mob spawning.
    private void prepareChunks(WorldServer world) {
        int work = Math.min(8, lighting.size());
        for (int i = 0; i < work; i++) {
            ChunkCoordIntPair pos = lighting.removeFirst();
            if (!extra.contains(pos)) continue;
            int cx = pos.chunkXPos;
            int cz = pos.chunkZPos;
            if (world.theChunkProviderServer.chunkExists(cx, cz)) {
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (chunk.func_150802_k()) continue;
                if (chunk.isTerrainPopulated
                    && world.checkChunksExist(cx * 16 - 1, 0, cz * 16 - 1, cx * 16 + 16, 63, cz * 16 + 16)) {
                    chunk.func_150804_b(false);
                    if (chunk.func_150802_k()) continue;
                }
            }
            lighting.addLast(pos);
        }
    }

    private boolean vanilla(ChunkCoordIntPair pos) {
        return Math.abs(pos.chunkXPos - x) <= radius && Math.abs(pos.chunkZPos - z) <= radius;
    }

    private void rebuild() {
        pending.clear();
        for (int r = 0; r <= radius; r++) {
            for (ChunkCoordIntPair center : centers) {
                for (int i = -r; i <= r; i++) {
                    request(center, i, -r);
                    if (r > 0) request(center, i, r);
                    if (Math.abs(i) < r) {
                        request(center, -r, i);
                        request(center, r, i);
                    }
                }
            }
        }
        extra.removeIf(pos -> {
            if (pending.remove(pos)) return false;
            if (!vanilla(pos)) unwatch(pos);
            return true;
        });
    }

    private void request(ChunkCoordIntPair center, int dx, int dz) {
        ChunkCoordIntPair pos = new ChunkCoordIntPair(center.chunkXPos + dx, center.chunkZPos + dz);
        if (!vanilla(pos)) pending.add(pos);
    }

    private void unwatch(ChunkCoordIntPair pos) {
        PlayerManager.PlayerInstance watcher = manager.getOrCreateChunkWatcher(pos.chunkXPos, pos.chunkZPos, false);
        if (watcher != null) watcher.removePlayer(owner);
    }

    public void clear() {
        if (owner == null) return;
        ACTIVE.remove(owner);
        x = (int) owner.managedPosX >> 4;
        z = (int) owner.managedPosZ >> 4;
        radius = manager.playerViewRadius;
        for (ChunkCoordIntPair pos : extra) {
            if (manager != owner.getServerForPlayer()
                .getPlayerManager() || !vanilla(pos)) unwatch(pos);
        }
        lighting.clear();
        extra.clear();
        pending.clear();
        centers = List.of();
        manager = null;
        owner = null;
    }
}
