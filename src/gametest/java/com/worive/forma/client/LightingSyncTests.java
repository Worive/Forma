package com.worive.forma.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.worive.forma.common.api.BuildRequest.Erase;
import com.worive.forma.common.api.BuildRequest.Fill;
import com.worive.forma.common.api.BuildRequest.Material;
import com.worive.forma.common.api.BuildRequest.Navigate;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.server.BlockEdits;
import com.worive.forma.server.EditJob;

@GameTestHolder(value = "forma", clientOnly = true)
public final class LightingSyncTests {

    @GameTest(timeoutTicks = 300)
    public static void removingTheLastBlockEntityKeepsTheChunkLoaded(GameTestHelper helper) {
        TestPos center = helper.absolute(0, 0, 0);
        int x = (center.x() & ~15) + 56;
        int z = (center.z() & ~15) + 8;
        int y = 96;
        WorldServer server = helper.getWorld();
        EditJob[] job = new EditJob[1];
        ExtendedBlockStorage[][] oldStorage = new ExtendedBlockStorage[1][];
        helper.afterTest(() -> {
            if (oldStorage[0] == null) return;
            var chunk = server.getChunkFromBlockCoords(x, z);
            System.arraycopy(oldStorage[0], 0, chunk.getBlockStorageArray(), 0, oldStorage[0].length);
            chunk.setChunkModified();
        });
        ClientTest.scenario(helper)
            .server("prepare a void chunk with one chest", () -> {
                var chunk = server.theChunkProviderServer.loadChunk(x >> 4, z >> 4);
                var storage = chunk.getBlockStorageArray();
                oldStorage[0] = storage.clone();
                for (int section = 0; section < storage.length; section++) storage[section] = null;
                server.setBlock(x, y, z, Blocks.chest);
                FormaUi.flyTo(server, x - 16.5, y + 2, z + 0.5, 0, 0);
            })
            .awaitClient("client sees the chest", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertEquals(Blocks.chest, world.getBlock(x, y, z), "chest arrived");
                helper.assertTrue(world.getTileEntity(x, y, z) != null, "client has the chest tile entity");
            })
            .server(
                "start erasing the chest",
                () -> job[0] = new BlockEdits()
                    .start(server, new Erase(List.of(), new BlockPos(x, y, z), 1, Erase.Mode.SINGLE, null)))
            .awaitServer("server removes the last block", () -> {
                BuildResult result = job[0].tick(server);
                helper.assertTrue(result != null, "erase is still in progress");
                helper.assertEquals(Blocks.air, server.getBlock(x, y, z), result.message());
                for (ExtendedBlockStorage section : server.getChunkFromBlockCoords(x, z)
                    .getBlockStorageArray()) {
                    helper.assertTrue(section == null || section.isEmpty(), "server chunk contains only air");
                }
            })
            .awaitClient("the empty chunk remains loaded without the chest", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertTrue(!(world.getChunkFromBlockCoords(x, z) instanceof EmptyChunk), "client chunk loaded");
                helper.assertEquals(Blocks.air, world.getBlock(x, y, z), "chest removed");
                helper.assertTrue(world.getTileEntity(x, y, z) == null, "client removed the chest tile entity");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 400)
    public static void roofSyncsSkylightBelowTheEditedSection(GameTestHelper helper) {
        TestPos center = helper.absolute(0, 0, 0);
        int x = center.x(), y = 96, z = center.z();
        int floorY = 88;
        int radius = 9;
        Cuboid roof = new Cuboid(new BlockPos(x - radius, y, z - radius), new BlockPos(x + radius, y, z + radius));
        WorldServer server = helper.getWorld();
        BlockEdits edits = new BlockEdits();
        EditJob[] job = new EditJob[1];
        BuildResult[] fill = new BuildResult[1];
        int[] skylight = new int[1];
        helper.afterTest(() -> {
            for (BlockPos pos : roof) server.setBlockToAir(pos.x, pos.y, pos.z);
            server.setBlockToAir(x, floorY, z);
        });
        ClientTest.scenario(helper)
            .server("build a marker beneath the future roof", () -> {
                for (int cx = (roof.min.x - 17) >> 4; cx <= (roof.max.x + 17) >> 4; cx++) {
                    for (int cz = (roof.min.z - 17) >> 4; cz <= (roof.max.z + 17) >> 4; cz++) {
                        server.theChunkProviderServer.loadChunk(cx, cz);
                    }
                }
                server.setBlock(x, floorY, z, Blocks.stone);
                FormaUi.flyTo(server, x + 7.5, floorY + 5, z + 0.5, 90, -25);
            })
            .awaitClient("the exposed marker section reached the client", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertEquals(Blocks.stone, world.getBlock(x, floorY, z), "marker arrived");
                helper
                    .assertEquals(15, world.getSavedLightValue(EnumSkyBlock.Sky, x, floorY + 1, z), "initial skylight");
            })
            .server("start Forma's roof fill", () -> {
                Material stone = new Material(new BlockVariant("minecraft:stone", 0), "Stone");
                job[0] = edits.start(server, new Fill(List.of(roof), stone));
            })
            .awaitServer("roof casts a shadow on the server", () -> {
                fill[0] = job[0].tick(server);
                helper.assertTrue(fill[0] != null, "fill is still in progress");
                helper.assertEquals(Blocks.stone, server.getBlock(x, y, z), fill[0].message());
                skylight[0] = server.getSavedLightValue(EnumSkyBlock.Sky, x, floorY + 1, z);
                helper.assertTrue(skylight[0] < 15, "server shadow");
            })
            .withinTicks(65)
            .awaitClient("client sees the shadow below the placed roof", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertEquals(Blocks.stone, world.getBlock(x, y, z), "roof arrived");
                helper.assertEquals(
                    skylight[0],
                    world.getSavedLightValue(EnumSkyBlock.Sky, x, floorY + 1, z),
                    "client shadow");
            })
            .capture("roof-skylight")
            .server(
                "undo the roof",
                () -> job[0] = edits.start(
                    server,
                    new Navigate(
                        fill[0].timeline()
                            .undoTarget())))
            .awaitServer("server restores skylight", () -> {
                BuildResult result = job[0].tick(server);
                helper.assertTrue(result != null, "undo is still in progress");
                helper.assertEquals(Blocks.air, server.getBlock(x, y, z), result.message());
                helper.assertEquals(15, server.getSavedLightValue(EnumSkyBlock.Sky, x, floorY + 1, z), "server sky");
            })
            .awaitClient("client restores skylight below the removed roof", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertEquals(Blocks.air, world.getBlock(x, y, z), "roof removed");
                helper.assertEquals(15, world.getSavedLightValue(EnumSkyBlock.Sky, x, floorY + 1, z), "client sky");
            })
            .succeed();
    }

    @GameTest(timeoutTicks = 300)
    public static void glowstoneSyncsLightAcrossChunkSections(GameTestHelper helper) {
        TestPos center = helper.absolute(0, 0, 0);
        int x = (center.x() & ~15) + 15;
        int y = 111;
        int z = center.z();
        BlockPos lamp = new BlockPos(x, y, z);
        WorldServer server = helper.getWorld();
        EditJob[] job = new EditJob[1];
        helper.afterTest(() -> server.setBlockToAir(x, y, z));
        ClientTest.scenario(helper)
            .server("fly to the lighting test area", () -> FormaUi.flyTo(server, x + 0.5, y + 5, z + 0.5, 0, 85))
            .awaitServer("player is watching both chunks", () -> {
                var player = (EntityPlayerMP) server.playerEntities.get(0);
                var manager = server.getPlayerManager();
                helper.assertTrue(manager.isPlayerWatchingChunk(player, x >> 4, z >> 4), "lamp chunk watched");
                helper
                    .assertTrue(manager.isPlayerWatchingChunk(player, (x + 1) >> 4, z >> 4), "neighbor chunk watched");
            })
            .awaitClient("both client chunks are loaded and dark", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertTrue(
                    !(world.getChunkFromBlockCoords(x, z) instanceof EmptyChunk)
                        && !(world.getChunkFromBlockCoords(x + 1, z) instanceof EmptyChunk),
                    "client chunks");
                helper
                    .assertEquals(0, world.getSavedLightValue(EnumSkyBlock.Block, x + 1, y, z), "initial block light");
                helper
                    .assertEquals(0, world.getSavedLightValue(EnumSkyBlock.Block, x, y + 1, z), "initial light above");
            })
            .server("start Forma's glowstone fill", () -> {
                for (int cx = (x - 17) >> 4; cx <= (x + 17) >> 4; cx++) {
                    for (int cz = (z - 17) >> 4; cz <= (z + 17) >> 4; cz++) {
                        server.theChunkProviderServer.loadChunk(cx, cz);
                    }
                }
                Material glowstone = new Material(new BlockVariant("minecraft:glowstone", 0), "Glowstone");
                job[0] = new BlockEdits().start(server, new Fill(List.of(new Cuboid(lamp, lamp)), glowstone));
            })
            .awaitServer("server relights adjacent sections", () -> {
                BuildResult result = job[0].tick(server);
                helper.assertTrue(result != null, "fill is still in progress");
                helper.assertEquals(Blocks.glowstone, server.getBlock(x, y, z), result.message());
                helper.assertEquals(
                    14,
                    server.getSavedLightValue(EnumSkyBlock.Block, x + 1, y, z),
                    "server light across chunk");
                helper.assertEquals(
                    14,
                    server.getSavedLightValue(EnumSkyBlock.Block, x, y + 1, z),
                    "server light up a section");
            })
            .withinTicks(65)
            .awaitClient("client receives neighbouring light", c -> {
                var world = Minecraft.getMinecraft().theWorld;
                helper.assertEquals(Blocks.glowstone, world.getBlock(x, y, z), "lamp arrived");
                helper.assertEquals(
                    14,
                    world.getSavedLightValue(EnumSkyBlock.Block, x + 1, y, z),
                    "client light across chunk");
                helper.assertEquals(
                    14,
                    world.getSavedLightValue(EnumSkyBlock.Block, x, y + 1, z),
                    "client light up a section");
            })
            .succeed();
    }
}
