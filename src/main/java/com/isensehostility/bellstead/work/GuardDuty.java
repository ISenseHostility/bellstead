package com.isensehostility.bellstead.work;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.village.Guards;
import com.isensehostility.bellstead.village.House;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/** Walks from house to house, and goes after any monster that turns up. */
final class GuardDuty implements BehaviorControl<Villager> {
    private static final int LOOK_INTERVAL = 10;
    private static final float CHASE_SPEED = 0.75F;
    private static final int TIME_BETWEEN_BLOWS = 16;
    /** How long to run after someone without getting to hit them, and how long to forget about them afterwards. */
    private static final int LONGEST_CHASE = 200;
    private static final int GIVE_UP_FOR = 400;
    private static final int LONGEST_WALK = 800;
    private static final int LEAST_REST = 60;
    private static final int MORE_REST = 140;
    private static final int PLACES_TO_TRY = 8;
    private static final int FROM_HOUSE = 7;
    private static final int MOST_CLIMB = 4;
    /** Wounds heal once there has been peace for a while. */
    private static final int PEACE = 100;
    private static final int TIME_TO_HEAL = 60;

    private boolean isRunning;
    private @Nullable LivingEntity target;
    private long giveUpAt;
    private long nextBlow;
    private long lastFight;
    private final Map<UUID, Long> outOfReach = new HashMap<>();
    private @Nullable BlockPos post;
    private long deadline;
    private long restUntil;

    @Override
    public Behavior.Status getStatus() {
        return isRunning ? Behavior.Status.RUNNING : Behavior.Status.STOPPED;
    }

    //? if >=26.1 {
    @Override
    public Set<MemoryModuleType<?>> getRequiredMemories() {
        return Set.of(MemoryModuleType.WALK_TARGET, MemoryModuleType.LOOK_TARGET);
    }
    //?}

    @Override
    public boolean tryStart(ServerLevel level, Villager villager, long now) {
        Worker worker = villager.isSleeping() ? null : Worker.of(level, villager);
        if (worker == null) {
            return false;
        }
        isRunning = true;
        target = null;
        post = null;
        worker.hold(Guards.weapon(level, worker.village()));
        worker.resident().setTask(Resident.Task.ON_GUARD);
        return true;
    }

    @Override
    public void tickOrStop(ServerLevel level, Villager villager, long now) {
        Worker worker = Worker.of(level, villager);
        if (worker == null || !Jobs.isGuard(villager) || !villager.getBrain().isActive(Activity.FIGHT)) {
            doStop(level, villager, now);
            return;
        }
        if (target == null && (now + villager.getId()) % LOOK_INTERVAL == 0) {
            outOfReach.values().removeIf(until -> until <= now);
            target = Threats.nearest(worker, other -> !outOfReach.containsKey(other.getUUID()));
            giveUpAt = now + LONGEST_CHASE;
            if (target != null) {
                worker.stopWalking();
                villager.setAggressive(true);
                worker.resident().setTask(Resident.Task.FIGHTING);
            }
        }
        if (target != null) {
            fight(worker, now);
        } else {
            patrol(worker, now);
        }
        if (now > lastFight + PEACE && now % TIME_TO_HEAL == 0 && villager.getHealth() < villager.getMaxHealth()) {
            villager.heal(1);
        }
    }

    private void fight(Worker worker, long now) {
        Villager villager = worker.villager();
        LivingEntity enemy = target;
        if (enemy == null || !Threats.isThreat(worker, enemy) || now > giveUpAt) {
            if (enemy != null && enemy.isAlive()) {
                outOfReach.put(enemy.getUUID(), now + GIVE_UP_FOR);
            }
            target = null;
            post = null;
            worker.stopWalking();
            villager.setAggressive(false);
            worker.resident().setTask(Resident.Task.ON_GUARD);
            return;
        }
        villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(enemy, true));
        if (villager.isWithinMeleeAttackRange(enemy) && villager.hasLineOfSight(enemy)) {
            worker.stopWalking();
            if (now >= nextBlow) {
                nextBlow = now + TIME_BETWEEN_BLOWS;
                lastFight = now;
                giveUpAt = now + LONGEST_CHASE;
                Game.strike(worker.level(), villager, enemy);
            }
        } else if (!villager.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET) || now % LOOK_INTERVAL == 0) {
            villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(enemy, false), CHASE_SPEED, 0));
        }
    }

    private void patrol(Worker worker, long now) {
        if (now < restUntil) {
            return;
        }
        if (post == null) {
            post = nextPost(worker);
            deadline = now + LONGEST_WALK;
            if (post == null) {
                restUntil = now + LEAST_REST;
            }
            return;
        }
        if (worker.isWithin(post, 3) || now > deadline) {
            worker.stopWalking();
            post = null;
            restUntil = now + LEAST_REST + worker.villager().getRandom().nextInt(MORE_REST);
            return;
        }
        worker.walkTo(post, 2);
    }

    /** Somewhere in the open near one of the houses, since that is where people get attacked. */
    private static @Nullable BlockPos nextPost(Worker worker) {
        RandomSource random = worker.villager().getRandom();
        List<House> houses = List.copyOf(worker.village().houses());
        for (int i = 0; i < PLACES_TO_TRY; i++) {
            BlockPos centre = houses.isEmpty() ? worker.village().center() : houses.get(random.nextInt(houses.size())).position();
            BlockPos column = centre.offset(random.nextInt(2 * FROM_HOUSE + 1) - FROM_HOUSE, 0, random.nextInt(2 * FROM_HOUSE + 1) - FROM_HOUSE);
            if (!worker.level().isPositionEntityTicking(column)) {
                continue;
            }
            BlockPos place = worker.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (Math.abs(place.getY() - centre.getY()) <= MOST_CLIMB && worker.level().getFluidState(place.below()).isEmpty() && worker.canGetTo(place, 2)) {
                return place;
            }
        }
        return null;
    }

    @Override
    public void doStop(ServerLevel level, Villager villager, long now) {
        isRunning = false;
        target = null;
        post = null;
        villager.setAggressive(false);
        Worker worker = Worker.of(level, villager);
        if (worker != null) {
            worker.stopWalking();
            worker.hold(ItemStack.EMPTY);
            worker.resident().setTask(null);
        }
    }

    @Override
    public String debugString() {
        return "GuardDuty" + (target == null ? "" : ":" + target.getType().getDescriptionId());
    }
}
