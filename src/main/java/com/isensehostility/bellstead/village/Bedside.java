package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where to stand after getting out of bed. The game takes the first free spot around the bed, even if there is a wall in between.
 * Some village houses have a nook between the wall and the posts outside, just large enough for one villager, with no way out.
 */
public final class Bedside {
    private static final int REACH = 3;
    /** Carpets and the like are no obstacle. */
    private static final double LOW_ENOUGH = 0.2;

    private Bedside() {}

    /** A better spot than where they are now, or null if that one is fine, or there is none. */
    public static @Nullable Vec3 onThisSideOfTheWall(Level level, LivingEntity sleeper, BlockPos bed) {
        BlockState state = level.getBlockState(bed);
        if (!(state.getBlock() instanceof BedBlock)) {
            return null;
        }
        Set<BlockPos> room = roomAround(level, bed, bed.relative(BedBlock.getConnectedDirection(state)));
        BlockPos now = sleeper.blockPosition();
        if (room.stream().anyMatch(pos -> pos.getX() == now.getX() && pos.getZ() == now.getZ())) {
            return null;
        }
        for (BlockPos pos : room) {
            Vec3 spot = DismountHelper.findSafeDismountLocation(sleeper.getType(), level, pos, true);
            if (spot != null) {
                return spot;
            }
        }
        return null;
    }

    /** All one can get to from the bed without opening a door, nearest first, and the bed itself last. */
    private static Set<BlockPos> roomAround(Level level, BlockPos head, BlockPos foot) {
        Set<BlockPos> room = new LinkedHashSet<>();
        Queue<BlockPos> toVisit = new ArrayDeque<>(List.of(head, foot));
        while (!toVisit.isEmpty()) {
            BlockPos pos = toVisit.remove();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(direction);
                if (!next.equals(head) && !next.equals(foot) && next.distManhattan(head) <= REACH && isOpen(level, next) && isOpen(level, next.above()) && room.add(next)) {
                    toVisit.add(next);
                }
            }
        }
        room.add(foot);
        room.add(head);
        return room;
    }

    private static boolean isOpen(Level level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= LOW_ENOUGH;
    }
}
