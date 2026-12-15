package com.worive.forma.mixin.server;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.worive.forma.server.WorldEnvironment;

/** Adjusts the random block loop without changing scheduled block ticks or weather. */
@Mixin(WorldServer.class)
public abstract class RandomTickSpeedMixin {

    @Unique
    private int forma$attempts;

    @Inject(method = "func_147456_g", at = @At("HEAD"))
    private void forma$readRandomTickSpeed(CallbackInfo ci) {
        forma$attempts = WorldEnvironment.randomTickSpeed((World) (Object) this);
    }

    @ModifyConstant(
        method = "func_147456_g",
        slice = @Slice(
            from = @At(
                value = "INVOKE",
                target = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;getNeedsRandomTick()Z")),
        constant = @Constant(intValue = 3, ordinal = 0),
        require = 1)
    private int forma$randomTickAttempts(int vanilla) {
        return forma$attempts;
    }
}
