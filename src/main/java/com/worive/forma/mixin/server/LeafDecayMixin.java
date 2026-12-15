package com.worive.forma.mixin.server;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockLog;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Replacing logs or leaves during an edit must preserve the metadata of neighboring leaves. */
@Mixin({ BlockLog.class, BlockLeaves.class })
public abstract class LeafDecayMixin {

    @Inject(method = "breakBlock", at = @At("HEAD"), cancellable = true)
    private void forma$preserveNearbyLeaves(World world, int x, int y, int z, Block block, int metadata,
        CallbackInfo ci) {
        if (WorldEnvironment.writing(world)) ci.cancel();
    }
}
