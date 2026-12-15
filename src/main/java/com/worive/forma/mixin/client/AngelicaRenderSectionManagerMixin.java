package com.worive.forma.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.worive.forma.client.EditorHooks;

@Pseudo
@Mixin(targets = "com.gtnewhorizons.angelica.rendering.celeritas.AngelicaRenderSectionManager", remap = false)
public abstract class AngelicaRenderSectionManagerMixin {

    // Eye-relative visibility rejects terrain reached by off-axis parallel rays.
    @Inject(
        method = { "shouldUseOcclusionCulling", "useFogOcclusion" },
        at = @At("HEAD"),
        cancellable = true,
        require = 0,
        remap = false)
    private void forma$parallelView(CallbackInfoReturnable<Boolean> result) {
        if (EditorHooks.orthographicPass()) result.setReturnValue(false);
    }
}
