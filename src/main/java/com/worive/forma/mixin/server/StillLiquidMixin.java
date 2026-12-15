package com.worive.forma.mixin.server;

import net.minecraft.block.Block;
import net.minecraft.block.BlockStaticLiquid;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Keeps still water and lava from turning into flowing liquid next to a change while liquid flow is off. */
@Mixin(BlockStaticLiquid.class)
public abstract class StillLiquidMixin {

    @Inject(method = "onNeighborBlockChange", at = @At("HEAD"), cancellable = true)
    private void forma$stayStillWithoutFlow(World world, int x, int y, int z, Block neighbor, CallbackInfo ci) {
        if (!WorldEnvironment.flows(world)) ci.cancel();
    }
}
