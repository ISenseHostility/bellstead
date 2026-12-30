package com.isensehostility.bellstead.mixin;

import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import com.google.common.collect.ImmutableList;
import com.isensehostility.bellstead.village.VillageManager;
import com.isensehostility.bellstead.work.Tasks;
import com.isensehostility.bellstead.work.Watch;
import com.mojang.datafixers.util.Pair;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.VillagerGoalPackages;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stops villagers from claiming any free bed they walk past when their village has already picked one for them, and adds
 * real work and trips home to their day. Guards have a day of their own.
 */
@Mixin(VillagerGoalPackages.class)
abstract class VillagerGoalPackagesMixin {
    @Inject(method = "getWorkPackage", at = @At("RETURN"), cancellable = true)
    //? if >=1.21.5 {
    private static void bellstead$addWork(Holder<VillagerProfession> profession, float speed,
            CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
    //?} else {
    /*private static void bellstead$addWork(VillagerProfession trade, float speed,
            CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
        Holder<VillagerProfession> profession = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(trade);
    *///?}
        cir.setReturnValue(Tasks.addToWork(profession, cir.getReturnValue()));
    }

    @Inject(method = "getIdlePackage", at = @At("RETURN"), cancellable = true)
    private static void bellstead$addTripsHome(CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
        cir.setReturnValue(Tasks.addToFreeTime(cir.getReturnValue()));
    }

    @Inject(method = "getMeetPackage", at = @At("RETURN"), cancellable = true)
    private static void bellstead$addMarket(CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
        cir.setReturnValue(Tasks.addToMeeting(cir.getReturnValue()));
    }

    @Inject(method = "getRestPackage", at = @At("RETURN"), cancellable = true)
    private static void bellstead$letGuardsSleepLate(CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
        cir.setReturnValue(Watch.replaceSchedule(cir.getReturnValue()));
    }

    @Inject(method = "getCorePackage", at = @At("RETURN"), cancellable = true)
    private static void bellstead$keepWatch(CallbackInfoReturnable<ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>>> cir) {
        cir.setReturnValue(Watch.addToCore(cir.getReturnValue()));
    }

    // Only the search for a bed uses this overload; workplaces and bells use the others.
    //? if >=1.21.5 {
    @Redirect(method = "getCorePackage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/behavior/AcquirePoi;create(Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;ZLjava/util/Optional;Ljava/util/function/BiPredicate;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;"))
    private static BehaviorControl<PathfinderMob> bellstead$onlyClaimBedsWhenUnassigned(Predicate<Holder<PoiType>> poiType,
            MemoryModuleType<GlobalPos> memory, boolean onlyIfAdult, Optional<Byte> event, BiPredicate<ServerLevel, BlockPos> validPoi) {
        BehaviorControl<PathfinderMob> search = AcquirePoi.create(poiType, memory, onlyIfAdult, event,
                validPoi.and(VillageManager::isBedForAnyone));
    //?} else {
    /*@Redirect(method = "getCorePackage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/behavior/AcquirePoi;create(Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;ZLjava/util/Optional;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;"))
    private static BehaviorControl<PathfinderMob> bellstead$onlyClaimBedsWhenUnassigned(Predicate<Holder<PoiType>> poiType,
            MemoryModuleType<GlobalPos> memory, boolean onlyIfAdult, Optional<Byte> event) {
        BehaviorControl<PathfinderMob> search = AcquirePoi.create(poiType, memory, onlyIfAdult, event);
    *///?}
        return new BehaviorControl<>() {
            @Override
            public Behavior.Status getStatus() {
                return search.getStatus();
            }

            //? if >=26.1 {
            @Override
            public Set<MemoryModuleType<?>> getRequiredMemories() {
                return search.getRequiredMemories();
            }
            //?}

            @Override
            public boolean tryStart(ServerLevel level, PathfinderMob body, long timestamp) {
                return !VillageManager.managesBedOf(level, body) && search.tryStart(level, body, timestamp);
            }

            @Override
            public void tickOrStop(ServerLevel level, PathfinderMob body, long timestamp) {
                search.tickOrStop(level, body, timestamp);
            }

            @Override
            public void doStop(ServerLevel level, PathfinderMob body, long timestamp) {
                search.doStop(level, body, timestamp);
            }

            @Override
            public String debugString() {
                return search.debugString();
            }
        };
    }
}
