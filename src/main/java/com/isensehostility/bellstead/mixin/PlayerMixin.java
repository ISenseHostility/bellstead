package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Asking villagers about their life, and being turned away by them. */
@Mixin(Player.class)
abstract class PlayerMixin {
    @Inject(method = "interactOn", at = @At("HEAD"), cancellable = true)
    //? if >=26.1 {
    private void bellstead$talk(Entity entity, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
    //?} else {
    /*private void bellstead$talk(Entity entity, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
    *///?}
        InteractionResult result = Hooks.onTalk((Player) (Object) this, entity, hand);
        if (result != null) {
            cir.setReturnValue(result);
        }
    }
}
