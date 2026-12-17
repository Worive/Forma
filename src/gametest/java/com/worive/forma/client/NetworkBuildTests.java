package com.worive.forma.client;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;

/** Exercise the remote session protocol over the Forge connection instead of the local edit shortcut. */
@GameTestHolder(value = "forma", clientOnly = true)
public final class NetworkBuildTests {

    @GameTest(timeoutTicks = 900)
    public static void reserveAndUndo(GameTestHelper helper) {
        var origin = helper.absolute(1, 1, 1);
        BlockPos at = new BlockPos(origin.x(), origin.y(), origin.z());
        BlockPos middle = at.add(new BlockPos(1, 0, 0));
        var reserved = new BlockMask.Reserved(middle, middle);
        var mask = new BlockMask(
            false,
            List.of(),
            false,
            false,
            false,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            BlockMask.Face.ANY,
            false,
            BlockMask.Slope.ANY,
            null,
            List.of(reserved));
        var line = new Cuboid(at, at.add(new BlockPos(2, 0, 0)));
        var fill = new BuildRequest.Masked(
            new BuildRequest.Fill(
                List.of(line),
                new BuildRequest.Material(new BlockVariant("minecraft:stone", 0), "Stone")),
            mask);
        var session = new AtomicReference<RemoteWorldSession>();
        var reply = new AtomicReference<BuildResult>();
        helper.afterTest(
            () -> {
                for (BlockPos p : line) helper.getWorld()
                    .setBlockToAir(p.x, p.y, p.z);
            });
        ClientTest.scenario(helper)
            .server("creative player", () -> FormaUi.flyTo(helper.getWorld(), at.x + 1.5, at.y + 7, at.z + .5, 0, 90))
            .client("open network session", c -> {
                var remote = new RemoteWorldSession(Minecraft.getMinecraft());
                session.set(remote);
                c.afterTest(remote::close);
            })
            .awaitClient("server permits editing", c -> {
                var remote = session.get();
                remote.update();
                if (!remote.unavailable()
                    .isEmpty()) throw new AssertionError(remote.unavailable());
            })
            .client("submit masked fill", c -> submit(session.get(), fill, reply))
            .awaitClient("receive fill result", c -> receive(session.get(), reply))
            .server("reserved air survives", () -> {
                helper.assertBlockPresent(Blocks.stone, 1, 1, 1);
                helper.assertBlockPresent(Blocks.air, 2, 1, 1);
                helper.assertBlockPresent(Blocks.stone, 3, 1, 1);
            })
            .client(
                "undo over the network",
                c -> submit(
                    session.get(),
                    new BuildRequest.Navigate(
                        reply.get()
                            .timeline()
                            .undoTarget()),
                    reply))
            .awaitClient("undo confirmed", c -> receive(session.get(), reply))
            .server(
                "clear both ends",
                () -> { for (int i = 1; i <= 3; i++) helper.assertBlockPresent(Blocks.air, i, 1, 1); })
            .succeed();
    }

    private static void submit(RemoteWorldSession session, BuildRequest request, AtomicReference<BuildResult> reply) {
        reply.set(null);
        if (!session.submit(request, reply::set, () -> { throw new AssertionError("Network transfer failed"); }))
            throw new AssertionError(session.unavailable());
    }

    private static void receive(RemoteWorldSession session, AtomicReference<BuildResult> reply) {
        session.update();
        var result = reply.get();
        if (result == null) throw new AssertionError("Waiting for response");
        if (result.outcome() != BuildResult.Outcome.COMPLETED) throw new AssertionError(result.message());
    }
}
