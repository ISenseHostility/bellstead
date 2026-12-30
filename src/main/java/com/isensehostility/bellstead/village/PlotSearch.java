package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntPredicate;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Looks for a piece of land within a village on which a new house could stand. It has to be untouched, level enough, clear of
 * everything people have made, and within walking distance of the bell. Done bit by bit, since villages are large.
 */
final class PlotSearch {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CHUNKS_AT_ONCE = 6;
    /** Leaves the market its place, and the village an open centre. */
    private static final int NEAREST_TO_BELL = 16;
    /** Between the house and anything that is not part of the landscape. */
    private static final int CLEARANCE = 2;
    /** Between the house and where a player has built or dug. */
    private static final int CLEARANCE_FROM_PLAYERS = 4;
    private static final int LONGEST_PATH = 24;
    private static final int MOST_DIGGING = 1;
    private static final int MOST_FILLING = 2;
    /** How much of a village has to be loaded to make a good choice, and how much to be sure that there is none. */
    private static final double SEEN_ENOUGH = 0.9;
    private static final double SEEN_EVERYTHING = 0.99;

    private static final byte KNOWN = 1;
    /** Untouched land. */
    private static final byte FREE = 2;
    private static final byte PATH = 4;
    private static final byte WALKABLE = 8;
    private static final byte OF_PLAYER = 16;

    /** What to build and where. */
    record Plot(HouseDesign design, BlockPos corner, List<BlockPos> path) {
        BlockPos front() {
            return corner.offset(design.front);
        }
    }

    enum Outcome {
        BUSY, FOUND, NO_ROOM,
        /** Too little of the village was loaded to tell. */
        UNKNOWN
    }

    final HousingNeeds.Need need;
    private final ServerLevel level;
    private final Village village;
    private final BlockPos bell;
    private final int radius;
    private final int width;
    private final int minX;
    private final int minZ;
    /** The height of the first clear block in each column. */
    private final int[] heights;
    private final byte[] kinds;
    /** Counts of unsuitable columns, and of path, to the northwest of each column. Tells at once whether a rectangle has any. */
    private int[] taken = {};
    private int[] paths = {};
    /** How far it is to walk to the nearest path, or to the bell if there are none, or -1 if there is no way. */
    private final int[] distances;
    private final int[] towardsPath;
    private final ArrayDeque<int[]> chunksToSee = new ArrayDeque<>();
    /** What is there besides blocks: from x and z, to x and z, and how far to stay away. */
    private final List<int[]> things = new ArrayList<>();
    private final Map<Identifier, Integer> built = new HashMap<>();
    /** The part that needs nothing but what has been gathered before. It would take too long for one tick, so it happens on the side. */
    private @Nullable CompletableFuture<Void> choice;
    private @Nullable Plot best;
    /** What to do when there is no land left. */
    private @Nullable UpwardSearch upwards;
    private double bestScore = Double.MAX_VALUE;
    private final RandomSource random = RandomSource.create();
    private int columnsSeen;

    PlotSearch(ServerLevel level, Village village, HousingNeeds.Need need) {
        this.need = need;
        this.level = level;
        this.village = village;
        this.bell = village.center;
        this.radius = Config.villageRadius();
        this.width = 2 * radius + 1;
        this.minX = bell.getX() - radius;
        this.minZ = bell.getZ() - radius;
        this.heights = new int[width * width];
        this.kinds = new byte[width * width];
        this.distances = new int[width * width];
        this.towardsPath = new int[width * width];
        for (int chunkX = minX >> 4; chunkX <= minX + width - 1 >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= minZ + width - 1 >> 4; chunkZ++) {
                chunksToSee.add(new int[] { chunkX, chunkZ });
            }
        }
    }

    @Nullable Plot result() {
        return best;
    }

    /** Does a little of the work. Call every tick until the outcome is known. */
    Outcome advance() {
        if (!chunksToSee.isEmpty()) {
            for (int i = 0; i < CHUNKS_AT_ONCE && !chunksToSee.isEmpty(); i++) {
                int[] chunk = chunksToSee.poll();
                look(chunk[0], chunk[1]);
            }
            return Outcome.BUSY;
        }
        if (choice == null) {
            if (!hasSeen(SEEN_ENOUGH)) {
                return Outcome.UNKNOWN;
            }
            lookForThings();
            String style = HouseDesign.styleOf(level, bell);
            choice = CompletableFuture.runAsync(() -> choose(style), Util.backgroundExecutor());
        }
        if (!choice.isDone()) {
            return Outcome.BUSY;
        }
        if (choice.isCompletedExceptionally()) {
            LOGGER.error("Could not look for a place for a new house in {}", village.name(), Game.problem(choice));
            return Outcome.UNKNOWN;
        }
        if (best == null && !hasSeen(SEEN_EVERYTHING)) {
            return Outcome.UNKNOWN;
        }
        if (best == null && Config.maxFloors() > 1) {
            if (upwards == null) {
                upwards = new UpwardSearch(level, village, this);
            }
            if (upwards.advance()) {
                return Outcome.BUSY;
            }
            best = upwards.result();
        }
        return best != null ? Outcome.FOUND : Outcome.NO_ROOM;
    }

    /** Whether people get here from the bell. Only once all land has been looked at. */
    boolean canWalkTo(BlockPos pos) {
        return isInside(pos.getX(), pos.getZ()) && distances[index(pos.getX(), pos.getZ())] >= 0 && heights[index(pos.getX(), pos.getZ())] == pos.getY();
    }

    boolean isPath(int x, int z) {
        return isInside(x, z) && (kinds[index(x, z)] & PATH) != 0;
    }

    List<BlockPos> pathFrom(BlockPos pos) {
        return pathFrom(pos.getX(), pos.getZ());
    }

    /** Whether this is not a block, but somebody put it there all the same. */
    static boolean isPutThereBySomeone(Entity entity) {
        return entity instanceof ArmorStand || Game.isPutDown(entity) || entity instanceof Display;
    }

    /** Runs on another thread, so this must not look at the world or the village. */
    private void choose(String style) {
        for (int index = 0; index < kinds.length; index++) {
            if ((kinds[index] & OF_PLAYER) != 0) {
                int x = minX + index % width;
                int z = minZ + index / width;
                exclude(x, z, x, z, CLEARANCE_FROM_PLAYERS - CLEARANCE);
            }
        }
        things.forEach(thing -> exclude(thing[0], thing[1], thing[2], thing[3], thing[4]));
        taken = count(FREE | PATH, false);
        paths = count(PATH, true);
        measureDistances(this::isAtTheBell);
        measureDistances(index -> distances[index] >= 0 && (kinds[index] & PATH) != 0);
        for (Suitable group : suitableDesigns(style)) {
            for (Identifier id : group.designs) {
                for (Rotation rotation : Rotation.values()) {
                    HouseDesign design = HouseDesign.get(level, id, rotation);
                    // Some have room for one bed less when they face the other way.
                    if (design != null && design.beds >= group.leastBeds) {
                        tryEverywhere(design);
                    }
                }
            }
            if (best != null) {
                return;
            }
        }
    }

    private boolean hasSeen(double part) {
        return columnsSeen >= part * Math.PI * radius * radius;
    }

    private int index(int x, int z) {
        return (z - minZ) * width + x - minX;
    }

    private boolean isInside(int x, int z) {
        return x >= minX && z >= minZ && x < minX + width && z < minZ + width;
    }

    private boolean isWithinVillage(int x, int z) {
        long dx = x - bell.getX();
        long dz = z - bell.getZ();
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    private void look(int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkX << 4; x < (chunkX << 4) + 16; x++) {
            for (int z = chunkZ << 4; z < (chunkZ << 4) + 16; z++) {
                if (isInside(x, z) && isWithinVillage(x, z)) {
                    int height = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
                    heights[index(x, z)] = height;
                    kinds[index(x, z)] = judge(chunk, pos.set(x, height, z), chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
                    columnsSeen++;
                }
            }
        }
    }

    private byte judge(LevelChunk chunk, BlockPos.MutableBlockPos pos, int top) {
        int height = pos.getY();
        if (height - 3 < Game.bottom(level)) {
            return KNOWN;
        }
        BlockState surface = chunk.getBlockState(pos.setY(height - 1));
        double step = surface.getCollisionShape(chunk, pos).max(Direction.Axis.Y);
        byte kind = KNOWN;
        if (surface.getFluidState().isEmpty() && step > 0 && step <= 1 && isOpen(chunk, pos.setY(height)) && isOpen(chunk, pos.setY(height + 1))) {
            kind |= WALKABLE;
        }
        if (isPath(surface)) {
            return (byte) (kind | PATH);
        }
        if (!NaturalBlocks.isGround(surface) || !NaturalBlocks.isGround(chunk.getBlockState(pos.setY(height - 2)))
                || !NaturalBlocks.isGround(chunk.getBlockState(pos.setY(height - 3)))) {
            return kind;
        }
        for (int y = height; y <= top; y++) {
            if (!NaturalBlocks.isGrowth(chunk.getBlockState(pos.setY(y)))) {
                return kind;
            }
        }
        return (byte) (kind | FREE);
    }

    private static boolean isOpen(LevelChunk chunk, BlockPos pos) {
        return HouseScanner.isOpen(chunk, pos);
    }

    private static boolean isPath(BlockState state) {
        return state.is(Blocks.DIRT_PATH) || state.is(Blocks.SMOOTH_SANDSTONE);
    }

    private void lookForThings() {
        village.playerGround.forEach((x, z) -> {
            if (isInside(x, z)) {
                kinds[index(x, z)] |= OF_PLAYER;
            }
        });
        for (Building building : village.buildings) {
            built.merge(building.design, 1, Integer::sum);
            if (!building.finished) {
                BoundingBox box = building.box();
                things.add(new int[] { box.minX(), box.minZ(), box.maxX(), box.maxZ(), 0 });
            }
        }
        for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(minX, Game.bottom(level), minZ, minX + width, Game.top(level), minZ + width),
                PlotSearch::isPutThereBySomeone)) {
            things.add(new int[] { entity.getBlockX(), entity.getBlockZ(), entity.getBlockX(), entity.getBlockZ(), 1 });
        }
    }

    private void exclude(int fromX, int fromZ, int toX, int toZ, int margin) {
        for (int x = fromX - margin; x <= toX + margin; x++) {
            for (int z = fromZ - margin; z <= toZ + margin; z++) {
                if (isInside(x, z)) {
                    kinds[index(x, z)] &= ~(FREE | PATH);
                }
            }
        }
    }

    /** Sums over all columns to the northwest, with an empty row and column in front. */
    private int[] count(int kind, boolean present) {
        int[] sums = new int[(width + 1) * (width + 1)];
        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                boolean counts = (kinds[z * width + x] & kind) != 0 == present;
                sums[(z + 1) * (width + 1) + x + 1] = (counts ? 1 : 0) + sums[z * (width + 1) + x + 1] + sums[(z + 1) * (width + 1) + x] - sums[z * (width + 1) + x];
            }
        }
        return sums;
    }

    private int sum(int[] sums, int fromX, int fromZ, int toX, int toZ) {
        int left = fromX - minX;
        int top = fromZ - minZ;
        int right = toX - minX + 1;
        int bottom = toZ - minZ + 1;
        int row = width + 1;
        return sums[bottom * row + right] - sums[top * row + right] - sums[bottom * row + left] + sums[top * row + left];
    }

    private boolean isAtTheBell(int index) {
        return Math.abs(minX + index % width - bell.getX()) <= 4 && Math.abs(minZ + index / width - bell.getZ()) <= 4
                && (kinds[index] & WALKABLE) != 0 && Math.abs(heights[index] - bell.getY()) <= 3;
    }

    /**
     * Spreads out over the ground: first from the bell, to see how far people can walk, and then once more from every path found on the way.
     * Without any paths the distance to the bell will do.
     */
    private void measureDistances(IntPredicate isStart) {
        int[] queue = new int[distances.length];
        int end = 0;
        for (int index = 0; index < distances.length; index++) {
            if (isStart.test(index)) {
                queue[end++] = index;
            }
        }
        if (end == 0) {
            return;
        }
        Arrays.fill(distances, -1);
        for (int i = 0; i < end; i++) {
            distances[queue[i]] = 0;
            towardsPath[queue[i]] = queue[i];
        }
        int[] sides = { -1, 1, -width, width };
        for (int i = 0; i < end; i++) {
            int index = queue[i];
            for (int side : sides) {
                int next = index + side;
                boolean sameRow = Math.abs(side) != 1 || Math.floorDiv(next, width) == index / width;
                if (next >= 0 && next < distances.length && sameRow && distances[next] < 0 && (kinds[next] & WALKABLE) != 0
                        && Math.abs(heights[next] - heights[index]) <= 1) {
                    distances[next] = distances[index] + 1;
                    towardsPath[next] = index;
                    queue[end++] = next;
                }
            }
        }
    }

    private record Suitable(int leastBeds, List<Identifier> designs) {
    }

    /** First those with room for as many as they would like, then at least for everyone there is, and otherwise the largest. */
    private List<Suitable> suitableDesigns(String style) {
        List<HouseDesign> known = HouseDesign.idsOf(level, style).stream().map(id -> HouseDesign.get(level, id, Rotation.NONE)).filter(Objects::nonNull).toList();
        int largest = known.stream().mapToInt(d -> d.beds).max().orElse(0);
        int wanted = Math.min(need.wanted(), largest);
        int size = Math.min(need.size(), largest);
        int needed = Math.min(wanted, Math.max(size, Math.min(2, wanted)));
        return List.of(new Suitable(wanted, known.stream().filter(d -> d.beds >= wanted).map(d -> d.id).toList()),
                new Suitable(needed, known.stream().filter(d -> d.beds >= needed).map(d -> d.id).toList()));
    }

    private void tryEverywhere(HouseDesign design) {
        for (int z = minZ + CLEARANCE; z + design.size.getZ() + CLEARANCE < minZ + width; z++) {
            tryRow(design, z);
        }
    }

    private void tryRow(HouseDesign design, int z) {
        Vec3i size = design.size;
        int toZ = z + size.getZ() - 1;
        int frontZ = z + design.front.getZ();
        // Not every new house should look the same, nor be larger than it has to be.
        double startingScore = 6 * built.getOrDefault(design.id, 0) + 2 * Math.max(0, design.beds - need.wanted()) + design.amountOfBlocks / 30.0;
        for (int x = minX + CLEARANCE; x + size.getX() + CLEARANCE < minX + width; x++) {
            int toX = x + size.getX() - 1;
            int frontX = x + design.front.getX();
            int distance = distances[index(frontX, frontZ)];
            if (distance < 0 || sum(taken, x - CLEARANCE, z - CLEARANCE, toX + CLEARANCE, toZ + CLEARANCE) > 0 || sum(paths, x - 1, z - 1, toX + 1, toZ + 1) > 0) {
                continue;
            }
            double toBell = Math.hypot(Math.max(0, Math.max(x - bell.getX(), bell.getX() - toX)), Math.max(0, Math.max(z - bell.getZ(), bell.getZ() - toZ)));
            double score = startingScore + distance + 0.5 * toBell + 4 * random.nextDouble();
            if (toBell < NEAREST_TO_BELL || score >= bestScore) {
                continue;
            }
            int ground = heights[index(frontX, frontZ)];
            score += 0.25 * earthwork(x, z, toX, toZ, ground);
            if (score < bestScore) {
                bestScore = score;
                best = new Plot(design, new BlockPos(x, ground - design.ground, z), pathFrom(frontX, frontZ));
            }
        }
    }

    /** How uneven the plot is, compared to the ground in front of the door. */
    private double earthwork(int fromX, int fromZ, int toX, int toZ, int ground) {
        int total = 0;
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = fromX; x <= toX; x++) {
                int difference = heights[index(x, z)] - ground;
                if (difference > MOST_DIGGING || difference < -MOST_FILLING) {
                    return Double.POSITIVE_INFINITY;
                }
                total += Math.abs(difference);
            }
        }
        return total;
    }

    /** The ground between the door and the nearest path. Empty if that is too far. */
    private List<BlockPos> pathFrom(int x, int z) {
        List<BlockPos> path = new ArrayList<>();
        int index = index(x, z);
        if (distances[index] > LONGEST_PATH || (kinds[endOf(index)] & PATH) == 0) {
            return List.of();
        }
        while ((kinds[index] & PATH) == 0) {
            path.add(new BlockPos(minX + index % width, heights[index] - 1, minZ + index / width));
            index = towardsPath[index];
        }
        Collections.reverse(path);
        return path;
    }

    private int endOf(int index) {
        while (distances[index] > 0) {
            index = towardsPath[index];
        }
        return index;
    }
}
