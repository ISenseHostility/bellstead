package com.isensehostility.bellstead.work;

import java.util.List;
import java.util.Set;

import com.google.common.collect.ImmutableList;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.mojang.datafixers.util.Pair;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.WorkAtComposter;
import net.minecraft.world.entity.ai.behavior.WorkAtPoi;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Runs a villager's tasks during one part of the day. While one is going on, the vanilla behaviours of that part of the
 * day are paused; between tasks they carry on as usual.
 */
public final class Tasks implements BehaviorControl<Villager> {
    private static final int CHECK_INTERVAL = 20;
    /** Vanilla behaviours from this priority on keep the daily schedule going and are never paused. */
    static final int SCHEDULE_PRIORITY = 99;

    private final Activity partOfDay;
    /** Most important first. */
    private final List<Task> tasks;
    /** What those without a workplace do instead of {@link #tasks} while others are at work. */
    private final List<Task> helpingOut;
    private @Nullable Task current;
    private @Nullable Worker worker;

    private Tasks(Activity partOfDay, List<Task> tasks) {
        this(partOfDay, tasks, List.of());
    }

    private Tasks(Activity partOfDay, List<Task> tasks, List<Task> helpingOut) {
        this.partOfDay = partOfDay;
        this.tasks = tasks;
        this.helpingOut = helpingOut;
    }

    public static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> addToWork(
            Holder<VillagerProfession> profession, ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla) {
        if (profession.is(Jobs.FARMER)) {
            return add(vanilla, workDay(new VisitWorkplace(new WorkAtComposter()), new Farming()));
        }
        if (profession.is(Jobs.FISHERMAN)) {
            return add(vanilla, workDay(new VisitWorkplace(new WorkAtPoi()), new Fishing()));
        }
        return add(vanilla, new Tasks(Activity.WORK, List.of(new MoveIn(), new MoveAway(), new GetReadyForMarket(), new GoToMarket(), PutThingsAway.whenLoaded(), new BuildHouse(),
                new Farming(), PutThingsAway.whenOutOfWork())));
    }

    private static Tasks workDay(Task visitWorkplace, Task job) {
        return new Tasks(Activity.WORK, List.of(new MoveIn(), new MoveAway(), new GetReadyForMarket(), new GoToMarket(), PutThingsAway.whenLoaded(), visitWorkplace, new BuildHouse(), job,
                PutThingsAway.whenOutOfWork()));
    }

    public static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> addToFreeTime(
            ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla) {
        return add(vanilla, new Tasks(Activity.IDLE, List.of(new MoveIn(), new MoveAway(), PutThingsAway.inFreeTime(), new SeeSweetheart()),
                List.of(new MoveIn(), new MoveAway(), new GetReadyForMarket(), new GoToMarket(), PutThingsAway.whenLoaded(), new BuildHouse(), new Farming(),
                        PutThingsAway.whenOutOfWork())));
    }

    public static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> addToMeeting(
            ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla) {
        return add(vanilla, new Tasks(Activity.MEET, List.of(new MoveIn(), new MoveAway(), new GetReadyForMarket(), new GoToMarket(), new KeepStall(), new Shop())));
    }

    private static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> add(
            ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> vanilla, Tasks tasks) {
        ImmutableList.Builder<Pair<Integer, ? extends BehaviorControl<? super Villager>>> all = ImmutableList.builder();
        all.add(Pair.of(0, tasks));
        for (Pair<Integer, ? extends BehaviorControl<? super Villager>> entry : vanilla) {
            all.add(entry.getFirst() >= SCHEDULE_PRIORITY ? Pair.of(entry.getFirst(), new Watch.UnlessGuard<>(entry.getSecond())) : Pair.of(entry.getFirst(), new Paused<>(entry.getSecond(), tasks)));
        }
        return all.build();
    }

    private boolean isWorking(Worker worker) {
        return partOfDay == Activity.WORK || !helpingOut.isEmpty() && worker.isHelpingOut();
    }

    private List<Task> toDo(Worker worker) {
        return !helpingOut.isEmpty() && worker.isHelpingOut() ? helpingOut : tasks;
    }

    boolean isBusy() {
        return current != null;
    }

    @Override
    public Behavior.Status getStatus() {
        return isBusy() ? Behavior.Status.RUNNING : Behavior.Status.STOPPED;
    }

    //? if >=26.1 {
    @Override
    public Set<MemoryModuleType<?>> getRequiredMemories() {
        return Set.of(MemoryModuleType.WALK_TARGET, MemoryModuleType.LOOK_TARGET, MemoryModuleType.JOB_SITE);
    }
    //?}

    /** Pathfinding fails for anyone in the air, even if they are only jumping. Tasks would take that to mean that there is no way at all. */
    private static boolean canFindTheirWay(Villager villager) {
        return villager.onGround() || villager.isInWater() || villager.isInLava() || villager.isPassenger();
    }

    @Override
    public boolean tryStart(ServerLevel level, Villager villager, long now) {
        if ((now + villager.getId()) % CHECK_INTERVAL != 0 || villager.isTrading() || villager.isSleeping() || !canFindTheirWay(villager)) {
            return false;
        }
        worker = Worker.of(level, villager);
        if (worker == null) {
            return false;
        }
        boolean isDoneWorking = isWorking(worker) && GetReadyForMarket.isReady(worker);
        for (Task task : toDo(worker)) {
            if (isDoneWorking && !(task instanceof GoToMarket || task instanceof MoveIn || task instanceof MoveAway)) {
                continue;
            }
            if (task.begin(worker, now)) {
                current = task;
                worker.resident().setTask(task.kind());
                return true;
            }
        }
        return false;
    }

    @Override
    public void tickOrStop(ServerLevel level, Villager villager, long now) {
        // Families change while people work, so do not go on using what was true at the start.
        Worker latest = Worker.of(level, villager);
        if (latest == null || current == null || !villager.getBrain().isActive(partOfDay) || villager.isTrading()) {
            doStop(level, villager, now);
            return;
        }
        worker = latest;
        if (isWorking(worker) && !(current instanceof HomeErrand || current instanceof MoveIn || current instanceof MoveAway) && isTimeToPack(worker, now)) {
            // Everyone stops working at some point, or they would miss the market.
            doStop(level, villager, now);
            return;
        }
        if (!current.tick(worker, now)) {
            doStop(level, villager, now);
        }
    }

    private boolean isTimeToPack(Worker worker, long now) {
        return toDo(worker).stream().anyMatch(task -> task instanceof GetReadyForMarket packing && packing.isDue(worker, now));
    }

    @Override
    public void doStop(ServerLevel level, Villager villager, long now) {
        if (current != null && worker != null) {
            worker.stopWalking();
            current.end(worker, now);
            worker.resident().setTask(null);
        }
        current = null;
        worker = null;
    }

    @Override
    public String debugString() {
        return "Tasks" + (current == null ? "" : ":" + current.kind());
    }

    /** Takes away what was only in hand for show when the world was saved, and puts right what an older version of the game left behind. */
    public static void onLoaded(Villager villager) {
        Game.renameOldStrength(villager);
        if (!villager.getMainHandItem().isEmpty() && Game.neverDrops(villager, EquipmentSlot.MAINHAND)) {
            villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    /** A vanilla behaviour that waits while the villager is busy with a task. */
    private record Paused<E extends Villager>(BehaviorControl<? super E> vanilla, Tasks tasks) implements BehaviorControl<E> {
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
            return !tasks.isBusy() && vanilla.tryStart(level, villager, now);
        }

        @Override
        public void tickOrStop(ServerLevel level, E villager, long now) {
            if (tasks.isBusy()) {
                vanilla.doStop(level, villager, now);
            } else {
                vanilla.tickOrStop(level, villager, now);
            }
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
