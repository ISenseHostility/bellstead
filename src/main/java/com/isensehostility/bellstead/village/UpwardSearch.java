package com.isensehostility.bellstead.village;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.mixin.SinglePoolElementAccessor;
import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * When there is no land left, looks for a house that can have another floor. It has to be the village's own, and look exactly the
 * way it was built: whatever a player has changed or added to stays the way it is.
 */
final class UpwardSearch {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The same blocks, only older. */
    private static final Map<Block, Block> WITHOUT_MOSS = Map.of(Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE_STAIRS, Blocks.COBBLESTONE_STAIRS,
            Blocks.MOSSY_COBBLESTONE_SLAB, Blocks.COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_WALL, Blocks.COBBLESTONE_WALL);

    /**
     * A house as it stands.
     *
     * @param corner where the corner of the original design is, without any stairs
     */
    private record Standing(Identifier id, Rotation rotation, int floors, Storeys.@Nullable Flight flight, BlockPos corner) {
        @Nullable HouseDesign design(ServerLevel level) {
            return HouseDesign.get(level, id, rotation, floors, flight);
        }

        /** What it could become, the best first. A house that has stairs already goes on from there. */
        List<HouseDesign> options(ServerLevel level) {
            HouseDesign original = HouseDesign.get(level, id, rotation);
            Storeys storeys = original == null ? null : original.storeys();
            if (storeys == null) {
                return List.of();
            }
            return (flight == null ? storeys.flights() : List.of(flight)).stream()
                    .map(f -> HouseDesign.get(level, id, rotation, floors + 1, f)).filter(Objects::nonNull).toList();
        }
    }

    private final ServerLevel level;
    private final Village village;
    private final PlotSearch land;
    private final ArrayDeque<Standing> toExamine = new ArrayDeque<>();
    /** Works out what the houses could look like. That takes a while, but only needs to happen once for every kind of house. */
    private final CompletableFuture<Map<Standing, List<HouseDesign>>> options;
    private PlotSearch.@Nullable Plot best;
    private double bestScore = Double.MAX_VALUE;

    UpwardSearch(ServerLevel level, Village village, PlotSearch land) {
        this.level = level;
        this.village = village;
        this.land = land;
        for (House house : village.houses.values()) {
            Standing standing = house.ownedByVillage ? identify(house) : null;
            if (standing != null && standing.floors < Config.maxFloors() && !toExamine.contains(standing)) {
                toExamine.add(standing);
            }
        }
        List<Standing> all = List.copyOf(toExamine);
        this.options = CompletableFuture.supplyAsync(() -> {
            Map<Standing, List<HouseDesign>> result = new HashMap<>();
            all.forEach(standing -> result.put(standing, standing.options(level)));
            return result;
        }, Util.backgroundExecutor());
    }

    PlotSearch.@Nullable Plot result() {
        return best;
    }

    /** Looks at one house. Returns false once all have been seen. */
    boolean advance() {
        if (!options.isDone()) {
            return true;
        }
        if (options.isCompletedExceptionally()) {
            LOGGER.error("Could not work out how to put another floor on a house in {}", village.name(), Game.problem(options));
            return false;
        }
        Standing standing = toExamine.poll();
        if (standing == null) {
            return false;
        }
        HouseDesign now = standing.design(level);
        List<HouseDesign> possible = options.join().getOrDefault(standing, List.of());
        if (now != null && !possible.isEmpty() && isUnchanged(standing, now)) {
            for (int i = 0; i < possible.size(); i++) {
                HouseDesign taller = possible.get(i);
                double score = score(standing, taller) + i;
                if (score < bestScore && fits(taller, cornerOf(standing, taller))) {
                    bestScore = score;
                    BlockPos corner = cornerOf(standing, taller);
                    best = new PlotSearch.Plot(taller, corner, land.pathFrom(corner.offset(taller.front)));
                }
            }
        }
        return true;
    }

    private static BlockPos cornerOf(Standing standing, HouseDesign design) {
        return standing.corner.subtract(design.shift);
    }

    // Which house is this

    private @Nullable Standing identify(House house) {
        BlockPos bed = house.position();
        // Not while someone is still at it, even if there is nothing to see of it yet.
        if (village.buildings.stream().anyMatch(building -> !building.finished && building.contains(bed))) {
            return null;
        }
        for (Building building : village.buildings) {
            if (building.contains(bed)) {
                HouseDesign design = HouseDesign.get(level, building.design, building.rotation, building.floors(), building.flight());
                boolean isInUse = building.meantFor.isEmpty();
                return isInUse && design != null
                        ? new Standing(building.design, building.rotation, building.floors(), building.flight(), building.corner.offset(design.shift)) : null;
            }
        }
        return level.structureManager().getStructureWithPieceAt(bed, StructureTags.VILLAGE).getPieces().stream()
                .filter(piece -> piece.getBoundingBox().isInside(bed)).filter(PoolElementStructurePiece.class::isInstance).map(PoolElementStructurePiece.class::cast)
                .filter(piece -> piece.getElement() instanceof SinglePoolElement)
                .flatMap(piece -> ((SinglePoolElementAccessor) piece.getElement()).bellstead$getTemplate().left().stream()
                        .map(id -> new Standing(id, piece.getRotation(), 1, null,
                                new BlockPos(piece.getBoundingBox().minX(), piece.getBoundingBox().minY(), piece.getBoundingBox().minZ()))))
                .findFirst().orElse(null);
    }

    static boolean isSame(BlockState planned, BlockState present) {
        Block block = WITHOUT_MOSS.getOrDefault(present.getBlock(), present.getBlock());
        return planned.is(block) || NaturalBlocks.isGround(planned) && NaturalBlocks.isGround(present);
    }

    /** Whether everything is still in its place, and nothing was added that villagers would not have put there. */
    private boolean isUnchanged(Standing standing, HouseDesign design) {
        BlockPos corner = cornerOf(standing, design);
        BoundingBox box = BoundingBox.fromCorners(corner, corner.offset(design.size).offset(-1, -1, -1));
        if (!level.hasChunksAt(box.minX() - 2, box.minZ() - 2, box.maxX() + 2, box.maxZ() + 2) || hasBelongingsOfPlayers(box)
                || village.houses.values().stream().anyMatch(house -> !house.ownedByVillage && house.beds().stream().anyMatch(box::isInside))) {
            return false;
        }
        HouseDesign original = HouseDesign.get(level, standing.id, standing.rotation);
        Storeys storeys = original == null ? null : original.storeys();
        if (storeys == null) {
            return false;
        }
        for (Map.Entry<BlockPos, BlockState> entry : design.blocks().entrySet()) {
            BlockState planned = entry.getValue();
            if (!Storeys.isLoose(planned) && !planned.is(BlockTags.BEDS) && !NaturalBlocks.isGround(planned)
                    && !isSame(planned, level.getBlockState(corner.offset(entry.getKey())))) {
                return false;
            }
            if (entry.getKey().getY() > storeys.feet() + 1 && !planned.isAir() && hasSomethingAttached(design, corner, entry.getKey())) {
                return false;
            }
        }
        for (BlockPos cell : storeys.interior()) {
            for (int y = storeys.feet(); y < design.size.getY(); y++) {
                BlockPos pos = cell.offset(design.shift).atY(y);
                BlockState present = level.getBlockState(corner.offset(pos));
                BlockState planned = design.blocks().getOrDefault(pos, Blocks.AIR.defaultBlockState());
                if (!NaturalBlocks.isGrowth(present) && !isSame(planned, present) && !present.is(BlockTags.BEDS) && !present.is(Blocks.CHEST)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether there is something on the roof or hanging from it that did not come with the house. */
    private boolean hasSomethingAttached(HouseDesign design, BlockPos corner, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockPos next = pos.relative(direction);
            BlockState present = level.getBlockState(corner.offset(next));
            if (!NaturalBlocks.isNatural(present) && !present.is(BlockTags.LOGS) && !present.is(BlockTags.BEDS) && !present.is(Blocks.CHEST)
                    && design.blocks().getOrDefault(next, Blocks.AIR.defaultBlockState()).isAir()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasBelongingsOfPlayers(BoundingBox box) {
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                if (village.playerGround.isMarked(x, z)) {
                    return true;
                }
            }
        }
        return !level.getEntitiesOfClass(Entity.class, AABB.of(box).inflate(1), PlotSearch::isPutThereBySomeone).isEmpty();
    }

    // Whether there is room for more

    private boolean fits(HouseDesign design, BlockPos corner) {
        BoundingBox box = BoundingBox.fromCorners(corner, corner.offset(design.size).offset(-1, -1, -1));
        if (!land.canWalkTo(corner.offset(design.front)) || village.buildings.stream().anyMatch(building -> !building.finished && building.box().intersects(box))) {
            return false;
        }
        for (HouseDesign.Step first : design.steps) {
            for (HouseDesign.Step step = first; step != null; step = step.rest()) {
                if (!isFree(design, corner, step)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isFree(HouseDesign design, BlockPos corner, HouseDesign.Step step) {
        BlockPos pos = corner.offset(step.pos());
        BlockState present = level.getBlockState(pos);
        if (village.playerGround.isMarked(pos.getX(), pos.getZ())) {
            return false;
        }
        boolean isGroundLevel = step.pos().getY() < design.ground;
        boolean mayGo = step.before() != null && isSame(step.before(), present) || (isGroundLevel ? NaturalBlocks.isNatural(present) : NaturalBlocks.isGrowth(present))
                || step.state() != null && isSame(step.state(), present);
        if (!mayGo) {
            return false;
        }
        // Not across a street, nor right in front of someone else's door.
        boolean isObstacle = step.state() != null && step.before() == null && !isGroundLevel && step.pos().getY() < design.ground + 3;
        return !isObstacle || !land.isPath(pos.getX(), pos.getZ()) && Direction.Plane.HORIZONTAL.stream().map(pos::relative)
                .noneMatch(side -> level.getBlockState(side).is(BlockTags.DOORS) && !design.blocks().getOrDefault(side.subtract(corner), Blocks.AIR.defaultBlockState()).is(BlockTags.DOORS));
    }

    /** Lower is better. Room for everyone comes first, then grown children like to live with their parents, and low houses go before high ones. */
    private double score(Standing standing, HouseDesign taller) {
        HousingNeeds.Need need = land.need;
        int missing = Math.max(0, need.size() - taller.beds) * 5 + Math.max(0, need.wanted() - taller.beds);
        BlockPos corner = cornerOf(standing, taller);
        boolean isAtParents = need.people().stream().map(village.residents::get).filter(Objects::nonNull).flatMap(r -> r.parents.stream()).map(village.residents::get)
                .filter(Objects::nonNull).map(parent -> parent.bed).filter(Objects::nonNull)
                .anyMatch(bed -> BoundingBox.fromCorners(corner, corner.offset(taller.size)).isInside(bed));
        return 40 * missing + 15 * (standing.floors - 1) - (isAtParents ? 12 : 0) + taller.amountOfBlocks / 50.0 + Math.sqrt(corner.distSqr(need.near())) / 12;
    }
}
