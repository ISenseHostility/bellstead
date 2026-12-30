package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.village.Resident;

/** Something a villager sets out to do and carries on with until it is done, instead of the vanilla strolling. */
interface Task {
    Resident.Task kind();

    /** Whether there is something to do right now. If so, the task has started and {@link #end} will be called. */
    boolean begin(Worker worker, long now);

    /** Carries on for one tick. Returns false when done. */
    boolean tick(Worker worker, long now);

    /** Cleans up, whether the task was finished or interrupted. */
    void end(Worker worker, long now);
}
