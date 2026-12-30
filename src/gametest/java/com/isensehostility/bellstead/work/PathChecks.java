package com.isensehostility.bellstead.work;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;

/** Lets scenes ask what villagers ask themselves before they set out. */
public final class PathChecks {
    private PathChecks() {
    }

    public static boolean canGetTo(ServerLevel level, Villager villager, BlockPos pos) {
        Worker worker = Worker.of(level, villager);
        return worker != null && worker.canGetTo(pos, 1);
    }
}
