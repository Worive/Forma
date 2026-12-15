package com.worive.forma.client;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldSettings.GameType;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;

@GameTestHolder(value = "forma", clientOnly = true)
public final class CreativeAccessTests {

    @GameTest(timeoutTicks = 1200)
    public static void workspaceClosesOutsideCreative(GameTestHelper helper) {
        TestPos feet = helper.absolute(1, 1, 0);
        int[] pressedAt = new int[1];
        ClientTest.scenario(helper)
            .server("start in Creative", () -> {
                EntityPlayerMP player = (EntityPlayerMP) helper.getWorld().playerEntities.get(0);
                GameType before = player.theItemInWorldManager.getGameType();
                helper.afterTest(() -> {
                    player.setGameType(before);
                    helper.setBlock(1, 0, 0, Blocks.air);
                });
                helper.setBlock(1, 0, 0, Blocks.stone);
                player.setGameType(GameType.CREATIVE);
                player.playerNetServerHandler.setPlayerLocation(feet.x() + 0.5, feet.y(), feet.z() + 0.5, 0, 42);
            })
            .awaitClient(
                "Creative active",
                c -> {
                    if (!Minecraft.getMinecraft().thePlayer.capabilities.isCreativeMode) throw new AssertionError();
                })
            .client("open editor", c -> FormaUi.pressWorkspaceKey())
            .awaitScreen(EditorScreen.class)
            .server("switch to Survival", () -> {
                EntityPlayerMP player = (EntityPlayerMP) helper.getWorld().playerEntities.get(0);
                player.setGameType(GameType.SURVIVAL);
            })
            .awaitClient("return to gameplay", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                if (mc.thePlayer.capabilities.isCreativeMode || mc.renderViewEntity != mc.thePlayer
                    || mc.thePlayer.noClip) throw new AssertionError("Waiting for player camera and collision");
                FormaUi.assertClosed(mc.currentScreen);
            })
            .client("press workspace key in Survival", c -> {
                pressedAt[0] = Minecraft.getMinecraft().thePlayer.ticksExisted;
                FormaUi.pressWorkspaceKey();
            })
            .awaitClient(
                "allow the keypress to be consumed",
                c -> {
                    if (Minecraft.getMinecraft().thePlayer.ticksExisted < pressedAt[0] + 3) throw new AssertionError();
                })
            .client("stay in gameplay", c -> FormaUi.assertClosed(Minecraft.getMinecraft().currentScreen))
            .succeed();
    }
}
