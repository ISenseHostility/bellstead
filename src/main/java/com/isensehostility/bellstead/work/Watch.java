package com.isensehostility.bellstead.work;

import java.util.Set;

import com.google.common.collect.ImmutableList;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.village.Market;
import com.mojang.datafixers.util.Pair;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.VillagerPanicTrigger;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.schedule.Activity;
import org.jspecify.annotations.Nullable;

/**
 * Tells guards what to do at what time, instead of the schedule that everyone else follows: they stay up at night, sleep in the
 * morning, and are there for the market in the afternoon. If something happens during the day they drop everything.
 */
public final class Watch implements BehaviorControl<Villager> {
    private static final int CHECK_INTERVAL = 10;
    private static final int BEDTIME = 1500;
    private static final int UP_AGAIN = 8000;
    private static final int MARKET = 9000;
    private static final int AFTER_MARKET = 11000;
    private static final int DUSK = 12000;
    /** How long to stay on the lookout after the last sign of trouble. */
    private static final int AFTER_ALARM = 100;
    private static final int AFTER_BELL = 400;

    private @Nullable Activity wanted;
    private long alarmUntil;

    /** Guards do not run from monsters, and answer to nobody but the watch. */
    public static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> addToCore(
            ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla) {
        ImmutableList.Builder<Pair<Integer, ? extends BehaviorControl<? super Villager>>> all = ImmutableList.builder();
        for (Pair<Integer, ? extends BehaviorControl<? super Villager>> entry : vanilla) {
            all.add(entry.getSecond() instanceof VillagerPanicTrigger ? Pair.of(entry.getFirst(), new UnlessGuard<>(entry.getSecond())) : entry);
        }
        all.add(Pair.of(0, new Swimming()));
        // After everything else of the same importance, so that this has the last word.
        all.add(Pair.of(0, new Watch()));
        return all.build();
    }

    /** Takes the usual schedule out of a part of the day. */
    public static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> replaceSchedule(
            ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla) {
        ImmutableList.Builder<Pair<Integer, ? extends BehaviorControl<? super Villager>>> all = ImmutableList.builder();
        for (Pair<Integer, ? extends BehaviorControl<? super Villager>> entry : vanilla) {
            all.add(entry.getFirst() >= Tasks.SCHEDULE_PRIORITY ? Pair.of(entry.getFirst(), new UnlessGuard<>(entry.getSecond())) : entry);
        }
        return all.build();
    }

    /** Teaches a guard to fight. */
    public static void addTo(Villager villager, Brain<Villager> brain) {
        if (Jobs.isGuard(villager)) {
            //? if >=26.1 {
            brain.addActivity(Activity.FIGHT, ImmutableList.of(Pair.of(0, new GuardDuty())), Set.of(), Set.of());
            //?} else {
            /*brain.addActivity(Activity.FIGHT, ImmutableList.of(Pair.of(0, new GuardDuty())));
            *///?}
        }
    }

    private static Activity offDuty(int time) {
        return time < BEDTIME ? Activity.IDLE : time < UP_AGAIN ? Activity.REST : time < MARKET ? Activity.IDLE : time < AFTER_MARKET ? Activity.MEET : Activity.IDLE;
    }

    @Override
    public boolean tryStart(ServerLevel level, Villager villager, long now) {
        if (!Jobs.isGuard(villager)) {
            return false;
        }
        if (wanted == null || (now + villager.getId()) % CHECK_INTERVAL == 0) {
            Worker worker = Worker.of(level, villager);
            int time = Market.timeOfDay(level);
            wanted = worker != null && (time >= DUSK || isAlarmed(worker, now)) ? Activity.FIGHT : offDuty(time);
        }
        // Bells and raids try to change what everyone is doing, so this has to be put right at once.
        Brain<Villager> brain = villager.getBrain();
        if (!brain.isActive(wanted)) {
            if (wanted == Activity.FIGHT || brain.isActive(Activity.FIGHT)) {
                brain.eraseMemory(MemoryModuleType.PATH);
                brain.eraseMemory(MemoryModuleType.WALK_TARGET);
                brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
                brain.eraseMemory(MemoryModuleType.BREED_TARGET);
                brain.eraseMemory(MemoryModuleType.INTERACTION_TARGET);
            }
            brain.setDefaultActivity(Activity.IDLE);
            brain.setActiveActivityIfPossible(wanted);
        }
        return false;
    }

    private boolean isAlarmed(Worker worker, long now) {
        Brain<Villager> brain = worker.villager().getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.HEARD_BELL_TIME)) {
            // Everyone else goes into hiding.
            brain.eraseMemory(MemoryModuleType.HEARD_BELL_TIME);
            alarmUntil = Math.max(alarmUntil, now + AFTER_BELL);
        }
        Raid raid = worker.level().getRaidAt(worker.villager().blockPosition());
        if (raid != null && raid.isActive() && !raid.isOver() || Threats.nearest(worker, threat -> true) != null) {
            alarmUntil = Math.max(alarmUntil, now + AFTER_ALARM);
        }
        return now < alarmUntil;
    }

    @Override
    public Behavior.Status getStatus() {
        return Behavior.Status.STOPPED;
    }

    //? if >=26.1 {
    @Override
    public Set<MemoryModuleType<?>> getRequiredMemories() {
        return Set.of(MemoryModuleType.HEARD_BELL_TIME);
    }
    //?}

    @Override
    public void tickOrStop(ServerLevel level, Villager villager, long now) {
    }

    @Override
    public void doStop(ServerLevel level, Villager villager, long now) {
    }

    @Override
    public String debugString() {
        return "Watch";
    }

    /** Something from the base game that guards do not do. */
    record UnlessGuard<E extends Villager>(BehaviorControl<? super E> vanilla) implements BehaviorControl<E> {
        @Override
        public Behavior.Status getStatus() {
            return vanilla.getStatus();
        }

        //? if >=26.1 {
        @Override
        public Set<MemoryModuleType<?>> getRequiredMemories() {
            return vanilla.getRequiredMemories();
        }
        //?}

        @Override
        public boolean tryStart(ServerLevel level, E villager, long now) {
            return !Jobs.isGuard(villager) && vanilla.tryStart(level, villager, now);
        }

        @Override
        public void tickOrStop(ServerLevel level, E villager, long now) {
            vanilla.tickOrStop(level, villager, now);
        }

        @Override
        public void doStop(ServerLevel level, E villager, long now) {
            vanilla.doStop(level, villager, now);
        }

        @Override
        public String debugString() {
            return vanilla.debugString();
        }
    }
}
