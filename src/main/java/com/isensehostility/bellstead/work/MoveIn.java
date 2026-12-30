package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.village.Resident;
import com.isensehostility.bellstead.village.Stores;

import net.minecraft.core.BlockPos;

/** Someone who has just come to the village goes to see their new home. */
final class MoveIn implements Task {
    private static final int LONGEST_WALK = 2400;

    private long deadline;

    @Override
    public Resident.Task kind() {
        return Resident.Task.MOVING_IN;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        deadline = now + LONGEST_WALK;
        return worker.resident().isMovingIn();
    }

    @Override
    public boolean tick(Worker worker, long now) {
        BlockPos home = Stores.position(worker.village(), worker.household());
        BlockPos place = home == null ? worker.village().center() : home;
        if (now > deadline || worker.isWithin(place, home == null ? 6 : 2)) {
            worker.resident().hasMovedIn();
            return false;
        }
        worker.walkTo(place, 1);
        return true;
    }

    @Override
    public void end(Worker worker, long now) {
    }
}
