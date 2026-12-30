package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps villagers from trampling their own fields. */
@Mixin(FarmlandBlock.class)
abstract class FarmlandMixin {
    //? if >=26.3 {
    @Inject(method = "turnToBaseBlock", at = @At("HEAD"), cancellable = true)
    private void bellstead$watchYourStep(@Nullable Entity walker, BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "turnToDirt", at = @At("HEAD"), cancellable = true)
    private static void bellstead$watchYourStep(@Nullable Entity walker, BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
    *///?}
        if (Hooks.isCareful(level, walker)) {
            ci.cancel();
        }
    }
}
