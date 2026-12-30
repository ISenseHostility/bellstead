package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** A settlement around a bell, with its people, families and houses. Pure data: nothing here touches the world. */
public final class Village {
    /** How many generations back two villagers may not share an ancestor. Two covers siblings and first cousins. */
    private static final int KINSHIP_DEPTH = 2;
    private static final long KEEP_LOST_FOR = 7 * 24000L;

    private static final int FOUNDING_TICKS = 1200;
    /** Before anything that is remembered, but not so long ago that working out how long is a problem. */
    static final long LONG_AGO = Long.MIN_VALUE / 2;

    static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(v -> v.id),
            Codec.STRING.fieldOf("name").forGetter(v -> v.name),
            BlockPos.CODEC.fieldOf("center").forGetter(v -> v.center),
            Codec.LONG.fieldOf("founded_at").forGetter(v -> v.foundedAt),
            Codec.INT.fieldOf("next_id").forGetter(v -> v.nextId),
            Resident.CODEC.listOf().fieldOf("residents").forGetter(v -> List.copyOf(v.residents.values())),
            Household.CODEC.listOf().fieldOf("households").forGetter(v -> List.copyOf(v.households.values())),
            House.CODEC.listOf().fieldOf("houses").forGetter(v -> List.copyOf(v.houses.values())),
            BlockPos.CODEC.listOf().optionalFieldOf("player_beds", List.of()).forGetter(v -> List.copyOf(v.playerBeds)),
            Courtship.CODEC.listOf().optionalFieldOf("courtships", List.of()).forGetter(v -> v.courtships),
            Building.CODEC.listOf().optionalFieldOf("buildings", List.of()).forGetter(v -> v.buildings),
            PlayerGround.CODEC.optionalFieldOf("player_ground").forGetter(v -> v.playerGround.isEmpty() ? Optional.empty() : Optional.of(v.playerGround)),
            Guard.CODEC.listOf().optionalFieldOf("guards", List.of()).forGetter(v -> v.guards),
            Reputation.CODEC.optionalFieldOf("reputation", new Reputation()).forGetter(v -> v.reputation))
            .apply(i, Village::new));

    public final int id;
    private final String name;
    BlockPos center;
    final long foundedAt;
    private int nextId;
    final Map<Integer, Resident> residents;
    final Map<Integer, Household> households;
    final Map<Integer, House> houses;
    /** Beds placed by players. Villagers may sleep in them, but never add furniture to a house that has one. */
    final Set<BlockPos> playerBeds;
    final List<Courtship> courtships;
    /** Houses that villagers have built or are building. */
    final List<Building> buildings;
    final PlayerGround playerGround;
    final List<Guard> guards;
    /** What people here think of the players they know. */
    final Reputation reputation;

    /**
     * Someone who left a family that is still there.
     *
     * @param from  the household they left
     * @param to    the household they are in now
     * @param share one part in this many of what the family had is theirs
     */
    record Departure(int from, int to, int share) {
    }

    /** People who have moved out and not received their share yet. Not saved. */
    final List<Departure> departures = new ArrayList<>();
    /** The day people last got a year older. Not saved, so that days on which nobody was here do not count. */
    long lastBirthday = Long.MIN_VALUE;
    /** The day someone last died of old age. Not saved. */
    long lastFuneral = Long.MIN_VALUE;
    /** The day on which people last thought about moving. Not saved. */
    long lastMovingDay = Long.MIN_VALUE;
    /** How many more times to look for a way in for someone who wants to live here. Not saved. */
    int newcomersExpected;
    /** The day on which the guards last got their pay. Not saved. */
    long lastPayday = Long.MIN_VALUE;
    /** The day on which old grudges last wore off a bit. Not saved. */
    long lastForgivingDay = Long.MIN_VALUE;
    /** When someone was last killed. Nobody wants to move to a dangerous place. Not saved. */
    long lastKilling = LONG_AGO;
    /** The day on which sweethearts were last looked after. Not saved. */
    long lastCourtingDay = Long.MIN_VALUE;

    /** Something changed that may affect who lives where. Not saved. */
    boolean needsPlan = true;
    long lastPlan;
    long lastScan;
    Set<BlockPos> lastSeenBeds = Set.of();
    /** Farmland within the village. Not saved. */
    List<BlockPos> fields = List.of();
    /** Plots and fishing spots someone is busy with, and until when they may count on having it to themselves. Not saved. */
    private final Map<BlockPos, Long> claims = new HashMap<>();
    private Market market = new Market(-1);
    /** Someone is looking for a place for a new house. Not saved. */
    @Nullable PlotSearch plotSearch;
    /** Do not look for a place for another house before this time. Not saved. */
    long nextPlotSearch;
    /** When the building sites were last looked after. Not saved. */
    long lastSiteUpdate;
    /** Whether there was no place left for another house when someone last looked. Not saved. */
    boolean isFull;

    public Village(int id, String name, BlockPos center, long foundedAt) {
        this(id, name, center, foundedAt, 0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Optional.empty(), List.of(), new Reputation());
    }

    private Village(int id, String name, BlockPos center, long foundedAt, int nextId, List<Resident> residents,
            List<Household> households, List<House> houses, List<BlockPos> playerBeds, List<Courtship> courtships,
            List<Building> buildings, Optional<PlayerGround> playerGround, List<Guard> guards, Reputation reputation) {
        this.id = id;
        this.name = name;
        this.center = center.immutable();
        this.foundedAt = foundedAt;
        this.nextId = nextId;
        this.residents = index(residents, r -> r.id);
        this.households = index(households, h -> h.id);
        this.houses = index(houses, h -> h.id);
        this.playerBeds = new HashSet<>(playerBeds);
        this.courtships = new ArrayList<>(courtships);
        this.buildings = new ArrayList<>(buildings);
        this.playerGround = playerGround.orElseGet(PlayerGround::new);
        this.guards = new ArrayList<>(guards);
        this.reputation = reputation.copy();
    }

    private static <T> Map<Integer, T> index(List<T> values, Function<T, Integer> key) {
        return values.stream().collect(Collectors.toMap(key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    public String name() {
        return name;
    }

    public BlockPos center() {
        return center;
    }

    public Collection<Resident> residents() {
        return Collections.unmodifiableCollection(residents.values());
    }

    public Collection<Household> households() {
        return Collections.unmodifiableCollection(households.values());
    }

    public Collection<House> houses() {
        return Collections.unmodifiableCollection(houses.values());
    }

    public @Nullable Resident resident(int residentId) {
        return residents.get(residentId);
    }

    public @Nullable Household household(int householdId) {
        return households.get(householdId);
    }

    public @Nullable House house(int houseId) {
        return houses.get(houseId);
    }

    public @Nullable House houseWithBed(BlockPos bed) {
        return houses.values().stream().filter(h -> h.beds().contains(bed)).findFirst().orElse(null);
    }

    public List<Resident> living() {
        return residents.values().stream().filter(r -> r.status == Resident.Status.ALIVE).toList();
    }

    public List<Resident> members(Household household) {
        return household.members.stream().map(residents::get).toList();
    }

    public List<Resident> childrenOf(Resident parent) {
        return residents.values().stream().filter(r -> r.parents.contains(parent.id)).toList();
    }

    /** Who this villager is seeing, if anyone. */
    public @Nullable Courtship courtshipOf(Resident resident) {
        return courtships.stream().filter(c -> c.involves(resident)).findFirst().orElse(null);
    }

    /** People in a village that has only just been found may have been a couple for years. Later on they take their time. */
    boolean isBeingFounded(long now) {
        return now - foundedAt <= FOUNDING_TICKS;
    }

    /** What this villager has done as a guard, or null if they are none. */
    public @Nullable Guard guard(Resident resident) {
        return guards.stream().filter(g -> g.resident == resident.id).findFirst().orElse(null);
    }

    public @Nullable Resident guardedBy(Guard guard) {
        return residents.get(guard.resident);
    }

    public List<Guard> guards() {
        return Collections.unmodifiableList(guards);
    }

    public Reputation reputation() {
        return reputation;
    }

    public List<Courtship> courtships() {
        return Collections.unmodifiableList(courtships);
    }

    /** Two people have spent time together. */
    public void haveMet(Courtship courtship, long day) {
        courtship.meetings++;
        courtship.lastDay = day;
        courtship.missedDays = 0;
        needsPlan |= courtship.isEngaged();
    }

    /** Farmland that was planted with the village, not by a player. */
    public List<BlockPos> fields() {
        return fields;
    }

    /** The market on the given day. Every day starts with an empty square. */
    public Market market(long day) {
        if (market.day != day) {
            market = new Market(day);
        }
        return market;
    }

    public boolean isClaimed(BlockPos spot, long now) {
        return claims.getOrDefault(spot, Long.MIN_VALUE) >= now;
    }

    public void claim(BlockPos spot, long until) {
        claims.put(spot.immutable(), until);
    }

    public void unclaim(BlockPos spot) {
        claims.remove(spot);
    }

    /** Whether this spot is inside a house that villagers built. */
    boolean isBuiltByVillagers(BlockPos pos) {
        return buildings.stream().anyMatch(b -> b.finished && b.contains(pos));
    }

    /** Whether this spot is inside a home that others built for themselves and have not moved into yet. */
    boolean isPromisedToOthers(BlockPos pos, @Nullable Resident resident) {
        return buildings.stream().anyMatch(b -> !b.meantFor.isEmpty() && (resident == null || !b.isMeantFor(resident)) && b.isInNewHome(pos));
    }

    /** Where the homes upstairs begin. */
    Set<BlockPos> doorways() {
        return buildings.stream().flatMap(building -> building.doors().stream()).collect(Collectors.toSet());
    }

    /** Houses that villagers have built or are building. */
    public List<Building> buildings() {
        return Collections.unmodifiableList(buildings);
    }

    /** Whether people need another house and there is no place for one. */
    public boolean isFull() {
        return isFull;
    }

    int newId() {
        return nextId++;
    }

    /** Adds a villager living on their own. */
    public Resident addResident(UUID entityId, Resident.Name residentName, BlockPos anchor) {
        Resident resident = new Resident(newId(), entityId, residentName, anchor);
        residents.put(resident.id, resident);
        startHousehold(resident);
        return resident;
    }

    public Resident addChild(UUID entityId, String givenName, Resident parentA, Resident parentB, long now) {
        Household home = households.get(parentA.household);
        Resident child = new Resident(newId(), entityId, new Resident.Name(givenName, home.name), parentA.anchor);
        child.adult = false;
        child.bornAt = now;
        child.parents.add(parentA.id);
        child.parents.add(parentB.id);
        residents.put(child.id, child);
        join(child, home);
        return child;
    }

    /** Takes in a family from elsewhere, with everything they have on them. */
    Household receive(Journey journey, BlockPos anchor) {
        Household before = journey.household;
        Household family = new Household(newId(), before.name, List.of(), Resident.NONE, List.of(), before.wares, before.lastDay, 0);
        Goods.move(before.carried, family.carried, stack -> true);
        households.put(family.id, family);
        Map<Integer, Integer> ids = new HashMap<>();
        journey.people.forEach(traveller -> ids.put(traveller.resident().id, newId()));
        for (Journey.Traveller traveller : journey.people) {
            Resident resident = traveller.resident().settle(ids, anchor);
            resident.household = family.id;
            residents.put(resident.id, resident);
            family.members.add(resident.id);
        }
        needsPlan = true;
        return family;
    }

    /** Houses of the village that nobody lives in, sleeps in or is waiting for, the roomiest first. */
    List<House> emptyHouses(long now) {
        Set<Integer> livedIn = households.values().stream().map(h -> h.house).collect(Collectors.toSet());
        Set<BlockPos> used = residents.values().stream().map(r -> r.bed).filter(Objects::nonNull).collect(Collectors.toSet());
        return houses.values().stream()
                .filter(h -> h.sheltered() && !h.beds().isEmpty() && h.avoidUntil <= now && !livedIn.contains(h.id))
                .filter(h -> h.beds().stream().noneMatch(bed -> used.contains(bed) || playerBeds.contains(bed)) && !isPromisedToOthers(h.position(), null))
                .sorted(Comparator.comparingInt((House h) -> -h.beds().size()).thenComparingInt(h -> h.id)).toList();
    }

    void startHousehold(Resident resident) {
        Household household = new Household(newId(), resident.name.family(), List.of(), Resident.NONE, List.of(), List.of(), -1, 0);
        households.put(household.id, household);
        join(resident, household);
    }

    /** Moves a resident into a household. If they leave nobody behind, their belongings come along, and otherwise a share. */
    void join(Resident resident, Household household) {
        Household before = households.get(resident.household);
        Household old = leaveHousehold(resident);
        if (old != null) {
            handOver(old, household);
        } else if (before != null && resident.adult) {
            departures.add(new Departure(before.id, household.id, before.members.size() + 1));
        }
        household.members.add(resident.id);
        resident.household = household.id;
        needsPlan = true;
    }

    /** Returns the household if this was its last member, in which case it no longer exists. */
    private @Nullable Household leaveHousehold(Resident resident) {
        Household old = households.get(resident.household);
        resident.household = Resident.NONE;
        needsPlan = true;
        if (old != null) {
            old.members.remove(Integer.valueOf(resident.id));
            if (old.members.isEmpty()) {
                return households.remove(old.id);
            }
        }
        return null;
    }

    private void handOver(Household from, Household to) {
        Goods.move(from.carried, to.carried, stack -> true);
        to.wares.addAll(from.wares);
        for (House house : houses.values()) {
            if (house.chestOwner == from.id) {
                house.chestOwner = to.id;
            }
        }
    }

    /** Who gets the belongings of someone who lived alone: their children first, then their parents. */
    private @Nullable Household heirsOf(Resident resident) {
        return Stream.concat(childrenOf(resident).stream(), resident.parents.stream().map(residents::get))
                .filter(r -> r != null && r.isPresent()).map(r -> households.get(r.household)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** Whether this household is theirs, as opposed to their parents' or an older sibling's. */
    boolean isHead(Resident resident) {
        Household household = households.get(resident.household);
        return household != null && members(household).stream().filter(r -> r.adult && !livesWithParents(r)).findFirst().orElse(null) == resident;
    }

    boolean livesWithParents(Resident resident) {
        Household household = households.get(resident.household);
        return household != null && household.members.stream().anyMatch(resident.parents::contains);
    }

    /** Children who go wherever this villager goes: their own, and any who would otherwise be left without a grown-up. */
    List<Resident> dependents(Resident resident) {
        Household household = households.get(resident.household);
        if (household == null) {
            return List.of();
        }
        List<Resident> others = members(household).stream().filter(r -> r != resident).toList();
        boolean isOnlyAdult = others.stream().noneMatch(r -> r.adult);
        return others.stream().filter(r -> !r.adult && (isOnlyAdult || r.parents.contains(resident.id))).toList();
    }

    /** Who would keep their home if these two married: the one with a household of their own, or with the larger one. */
    private boolean keepsHome(Resident a, Resident b) {
        return isHead(a) && (!isHead(b) || households.get(a.household).members.size() >= households.get(b.household).members.size());
    }

    /** Whether a couple could live in the house of this household, because it is one of theirs and nobody else stays behind in it. */
    boolean isHomeFor(Household household, Resident a, Resident b) {
        Resident owner = a.household == household.id ? a : b.household == household.id ? b : null;
        return owner != null && isHead(owner)
                && (keepsHome(owner, owner == a ? b : a) || household.members.size() == 1 + dependents(owner).size());
    }

    /** How many people would live together if these two married. */
    int familySize(Resident a, Resident b) {
        Resident first = keepsHome(a, b) || !keepsHome(b, a) ? a : b;
        Resident second = first == a ? b : a;
        return (isHead(first) ? households.get(first.household).members.size() : 1) + 1 + dependents(second).size();
    }

    /**
     * Makes two single villagers a couple. One moves in with the other and takes their family name, unless both still
     * lived with their parents, in which case they start a household of their own.
     */
    Household marry(Resident a, Resident b) {
        Resident first = keepsHome(a, b) || !keepsHome(b, a) ? a : b;
        Resident second = first == a ? b : a;
        if (!isHead(first)) {
            startHousehold(first);
        }
        Household home = households.get(first.household);
        List<Resident> children = dependents(second);
        join(second, home);
        children.forEach(child -> join(child, home));
        second.name = second.name.withFamily(home.name);
        a.partner = b.id;
        b.partner = a.id;
        a.widowedAt = -1;
        b.widowedAt = -1;
        courtships.removeIf(c -> c.involves(a) || c.involves(b));
        return home;
    }

    /** Records that a resident died or left for good. */
    void lose(Resident resident, Resident.Status status, long now) {
        resident.status = status;
        resident.lostAt = now;
        resident.bed = null;
        resident.stuckAt = null;
        Resident partner = residents.get(resident.partner);
        if (partner != null) {
            partner.partner = Resident.NONE;
            partner.widowedAt = now;
        }
        resident.partner = Resident.NONE;
        Household ended = leaveHousehold(resident);
        Household heirs = ended == null ? null : heirsOf(resident);
        if (heirs != null) {
            handOver(ended, heirs);
        }
    }

    /** Takes back a resident recorded as dead or gone, for example one returning through a portal. */
    void restore(Resident resident) {
        resident.status = Resident.Status.ALIVE;
        resident.lostAt = -1;
        startHousehold(resident);
    }

    /** Whether two villagers are too closely related to start a family. */
    public boolean related(Resident a, Resident b) {
        Set<Integer> ancestors = ancestors(a, KINSHIP_DEPTH);
        ancestors.retainAll(ancestors(b, KINSHIP_DEPTH));
        return !ancestors.isEmpty();
    }

    /** The resident plus everyone they descend from, up to {@code depth} generations back. */
    private Set<Integer> ancestors(Resident resident, int depth) {
        Set<Integer> found = new HashSet<>(Set.of(resident.id));
        List<Integer> generation = List.of(resident.id);
        for (int i = 0; i < depth; i++) {
            List<Integer> older = new ArrayList<>();
            for (int personId : generation) {
                Resident person = residents.get(personId);
                if (person != null) {
                    older.addAll(person.parents);
                }
            }
            found.addAll(older);
            generation = older;
        }
        return found;
    }

    /** Forgets people who are long gone and no longer matter to anyone's family tree. */
    void forgetOldRecords(long now) {
        Set<Integer> remembered = new HashSet<>();
        for (Resident resident : residents.values()) {
            if (resident.isPresent()) {
                remembered.addAll(ancestors(resident, KINSHIP_DEPTH + 1));
            }
        }
        residents.values().removeIf(r -> !r.isPresent() && !remembered.contains(r.id) && now - r.lostAt > KEEP_LOST_FOR);
    }
}
