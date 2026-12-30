package com.isensehostility.bellstead.village;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.platform.Platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** Has those who need a house build one, block by block, without touching anything but nature. */
public final class Construction {
    private static final int MOST_AT_ONCE = 3;
    private static final int PEOPLE_PER_SITE = 25;
    private static final int MOST_BUILDERS = 3;
    /** After this long without anyone working on it, everybody lends a hand. */
    private static final long NEGLECTED_AFTER = 24000L;
    /** After this long the village no longer counts on it. Those it was meant for can start another one, though it still gets finished if anyone can. */
    private static final long GIVEN_UP_AFTER = 72000L;
    /** Longer than between two updates, so nobody was around in the meantime. */
    private static final long AWAY = 1200;
    private static final long TIME_TO_MOVE_IN = 48000L;
    private static final int TRY_AGAIN_WHEN_FULL = 24000;
    private static final int TRY_AGAIN_WHEN_UNSURE = 1200;
    private static final int PATIENCE = 60;
    private static final int DEEPEST_FOUNDATION = 3;
    /** Villages like to keep the shapes of the design as they are, whatever stands next to them. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private Construction() {
    }

    // Planning

    /** Looks after the building sites, and starts a new one if people need it. */
    static void update(ServerLevel level, Village village, long now) {
        if (now - village.lastSiteUpdate > AWAY) {
            village.buildings.stream().filter(building -> !building.finished).forEach(building -> building.lastWork = now);
        }
        village.lastSiteUpdate = now;
        village.buildings.removeIf(building -> isGone(level, village, building, now));
        List<Building> unfinished = village.buildings.stream().filter(building -> !building.finished).toList();
        List<Building> givenUp = unfinished.stream().filter(building -> now - building.lastWork > GIVEN_UP_AFTER).toList();
        givenUp.forEach(building -> building.meantFor.clear());
        if (!Config.villagersBuild() || village.plotSearch != null || now < village.nextPlotSearch
                || village.living().size() >= Config.maxPopulation() || !Platform.mayChangeBlocks(level, null)) {
            return;
        }
        if (unfinished.size() >= MOST_AT_ONCE || unfinished.size() - givenUp.size() > village.living().size() / PEOPLE_PER_SITE) {
            return;
        }
        List<HousingNeeds.Need> needs = HousingNeeds.of(village, now);
        if (needs.isEmpty()) {
            village.isFull = false;
        } else {
            village.plotSearch = new PlotSearch(level, village, needs.get(0));
        }
    }

    /** Carries on looking for a place for the next house. */
    static void search(ServerLevel level, VillagesData data, Village village, long now) {
        PlotSearch search = village.plotSearch;
        if (search == null) {
            return;
        }
        PlotSearch.Outcome outcome = search.advance();
        if (outcome == PlotSearch.Outcome.BUSY) {
            return;
        }
        village.plotSearch = null;
        switch (outcome) {
            case UNKNOWN -> village.nextPlotSearch = now + TRY_AGAIN_WHEN_UNSURE;
            case NO_ROOM -> {
                village.isFull = true;
                village.nextPlotSearch = now + TRY_AGAIN_WHEN_FULL;
            }
            default -> {
                village.isFull = false;
                // They may have found another place to live in the meantime.
                if (HousingNeeds.of(village, now).stream().anyMatch(need -> need.people().equals(search.need.people()))) {
                    village.buildings.add(start(village, search.result(), search.need, now));
                    data.setDirty();
                }
            }
        }
    }

    private static Building start(Village village, PlotSearch.Plot plot, HousingNeeds.Need need, long now) {
        HouseDesign design = plot.design();
        return new Building(village.newId(), design.id, design.rotation, plot.corner(), design.size, plot.front(), plot.path(),
                need.people(), design.steps.size() + plot.path().size(), design.stepsToClear, 0, now, false,
                Optional.ofNullable(design.flight).map(flight -> new Building.Upstairs(design.floors, flight, design.newFrom,
                        design.doorways.stream().map(plot.corner()::offset).sorted().toList())));
    }

    private static boolean isGone(ServerLevel level, Village village, Building building, long now) {
        if (!building.finished) {
            return designOf(level, building) == null;
        }
        boolean isInhabited = village.households.values().stream().map(h -> village.houses.get(h.house))
                .anyMatch(house -> house != null && building.isInNewHome(house.position()) && village.households.values().stream()
                        .anyMatch(h -> h.house == house.id && h.members.stream().anyMatch(building.meantFor::contains)));
        if (isInhabited || now - building.lastWork > TIME_TO_MOVE_IN) {
            building.meantFor.clear();
        }
        // Long enough for the game to have noticed the beds.
        return now - building.lastWork > VillageManager.FULL_SCAN_INTERVAL * 2 && isLoaded(level, building)
                && village.houses.values().stream().noneMatch(house -> house.beds().stream().anyMatch(building::contains));
    }

    private static @Nullable HouseDesign designOf(ServerLevel level, Building building) {
        return HouseDesign.get(level, building.design, building.rotation, building.floors(), building.flight());
    }

    private static boolean isLoaded(ServerLevel level, Building building) {
        BoundingBox box = building.box();
        return level.hasChunksAt(box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1);
    }

    // Building

    /**
     * Where this villager could go and build, if anywhere: at their own house, or someone else's if they have the time.
     */
    public static @Nullable Building siteFor(ServerLevel level, Village village, Resident resident, boolean hasTime, long now) {
        Building best = null;
        for (Building building : village.buildings) {
            if (!building.finished && building.builders().size() < MOST_BUILDERS && isLoaded(level, building)
                    && (building.isMeantFor(resident) || hasTime || now - building.lastWork > NEGLECTED_AFTER)
                    && (best == null || building.isMeantFor(resident) && !best.isMeantFor(resident))) {
                best = building;
            }
        }
        return best;
    }

    /** The next thing to do here, skipping whatever is fine as it is. Null if there is nothing left, in which case the house is finished. */
    public static @Nullable BlockPos next(ServerLevel level, Village village, Building building, long now) {
        HouseDesign design = designOf(level, building);
        if (design == null || building.finished) {
            return null;
        }
        while (building.stepsDone < design.steps.size()) {
            HouseDesign.Step step = design.steps.get(building.stepsDone);
            if (isNeeded(level, building, step)) {
                return building.corner.offset(step.pos());
            }
            building.stepsDone++;
        }
        while (building.stepsDone < design.steps.size() + building.path.size()) {
            BlockPos ground = building.path.get(building.stepsDone - design.steps.size());
            if (pathFor(level, village, ground) != null) {
                return ground;
            }
            building.stepsDone++;
        }
        building.finished = true;
        if (building.isExtension()) {
            village.buildings.removeIf(other -> other != building && other.design.equals(building.design) && building.contains(other.corner));
        }
        building.lastWork = now;
        // Have a look at the new house right away, so that they can move in.
        village.lastSeenBeds = Set.of();
        village.lastScan = 0;
        return null;
    }

    /** What to show in the hands of whoever does the next thing. */
    public static BlockState material(ServerLevel level, Building building) {
        HouseDesign design = designOf(level, building);
        BlockState state = design == null || building.stepsDone >= design.steps.size() ? null : design.steps.get(building.stepsDone).state();
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    private static boolean isNeeded(ServerLevel level, Building building, HouseDesign.Step step) {
        BlockState present = level.getBlockState(building.corner.offset(step.pos()));
        boolean mayGo = NaturalBlocks.isNatural(present) || step.before() != null && UpwardSearch.isSame(step.before(), present);
        if (step.state() == null) {
            return !present.isAir() && mayGo;
        }
        boolean isFine = present == step.state() || NaturalBlocks.isGround(step.state()) && NaturalBlocks.isGround(present);
        // Whatever someone else put here in the meantime stays, and the house has to do without this block.
        return !isFine && mayGo
                && (step.rest() == null || NaturalBlocks.isNatural(level.getBlockState(building.corner.offset(step.rest().pos()))));
    }

    /** Does the next thing, as found by {@link #next}. Returns false if something is in the way for now. */
    public static boolean work(ServerLevel level, Village village, Building building, Villager villager, long now) {
        HouseDesign design = designOf(level, building);
        if (design == null) {
            return false;
        }
        if (building.stepsDone >= design.steps.size()) {
            layPath(level, village, building.path.get(building.stepsDone - design.steps.size()), villager);
        } else {
            HouseDesign.Step step = design.steps.get(building.stepsDone);
            BlockPos pos = building.corner.offset(step.pos());
            if (step.state() == null) {
                clear(level, pos, villager);
            } else {
                switch (obstacle(level, building, step, now)) {
                    case NONE -> {
                        if (!place(level, pos, step, villager)) {
                            abandon(village, building);
                            return false;
                        }
                        if (step.pos().getY() <= design.ground && design.isLowestInColumn(step.pos())) {
                            layFoundation(level, pos, step.state(), villager);
                        }
                    }
                    case FOR_NOW -> {
                        return false;
                    }
                    case FOR_GOOD -> {
                        // Leave this block out.
                    }
                }
            }
        }
        building.stepsDone++;
        building.blockedSince = 0;
        building.lastWork = now;
        if (next(level, village, building, now) == null) {
            level.broadcastEntityEvent(villager, EntityEvent.VILLAGER_HAPPY);
        }
        return true;
    }

    private enum Obstacle {
        NONE, FOR_NOW, FOR_GOOD
    }

    /** Nobody gets walled in. */
    private static Obstacle obstacle(ServerLevel level, Building building, HouseDesign.Step step, long now) {
        AABB space = new AABB(building.corner.offset(step.pos()));
        if (step.rest() != null) {
            space = space.minmax(new AABB(building.corner.offset(step.rest().pos())));
        }
        List<LivingEntity> inTheWay = step.state().getCollisionShape(level, building.corner.offset(step.pos())).isEmpty() ? List.of()
                : level.getEntitiesOfClass(LivingEntity.class, space, entity -> !entity.isSpectator());
        if (inTheWay.isEmpty()) {
            return Obstacle.NONE;
        }
        if (inTheWay.stream().anyMatch(entity -> !(entity instanceof Mob || entity instanceof Player))) {
            return Obstacle.FOR_GOOD;
        }
        if (building.blockedSince == 0) {
            building.blockedSince = now;
        } else if (now - building.blockedSince > PATIENCE) {
            for (LivingEntity entity : inTheWay) {
                if (entity instanceof Mob mob && !mob.isPassenger() && !mob.isLeashed()) {
                    mob.teleportTo(building.front.getX() + 0.5, building.front.getY(), building.front.getZ() + 0.5);
                }
            }
        }
        return Obstacle.FOR_NOW;
    }

    private static void clear(ServerLevel level, BlockPos pos, Villager villager) {
        if (Platform.mayBreak(level, pos, villager)) {
            level.destroyBlock(pos, false, villager);
        }
    }

    /** Returns false if another mod does not allow it, for example because the land belongs to a player. */
    private static boolean place(ServerLevel level, BlockPos pos, HouseDesign.Step step, Villager villager) {
        if (!Platform.place(level, pos, step.state(), FLAGS, villager)) {
            return false;
        }
        if (step.rest() != null) {
            level.setBlock(pos.offset(step.rest().pos()).subtract(step.pos()), step.rest().state(), FLAGS);
        }
        level.playSound(null, pos, Game.placingSound(level, step.state()), SoundSource.BLOCKS, 0.8F, 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(villager, step.state()));
        return true;
    }

    /** Where the ground is lower than at the door, walls and floors go down to it. */
    private static void layFoundation(ServerLevel level, BlockPos pos, BlockState state, Villager villager) {
        BlockState material = state.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState()
                : state.isCollisionShapeFullBlock(level, pos) ? state : Blocks.COBBLESTONE.defaultBlockState();
        BlockPos below = pos.below();
        for (int i = 0; i < DEEPEST_FOUNDATION && NaturalBlocks.isGrowth(level.getBlockState(below)); i++) {
            place(level, below, new HouseDesign.Step(below, material, null), villager);
            below = below.below();
        }
    }

    /** What to turn this ground into, or null to leave it as it is. */
    private static @Nullable BlockState pathFor(ServerLevel level, Village village, BlockPos ground) {
        BlockState present = level.getBlockState(ground);
        BlockState above = level.getBlockState(ground.above());
        if (!NaturalBlocks.isGrowth(above) || !above.getCollisionShape(level, ground.above()).isEmpty()
                || village.playerGround.isMarked(ground.getX(), ground.getZ())) {
            return null;
        }
        return present.is(BlockTags.SAND) ? Blocks.SMOOTH_SANDSTONE.defaultBlockState()
                : Game.canBecomePath(present) ? Blocks.DIRT_PATH.defaultBlockState() : null;
    }

    private static void layPath(ServerLevel level, Village village, BlockPos ground, Villager villager) {
        BlockState path = pathFor(level, village, ground);
        if (path != null) {
            if (!level.getBlockState(ground.above()).isAir()) {
                clear(level, ground.above(), villager);
            }
            place(level, ground, new HouseDesign.Step(ground, path, null), villager);
        }
    }

    /** What has been built so far stays, and nobody tries again in this place. */
    private static void abandon(Village village, Building building) {
        BoundingBox box = building.box();
        BlockPos.betweenClosed(box.minX(), 0, box.minZ(), box.maxX(), 0, box.maxZ()).forEach(village.playerGround::mark);
        village.buildings.remove(building);
    }
}
