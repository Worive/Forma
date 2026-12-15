package com.worive.forma.client.integrated;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import com.worive.forma.Forma;
import com.worive.forma.common.api.WorldControlBackend;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.server.ViewChunks;
import com.worive.forma.server.WorldEnvironment;

import cpw.mods.fml.common.FMLCommonHandler;

/** Runs work on the private integrated server and delivers completion on the client tick. */
public final class IntegratedWorldSession implements WorldControlBackend {

    private static final AtomicReference<Request> QUEUED = new AtomicReference<>();

    private final Minecraft game;
    private final World clientWorld;
    private Request pending;

    public IntegratedWorldSession(Minecraft game) {
        this.game = game;
        this.clientWorld = game.theWorld;
    }

    boolean available() {
        return editableServer() != null;
    }

    @Override
    public boolean idle() {
        return pending == null;
    }

    @Override
    public boolean busy() {
        return pending != null && !pending.replaceable;
    }

    private IntegratedServer editableServer() {
        if (game.theWorld != clientWorld || !game.isSingleplayer()
            || game.thePlayer == null
            || !game.thePlayer.capabilities.isCreativeMode) return null;
        IntegratedServer server = game.getIntegratedServer();
        return server == null || server.getPublic() ? null : server;
    }

    @Override
    public String controlsUnavailable() {
        if (!available()) return "Requires private Creative singleplayer";
        return clientWorld.provider.dimensionId == 0 ? "" : "Available in the Overworld";
    }

    @Override
    public boolean submit(Change change, boolean refresh, Consumer<WorldProperties> complete, Runnable failed) {
        return submit(world -> WorldEnvironment.apply(world, change), complete, failed, refresh);
    }

    /** A replaceable read may be superseded, in which case its client callback is discarded. */
    <T> boolean submit(Function<WorldServer, T> operation, Consumer<T> complete, Runnable failed, boolean replaceable) {
        return enqueue(operation, complete, failed, replaceable, null);
    }

    /** A null result keeps the operation queued for the next server tick. */
    <T> boolean submitTicks(Function<WorldServer, T> operation, Supplier<T> stopped, Consumer<T> complete,
        Runnable failed) {
        return enqueue(operation, complete, failed, false, stopped);
    }

    private <T> boolean enqueue(Function<WorldServer, T> operation, Consumer<T> complete, Runnable failed,
        boolean replaceable, Supplier<T> stopped) {
        IntegratedServer server = editableServer();
        if (server == null || busy()) return false;
        Request request = new Request(
            server,
            game.thePlayer.getCommandSenderName(),
            game.thePlayer.getEntityId(),
            clientWorld.provider.dimensionId,
            world -> callback(operation.apply(world), complete),
            stopped == null ? null : () -> callback(stopped.get(), complete),
            failed,
            replaceable);
        // A write can replace a queued snapshot, or follow it if the server already took it.
        if (!(pending != null && QUEUED.compareAndSet(pending, request)) && !QUEUED.compareAndSet(null, request)) {
            return false;
        }
        pending = request;
        return true;
    }

    private static <T> Runnable callback(T result, Consumer<T> complete) {
        return result == null ? null : () -> complete.accept(result);
    }

    public void update() {
        if (pending != null && pending.done.isDone()) {
            Runnable callback = pending.done.getNow(null);
            if (callback == null) pending.failed.run();
            else callback.run();
            pending = null;
        }
    }

    boolean canStopTicks() {
        return pending != null && pending.stopped != null && !pending.stopRequested && !pending.done.isDone();
    }

    boolean stopTicks() {
        if (!canStopTicks()) return false;
        pending.stopRequested = true;
        return true;
    }

    private static volatile List<ChunkCoordIntPair> cameras = List.of();
    private static final ViewChunks WATCHES = new ViewChunks();

    public static void views(List<ChunkCoordIntPair> centers) {
        cameras = centers;
    }

    public void close() {
        cameras = List.of();
        if (pending == null) return;
        pending.cancelled = true;
        // Only the server thread may finalize an edit that has already written blocks.
        if (pending.stopped == null) QUEUED.compareAndSet(pending, null);
    }

    /** Server thread only: whether the owner was last set to pass through blocks for the editor camera. */
    private static boolean ownerClipping;

    /** Lets the owner pass through blocks while the editor carries them with its camera. */
    public static void serverTick(boolean editing) {
        if (editing || ownerClipping) {
            if (FMLCommonHandler.instance()
                .getMinecraftServerInstance() instanceof IntegratedServer server) {
                editing = editing && !server.getPublic();
                EntityPlayerMP owner = server.getConfigurationManager()
                    .func_152612_a(server.getServerOwner());
                editing = editing && owner != null && owner.theItemInWorldManager.isCreative();
                if (owner != null) owner.noClip = editing;
                WATCHES.update(owner, editing ? cameras : List.of());
            }
            ownerClipping = editing;
        }
        serverTick();
    }

    private static void serverTick() {
        Request request = QUEUED.get();
        if (request == null) return;
        if (request.stopped == null && !QUEUED.compareAndSet(request, null)) return;

        Runnable result = null;
        boolean resume = false;
        try {
            WorldServer world = request.world();
            if (request.stopRequested && request.stopped != null) {
                result = request.stopped.get();
            } else if (world != null) {
                result = request.operation.apply(world);
                resume = result == null && request.stopped != null;
            } else if (request.stopped != null) {
                result = request.stopped.get();
            }
        } catch (RuntimeException exception) {
            Forma.LOG.warn("Could not complete the world edit", exception);
            if (request.stopped != null) result = request.stopped.get();
        } finally {
            if (resume && request.cancelled) {
                result = request.stopped.get();
                resume = false;
            }
            if (!resume) {
                QUEUED.compareAndSet(request, null);
                request.done.complete(result);
            }
        }
    }

    private static final class Request {

        final IntegratedServer server;
        final String owner;
        final int playerId;
        final int dimension;
        final Function<WorldServer, Runnable> operation;
        final CompletableFuture<Runnable> done = new CompletableFuture<>();

        final Supplier<Runnable> stopped;
        final Runnable failed;
        final boolean replaceable;
        volatile boolean cancelled;
        volatile boolean stopRequested;

        Request(IntegratedServer server, String owner, int playerId, int dimension,
            Function<WorldServer, Runnable> operation, Supplier<Runnable> stopped, Runnable failed,
            boolean replaceable) {
            this.server = server;
            this.owner = owner;
            this.playerId = playerId;
            this.dimension = dimension;
            this.operation = operation;
            this.stopped = stopped;
            this.failed = failed;
            this.replaceable = replaceable;
        }

        WorldServer world() {
            if (cancelled || server != FMLCommonHandler.instance()
                .getMinecraftServerInstance() || server.getPublic() || !owner.equalsIgnoreCase(server.getServerOwner()))
                return null;
            EntityPlayerMP player = server.getConfigurationManager()
                .func_152612_a(owner);
            return player != null && player.dimension == dimension
                && player.getEntityId() == playerId
                && player.theItemInWorldManager.isCreative() ? player.getServerForPlayer() : null;
        }
    }
}
