package com.worive.forma.mixin.server;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.world.ChunkCoordIntPair;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.ViewChunks;

@Mixin(PlayerManager.PlayerInstance.class)
public abstract class PlayerInstanceMixin {

    @Shadow
    @Final
    private ChunkCoordIntPair chunkLocation;

    @Inject(method = "removePlayer", at = @At("HEAD"), cancellable = true)
    private void forma$keepVisibleChunk(EntityPlayerMP player, CallbackInfo ci) {
        if (ViewChunks.keep(player, chunkLocation)) ci.cancel();
    }
}
