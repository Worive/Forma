package com.worive.forma.mixin.client;

import net.minecraft.client.renderer.ItemRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.client.EditorHooks;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {

    // Angelica's shader passes can render the item directly, bypassing Forge's RenderHandEvent.
    @Inject(method = "renderItemInFirstPerson", at = @At("HEAD"), cancellable = true)
    private void forma$hideHeldItem(float partialTicks, CallbackInfo ci) {
        if (EditorHooks.isWorkspaceOpen()) ci.cancel();
    }
}
