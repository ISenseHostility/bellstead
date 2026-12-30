package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.longs.LongSet;
import com.isensehostility.bellstead.Game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Finds floor space for extra beds and a chest, and puts them there. A spot only counts if everything in the room can still be
 * reached afterwards: no doorway blocked, no corner cut off, no workstation or other bed boxed in.
 */
final class Furnisher {
    static final int MAX_BEDS = 4;
    private static final int MAX_ROOM_WIDTH = 16;
    private static final int CHEST_SPOTS_TO_COMPARE = 6;
    private static final int MIN_FLOOR_LEFT = 3;
    /** Fewer cells than this at one height are the top of some furniture, not a floor. */
    private static final int MIN_FLOOR_SIZE = 4;

    private record Spot(BlockPos foot, Direction facing) {
        BlockPos head() {
            return foot.relative(facing);
        }
    }

    private final Surroundings level;
    private final Set<BlockPos> beds;
    /** Cells inside the walls that a villager can stand in. */
    private final Set<BlockPos> floor = new HashSet<>();

    private Furnisher(Surroundings level, LongSet room, List<BlockPos> beds) {
        this.level = level;
        this.beds = new HashSet<>(beds);
        for (long cell : room) {
            BlockPos pos = BlockPos.of(cell);
            if (canStandIn(pos) && isWithinWalls(pos)) {
                floor.add(pos);
            }
        }
        Map<Integer, Long> sizes = floor.stream().collect(Collectors.groupingBy(BlockPos::getY, Collectors.counting()));
        floor.removeIf(pos -> sizes.get(pos.getY()) < MIN_FLOOR_SIZE && !level.getBlockState(pos).is(BlockTags.CLIMBABLE)
                && !level.getBlockState(pos.below()).is(BlockTags.STAIRS));
    }

    /** How many more beds would fit in a house. */
    static int spaceForBeds(ServerLevel level, LongSet room, List<BlockPos> beds) {
        return spaceForBeds(Surroundings.of(level), room, beds);
    }

    static int spaceForBeds(Surroundings level, LongSet room, List<BlockPos> beds) {
        return new Furnisher(level, room, beds).spaceLeft();
    }

    private int spaceLeft() {
        Set<BlockPos> bedsBefore = Set.copyOf(beds);
        Set<BlockPos> floorBefore = Set.copyOf(floor);
        while (beds.size() < MAX_BEDS) {
            Spot spot = bestSpot();
            if (spot == null) {
                break;
            }
            beds.add(spot.head());
            floor.remove(spot.head());
            floor.remove(spot.foot);
        }
        int found = beds.size() - bedsBefore.size();
        beds.retainAll(bedsBefore);
        floor.addAll(floorBefore);
        return Math.max(0, found);
    }

    /**
     * Puts a chest against a wall, where it costs as little room for beds as possible.
     *
     * @param people how many must be able to sleep here afterwards, counting beds not added yet
     * @return where the chest went, or null if there is no good place
     */
    static @Nullable BlockPos addChest(ServerLevel level, LongSet room, List<BlockPos> beds, int people) {
        Furnisher furnisher = new Furnisher(Surroundings.of(level), room, beds);
        BlockPos best = furnisher.placeForChest(people);
        if (best == null || !level.getEntitiesOfClass(LivingEntity.class, new AABB(best)).isEmpty()) {
            return null;
        }
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, furnisher.chestFacing(best));
        level.setBlock(best, chest, Block.UPDATE_ALL);
        level.playSound(null, best, Game.placingSound(level, chest), SoundSource.BLOCKS, 1, 0.8F);
        return best;
    }

    /** How many people a house has room for with a chest in it, or without one if there is no place for it at all. */
    static int peopleOnceFurnished(Surroundings level, LongSet room, List<BlockPos> beds) {
        Furnisher furnisher = new Furnisher(level, room, beds);
        int most = beds.size() + furnisher.spaceLeft();
        for (int people = most; people > 0; people--) {
            if (furnisher.placeForChest(people) != null) {
                return people;
            }
        }
        return most;
    }

    private @Nullable BlockPos placeForChest(int people) {
        int regions = regions(Set.of());
        int spaceBefore = spaceLeft();
        List<BlockPos> candidates = floor.stream()
                .filter(pos -> isClear(pos) && chestFacing(pos) != null)
                .sorted(Comparator.<BlockPos>comparingLong(this::openSides).thenComparing(Comparator.naturalOrder()))
                .filter(pos -> staysUsable(Set.of(pos), regions))
                .limit(CHEST_SPOTS_TO_COMPARE).toList();
        BlockPos best = null;
        int bestSpace = -1;
        for (BlockPos pos : candidates) {
            floor.remove(pos);
            int space = spaceLeft();
            floor.add(pos);
            if (space > bestSpace) {
                best = pos;
                bestSpace = space;
            }
        }
        boolean isTooFull = bestSpace < spaceBefore && beds.size() + bestSpace < Math.min(people, MAX_BEDS);
        return isTooFull ? null : best;
    }

    /** Away from a wall and towards open floor, or null if there is no such direction. */
    private @Nullable Direction chestFacing(BlockPos pos) {
        return Direction.Plane.HORIZONTAL.stream().filter(side -> floor.contains(pos.relative(side)))
                .filter(side -> {
                    BlockPos behind = pos.relative(side.getOpposite());
                    return level.getBlockState(behind).isFaceSturdy(level, behind, side);
                })
                .findFirst().orElse(null);
    }

    private long openSides(BlockPos pos) {
        return Direction.Plane.HORIZONTAL.stream().filter(side -> floor.contains(pos.relative(side))).count();
    }

    /** Adds one bed, matching those already there. Returns false if it does not fit after all. */
    static boolean addBed(ServerLevel level, LongSet room, List<BlockPos> beds) {
        Spot spot = beds.size() >= MAX_BEDS ? null : new Furnisher(Surroundings.of(level), room, beds).bestSpot();
        BlockState existing = level.getBlockState(beds.get(0));
        if (spot == null || !(existing.getBlock() instanceof BedBlock)
                || !level.getEntitiesOfClass(LivingEntity.class, new AABB(Vec3.atLowerCornerOf(spot.foot), Vec3.atLowerCornerOf(spot.foot).add(1, 1, 1)).expandTowards(Vec3.atLowerCornerOf(spot.head().subtract(spot.foot)))).isEmpty()) {
            return false;
        }
        BlockState foot = existing.getBlock().defaultBlockState().setValue(BedBlock.FACING, spot.facing).setValue(BedBlock.PART, BedPart.FOOT);
        level.setBlock(spot.foot, foot, Block.UPDATE_ALL);
        level.setBlock(spot.head(), foot.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_ALL);
        level.playSound(null, spot.foot, Game.placingSound(level, foot), SoundSource.BLOCKS, 1, 0.8F);
        return true;
    }

    private @Nullable Spot bestSpot() {
        int regions = regions(Set.of());
        List<Spot> spots = new ArrayList<>();
        for (BlockPos foot : floor) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                Spot spot = new Spot(foot, facing);
                if (floor.contains(spot.head())) {
                    spots.add(spot);
                }
            }
        }
        // Looking closely takes long, so begin with the ones that would look best.
        Map<Spot, Integer> snugness = new HashMap<>();
        spots.forEach(spot -> snugness.put(spot, snugness(spot)));
        spots.sort(Comparator.<Spot>comparingInt(snugness::get).thenComparing(Spot::foot).thenComparing(Spot::facing).reversed());
        return spots.stream().filter(spot -> fits(spot, regions)).findFirst().orElse(null);
    }

    private boolean fits(Spot spot, int regionsBefore) {
        Set<BlockPos> taken = Set.of(spot.foot, spot.head());
        return isClear(spot.foot) && floor.contains(spot.head()) && isClear(spot.head())
                && canReachBed(spot.head(), spot.facing, taken) && staysUsable(taken, regionsBefore);
    }

    /** Whether everything in the room can still be reached with something standing on these cells. */
    private boolean staysUsable(Set<BlockPos> taken, int regionsBefore) {
        if (floor.size() - taken.size() < MIN_FLOOR_LEFT || regions(taken) > regionsBefore) {
            return false;
        }
        for (BlockPos part : taken) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos neighbour = part.relative(side);
                BlockState state = level.getBlockState(neighbour);
                boolean blocked = beds.contains(neighbour) ? canReachBed(neighbour, facingOf(neighbour), Set.of()) && !canReachBed(neighbour, facingOf(neighbour), taken)
                        : (state.hasBlockEntity() || PoiTypes.hasPoi(state)) && !state.is(BlockTags.BEDS) && !hasFloorBeside(neighbour, taken);
                if (blocked) {
                    return false;
                }
            }
        }
        return true;
    }

    private @Nullable Direction facingOf(BlockPos head) {
        BlockState state = level.getBlockState(head);
        return state.hasProperty(BedBlock.FACING) ? state.getValue(BedBlock.FACING) : null;
    }

    /** People get in from the side or at the head. From beyond the foot it is too far for them. */
    private boolean canReachBed(BlockPos head, @Nullable Direction facing, Set<BlockPos> taken) {
        return hasFloorBeside(head, taken) || facing != null && Stream.of(facing.getClockWise(), facing.getCounterClockWise())
                .map(head.relative(facing.getOpposite())::relative).anyMatch(side -> floor.contains(side) && !taken.contains(side));
    }

    private boolean hasFloorBeside(BlockPos pos, Set<BlockPos> taken) {
        return Direction.Plane.HORIZONTAL.stream().map(pos::relative).anyMatch(side -> floor.contains(side) && !taken.contains(side));
    }

    /** Empty, on solid ground, and not right in front of a door or ladder. */
    private boolean isClear(BlockPos pos) {
        return level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && Direction.Plane.HORIZONTAL.stream().map(side -> level.getBlockState(pos.relative(side)))
                        .noneMatch(state -> state.is(BlockTags.DOORS) || state.is(BlockTags.CLIMBABLE));
    }

    /** Beds look best along walls and next to each other. */
    private int snugness(Spot spot) {
        int score = 0;
        for (BlockPos part : List.of(spot.foot, spot.head())) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos neighbour = part.relative(side);
                if (beds.contains(neighbour) && part.equals(spot.head()) && facingOf(neighbour) == spot.facing) {
                    score += 3;
                } else if (!floor.contains(neighbour)) {
                    score++;
                }
            }
        }
        return score;
    }

    /** Into how many separate parts the floor falls when some cells are taken away. */
    private int regions(Set<BlockPos> without) {
        Set<BlockPos> remaining = new HashSet<>(floor);
        remaining.removeAll(without);
        int regions = 0;
        while (!remaining.isEmpty()) {
            regions++;
            ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(remaining.iterator().next()));
            remaining.remove(queue.peek());
            while (!queue.isEmpty()) {
                BlockPos pos = queue.poll();
                for (Direction side : Direction.values()) {
                    // Sideways, up or down one step; or straight up and down a ladder.
                    for (int step = side.getAxis().isHorizontal() ? -1 : 0; step <= (side.getAxis().isHorizontal() ? 1 : 0); step++) {
                        BlockPos next = pos.relative(side).above(step);
                        if (remaining.remove(next)) {
                            queue.add(next);
                        }
                    }
                }
            }
        }
        return regions;
    }

    private boolean canStandIn(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(BlockTags.CLIMBABLE)) {
            return true;
        }
        BlockState ground = level.getBlockState(pos.below());
        if (ground.is(BlockTags.BEDS) || ground.hasBlockEntity() || PoiTypes.hasPoi(ground)) {
            return false;
        }
        return !state.is(BlockTags.BEDS) && HouseScanner.isOpen(level, pos) && HouseScanner.isOpen(level, pos.above())
                && !ground.getCollisionShape(level, pos.below()).isEmpty();
    }

    /** Whether there is a wall or door in every direction. The space under the eaves outside has none on one side. */
    private boolean isWithinWalls(BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos;
            for (int i = 0; ; i++) {
                next = next.relative(side);
                if (i == MAX_ROOM_WIDTH || !level.isUnderRoof(next)) {
                    return false;
                }
                if (!HouseScanner.isOpen(level, next) || level.getBlockState(next).is(BlockTags.DOORS)) {
                    break;
                }
            }
        }
        return true;
    }
}
