package com.worive.forma.mixin.server;

import java.util.Random;

import net.minecraft.block.BlockFalling;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Leaves sand and gravel floating while the world's block gravity is off. */
@Mixin(BlockFalling.class)
public abstract class FallingBlockMixin {

    @Inject(method = "updateTick", at = @At("HEAD"), cancellable = true)
    private void forma$holdWithoutGravity(World world, int x, int y, int z, Random random, CallbackInfo ci) {
        if (!WorldEnvironment.gravity(world)) ci.cancel();
    }
}
