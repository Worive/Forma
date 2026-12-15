package com.worive.forma.mixin.server;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.worive.forma.server.WorldEnvironment;

/**
 * Drops nothing while a Forma edit replaces blocks. Chests and machines spill their inventory when replaced, but the
 * edit's history already keeps their data, so the items would be duplicated.
 */
@Mixin(World.class)
public abstract class EditDropsMixin {

    @Inject(method = "spawnEntityInWorld", at = @At("HEAD"), cancellable = true)
    private void forma$keepEditDrops(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if ((entity instanceof EntityItem || entity instanceof EntityXPOrb)
            && WorldEnvironment.writing((World) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
