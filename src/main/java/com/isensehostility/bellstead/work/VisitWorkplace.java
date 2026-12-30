package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.WorkAtPoi;

/**
 * Goes back to their workstation between shifts, to do there what villagers do in the base game: restock their trades and,
 * for farmers, bake bread and compost seeds. In the base game they come across it often enough by strolling around it.
 */
final class VisitWorkplace implements Task {
    private static final int TIME_BETWEEN = 1200;
    private static final int LONGEST_WALK = 900;
    private static final int RETRY_AFTER_FAILING = 2400;
    private static final int LONGEST_STAY = 60;
    /** From how far away the base game lets villagers use their workstation. */
    private static final double REACH = 1.73;

    private final WorkAtPoi work;
    private long notBefore;
    private long deadline;
    private long arrivedAt;
    private boolean worked;

    VisitWorkplace(WorkAtPoi work) {
        this.work = work;
    }

    @Override
    public Resident.Task kind() {
        return Resident.Task.AT_THE_WORKSTATION;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        BlockPos workplace = worker.workplace();
        if (now < notBefore || workplace == null || !Config.villagersWork() || !worker.level().isLoaded(workplace)) {
            return false;
        }
        deadline = now + LONGEST_WALK;
        arrivedAt = 0;
        worked = false;
        return true;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        BlockPos workplace = worker.workplace();
        if (workplace == null) {
            return false;
        }
        if (!workplace.closerToCenterThan(worker.villager().position(), REACH)) {
            worker.walkTo(workplace, 1);
            return now <= deadline;
        }
        if (arrivedAt == 0) {
            worker.stopWalking();
            arrivedAt = now;
        }
        worker.lookAt(workplace);
        if (!worked) {
            worked = work.tryStart(worker.level(), worker.villager(), now);
        }
        return now < arrivedAt + LONGEST_STAY;
    }

    @Override
    public void end(Worker worker, long now) {
        if (work.getStatus() == Behavior.Status.RUNNING) {
            work.doStop(worker.level(), worker.villager(), now);
        }
        notBefore = now + (worked ? TIME_BETWEEN : RETRY_AFTER_FAILING);
    }
}
