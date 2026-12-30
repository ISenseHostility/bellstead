package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Decides who lives where. Works only on {@link Village} data, and changes as little as possible: a family that fits
 * its house stays put, so running this again without anything having changed does nothing.
 */
public final class HousingPlanner {
    private final Village village;
    private final long now;
    /** Beds held by villagers the planner leaves alone. */
    private final Set<BlockPos> reserved = new HashSet<>();
    /** House id to the household living there. */
    private final Map<Integer, Household> occupants = new HashMap<>();
    private final List<Household> weddings = new ArrayList<>();
    /** House id to the people who built it for themselves and have not moved in yet. */
    private final Map<Integer, List<Integer>> promised = new HashMap<>();

    private HousingPlanner(Village village, long now) {
        this.village = village;
        this.now = now;
        for (Resident resident : village.residents.values()) {
            if (resident.stuckAt != null && resident.bed != null) {
                reserved.add(resident.bed);
            }
        }
        for (Building building : village.buildings) {
            if (!building.meantFor.isEmpty()) {
                village.houses.values().stream().filter(house -> building.isInNewHome(house.position()))
                        .forEach(house -> promised.put(house.id, building.meantFor));
            }
        }
    }

    /**
     * @param courting whether couples get to know each other first. If not, singles pair up as soon as there is a house for two
     * @return the couples who got married
     */
    static List<Household> plan(Village village, long now, boolean courting) {
        // Whoever cannot get home finds a bed themselves, but not in a home that others have built.
        village.residents.values().stream().filter(r -> r.stuckAt != null && r.bed != null && village.isPromisedToOthers(r.bed, r)).forEach(r -> r.bed = null);
        HousingPlanner planner = new HousingPlanner(village, now);
        planner.keepCurrentHouses();
        planner.housePeople(2);
        if (courting) {
            planner.marryTheEngaged();
        } else {
            planner.formCouples();
        }
        planner.adoptOrphans();
        planner.moveGrowingFamilies();
        planner.housePeople(1);
        planner.makeRoomAtHome();
        planner.assignBeds();
        village.needsPlan = false;
        village.lastPlan = now;
        return planner.weddings;
    }

    /** Beds in a house that the planner may hand out. */
    private List<BlockPos> beds(House house) {
        return house.beds().stream().filter(bed -> !reserved.contains(bed)).toList();
    }

    private int capacity(House house) {
        return beds(house).size();
    }

    /** Beds in a house once its owners have added all that fit. */
    private int potential(House house) {
        return capacity(house) + house.spareRoom;
    }

    private boolean usable(House house) {
        return house.avoidUntil <= now && capacity(house) > 0;
    }

    private List<Resident> sleepers(Household household) {
        return village.members(household).stream().filter(Resident::needsBed).toList();
    }

    private int size(Household household) {
        return sleepers(household).size();
    }

    private boolean hasCouple(Household household) {
        return village.members(household).stream().anyMatch(r -> r.partner != Resident.NONE);
    }

    private void keepCurrentHouses() {
        List<Household> bySize = village.households.values().stream()
                .sorted(Comparator.comparingInt(this::size).reversed().thenComparingInt(h -> h.id)).toList();
        for (Household household : bySize) {
            House house = village.houses.get(household.house);
            // Two families can end up in one house when a player knocks through a wall; the larger one keeps it.
            if (house == null || !usable(house) || size(household) == 0 || occupants.containsKey(house.id)) {
                household.house = Resident.NONE;
            } else {
                occupants.put(house.id, household);
            }
        }
    }

    private void moveInto(Household household, House house) {
        occupants.remove(household.house);
        household.house = house.id;
        occupants.put(house.id, household);
    }

    private List<House> freeHouses(List<Resident> people) {
        return village.houses.values().stream().filter(h -> usable(h) && !occupants.containsKey(h.id) && mayHave(h, people)).toList();
    }

    /** Those who built a house get to live in it. */
    private boolean mayHave(House house, List<Resident> people) {
        List<Integer> builders = promised.get(house.id);
        return builders == null || people.stream().anyMatch(r -> builders.contains(r.id));
    }

    private boolean isPromisedTo(House house, List<Resident> people) {
        return promised.containsKey(house.id) && mayHave(house, people);
    }

    /** The snuggest free house with room for {@code people}, preferring a roof and then a short walk. */
    private @Nullable House bestFreeHouse(int people, BlockPos near, List<Resident> who) {
        return freeHouses(who).stream().filter(h -> potential(h) >= people)
                .min(Comparator.comparing((House h) -> !isPromisedTo(h, who)).thenComparing(h -> !h.sheltered()).thenComparing(h -> capacity(h) < people)
                        .thenComparingInt(this::potential)
                        .thenComparingDouble(h -> h.position().distSqr(near)))
                .orElse(null);
    }

    /** Finds houses for households of at least {@code minimumSize} that have none, or have outgrown theirs. */
    private void housePeople(int minimumSize) {
        List<Household> waiting = village.households.values().stream()
                .filter(h -> size(h) >= minimumSize)
                .filter(h -> h.house == Resident.NONE || potential(village.houses.get(h.house)) < size(h))
                .sorted(Comparator.comparingInt(this::size).reversed().thenComparingInt(h -> h.id)).toList();
        for (Household household : waiting) {
            int people = size(household);
            List<Resident> who = sleepers(household);
            BlockPos near = who.get(0).anchor;
            House house = hasCouple(household) ? bestFreeHouse(people + 1, near, who) : null;
            if (house == null) {
                house = bestFreeHouse(people, near, who);
            }
            if (house == null) {
                // Nothing fits everyone, so take the roomiest one if that beats what they have.
                int current = household.house == Resident.NONE ? 0 : potential(village.houses.get(household.house));
                house = freeHouses(who).stream().filter(h -> potential(h) > current)
                        .max(Comparator.comparingInt(this::potential)).orElse(null);
            }
            if (house != null) {
                moveInto(household, house);
            }
        }
    }

    /** Moves couples whose house is full into a bigger one, if one is standing empty. */
    private void moveGrowingFamilies() {
        for (Household household : List.copyOf(village.households.values())) {
            House current = village.houses.get(household.house);
            int people = size(household);
            if (current == null || !hasCouple(household) || potential(current) > people) {
                continue;
            }
            House bigger = bestFreeHouse(people + 1, current.position(), sleepers(household));
            if (bigger != null && (bigger.sheltered() || !current.sheltered())) {
                moveInto(household, bigger);
            }
        }
    }

    /** Gives every engaged couple a home of their own, for as long as there are houses. */
    private void marryTheEngaged() {
        for (Courtship courtship : List.copyOf(village.courtships)) {
            Resident a = village.residents.get(courtship.a);
            Resident b = village.residents.get(courtship.b);
            if (courtship.isEngaged() && a != null && b != null && Matchmaker.isLooking(village, a, now) && Matchmaker.isLooking(village, b, now)) {
                House house = houseForCouple(a, b);
                if (house != null) {
                    marry(a, b, house);
                }
            }
        }
    }

    /** Preferably one with room for a child, and if possible the home one of them has already. */
    private @Nullable House houseForCouple(Resident a, Resident b) {
        int people = village.familySize(a, b);
        return village.houses.values().stream()
                .filter(h -> usable(h) && h.sheltered() && potential(h) >= people && mayHave(h, List.of(a, b)))
                .filter(h -> !occupants.containsKey(h.id) || village.isHomeFor(occupants.get(h.id), a, b))
                .min(Comparator.comparing((House h) -> !isPromisedTo(h, List.of(a, b)))
                        .thenComparing(h -> potential(h) <= people)
                        .thenComparing(h -> !occupants.containsKey(h.id))
                        .thenComparingInt(this::potential)
                        .thenComparingDouble(h -> h.position().distSqr(a.anchor) + h.position().distSqr(b.anchor)))
                .orElse(null);
    }

    private void marry(Resident a, Resident b, House house) {
        if (village.isBeingFounded(now)) {
            Ages.bringTogether(a, b);
        }
        Household family = village.marry(a, b);
        occupants.values().removeIf(household -> !village.households.containsKey(household.id));
        moveInto(family, house);
        weddings.add(family);
    }

    /** Pairs up single adults for as long as there are houses with room for two, starting with the largest. */
    private void formCouples() {
        List<Resident> singles = new ArrayList<>(village.residents.values().stream().filter(r -> Matchmaker.isLooking(village, r, now)).toList());
        List<House> candidates = village.houses.values().stream()
                .filter(h -> usable(h) && potential(h) >= 2 && h.sheltered())
                .sorted(Comparator.comparingInt(this::potential).reversed().thenComparingInt(h -> h.id)).toList();
        for (House house : candidates) {
            singles.sort(Comparator.comparingDouble(s -> s.anchor.distSqr(house.position())));
            Resident[] couple = findCouple(singles, house);
            if (couple != null) {
                marry(couple[0], couple[1], house);
                singles.removeAll(List.of(couple));
            }
        }
    }

    /** Those who were a couple before anyone took a look at the village must be of a similar age, so that is what they are. */
    private boolean suit(Resident a, Resident b) {
        return village.isBeingFounded(now) && a.bornAt < 0 && b.bornAt < 0 ? Matchmaker.areStrangers(village, a, b) : Matchmaker.suit(village, a, b);
    }

    /** The first pair in the list that suits each other and fits. If someone lives in the house, it is one of the two. */
    private Resident @Nullable [] findCouple(List<Resident> singles, House house) {
        Household owner = occupants.get(house.id);
        for (Resident first : singles) {
            if (owner != null && first.household != owner.id) {
                continue;
            }
            for (Resident second : singles) {
                if (suit(first, second) && mayHave(house, List.of(first, second)) && (owner == null || village.isHomeFor(owner, first, second)) && potential(house) >= village.familySize(first, second)) {
                    return new Resident[] { first, second };
                }
            }
        }
        return null;
    }

    /** Grown children leave a house that is full, so that there is room for younger ones, if there is another to go to. */
    private void makeRoomAtHome() {
        for (Household household : List.copyOf(village.households.values())) {
            House house = village.houses.get(household.house);
            while (house != null && hasCouple(household) && potential(house) <= size(household)) {
                Resident grown = sleepers(household).stream()
                        .filter(r -> r.adult && r.partner == Resident.NONE && village.livesWithParents(r)).findFirst().orElse(null);
                House free = grown == null ? null : bestFreeHouse(1, grown.anchor, List.of(grown));
                if (free == null || !free.sheltered()) {
                    break;
                }
                village.startHousehold(grown);
                moveInto(village.households.get(grown.household), free);
            }
        }
    }

    /** Places children without a family, such as those a village generates with, with a couple that has room. */
    private void adoptOrphans() {
        for (Resident child : List.copyOf(village.residents.values())) {
            Household alone = village.households.get(child.household);
            if (child.adult || !child.needsBed() || alone == null || alone.members.size() > 1) {
                continue;
            }
            Household family = occupants.values().stream()
                    .filter(h -> h != alone && hasCouple(h) && capacity(village.houses.get(h.house)) > size(h))
                    .min(Comparator.comparingDouble(h -> village.houses.get(h.house).position().distSqr(child.anchor)))
                    .orElse(null);
            if (family == null) {
                continue;
            }
            occupants.remove(alone.house);
            if (child.parents.isEmpty()) {
                family.members.stream().filter(id -> village.residents.get(id).partner != Resident.NONE).forEach(child.parents::add);
            }
            village.join(child, family);
            child.name = child.name.withFamily(family.name);
        }
    }

    private void assignBeds() {
        Set<BlockPos> taken = new HashSet<>(reserved);
        List<Resident> withoutBed = new ArrayList<>();
        Map<Resident, BlockPos> previous = new HashMap<>();
        for (Resident resident : village.residents.values()) {
            if (resident.stuckAt == null) {
                previous.put(resident, resident.bed);
                resident.bed = null;
            }
        }
        for (Household household : village.households.values()) {
            House house = village.houses.get(household.house);
            List<Resident> sleepers = sleepers(household);
            withoutBed.addAll(house == null ? sleepers : handOut(beds(house), sleepers, previous, taken));
        }
        // Anyone left lodges in whatever bed is going spare, empty houses first, until there is a home for them.
        List<BlockPos> spare = village.houses.values().stream().filter(this::usable)
                .sorted(Comparator.comparing((House h) -> occupants.containsKey(h.id)).thenComparing(h -> !h.sheltered()))
                .map(this::beds).flatMap(Collection::stream).toList();
        handOut(spare, withoutBed, previous, taken);
    }

    /** Gives beds to people, letting them keep the one they had where possible. Returns those who got none. */
    private static List<Resident> handOut(List<BlockPos> beds, List<Resident> people, Map<Resident, BlockPos> previous, Set<BlockPos> taken) {
        List<Resident> waiting = new ArrayList<>();
        for (Resident person : people) {
            BlockPos old = previous.get(person);
            if (old != null && beds.contains(old) && taken.add(old)) {
                person.bed = old;
            } else {
                waiting.add(person);
            }
        }
        List<Resident> left = new ArrayList<>();
        for (Resident person : waiting) {
            BlockPos free = beds.stream().filter(bed -> !taken.contains(bed)).findFirst().orElse(null);
            if (free == null) {
                left.add(person);
            } else {
                taken.add(free);
                person.bed = free;
            }
        }
        return left;
    }

    /** The family living in a house, if it has fewer beds than people. */
    static @Nullable Household shortOfBeds(Village village, House house) {
        HousingPlanner planner = new HousingPlanner(village, 0);
        return village.households.values().stream()
                .filter(h -> h.house == house.id && planner.size(h) > planner.capacity(house)).findFirst().orElse(null);
    }

    /**
     * A bed in this villager's own house for a new baby, or null if the house is full. Beds used by lodgers count as
     * free: family comes first, and the lodger is found another place on the next plan.
     */
    static @Nullable BlockPos bedForChild(Village village, Resident parent) {
        Household household = village.households.get(parent.household);
        House house = household == null ? null : village.houses.get(household.house);
        if (house == null) {
            return null;
        }
        Set<BlockPos> used = new HashSet<>();
        Set<BlockPos> lodgers = new HashSet<>();
        for (Resident resident : village.residents.values()) {
            if (resident.bed != null) {
                (resident.household == household.id || resident.stuckAt != null ? used : lodgers).add(resident.bed);
            }
        }
        return house.beds().stream().filter(bed -> !used.contains(bed))
                .min(Comparator.comparing(lodgers::contains)).orElse(null);
    }
}
