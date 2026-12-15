package com.worive.forma.mixin.server;

import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.MapStorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.BuildJournal;

@Mixin(MapStorage.class)
public abstract class JournalSaveMixin {

    @Shadow
    private ISaveHandler saveHandler;

    @Inject(method = "saveData", at = @At("HEAD"), cancellable = true)
    private void forma$checkpoint(WorldSavedData data, CallbackInfo callback) {
        if (!(data instanceof BuildJournal journal) || saveHandler == null) return;
        var file = saveHandler.getMapFileFromName(data.mapName);
        if (file == null) return;
        journal.saveAtomic(file);
        callback.cancel();
    }
}
