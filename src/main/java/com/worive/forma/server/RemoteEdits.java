package com.worive.forma.server;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;

import com.worive.forma.Forma;
import com.worive.forma.common.api.BuildBackend.Progress;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.EditCodec;
import com.worive.forma.common.api.WorldControlBackend.Change;
import com.worive.forma.common.api.WorldControlBackend.Operation;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.network.EditNetwork;
import com.worive.forma.network.EditNetwork.Frame;
import com.worive.forma.network.EditNetwork.Transfer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class RemoteEdits {

    private final Map<NetHandlerPlayServer, Connection> connections = new ConcurrentHashMap<>();
    private Active active;

    public void receive(NetHandlerPlayServer handler, Frame frame) {
        if (handler == null || !frame.valid()
            || frame.type < EditNetwork.OPEN
            || frame.type > EditNetwork.PROPERTIES && frame.type != EditNetwork.VIEWS) return;
        connections.computeIfAbsent(handler, Connection::new).inbox.offer(frame);
    }

    @SubscribeEvent
    public void logout(PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP player) {
            Connection connection = connections.remove(player.playerNetServerHandler);
            if (connection != null) connection.release();
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = FMLCommonHandler.instance()
            .getMinecraftServerInstance();
        if (server == null) return;
        // A server-wide slot keeps separate editors from multiplying the edit tick budget or interleaving writes.
        if (active != null && !active.current(server)) active.abandoned = true;
        connections.entrySet()
            .removeIf(entry -> {
                if (entry.getValue()
                    .connected(server)) return false;
                entry.getValue()
                    .release();
                return true;
            });
        for (Connection connection : connections.values()) {
            connection.transfer.expire();
            connection.tickViews(server);
            for (int i = 0; i < 64; i++) {
                Frame frame = connection.inbox.poll();
                if (frame == null) break;
                if (connection.handle(server, frame)) break;
            }
        }
        if (active == null) return;
        if (active.abandoned || active.stop || !allowed(active.connection.player())) active.job.requestStop(null);
        BuildResult result = active.job.tick(active.world);
        if (result != null) {
            finish(result, !active.abandoned);
        } else if (!active.abandoned) {
            Progress progress = active.job.progress();
            long now = System.nanoTime();
            if (active.lastUpdate == 0 || now - active.lastUpdate >= TimeUnit.SECONDS.toNanos(1)
                || !Objects.equals(progress, active.progress)
                    && now - active.lastUpdate >= TimeUnit.MILLISECONDS.toNanos(250)) {
                active.progress = progress;
                active.lastUpdate = now;
                send(active.connection, EditNetwork.PROGRESS, active.request, out -> {
                    out.writeBoolean(progress != null);
                    if (progress != null) {
                        out.writeLong(progress.visited());
                        out.writeLong(progress.total());
                    }
                });
            }
        }
    }

    private static boolean allowed(EntityPlayerMP player) {
        return player.theItemInWorldManager.isCreative() && player.canCommandSenderUseCommand(2, "forma");
    }

    private void finish(BuildResult result, boolean reply) {
        Active completed = active;
        active = null;
        if (!reply) return;
        Connection connection = completed.connection;
        if (!allowed(connection.player())) {
            result = new BuildResult(
                "Forma requires a Creative operator",
                result.timeline(),
                null,
                result.placementChanged(),
                result.placementChanged() ? BuildResult.Outcome.PARTIAL : BuildResult.Outcome.BLOCKED);
        }
        sendResult(connection, completed.request, result);
    }

    private static void sendResult(Connection connection, int request, BuildResult result) {
        if (send(connection, EditNetwork.RESULT, request, out -> new EditCodec.Writer(out).result(result))) return;
        BuildResult smaller = new BuildResult(
            "Clipboard exceeds Forma's network limit",
            result.timeline(),
            null,
            result.placementChanged(),
            BuildResult.Outcome.BLOCKED);
        if (!send(connection, EditNetwork.RESULT, request, out -> new EditCodec.Writer(out).result(smaller))) {
            error(connection, request, "Edit result exceeds Forma's network limit");
        }
    }

    private static void error(Connection connection, int request, String reason) {
        send(connection, EditNetwork.ERROR, request, out -> out.writeUTF(reason));
    }

    private static boolean send(Connection connection, int type, int request, EditNetwork.Encode encode) {
        try {
            EditNetwork.sendTo(connection.player(), type, connection.session, request, EditNetwork.encode(encode));
            return true;
        } catch (IOException | RuntimeException exception) {
            if (!(exception instanceof IOException)) Forma.LOG.warn("Could not send Forma response", exception);
            return false;
        }
    }

    private final class Connection {

        final NetHandlerPlayServer handler;
        final ArrayBlockingQueue<Frame> inbox = new ArrayBlockingQueue<>(384);
        final Transfer transfer = new Transfer();
        BlockEdits edits;
        WorldServer world;
        int session;
        int playerId;
        final ViewChunks watches = new ViewChunks();
        // Remember validated centers so a hidden camera can return after its chunks unload.
        final LinkedHashSet<ChunkCoordIntPair> visited = new LinkedHashSet<>();
        List<ChunkCoordIntPair> views = List.of();
        int remaining;

        void tickViews(MinecraftServer server) {
            if (views.isEmpty()) return;
            if (--remaining <= 0 || !current(server) || !allowed(player())) {
                views = List.of();
                watches.clear();
            } else watches.update(player(), views);
        }

        private void views(DataInputStream in) throws IOException {
            if (!allowed(player()) || in.available() > 32 || in.available() % 8 != 0) return;
            List<ChunkCoordIntPair> next = new ArrayList<>();
            while (in.available() > 0) {
                int x = in.readInt();
                int z = in.readInt();
                // Only extend the view from chunks the server has already delivered to this editor.
                ChunkCoordIntPair center = new ChunkCoordIntPair(x, z);
                if (!visited.remove(center) && !world.getPlayerManager()
                    .isPlayerWatchingChunk(player(), x, z)) continue;
                visited.add(center);
                if (visited.size() > 256) visited.remove(
                    visited.iterator()
                        .next());
                next.add(center);
            }
            views = next;
            remaining = 120;
            if (views.isEmpty()) watches.clear();
        }

        Connection(NetHandlerPlayServer handler) {
            this.handler = handler;
        }

        EntityPlayerMP player() {
            return handler.playerEntity;
        }

        boolean connected(MinecraftServer server) {
            EntityPlayerMP player = player();
            return player != null && server.getConfigurationManager().playerEntityList.contains(player);
        }

        boolean current(MinecraftServer server) {
            return connected(server) && world == player().getServerForPlayer() && playerId == player().getEntityId();
        }

        /** Consumes at most one full request per player per tick. */
        boolean handle(MinecraftServer server, Frame frame) {
            if (frame.type != EditNetwork.OPEN && (frame.session != session || !current(server))) return false;
            if (frame.type == EditNetwork.BUILD && !allowed(player())) {
                error(this, frame.request, "Forma requires a Creative operator");
                inbox.clear();
                return true;
            }
            DataInputStream in = transfer.accept(frame);
            if (in == null) return false;
            try {
                switch (frame.type) {
                    case EditNetwork.OPEN -> open(server, frame, in);
                    case EditNetwork.BUILD -> build(frame.request, in);
                    case EditNetwork.STOP -> {
                        if (in.available() == 0 && active != null
                            && active.connection == this
                            && active.request == frame.request) active.stop = true;
                    }
                    case EditNetwork.VIEWS -> views(in);
                    case EditNetwork.PROPERTIES -> properties(frame.request, in);
                    default -> throw new IOException("Unknown Forma request");
                }
            } catch (IOException | RuntimeException exception) {
                if (frame.type != EditNetwork.OPEN) error(this, frame.request, "Invalid Forma request");
            }
            return true;
        }

        private void release() {
            if (active != null && active.connection == this) {
                active.abandoned = true;
                active.job.requestStop(null);
            }
            if (edits != null) edits.release();
        }

        private void open(MinecraftServer server, Frame frame, DataInputStream in) throws IOException {
            EntityPlayerMP player = player();
            if (in.readInt() != player.dimension || in.readInt() != player.getEntityId() || in.available() != 0) return;
            if (session != frame.session || !current(server)) {
                release();
                watches.clear();
                visited.clear();
                views = List.of();
                session = frame.session;
                world = player.getServerForPlayer();
                playerId = player.getEntityId();
                edits = new BlockEdits(
                    player.getUniqueID()
                        .toString());
            }
            send(this, EditNetwork.READY, frame.request, out -> out.writeBoolean(allowed(player)));
        }

        private void build(int request, DataInputStream in) throws IOException {
            if (active != null) {
                sendResult(
                    this,
                    request,
                    new BuildResult(
                        "Another Forma edit is running",
                        edits.timeline(),
                        null,
                        false,
                        BuildResult.Outcome.BLOCKED));
                return;
            }
            var edit = new EditCodec.Reader(in).request();
            if (in.available() != 0) throw new IOException("Trailing edit data");
            active = new Active(this, request, edits.start(world, edit, true));
        }

        private void properties(int request, DataInputStream in) throws IOException {
            int time = in.readInt();
            int operation = in.readUnsignedByte();
            int value = in.readInt();
            if (operation >= Operation.values().length || in.available() != 0)
                throw new IOException("Invalid operation");
            if (!allowed(player()) || world.provider.dimensionId != 0) {
                error(this, request, "World Properties requires a Creative operator in the Overworld");
                return;
            }
            WorldProperties properties = WorldEnvironment
                .apply(world, new Change(time, Operation.values()[operation], value));
            send(this, EditNetwork.SNAPSHOT, request, out -> new EditCodec.Writer(out).properties(properties));
        }
    }

    private static final class Active {

        final Connection connection;
        final int request;
        final EditJob job;
        final WorldServer world;
        final int session;
        boolean stop;
        boolean abandoned;
        Progress progress;
        long lastUpdate;

        Active(Connection connection, int request, EditJob job) {
            this.connection = connection;
            this.request = request;
            this.job = job;
            world = connection.world;
            session = connection.session;
        }

        boolean current(MinecraftServer server) {
            return connection.session == session && connection.current(server);
        }
    }
}
