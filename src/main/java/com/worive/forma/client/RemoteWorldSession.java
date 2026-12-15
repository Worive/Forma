package com.worive.forma.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;

import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.common.api.EditCodec;
import com.worive.forma.common.api.WorldControlBackend;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.network.EditNetwork;
import com.worive.forma.network.EditNetwork.Frame;
import com.worive.forma.network.EditNetwork.Transfer;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.relauncher.Side;

final class RemoteWorldSession implements BuildBackend, WorldControlBackend {

    private static final long QUERY_INTERVAL = TimeUnit.SECONDS.toNanos(3);
    private static final long RESPONSE_TIMEOUT = TimeUnit.SECONDS.toNanos(30);
    private static final byte[] EMPTY = new byte[0];
    private static volatile NetworkManager compatible;
    private static volatile RemoteWorldSession current;
    private static int nextSession;

    private final Minecraft game;
    private final World world;
    private final NetHandlerPlayClient handler;
    private final int playerId;
    private final int session = ++nextSession;
    private final ArrayBlockingQueue<Frame> inbox = new ArrayBlockingQueue<>(384);
    private final Transfer transfer = new Transfer();
    private int sequence;
    private int query;
    private long nextQuery;
    private long buildDeadline;
    private long snapshotDeadline;
    private boolean ready;
    private boolean allowed;
    private boolean stopping;
    private BuildTimeline timeline = BuildTimeline.EMPTY;
    private Progress progress;
    private Pending<BuildResult> build;
    private Pending<WorldProperties> snapshot;
    private BuildResult localResult;
    private boolean refresh;

    static void register() {
        EditNetwork.registerClient((handler, frame) -> {
            RemoteWorldSession session = current;
            if (session != null && handler == session.handler && frame.valid() && frame.session == session.session) {
                session.inbox.offer(frame);
            }
        });
        FMLCommonHandler.instance()
            .bus()
            .register(new Channels());
    }

    public static final class Channels {

        @SubscribeEvent
        public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
            if (event.side != Side.CLIENT || !event.registrations.contains(EditNetwork.CHANNEL)) return;
            if ("REGISTER".equals(event.operation)) compatible = event.manager;
            else if (compatible == event.manager) compatible = null;
        }

        @SubscribeEvent
        public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            if (compatible == event.manager) compatible = null;
        }
    }

    RemoteWorldSession(Minecraft game) {
        this.game = game;
        world = game.theWorld;
        handler = game.getNetHandler();
        playerId = game.thePlayer.getEntityId();
        current = this;
    }

    boolean matchesPlayer() {
        return game.thePlayer != null && playerId == game.thePlayer.getEntityId();
    }

    private List<ChunkCoordIntPair> sentViews = List.of();
    private int heartbeat;

    void views(List<ChunkCoordIntPair> centers) {
        if (!ready || !allowed || handler == null || handler.getNetworkManager() != compatible) return;
        if (sentViews.equals(centers) && (centers.isEmpty() || --heartbeat > 0)) return;
        if (send(EditNetwork.VIEWS, ++sequence, out -> {
            for (ChunkCoordIntPair pos : centers) {
                out.writeInt(pos.chunkXPos);
                out.writeInt(pos.chunkZPos);
            }
        })) {
            sentViews = centers;
            heartbeat = 40;
        }
    }

    void close() {
        if (current == this) current = null;
    }

    void update() {
        long now = System.nanoTime();
        transfer.expire();
        for (int i = 0; i < 384; i++) {
            Frame frame = inbox.poll();
            if (frame == null) break;
            if (build != null && frame.type == EditNetwork.RESULT && frame.request == build.id()) {
                buildDeadline = now + RESPONSE_TIMEOUT;
            }
            DataInputStream in = transfer.accept(frame);
            if (in == null) continue;
            try {
                receive(frame, in, now);
            } catch (IOException | RuntimeException exception) {
                if (build != null && build.id() == frame.request) finishBuild(null);
                if (snapshot != null && snapshot.id() == frame.request) finishSnapshot(null);
            }
        }
        if (build != null && localResult != null) {
            BuildResult result = localResult;
            localResult = null;
            finishBuild(result);
        }
        if (build != null && now - buildDeadline >= 0) {
            EditNetwork.sendToServer(EditNetwork.STOP, session, build.id(), EMPTY);
            finishBuild(null);
        }
        if (snapshot != null && now - snapshotDeadline >= 0) finishSnapshot(null);
        if (handler == null || handler.getNetworkManager() != compatible
            || !idle()
            || nextQuery != 0 && now - nextQuery < 0) return;
        nextQuery = now + QUERY_INTERVAL;
        query = ++sequence;
        send(EditNetwork.OPEN, query, out -> {
            out.writeInt(world.provider.dimensionId);
            out.writeInt(playerId);
        });
    }

    private void receive(Frame frame, DataInputStream in, long now) throws IOException {
        if (frame.type == EditNetwork.READY && frame.request == query) {
            ready = true;
            allowed = in.readBoolean();
        } else if (build != null && frame.request == build.id()) {
            switch (frame.type) {
                case EditNetwork.PROGRESS -> {
                    progress = in.readBoolean() ? new Progress(in.readLong(), in.readLong()) : null;
                    buildDeadline = now + RESPONSE_TIMEOUT;
                }
                case EditNetwork.RESULT -> finishBuild(new EditCodec.Reader(in).result());
                case EditNetwork.ERROR -> finishBuild(blocked(in.readUTF()));
            }
        } else if (snapshot != null && frame.request == snapshot.id()) {
            if (frame.type == EditNetwork.SNAPSHOT) finishSnapshot(new EditCodec.Reader(in).properties());
            else if (frame.type == EditNetwork.ERROR) finishSnapshot(null);
        }
    }

    @Override
    public String unavailable() {
        if (handler == null || handler.getNetworkManager() != compatible) return "Requires Forma on the server";
        if (!ready) return "Waiting for Forma on the server";
        if (!allowed || !game.thePlayer.capabilities.isCreativeMode) return "Forma requires a Creative operator";
        return "";
    }

    @Override
    public String controlsUnavailable() {
        String reason = unavailable();
        if (!reason.isEmpty()) return reason;
        return world.provider.dimensionId == 0 ? "" : "Available in the Overworld";
    }

    @Override
    public boolean busy() {
        return build != null || snapshot != null && !refresh;
    }

    @Override
    public boolean idle() {
        return build == null && snapshot == null;
    }

    @Override
    public List<Biome> biomes() {
        List<Biome> biomes = new ArrayList<>();
        for (BiomeGenBase biome : BiomeGenBase.getBiomeGenArray()) {
            if (biome != null) biomes.add(new Biome(biome.biomeID, biome.biomeName));
        }
        return biomes;
    }

    @Override
    public Progress progress() {
        return progress;
    }

    @Override
    public boolean canStop() {
        return build != null && localResult == null && !stopping;
    }

    @Override
    public boolean stop() {
        if (!canStop()) return false;
        EditNetwork.sendToServer(EditNetwork.STOP, session, build.id(), EMPTY);
        stopping = true;
        return true;
    }

    @Override
    public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
        if (!unavailable().isEmpty() || busy()) return false;
        build = new Pending<>(++sequence, complete, failed);
        buildDeadline = System.nanoTime() + RESPONSE_TIMEOUT;
        if (!send(EditNetwork.BUILD, build.id(), out -> new EditCodec.Writer(out).request(request))) {
            localResult = blocked("Edit exceeds Forma's network limit");
        }
        return true;
    }

    @Override
    public boolean submit(Change change, boolean refresh, Consumer<WorldProperties> complete, Runnable failed) {
        if (!controlsUnavailable().isEmpty() || !idle()) return false;
        int id = ++sequence;
        if (!send(EditNetwork.PROPERTIES, id, out -> {
            out.writeInt(change.time());
            out.writeByte(
                change.operation()
                    .ordinal());
            out.writeInt(change.value());
        })) return false;
        snapshot = new Pending<>(id, complete, failed);
        this.refresh = refresh;
        snapshotDeadline = System.nanoTime() + RESPONSE_TIMEOUT;
        return true;
    }

    private boolean send(int type, int id, EditNetwork.Encode encode) {
        try {
            EditNetwork.sendToServer(type, session, id, EditNetwork.encode(encode));
            return true;
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    private BuildResult blocked(String reason) {
        return new BuildResult(reason, timeline, null, false, BuildResult.Outcome.BLOCKED);
    }

    private void finishBuild(BuildResult result) {
        Pending<BuildResult> completion = build;
        build = null;
        progress = null;
        stopping = false;
        if (result != null) timeline = result.timeline();
        completion.finish(result);
    }

    private void finishSnapshot(WorldProperties result) {
        Pending<WorldProperties> completion = snapshot;
        snapshot = null;
        completion.finish(result);
    }

    private record Pending<T> (int id, Consumer<T> complete, Runnable failed) {

        void finish(T result) {
            if (result == null) failed.run();
            else complete.accept(result);
        }
    }
}
