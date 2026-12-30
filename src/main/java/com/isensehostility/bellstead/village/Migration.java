package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** People who come to live in the village, and people who leave it for another one because there is no house for them. */
final class Migration {
    /** Nobody sets out or arrives at night. */
    private static final int MORNING = 500;
    private static final int EVENING = 11000;
    /** A village is worth moving to if it has food for this many days, and nobody was killed there for as long. */
    private static final int DAYS_OF_FOOD = 2;
    private static final long PEACE = 2 * 24000L;
    /** How many times to look for a way into the village on one day. */
    private static final int ATTEMPTS = 60;
    private static final int BEYOND_LAST_HOUSE = 10;
    private static final int CLOSEST = 12;
    private static final int OUT_OF_SIGHT = 16;
    private static final int YOUNGEST = 20;
    private static final int OLDEST = 35;
    /** How long people wait for a house before they give up on it, and how long they take to leave at the most. */
    static final int PATIENCE = 4;
    private static final int LONGEST_FAREWELL = 3000;
    /** Villages further apart than this do not know about each other. */
    private static final double FARTHEST = 3000;
    private static final double BLOCKS_PER_DAY = 1000;
    /** How long to look for a way in from outside before giving up on that. */
    private static final int LONGEST_SEARCH = 24000;
    private static final double CLOSE = 4;
    private static final float CATCHING_UP = 0.7F;
    private static final List<MemoryModuleType<GlobalPos>> PLACES = List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE,
            MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT);

    private Migration() {
    }

    static void update(ServerLevel level, VillagesData data, Village village, long now) {
        int time = Market.timeOfDay(level);
        if (time < MORNING || time > EVENING) {
            return;
        }
        long today = Market.day(level);
        if (village.lastMovingDay != today) {
            boolean isNewDay = village.lastMovingDay != Long.MIN_VALUE;
            village.lastMovingDay = today;
            village.newcomersExpected = 0;
            if (isNewDay) {
                countDaysWithoutHouse(village);
                considerLeaving(level, data, village, now);
                int days = Config.daysBetweenNewcomers();
                if (days > 0 && level.getRandom().nextInt(days) == 0 && isAttractive(level, data, village, now)) {
                    village.newcomersExpected = ATTEMPTS;
                }
            }
        }
        for (Household household : List.copyOf(village.households.values())) {
            if (household.leavingFor != Resident.NONE) {
                seeOff(level, data, village, household, now);
            }
        }
        village.residents.values().stream().filter(r -> !r.adult).forEach(child -> followParents(level, village, child));
        welcome(level, data, village, now);
    }

    /** Children have no idea where the family is going, so they stay close to someone who does. */
    private static void followParents(ServerLevel level, Village village, Resident child) {
        Household family = village.households.get(child.household);
        if (family == null || !child.isMovingIn && family.leavingFor == Resident.NONE || !(level.getEntity(child.entityId) instanceof Villager villager)) {
            return;
        }
        Resident parent = village.members(family).stream().filter(r -> r.adult).findFirst().orElse(null);
        if (parent == null || !(level.getEntity(parent.entityId) instanceof Villager guide)) {
            child.isMovingIn = false;
        } else if (!villager.closerThan(guide, CLOSE)) {
            villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(guide, false), CATCHING_UP, 2));
        } else if (!parent.isMovingIn) {
            child.isMovingIn = false;
        }
    }

    // Leaving

    static void countDaysWithoutHouse(Village village) {
        village.households.values().forEach(h -> h.daysWithoutHouse = h.house == Resident.NONE ? h.daysWithoutHouse + 1 : 0);
    }

    private static void considerLeaving(ServerLevel level, VillagesData data, Village village, long now) {
        boolean isHopeless = village.isFull || village.living().size() >= Config.maxPopulation();
        if (!Config.villagersMoveAway() || !isHopeless || village.households.values().stream().anyMatch(h -> h.leavingFor != Resident.NONE)) {
            return;
        }
        Household family = village.households.values().stream()
                .filter(h -> h.house == Resident.NONE && h.daysWithoutHouse >= PATIENCE && village.members(h).stream().allMatch(r -> isFreeToGo(level, r)))
                .max(Comparator.comparingInt((Household h) -> h.daysWithoutHouse).thenComparingInt(h -> h.members.size())).orElse(null);
        int people = family == null ? 2 : family.members.size();
        Village destination = destination(data, village, people, now);
        if (destination == null) {
            return;
        }
        if (family == null) {
            family = elope(level, village);
        }
        if (family != null) {
            family.leavingFor = destination.id;
            family.leavingSince = now;
            family.isAtWayOut = false;
            family.wayOut = edge(level, village, Math.atan2(destination.center.getZ() - village.center.getZ(), destination.center.getX() - village.center.getX()), 0);
            News.tell(level, village, News.text(family.members.size() == 1 ? "leaving_one" : "leaving", names(village.members(family)), destination.name()));
        }
    }

    /** Couples who have been waiting for a house for a while marry without one if they can go and live somewhere else. */
    private static @Nullable Household elope(ServerLevel level, Village village) {
        for (Courtship courtship : List.copyOf(village.courtships)) {
            Resident a = village.residents.get(courtship.a);
            Resident b = village.residents.get(courtship.b);
            if (a != null && b != null && courtship.meetings >= Courtship.MEETINGS_UNTIL_ENGAGED + PATIENCE && isWithoutHome(village, a) && isWithoutHome(village, b)
                    && isFreeToGo(level, a) && isFreeToGo(level, b) && village.dependents(a).isEmpty() && village.dependents(b).isEmpty()) {
                return village.marry(a, b);
            }
        }
        return null;
    }

    /** Whether someone lives with their parents, or nowhere in particular. */
    private static boolean isWithoutHome(Village village, Resident resident) {
        Household household = village.households.get(resident.household);
        return household != null && (household.house == Resident.NONE || !village.isHead(resident));
    }

    /** People who have made a name for themselves stay, and so does anyone who matters to a player. */
    private static boolean isFreeToGo(ServerLevel level, Resident resident) {
        return resident.needsBed() && !resident.name.byPlayer() && !Guards.isGuard(level, resident) && level.getEntity(resident.entityId) instanceof Villager villager && villager.isAlive()
                && !isExperienced(level, resident);
    }

    /** The nearest other village with a house to spare. */
    static @Nullable Village destination(VillagesData data, Village from, int people, long now) {
        return data.villages().stream()
                .filter(v -> v != from && v.center.closerThan(from.center, FARTHEST) && !v.living().isEmpty()
                        && v.living().size() + people <= Config.maxPopulation() && now - v.lastKilling >= PEACE)
                .filter(v -> v.emptyHouses(now).stream().filter(h -> h.beds().size() >= people).count() > data.journeysTo(v).size())
                .min(Comparator.comparingDouble(v -> v.center.distSqr(from.center))).orElse(null);
    }

    private static void seeOff(ServerLevel level, VillagesData data, Village village, Household family, long now) {
        List<Resident> people = village.members(family);
        if (family.house != Resident.NONE || data.village(family.leavingFor) == null) {
            // Something came up after all.
            family.leavingFor = Resident.NONE;
            return;
        }
        if (family.wayOut == null) {
            family.wayOut = edge(level, village, level.getRandom().nextDouble() * 2 * Math.PI, 0);
        }
        if (!family.isAtWayOut && now - family.leavingSince < LONGEST_FAREWELL || !people.stream().allMatch(r -> isFreeToGo(level, r))) {
            return;
        }
        depart(level, data, village, family, data.village(family.leavingFor), now);
    }

    static void depart(ServerLevel level, VillagesData data, Village village, Household family, Village destination, long now) {
        List<Journey.Traveller> travellers = new ArrayList<>();
        List<Villager> villagers = new ArrayList<>();
        for (Resident resident : village.members(family)) {
            if (level.getEntity(resident.entityId) instanceof Villager villager) {
                villager.stopSleeping();
                villager.stopRiding();
                for (MemoryModuleType<GlobalPos> place : PLACES) {
                    villager.releasePoi(place);
                    villager.getBrain().eraseMemory(place);
                }
                travellers.add(new Journey.Traveller(copy(resident), Game.save(villager)));
                villagers.add(villager);
            }
        }
        Household luggage = new Household(family.id, family.name, List.of(), Resident.NONE, List.of(), family.wares, family.lastDay, 0);
        family.wares.clear();
        Goods.move(family.carried, luggage.carried, stack -> true);
        double distance = Math.sqrt(destination.center.distSqr(village.center));
        long arrivesAt = now + (long) (24000 * Game.clamp(distance / BLOCKS_PER_DAY, 0.25, 3));
        data.journeys.add(new Journey(village.name(), destination.id, arrivesAt, luggage, travellers));
        for (Villager villager : villagers) {
            data.lose(data.find(villager.getUUID()), Resident.Status.GONE, now);
            villager.discard();
        }
        data.setDirty();
    }

    private static Resident copy(Resident resident) {
        return Game.orThrow(Resident.CODEC.encodeStart(NbtOps.INSTANCE, resident).flatMap(tag -> Resident.CODEC.parse(NbtOps.INSTANCE, tag)));
    }

    // Arriving

    /** Whether there is a home and enough to eat for someone from elsewhere, once everyone who lives here has what they need. */
    static boolean isAttractive(ServerLevel level, VillagesData data, Village village, long now) {
        int people = village.living().size();
        return people > 0 && people + 1 < Config.maxPopulation() && now - village.lastKilling >= PEACE
                && village.emptyHouses(now).size() > data.journeysTo(village).size() + familiesOutside(level, village) && HousingNeeds.of(village, now).isEmpty()
                && Stores.food(level, village) >= DAYS_OF_FOOD * Goods.DAILY_FOOD * people;
    }

    /**
     * Families who cannot get to their house, for instance because they fell off a cliff. Newcomers would probably not get
     * there either. Those with experience in a trade do not count, because a player probably keeps them there on purpose.
     */
    private static int familiesOutside(ServerLevel level, Village village) {
        return (int) village.households.values().stream().filter(h -> h.house == Resident.NONE)
                .filter(h -> village.members(h).stream().anyMatch(r -> r.isPresent() && r.isStuck() && !isExperienced(level, r))).count();
    }

    private static boolean isExperienced(ServerLevel level, Resident resident) {
        return level.getEntity(resident.entityId) instanceof Villager villager && (villager.getVillagerXp() > 0 || Jobs.level(villager) > 1);
    }

    private static void welcome(ServerLevel level, VillagesData data, Village village, long now) {
        // Whoever finds that the village they were going to is gone asks around for the next one.
        data.journeys.stream().filter(j -> now >= j.arrivesAt && data.village(j.to) == null).forEach(j -> j.to = village.id);
        Journey journey = data.journeysTo(village).stream().filter(j -> now >= j.arrivesAt).findFirst().orElse(null);
        if (journey == null && village.newcomersExpected <= 0) {
            return;
        }
        village.newcomersExpected--;
        BlockPos place = findWayIn(level, village, level.getRandom(), Math.floorMod(-village.newcomersExpected, ATTEMPTS));
        if (place == null && journey != null && now > journey.arrivesAt + LONGEST_SEARCH) {
            // There must be some way in that only people who live here know about.
            place = besideBell(level, village.center);
        }
        if (place == null) {
            return;
        }
        if (journey != null) {
            arrive(level, data, village, journey, place);
        } else {
            village.newcomersExpected = 0;
            List<House> empty = village.emptyHouses(now);
            if (!empty.isEmpty()) {
                bringNewcomers(level, data, village, empty.get(0).beds().size(), place, now);
            }
        }
    }

    static void arrive(ServerLevel level, VillagesData data, Village village, Journey journey, BlockPos place) {
        data.journeys.remove(journey);
        Household family = village.receive(journey, village.center);
        List<Resident> people = village.members(family);
        for (int i = 0; i < people.size(); i++) {
            Resident resident = people.get(i);
            CompoundTag saved = journey.people.get(i).entity();
            Villager villager = Game.load(EntityTypes.VILLAGER, saved, level, Vec3.atBottomCenterOf(place));
            settle(level, data, village, resident, villager);
        }
        News.tell(level, village, News.text(people.size() == 1 ? "arrived_one" : "arrived", names(people), journey.from));
    }

    /** People nobody has heard of before: a couple if there is room for two, perhaps with a child, or else someone on their own. */
    static void bringNewcomers(ServerLevel level, VillagesData data, Village village, int beds, BlockPos place, long now) {
        RandomSource random = level.getRandom();
        boolean isCouple = beds >= 2 && random.nextInt(3) > 0;
        boolean hasChild = isCouple && beds >= 3 && random.nextInt(3) == 0;
        // Half of them come from far away, and it shows.
        Holder<VillagerType> clothes = random.nextBoolean() ? BuiltInRegistries.VILLAGER_TYPE.getRandom(random).orElseThrow()
                : Jobs.clothesOf(level, village.center);
        List<Resident> people = new ArrayList<>();
        int age = YOUNGEST + random.nextInt(OLDEST - YOUNGEST + 1);
        for (int i = 0; i < (isCouple ? 2 : 1); i++) {
            Villager villager = newcomer(level, place, clothes);
            Resident resident = village.addResident(villager.getUUID(), new Resident.Name(Names.given(village, random), Names.family(village, random)), village.center);
            resident.age = Math.max(YOUNGEST, age - random.nextInt(5));
            people.add(resident);
            settle(level, data, village, resident, villager);
        }
        if (isCouple) {
            village.marry(people.get(0), people.get(1));
        }
        if (hasChild) {
            Villager villager = newcomer(level, place, clothes);
            villager.setBaby(true);
            Resident child = village.addChild(villager.getUUID(), Names.given(village, random), people.get(0), people.get(1), now);
            people.add(child);
            settle(level, data, village, child, villager);
        }
        News.tell(level, village, News.text(people.size() == 1 ? "newcomer" : "newcomers", names(people)));
    }

    private static Villager newcomer(ServerLevel level, BlockPos place, Holder<VillagerType> clothes) {
        Villager villager = Game.create(EntityTypes.VILLAGER, level, Vec3.atBottomCenterOf(place), level.getRandom().nextFloat() * 360);
        Jobs.setClothes(villager, clothes);
        return villager;
    }

    private static void settle(ServerLevel level, VillagesData data, Village village, Resident resident, Villager villager) {
        resident.isMovingIn = true;
        data.track(village, resident);
        level.addFreshEntity(villager);
    }

    /** Somewhere past the last house from where the village can be reached on foot. */
    private static @Nullable BlockPos findWayIn(ServerLevel level, Village village, RandomSource random, int attempt) {
        BlockPos place = edge(level, village, random.nextDouble() * 2 * Math.PI, attempt);
        if (place == null || level.hasNearbyAlivePlayer(place.getX() + 0.5, place.getY(), place.getZ() + 0.5, OUT_OF_SIGHT)) {
            return null;
        }
        BlockPos nearest = village.houses.values().stream().map(House::position).min(Comparator.comparingDouble(place::distSqr)).orElse(village.center);
        Villager scout = Game.create(EntityTypes.VILLAGER, level, Vec3.atBottomCenterOf(place), 0);
        scout.setOnGround(true);
        Path path = scout.getNavigation().createPath(nearest, 2);
        return path != null && path.canReach() ? place : null;
    }

    private static @Nullable BlockPos besideBell(ServerLevel level, BlockPos bell) {
        for (BlockPos pos : Game.around(bell, 6)) {
            BlockPos below = pos.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) && isFree(level, pos) && isFree(level, pos.above())) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean isFree(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /**
     * Open ground at the edge of the village in the given direction. If that does not work out, later attempts look closer by.
     *
     * @return null if nobody can stand there
     */
    private static @Nullable BlockPos edge(ServerLevel level, Village village, double angle, int attempt) {
        double farthest = village.houses.values().stream().mapToDouble(h -> Math.sqrt(h.position().distSqr(village.center))).max().orElse(CLOSEST) + BEYOND_LAST_HOUSE;
        double distance = Math.max(CLOSEST, Math.min(Config.villageRadius(), farthest) * (1 - 0.7 * attempt / ATTEMPTS));
        BlockPos column = village.center.offset(Mth.floor(Math.cos(angle) * distance), 0, Mth.floor(Math.sin(angle) * distance));
        if (!level.isPositionEntityTicking(column)) {
            return null;
        }
        BlockPos place = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        BlockState ground = level.getBlockState(place.below());
        return (NaturalBlocks.isGround(ground) || ground.is(Blocks.DIRT_PATH)) && NaturalBlocks.isGrowth(level.getBlockState(place))
                && NaturalBlocks.isGrowth(level.getBlockState(place.above())) ? place : null;
    }

    private static Component names(List<Resident> people) {
        List<String> given = people.stream().map(r -> r.name.given()).toList();
        String all = given.size() == 1 ? people.get(0).name.full() : String.join(", ", given) + " " + people.get(0).name.family();
        return Component.literal(all);
    }
}
