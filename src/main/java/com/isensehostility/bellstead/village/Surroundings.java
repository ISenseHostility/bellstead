package com.isensehostility.bellstead.village;

import java.util.Set;

import com.isensehostility.bellstead.Game;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/** What there is to know about a house and what is around it, whether it stands somewhere or is still a plan. */
interface Surroundings extends BlockGetter {
    boolean isUnderRoof(BlockPos pos);

    boolean isKnown(BlockPos pos);

    /** Whether another home begins behind this door. Those upstairs have their own. */
    default boolean isFrontDoor(BlockPos pos) {
        return false;
    }

    static Surroundings of(ServerLevel level) {
        return new InWorld(level, Set.of());
    }

    static Surroundings of(ServerLevel level, Village village) {
        return new InWorld(level, village.doorways());
    }

    /** The world as it is right now. Never loads chunks. */
    record InWorld(ServerLevel level, Set<BlockPos> doorways) implements Surroundings {
        @Override
        public boolean isUnderRoof(BlockPos pos) {
            // The height map gives the first clear block above the roof. Leaves do not count, so trees do not join houses.
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) > pos.getY() + 1;
        }

        @Override
        public boolean isFrontDoor(BlockPos pos) {
            return doorways.contains(pos);
        }

        @Override
        public boolean isKnown(BlockPos pos) {
            return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return level.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return level.getFluidState(pos);
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(pos);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        //? if >=1.21.3 {
        public int getMinY() {
        //?} else {
        /*public int getMinBuildHeight() {
        *///?}
            return Game.bottom(level);
        }
    }
}
