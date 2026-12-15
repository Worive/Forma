package com.worive.forma.mixin.server;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/**
 * GT5 5.09.54 can ask the team manager for a null owner during controller removal.
 * Only skip the nonexistent owner's notification cleanup, leaving machine teardown intact.
 */
@Pseudo
@Mixin(targets = "gregtech.common.data.GTPowerfailTracker", remap = false)
public abstract class GregTechPowerfailMixin {

    @Inject(
        method = "removePowerfailEvents(Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;IIII)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0,
        remap = false)
    private void forma$ownerless(@Coerce Object tile, int dimension, int x, int y, int z, CallbackInfo callback) {
        if (WorldEnvironment.removingOwnerlessMachine(tile)) callback.cancel();
    }
}
