package com.worive.forma.mixin.client;

import net.minecraft.client.renderer.EntityRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.client.EditorHooks;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void forma$beginWorld(float partialTicks, long deadline, CallbackInfo ci) {
        EditorHooks.beginWorld(partialTicks);
    }

    @Inject(
        method = "renderWorld",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;clipRenderersByFrustum(Lnet/minecraft/client/renderer/culling/ICamera;F)V",
            shift = At.Shift.AFTER))
    private void forma$finishVisibility(float partialTicks, long deadline, CallbackInfo ci) {
        EditorHooks.finishVisibility();
    }

    @Inject(method = "setupCameraTransform", at = @At("RETURN"))
    private void forma$projectPanel(float partialTicks, int pass, CallbackInfo ci) {
        EditorHooks.projectPanel(partialTicks);
    }

    @Inject(
        method = "renderWorld",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;setupCameraTransform(FI)V",
            shift = At.Shift.AFTER),
        cancellable = true)
    private void forma$isolatedPanel(float partialTicks, long deadline, CallbackInfo ci) {
        if (EditorHooks.drawIsolatedPanel()) ci.cancel();
    }

    // A parallel view can see the cloud layer behind the eye even at ground level.
    @Inject(method = "renderCloudsCheck", at = @At("HEAD"), cancellable = true)
    private void forma$skipOrthographicClouds(CallbackInfo ci) {
        if (EditorHooks.orthographicPass()) ci.cancel();
    }

    @Inject(method = "renderWorld", at = @At("RETURN"))
    private void forma$restoreViewport(float partialTicks, long deadline, CallbackInfo ci) {
        EditorHooks.restoreViewport();
    }
}
