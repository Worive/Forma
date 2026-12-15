package com.worive.forma.mixin.server;

import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.EditJob;

/** Includes light-only sections in Forma's chunk packets. */
@Mixin(Chunk.class)
public abstract class ChunkLightingMixin {

    @Shadow
    @Final
    public int xPosition;

    @Shadow
    @Final
    public int zPosition;

    @Shadow
    public World worldObj;

    @Inject(method = "setLightValue", at = @At("RETURN"))
    private void forma$syncPropagatedLight(EnumSkyBlock channel, int x, int y, int z, int value, CallbackInfo ci) {
        EditJob.lightChanged(worldObj, xPosition, zPosition, 1 << (y >> 4));
    }

    // Both paths also change sky light directly in the section arrays, without calling setLightValue.
    @Inject(method = "generateSkylightMap", at = @At("RETURN"))
    private void forma$syncSkylightMap(CallbackInfo ci) {
        if (!worldObj.provider.hasNoSky) EditJob.lightChanged(worldObj, xPosition, zPosition, 0xFFFF);
    }

    @Inject(method = "relightBlock", at = @At("RETURN"))
    private void forma$syncColumnSkylight(int x, int y, int z, CallbackInfo ci) {
        if (!worldObj.provider.hasNoSky) EditJob.lightChanged(worldObj, xPosition, zPosition, 0xFFFF);
    }
}
