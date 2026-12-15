package com.worive.forma.mixin.client;

import net.minecraft.client.shader.Framebuffer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.client.EditorHooks;

@Mixin(Framebuffer.class)
public abstract class FramebufferMixin {

    @Inject(method = "bindFramebuffer", at = @At("RETURN"))
    private void forma$keepWorldPanel(boolean resetViewport, CallbackInfo ci) {
        if (resetViewport) EditorHooks.mainFramebufferBound((Framebuffer) (Object) this);
    }
}
