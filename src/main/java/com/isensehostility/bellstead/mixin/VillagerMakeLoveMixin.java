package com.isensehostility.bellstead.mixin;

import java.util.Optional;

import com.isensehostility.bellstead.village.VillageManager;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.VillagerMakeLove;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes children a family matter: only with your partner, only with a bed free at home, and born into that family. */
@Mixin(VillagerMakeLove.class)
abstract class VillagerMakeLoveMixin {
    @Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;)Z", at = @At("HEAD"))
    private void bellstead$chooseOwnPartner(ServerLevel level, Villager body, CallbackInfoReturnable<Boolean> cir) {
        VillageManager.redirectToPartner(level, body);
    }

    // Villagers keep picking a new nearest neighbour while this is going on, which would swap in someone else halfway.
    @Inject(method = "canStillUse(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;J)Z", at = @At("HEAD"))
    private void bellstead$stayWithPartner(ServerLevel level, Villager body, long timestamp, CallbackInfoReturnable<Boolean> cir) {
        VillageManager.redirectToPartner(level, body);
    }

    @Inject(method = "takeVacantBed", at = @At("HEAD"), cancellable = true)
    private void bellstead$useBedAtHome(ServerLevel level, Villager body, CallbackInfoReturnable<Optional<BlockPos>> cir) {
        Optional<BlockPos> bed = VillageManager.claimBedForChild(level, body);
        if (bed != null) {
            cir.setReturnValue(bed);
        }
    }

    @Inject(method = "breed", at = @At("RETURN"))
    private void bellstead$addToFamily(ServerLevel level, Villager source, Villager target, CallbackInfoReturnable<Optional<Villager>> cir) {
        cir.getReturnValue().ifPresent(child -> VillageManager.onBorn(level, source, target, child));
    }
}
