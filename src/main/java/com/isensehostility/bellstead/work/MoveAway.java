package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;

/** Walks out of the village with the rest of the family, to go and live in another one. */
final class MoveAway implements Task {
    @Override
    public Resident.Task kind() {
        return Resident.Task.MOVING_AWAY;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        return worker.household().wayOut() != null;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        BlockPos wayOut = worker.household().wayOut();
        if (wayOut == null) {
            return false;
        }
        if (worker.isWithin(wayOut, 4)) {
            worker.household().reachedWayOut();
            worker.stopWalking();
        } else {
            worker.walkTo(wayOut, 2);
        }
        return true;
    }

    @Override
    public void end(Worker worker, long now) {
    }
}
