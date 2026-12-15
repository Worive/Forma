package com.worive.forma.server;

import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

// Gravity is a world gamerule and a dedicated server runs a batch's tests together, so each gravity test has its own
// batch.
@GameTestHolder("forma")
public final class WorldPhysicsTests {

    @GameTest(timeoutTicks = 100, batch = "gravity_on")
    public static void sandFallsWithGravityOn(GameTestHelper helper) {
        gravity(helper, true);
        helper.setBlock(1, 3, 1, Blocks.sand);
        final TestPos sand = helper.absolute(1, 3, 1);
        helper.succeedWhen(
            () -> helper.getWorld()
                .getBlock(sand.x(), sand.y(), sand.z()) != Blocks.sand);
    }

    @GameTest(timeoutTicks = 60, batch = "gravity_off")
    public static void sandFloatsWithGravityOff(GameTestHelper helper) {
        gravity(helper, false);
        helper.setBlock(1, 3, 1, Blocks.sand);
        helper.onEachTick("sand stays put", () -> helper.assertBlockPresent(Blocks.sand, 1, 3, 1));
        helper.succeedAtTimeout();
    }

    private static void gravity(GameTestHelper helper, boolean on) {
        final WorldServer world = helper.getWorld();
        final boolean before = WorldEnvironment.gravity(world);
        helper
            .afterTest(() -> { if (WorldEnvironment.gravity(world) != before) WorldEnvironment.toggleGravity(world); });
        if (WorldEnvironment.gravity(world) != on) WorldEnvironment.toggleGravity(world);
    }
}
