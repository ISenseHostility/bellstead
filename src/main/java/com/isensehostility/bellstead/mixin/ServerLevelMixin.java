package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Village life goes on. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void bellstead$tick(CallbackInfo ci) {
        Hooks.onTick((ServerLevel) (Object) this);
    }
}
