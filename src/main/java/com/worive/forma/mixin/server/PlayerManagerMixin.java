package com.worive.forma.mixin.server;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.world.ChunkCoordIntPair;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.ViewChunks;

@Mixin(PlayerManager.class)
public abstract class PlayerManagerMixin {

    @Unique
    private List<ChunkCoordIntPair> forma$queued;

    // Vanilla rebuilds the queue in a spiral limited to the player's own view distance.
    @Inject(method = "filterChunkLoadQueue", at = @At("HEAD"))
    private void forma$saveViews(EntityPlayerMP player, CallbackInfo ci) {
        if (ViewChunks.tracked(player)) forma$queued = new ArrayList<>(player.loadedChunks);
    }

    @Inject(method = "filterChunkLoadQueue", at = @At("RETURN"))
    private void forma$restoreViews(EntityPlayerMP player, CallbackInfo ci) {
        if (forma$queued != null) {
            ViewChunks.restore(player, forma$queued);
            forma$queued = null;
        }
    }

    @Inject(method = "removePlayer", at = @At("HEAD"))
    private void forma$detachViews(EntityPlayerMP player, CallbackInfo ci) {
        ViewChunks.detach(player);
    }
}
