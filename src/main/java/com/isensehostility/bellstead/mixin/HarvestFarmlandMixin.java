package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.HarvestFarmland;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Farmers of a village have their own way of working the fields. The base game's sows whatever seed comes first. */
@Mixin(HarvestFarmland.class)
abstract class HarvestFarmlandMixin {
    @Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;)Z", at = @At("HEAD"), cancellable = true)
    private void bellstead$leaveItToUs(ServerLevel level, Villager villager, CallbackInfoReturnable<Boolean> cir) {
        if (Hooks.worksFieldsOurWay(level, villager)) {
            cir.setReturnValue(false);
        }
    }
}
