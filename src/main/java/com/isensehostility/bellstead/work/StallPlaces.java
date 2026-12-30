package com.isensehostility.bellstead.work;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.isensehostility.bellstead.village.HouseScanner;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Village;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Finds level, open ground around the bell to put stalls on. Nothing is cleared or built for them. */
final class StallPlaces {
    private static final int NEAREST = 3;
    private static final int FARTHEST = 14;
    private static final int MAX_CLIMB = 4;
    /** How much closer another place must be to make up for not facing the bell. */
    private static final double FACING_AWAY = 6;
    private static final int HEADROOM = 3;

    private StallPlaces() {
    }

    /** The best places, not counting any that overlap with the stalls already there. */
    static List<Market.Place> find(ServerLevel level, Village village, Market market, int limit) {
        BlockPos bell = village.center();
        return BlockPos.betweenClosedStream(bell.offset(-FARTHEST, 0, -FARTHEST), bell.offset(FARTHEST, 0, FARTHEST)).map(BlockPos::immutable)
                .filter(pos -> distance(bell, pos) >= NEAREST && distance(bell, pos) <= FARTHEST && level.isLoaded(pos))
                .map(pos -> pos.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())))
                .filter(pos -> Math.abs(pos.getY() - bell.getY()) <= MAX_CLIMB)
                .flatMap(pos -> Direction.Plane.HORIZONTAL.stream().map(front -> new Market.Place(pos, front)))
                .sorted(Comparator.comparingDouble(place -> badness(bell, place)))
                .filter(place -> isFree(level, market, place))
                .limit(limit).toList();
    }

    private static double distance(BlockPos bell, BlockPos pos) {
        return Math.hypot(pos.getX() - bell.getX(), pos.getZ() - bell.getZ());
    }

    private static double badness(BlockPos bell, Market.Place place) {
        double distance = distance(bell, place.counter());
        double towardsBell = ((bell.getX() - place.counter().getX()) * place.front().getStepX()
                + (bell.getZ() - place.counter().getZ()) * place.front().getStepZ()) / distance;
        return distance + FACING_AWAY * (1 - towardsBell);
    }

    private static boolean isFree(ServerLevel level, Market market, Market.Place place) {
        List<BlockPos> ground = place.ground();
        return ground.stream().allMatch(pos -> isOpenGround(level, pos))
                && market.stalls().stream().map(stall -> stall.place.ground()).flatMap(List::stream).noneMatch(ground::contains);
    }

    /** Level with the surface, with nothing above it and nothing fragile below. */
    private static boolean isOpenGround(ServerLevel level, BlockPos pos) {
        if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) != pos.getY()) {
            return false;
        }
        BlockState below = level.getBlockState(pos.below());
        return below.getFluidState().isEmpty() && !HouseScanner.isFarmland(below)
                && below.getCollisionShape(level, pos.below()).max(Direction.Axis.Y) >= 0.9
                && Stream.iterate(pos, BlockPos::above).limit(HEADROOM).allMatch(at -> level.getBlockState(at).getCollisionShape(level, at).isEmpty());
    }
}
