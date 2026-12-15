package com.worive.forma.mixin.client;

import net.minecraft.block.Block;
import net.minecraft.world.IBlockAccess;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.worive.forma.client.EditorHooks;

@Mixin(Block.class)
public abstract class BlockMixin {

    // Covers the base face check only; blocks that override it (glass, leaves, slabs) keep culled faces
    // beside hidden blocks until a per-class hook is worth it.
    @Inject(method = "shouldSideBeRendered", at = @At("HEAD"), cancellable = true)
    private void forma$showFacesBesideHiddenBlocks(IBlockAccess access, int x, int y, int z, int side,
        CallbackInfoReturnable<Boolean> cir) {
        if (EditorHooks.hidesBlock(access, x, y, z)) cir.setReturnValue(true);
    }
}
