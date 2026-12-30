package com.isensehostility.bellstead.mixin;

//? if <26.1 {
/*import com.isensehostility.bellstead.work.Stall;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Lets stalls decide who they are in the way of. Newer versions ask them.
@Mixin(Entity.class)
abstract class EntityMixin {
    @Inject(method = "canCollideWith", at = @At("HEAD"), cancellable = true)
    private void bellstead$bumpIntoStall(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (other instanceof Stall) {
            cir.setReturnValue(Stall.isInTheWayOf((Entity) (Object) this));
        }
    }
}
*///?}
