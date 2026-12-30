package com.isensehostility.bellstead.work;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.platform.Platform;
import com.isensehostility.bellstead.village.Building;
import com.isensehostility.bellstead.village.Construction;
import com.isensehostility.bellstead.village.HouseScanner;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/** Works on a new house from the outside, walking round it to where the next block goes. */
final class BuildHouse implements Task {
    private static final int LONGEST_SHIFT = 1600;
    private static final int BREAK = 500;
    private static final int BREAK_AFTER_FAILING = 2400;
    private static final int TIME_PER_BLOCK = 24;
    private static final int TIME_TO_CLEAR = 10;
    private static final int TIME_TO_WALK = 600;
    /** Beyond this it is time to walk round to a better place, if there is one. */
    private static final double COMFORTABLE_REACH = 5;
    private static final int DISTANCE_FROM_HOUSE = 2;
    private static final int PLACES_TO_TRY = 3;
    private static final int MAX_CLIMB = 3;

    private long restUntil;
    private long shiftEnds;
    private @Nullable Building building;
    private @Nullable BlockPos spot;
    private long deadline;
    private long nextBlockAt;
    private final Set<BlockPos> outOfReach = new HashSet<>();

    @Override
    public Resident.Task kind() {
        return Resident.Task.BUILDING;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (now < restUntil || worker.resident().isElder() || !Config.villagersBuild() || !Platform.mayChangeBlocks(worker.level(), worker.villager())) {
            return false;
        }
        building = Construction.siteFor(worker.level(), worker.village(), worker.resident(), worker.is(Jobs.NONE), now);
        BlockPos next = building == null ? null : Construction.next(worker.level(), worker.village(), building, now);
        if (next == null) {
            building = null;
            return false;
        }
        outOfReach.clear();
        if (!worker.canGetTo(building.front(), 2)) {
            building = null;
            restUntil = now + BREAK_AFTER_FAILING;
            return false;
        }
        building.builders().add(worker.resident().id);
        shiftEnds = now + LONGEST_SHIFT;
        goTo(worker, chooseSpot(worker, next, now), now);
        return true;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        if (building == null || spot == null || !worker.village().buildings().contains(building)) {
            return false;
        }
        if (!worker.isWithin(spot, 2)) {
            if (now > deadline) {
                if (spot.equals(building.front())) {
                    restUntil = now + BREAK_AFTER_FAILING;
                    return false;
                }
                outOfReach.add(spot);
                goTo(worker, building.front(), now);
            }
            worker.walkTo(spot, 1);
            nextBlockAt = 0;
            return true;
        }
        BlockPos next = Construction.next(worker.level(), worker.village(), building, now);
        if (next == null || now >= shiftEnds) {
            return false;
        }
        if (nextBlockAt == 0) {
            if (distance(spot, next) > COMFORTABLE_REACH) {
                BlockPos better = chooseSpot(worker, next, now);
                if (distance(better, next) < distance(spot, next) - 1) {
                    goTo(worker, better, now);
                    return true;
                }
            }
            BlockState material = Construction.material(worker.level(), building);
            worker.hold(material.isAir() ? new ItemStack(Items.IRON_SHOVEL) : new ItemStack(material.getBlock()));
            nextBlockAt = now + (material.isAir() ? TIME_TO_CLEAR : TIME_PER_BLOCK);
        }
        worker.lookAt(next);
        if (now >= nextBlockAt) {
            nextBlockAt = 0;
            if (Construction.work(worker.level(), worker.village(), building, worker.villager(), now)) {
                worker.data().setDirty();
            }
        }
        return true;
    }

    @Override
    public void end(Worker worker, long now) {
        if (building != null) {
            building.builders().remove(worker.resident().id);
        }
        if (spot != null) {
            worker.village().unclaim(spot);
        }
        building = null;
        spot = null;
        restUntil = Math.max(restUntil, now + BREAK);
        worker.hold(ItemStack.EMPTY);
    }

    private void goTo(Worker worker, BlockPos place, long now) {
        if (spot != null) {
            worker.village().unclaim(spot);
        }
        spot = place;
        deadline = now + TIME_TO_WALK;
        nextBlockAt = 0;
        worker.stopWalking();
        worker.village().claim(spot, shiftEnds);
    }

    private static double distance(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /** The place just outside the house that is closest to the next block. */
    private BlockPos chooseSpot(Worker worker, BlockPos next, long now) {
        BoundingBox box = building.box().inflatedBy(DISTANCE_FROM_HOUSE);
        List<BlockPos> places = Stream.concat(
                BlockPos.betweenClosedStream(box.minX(), 0, box.minZ(), box.maxX(), 0, box.minZ()).map(BlockPos::immutable),
                Stream.concat(BlockPos.betweenClosedStream(box.minX(), 0, box.maxZ(), box.maxX(), 0, box.maxZ()).map(BlockPos::immutable),
                        Stream.concat(BlockPos.betweenClosedStream(box.minX(), 0, box.minZ() + 1, box.minX(), 0, box.maxZ() - 1).map(BlockPos::immutable),
                                BlockPos.betweenClosedStream(box.maxX(), 0, box.minZ() + 1, box.maxX(), 0, box.maxZ() - 1).map(BlockPos::immutable))))
                .filter(place -> worker.level().isLoaded(place))
                .map(place -> place.atY(worker.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place.getX(), place.getZ())))
                .filter(place -> Math.abs(place.getY() - building.front().getY()) <= MAX_CLIMB && isGoodToStandOn(worker.level(), place))
                .filter(place -> !outOfReach.contains(place) && (place.equals(spot) || !worker.village().isClaimed(place, now)))
                .sorted(Comparator.comparingDouble(place -> distance(place, next))).limit(PLACES_TO_TRY).toList();
        for (BlockPos place : places) {
            if (worker.canGetTo(place, 1)) {
                return place;
            }
            outOfReach.add(place);
        }
        return building.front();
    }

    private static boolean isGoodToStandOn(ServerLevel level, BlockPos place) {
        BlockState ground = level.getBlockState(place.below());
        return ground.getFluidState().isEmpty() && !HouseScanner.isFarmland(ground)
                && level.getBlockState(place).getCollisionShape(level, place).isEmpty()
                && level.getBlockState(place.above()).getCollisionShape(level, place.above()).isEmpty();
    }
}
