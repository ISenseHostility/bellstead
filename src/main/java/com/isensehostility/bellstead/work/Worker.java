package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.mixin.PathNavigationAccessor;
import com.isensehostility.bellstead.village.Building;
import com.isensehostility.bellstead.village.ChildPlan;
import com.isensehostility.bellstead.village.Household;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Resident;
import com.isensehostility.bellstead.village.Village;
import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A grown villager who belongs to a village, with everything a task needs to know about them. */
record Worker(ServerLevel level, Villager villager, VillagesData data, Village village, Resident resident, Household household) {
    private static final float SPEED = 0.5F;
    /** Villagers cannot plan a path much longer than this, so they cover greater distances bit by bit. */
    private static final double LONGEST_PATH = 40;
    /** The working hours of those who have a workplace. */
    private static final int WORK_STARTS = 2000;
    private static final int WORK_ENDS = 9000;
    /** Late enough for a craftsman to have restocked. */
    private static final int AFTERNOON = 5000;

    /** Null if this villager is not in a village, is a child, or is kept somewhere by a player. */
    static @Nullable Worker of(ServerLevel level, Villager villager) {
        VillagesData data = VillagesData.get(level);
        VillagesData.Entry entry = data == null || villager.isBaby() ? null : data.find(villager.getUUID());
        if (entry == null || entry.resident().isStuck()) {
            return null;
        }
        Household household = entry.village().household(entry.resident().household());
        return household == null ? null : new Worker(level, villager, data, entry.village(), entry.resident(), household);
    }

    boolean is(ResourceKey<VillagerProfession> profession) {
        return Jobs.is(villager, profession);
    }

    /** Farmers, and anyone without a trade: they help out on the fields to have something to eat and to sell. */
    boolean worksFields() {
        return is(Jobs.FARMER) || is(Jobs.NONE);
    }

    /** Couples who are saving up food for a child spend the afternoon on the fields too, whatever their trade is. */
    boolean gathersForChild() {
        return !worksFields() && !is(Jobs.FISHERMAN) && resident.partner() != Resident.NONE && Market.timeOfDay(level) >= AFTERNOON
                && ChildPlan.of(level, village, household).state() == ChildPlan.State.SAVING;
    }

    SimpleContainer bag() {
        return villager.getInventory();
    }

    @Nullable BlockPos workplace() {
        return villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(site -> site.dimension() == level.dimension())
                .map(GlobalPos::pos).orElse(null);
    }

    /** The game gives villagers without a workplace the whole day off, but they have a living to earn too. */
    boolean isHelpingOut() {
        int time = Market.timeOfDay(level);
        return time >= WORK_STARTS && time < WORK_ENDS && villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).isEmpty()
                && !villager.getBrain().hasMemoryValue(MemoryModuleType.POTENTIAL_JOB_SITE);
    }

    boolean isWithin(BlockPos pos, double distance) {
        Vec3 to = Vec3.atBottomCenterOf(pos).subtract(villager.position());
        return to.horizontalDistance() <= distance && Math.abs(to.y) <= 1.6;
    }

    /** Whether there is a way there. Places too far away to tell get the benefit of the doubt. */
    boolean canGetTo(BlockPos pos, int closeEnough) {
        if (villager.position().distanceTo(Vec3.atBottomCenterOf(pos)) > LONGEST_PATH) {
            return true;
        }
        BlockPos stairs = Building.stairsTo(village, pos);
        return hasPathTo(pos, closeEnough) || stairs != null && !isWithin(stairs, 1.5) && hasPathTo(stairs, closeEnough);
    }

    /**
     * Whether there is a way from here, wherever they are walking right now. The game would answer with the path they are on
     * if it was asked about the same place twice, and might send them there later on.
     */
    boolean hasPathTo(BlockPos pos, int closeEnough) {
        PathNavigationAccessor navigation = (PathNavigationAccessor) villager.getNavigation();
        BlockPos target = navigation.bellstead$getTarget();
        int reachRange = navigation.bellstead$getReachRange();
        navigation.bellstead$setTarget(null);
        Path path = villager.getNavigation().createPath(pos, closeEnough);
        navigation.bellstead$setTarget(target);
        navigation.bellstead$setReachRange(reachRange);
        return path != null && path.canReach();
    }

    /** Keeps walking to a place. Call every tick until close enough. */
    void walkTo(BlockPos pos, int closeEnough) {
        if (villager.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            return;
        }
        Vec3 target = Vec3.atBottomCenterOf(pos);
        if (villager.position().distanceTo(target) > LONGEST_PATH) {
            Vec3 partWay = DefaultRandomPos.getPosTowards(villager, 15, 7, target, Math.PI / 2);
            if (partWay != null) {
                villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(partWay, SPEED, 1));
            }
        } else {
            villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(pos, SPEED, closeEnough));
        }
    }

    void stopWalking() {
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    void lookAt(BlockPos pos) {
        villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(pos));
    }

    /** Shows something in the villager's hands. It is only for show, and never dropped. */
    void hold(ItemStack stack) {
        villager.setItemSlot(EquipmentSlot.MAINHAND, stack);
        villager.setDropChance(EquipmentSlot.MAINHAND, 0);
    }
}
