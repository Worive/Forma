package com.worive.forma.mixin.client;

import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.client.EditorHooks;

@Mixin(TileEntityRendererDispatcher.class)
public abstract class TileEntityRendererDispatcherMixin {

    @Inject(method = "renderTileEntityAt", at = @At("HEAD"), cancellable = true)
    private void forma$hideMoveSource(TileEntity tile, double x, double y, double z, float partialTicks,
        CallbackInfo ci) {
        if (EditorHooks.hidesBlock(tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord)) ci.cancel();
    }
}
