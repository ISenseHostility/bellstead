package com.isensehostility.bellstead.work;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.isensehostility.bellstead.village.HouseScanner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A place on the shore to stand, and water within casting distance to throw the line into.
 *
 * @param water the topmost block of the water
 */
record FishingSpot(BlockPos stand, BlockPos water) {
    /** How far from their barrel a fisherman looks for water under the open sky. */
    private static final int RANGE = 24;
    private static final int HEIGHT_RANGE = 10;
    /** Closer than this, ponds under a roof or a pier count too, and so do very small ones. */
    private static final int NEARBY = 6;
    private static final int SMALLEST_POND = 9;
    private static final int SMALLEST_NEARBY_POND = 3;
    private static final int GOOD_SIZE = 40;
    private static final int LONGEST_CAST = 6;
    private static final double EYE_HEIGHT = 1.6;
    private static final int PATHS_TO_TRY = 5;

    private record Shore(BlockPos stand, Set<BlockPos> pond, double cost) {
    }

    /** Finds a spot the villager can walk to, or null. */
    static @Nullable FishingSpot find(Worker worker, BlockPos barrel, long now) {
        ServerLevel level = worker.level();
        RandomSource random = level.getRandom();
        Set<BlockPos> water = surfaceWater(level, barrel);
        List<Shore> shores = new ArrayList<>();
        while (!water.isEmpty()) {
            Set<BlockPos> pond = takePond(water);
            boolean near = pond.stream().anyMatch(pos -> pos.closerThan(barrel, NEARBY + 1));
            if (pond.size() < (near ? SMALLEST_NEARBY_POND : SMALLEST_POND)) {
                continue;
            }
            Set<BlockPos> seen = new HashSet<>();
            for (BlockPos pos : pond) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    for (int up = 0; up <= 2; up++) {
                        BlockPos stand = pos.relative(side).above(up);
                        if (seen.add(stand) && canStandAt(level, stand) && !worker.village().isClaimed(stand, now)) {
                            double cost = Math.sqrt(stand.distSqr(barrel)) + random.nextDouble() * 4
                                    + (pond.size() < GOOD_SIZE ? 6 : 0);
                            shores.add(new Shore(stand, pond, cost));
                        }
                    }
                }
            }
        }
        shores.sort(Comparator.comparingDouble(Shore::cost));
        int tries = 0;
        for (Shore shore : shores) {
            BlockPos target = castTarget(level, shore, random);
            if (target == null) {
                continue;
            }
            if (worker.hasPathTo(shore.stand, 0)) {
                return new FishingSpot(shore.stand, target);
            }
            if (++tries >= PATHS_TO_TRY) {
                break;
            }
        }
        return null;
    }

    boolean isStillGood(ServerLevel level) {
        return level.isLoaded(stand) && level.isLoaded(water) && canStandAt(level, stand) && isSurface(level, water)
                && canSee(level, stand, water);
    }

    /** Where the bobber floats. */
    Vec3 floatAt(ServerLevel level) {
        return Vec3.atBottomCenterOf(water).add(0, level.getFluidState(water).getHeight(level, water), 0);
    }

    private static Set<BlockPos> surfaceWater(ServerLevel level, BlockPos barrel) {
        Set<BlockPos> water = new HashSet<>();
        for (int x = barrel.getX() - RANGE; x <= barrel.getX() + RANGE; x++) {
            for (int z = barrel.getZ() - RANGE; z <= barrel.getZ() + RANGE; z++) {
                BlockPos column = new BlockPos(x, barrel.getY(), z);
                if (level.isLoaded(column)) {
                    BlockPos top = column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1);
                    if (Math.abs(top.getY() - barrel.getY()) <= HEIGHT_RANGE && isSurface(level, top)) {
                        water.add(top);
                    }
                }
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(barrel.offset(-NEARBY, -4, -NEARBY), barrel.offset(NEARBY, 2, NEARBY))) {
            if (level.isLoaded(pos) && isSurface(level, pos)) {
                water.add(pos.immutable());
            }
        }
        return water;
    }

    private static boolean isSurface(ServerLevel level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && fluid.isSource() && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).isAir();
    }

    private static Set<BlockPos> takePond(Set<BlockPos> water) {
        Set<BlockPos> pond = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(water.iterator().next()));
        water.remove(queue.peek());
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            pond.add(pos);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(side);
                if (water.remove(next)) {
                    queue.add(next);
                }
            }
        }
        return pond;
    }

    private static boolean canStandAt(ServerLevel level, BlockPos pos) {
        BlockPos ground = pos.below();
        return level.isLoaded(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP) && !HouseScanner.isFarmland(level.getBlockState(ground));
    }

    /** Somewhere to cast to: preferably a few blocks out, but in a tiny pond anything will do. */
    private static @Nullable BlockPos castTarget(ServerLevel level, Shore shore, RandomSource random) {
        // The luck of each place is settled beforehand, because it may not change while they are being sorted.
        Map<BlockPos, Double> near = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(shore.stand.offset(-LONGEST_CAST, -4, -LONGEST_CAST), shore.stand.offset(LONGEST_CAST, 0, LONGEST_CAST))) {
            if (shore.pond.contains(pos)) {
                near.put(pos.immutable(), Math.abs(flatDistance(shore.stand, pos) - 3.5) + random.nextDouble());
            }
        }
        return near.keySet().stream().sorted(Comparator.comparingDouble(near::get)).limit(8).filter(pos -> canSee(level, shore.stand, pos)).findFirst().orElse(null);
    }

    private static double flatDistance(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private static boolean canSee(ServerLevel level, BlockPos stand, BlockPos water) {
        Vec3 eyes = Vec3.atBottomCenterOf(stand).add(0, EYE_HEIGHT, 0);
        Vec3 surface = Vec3.atCenterOf(water).add(0, 0.5, 0);
        return BlockGetter.traverseBlocks(eyes, surface, level,
                (l, pos) -> l.getBlockState(pos).getCollisionShape(l, pos).clip(eyes, surface, pos) == null ? null : false, l -> true);
    }
}
