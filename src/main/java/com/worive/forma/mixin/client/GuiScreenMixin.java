package com.worive.forma.mixin.client;

import net.minecraft.client.gui.GuiScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.worive.forma.client.EditorHooks;

@Mixin(GuiScreen.class)
public abstract class GuiScreenMixin {

    // Vanilla computes these from the full window before dispatching clicks, releases and drags.
    @ModifyVariable(method = "handleMouseInput", at = @At("STORE"), index = 1)
    private int forma$menuX(int x) {
        return EditorHooks.menuMouse(x, true);
    }

    @ModifyVariable(method = "handleMouseInput", at = @At("STORE"), index = 2)
    private int forma$menuY(int y) {
        return EditorHooks.menuMouse(y, false);
    }
}
