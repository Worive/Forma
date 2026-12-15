package com.worive.forma.mixin.server;

import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockRailBase;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** These placement hooks infer facing or reshape nearby rails before the rest of the snapshot exists. */
@Mixin({ BlockRailBase.class, BlockChest.class, BlockFurnace.class })
public abstract class HistoryPlacementMixin {

    @Inject(method = "onBlockAdded", at = @At("HEAD"), cancellable = true)
    private void forma$keepSavedOrientation(World world, int x, int y, int z, CallbackInfo ci) {
        if (WorldEnvironment.replaying(world)) ci.cancel();
    }
}
