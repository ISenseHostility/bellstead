package com.isensehostility.bellstead.work;

import java.util.Set;

import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Gets villagers out of the water. In the base game they swim so slowly that they hardly get anywhere before the game takes them for
 * stuck. Then they start over, which begins with going back to the middle of the block they are in, and so they can spend days in a pond.
 */
final class Swimming implements BehaviorControl<Villager> {
    /** Together with what the water slows them down, this makes them swim about as fast as they walk. */
    private static final double STROKE = 0.02;

    /** Only in water that stands still. Streams are there to take people somewhere, such as in something a player has built. */
    private static boolean isInPond(ServerLevel level, Villager villager) {
        FluidState fluid = level.getFluidState(villager.blockPosition());
        return villager.isInWater() && fluid.is(FluidTags.WATER) && fluid.getFlow(level, villager.blockPosition()).lengthSqr() == 0;
    }

    @Override
    public boolean tryStart(ServerLevel level, Villager villager, long now) {
        Path path = villager.isInWater() ? villager.getNavigation().getPath() : null;
        if (path != null && !path.isDone() && !villager.isPassenger() && isInPond(level, villager) && VillagesData.participant(level, villager) != null) {
            Vec3 way = path.getNextEntityPos(villager).subtract(villager.position()).multiply(1, 0, 1);
            if (way.lengthSqr() > STROKE * STROKE) {
                villager.setDeltaMovement(villager.getDeltaMovement().add(way.normalize().scale(STROKE)));
            }
        }
        return false;
    }

    @Override
    public Behavior.Status getStatus() {
        return Behavior.Status.STOPPED;
    }

    //? if >=26.1 {
    @Override
    public Set<MemoryModuleType<?>> getRequiredMemories() {
        return Set.of();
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
        return "Swimming";
    }
}
