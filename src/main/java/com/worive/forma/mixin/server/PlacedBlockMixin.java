package com.worive.forma.mixin.server;

import net.minecraft.block.BlockDynamicLiquid;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockFire;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockTorch;
import net.minecraft.world.World;
import net.minecraftforge.fluids.BlockFluidBase;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Prevents placement callbacks from changing blocks outside the edit, including fire creating portals on undo. */
@Mixin({ BlockFalling.class, BlockLiquid.class, BlockDynamicLiquid.class, BlockFluidBase.class, BlockFire.class,
    BlockTorch.class })
public abstract class PlacedBlockMixin {

    @Inject(method = "onBlockAdded", at = @At("HEAD"), cancellable = true)
    private void forma$holdEditedBlock(World world, int x, int y, int z, CallbackInfo ci) {
        if (WorldEnvironment.writing(world)) ci.cancel();
    }
}
