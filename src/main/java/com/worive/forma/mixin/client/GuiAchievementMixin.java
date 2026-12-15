package com.worive.forma.mixin.client;

import net.minecraft.client.gui.achievement.GuiAchievement;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.client.EditorHooks;

@Mixin(GuiAchievement.class)
public abstract class GuiAchievementMixin {

    @Inject(method = "func_146254_a()V", at = @At("HEAD"), cancellable = true)
    private void forma$hideAchievementWindow(CallbackInfo ci) {
        if (EditorHooks.isWorkspaceOpen()) ci.cancel();
    }
}
