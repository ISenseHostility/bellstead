package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.village.Resident;

/** Walks to the bell with everything they brought from home. Looking for a stall only makes sense once they are there. */
final class GoToMarket implements Task {
    /** From here on people can find their way to any stall. */
    private static final double AT_THE_MARKET = 18;
    private static final double CLOSE_ENOUGH = 10;
    private static final int LONGEST_WALK = 1200;
    private static final int TIME_BETWEEN = 60;

    private long notBefore;
    private long deadline;

    static boolean isThere(Worker worker) {
        return distance(worker) <= AT_THE_MARKET;
    }

    private static double distance(Worker worker) {
        return Math.sqrt(worker.villager().blockPosition().distSqr(worker.village().center()));
    }

    @Override
    public Resident.Task kind() {
        return Resident.Task.GOING_TO_MARKET;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        deadline = now + LONGEST_WALK;
        return now >= notBefore && Config.villagersTrade() && KeepStall.isOpen(worker) && GetReadyForMarket.isReady(worker) && !isThere(worker)
                && worker.level().isLoaded(worker.village().center());
    }

    @Override
    public boolean tick(Worker worker, long now) {
        worker.walkTo(worker.village().center(), 6);
        return distance(worker) > CLOSE_ENOUGH && now <= deadline && KeepStall.isOpen(worker);
    }

    @Override
    public void end(Worker worker, long now) {
        notBefore = now + TIME_BETWEEN;
    }
}
