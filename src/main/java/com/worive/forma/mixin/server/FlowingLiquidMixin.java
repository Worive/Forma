package com.worive.forma.mixin.server;

import java.util.Random;

import net.minecraft.block.BlockDynamicLiquid;
import net.minecraft.world.World;
import net.minecraftforge.fluids.BlockFluidClassic;
import net.minecraftforge.fluids.BlockFluidFinite;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Skips liquid flow ticks while the world's liquid flow is off. Mods that override updateTick still flow. */
@Mixin({ BlockDynamicLiquid.class, BlockFluidClassic.class, BlockFluidFinite.class })
public abstract class FlowingLiquidMixin {

    @Inject(method = "updateTick", at = @At("HEAD"), cancellable = true)
    private void forma$holdWithoutFlow(World world, int x, int y, int z, Random random, CallbackInfo ci) {
        if (!WorldEnvironment.flows(world)) ci.cancel();
    }
}
