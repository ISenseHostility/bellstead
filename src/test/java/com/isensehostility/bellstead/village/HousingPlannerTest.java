package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(StartGame.class)
class HousingPlannerTest {
    private static final long DAY = 24000;

    private Village village = new Village(0, "Testham", BlockPos.ZERO, 0);
    private int nextX;

    private House house(int beds) {
        return house(beds, true);
    }

    private House house(int beds, boolean sheltered) {
        nextX += 20;
        List<BlockPos> positions = new ArrayList<>();
        for (int i = 0; i < beds; i++) {
            positions.add(new BlockPos(nextX, 64, i * 2));
        }
        House house = new House(village.newId(), positions, sheltered);
        village.houses.put(house.id, house);
        return house;
    }

    private Resident adult() {
        return village.addResident(UUID.randomUUID(), new Resident.Name("Kit", "Name" + nextX++), BlockPos.ZERO);
    }

    private Resident orphan() {
        Resident child = adult();
        child.adult = false;
        return child;
    }

    private House homeOf(Resident resident) {
        return village.houses.get(village.households.get(resident.household).house);
    }

    private void plan() {
        HousingPlanner.plan(village, 0, false);
        checkConsistent(0);
    }

    /** Things that must hold after every plan, whatever the village looks like. */
    private void checkConsistent(long now) {
        Set<BlockPos> beds = new HashSet<>();
        Set<Integer> homes = new HashSet<>();
        Set<Integer> housed = new HashSet<>();
        for (Resident resident : village.residents.values()) {
            if (resident.bed != null) {
                assertTrue(beds.add(resident.bed), "bed given to two villagers");
                assertNotNull(village.houseWithBed(resident.bed), "bed that does not exist");
            }
            if (resident.partner != Resident.NONE) {
                Resident partner = village.residents.get(resident.partner);
                assertEquals(resident.id, partner.partner);
                assertEquals(resident.household, partner.household);
                assertFalse(village.related(resident, partner));
            }
            assertEquals(resident.isPresent(), village.households.containsKey(resident.household));
        }
        for (Household household : village.households.values()) {
            assertFalse(household.members.isEmpty());
            for (int member : household.members) {
                assertTrue(housed.add(member), "villager in two households");
                assertEquals(household.id, village.residents.get(member).household);
            }
            if (household.house != Resident.NONE) {
                assertTrue(homes.add(household.house), "house given to two families");
            }
        }
        long wantBeds = village.residents.values().stream().filter(Resident::needsBed).count();
        long usableBeds = village.houses.values().stream().filter(h -> h.avoidUntil <= now).mapToLong(h -> h.beds().size()).sum();
        long given = village.residents.values().stream().filter(r -> r.needsBed() && r.bed != null).count();
        long reserved = village.residents.values().stream().filter(r -> r.stuckAt != null && r.bed != null).count();
        assertEquals(Math.min(wantBeds, usableBeds - reserved), given, "beds left empty while someone goes without");
    }

    @Test
    void couplesTakeHousesWithRoomAndTheRestLiveAlone() {
        House big = house(4);
        House medium = house(2);
        house(1);
        house(1);
        List<Resident> people = List.of(adult(), adult(), adult(), adult(), adult(), adult());
        plan();

        assertEquals(4, people.stream().filter(r -> r.partner != Resident.NONE).count());
        assertEquals(4, village.households.size());
        for (Resident resident : people) {
            boolean couple = resident.partner != Resident.NONE;
            assertEquals(couple, homeOf(resident) == big || homeOf(resident) == medium);
            assertTrue(homeOf(resident).beds().contains(resident.bed));
        }
    }

    @Test
    void couplesShareAFamilyName() {
        house(2);
        Resident a = adult();
        Resident b = adult();
        plan();
        assertEquals(a.name.family(), b.name.family());
        assertEquals(village.households.get(a.household).name, a.name.family());
    }

    @Test
    void planningAgainChangesNothing() {
        house(3);
        house(2);
        house(1);
        for (int i = 0; i < 7; i++) {
            adult();
        }
        orphan();
        plan();
        var before = Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village));
        plan();
        assertEquals(before, Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village)));
    }

    @Test
    void nobodyPairsUpWithoutAHouseForTwo() {
        house(1);
        house(1);
        Resident a = adult();
        Resident b = adult();
        plan();
        assertEquals(Resident.NONE, a.partner);

        House bigger = house(2);
        plan();
        assertEquals(b.id, a.partner);
        assertEquals(bigger, homeOf(a));
    }

    @Test
    void relativesDoNotPairUp() {
        House home = house(4);
        Resident a = adult();
        Resident b = adult();
        plan();
        Resident sister = village.addChild(UUID.randomUUID(), "One", a, b, 0);
        Resident brother = village.addChild(UUID.randomUUID(), "Two", a, b, 0);
        plan();
        assertEquals(home, homeOf(sister));

        // Grown up and living alone, with a house for two standing empty.
        for (Resident child : List.of(sister, brother)) {
            child.adult = true;
            village.startHousehold(child);
        }
        // startHousehold leaves the old family first, so both are on their own now.
        house(2);
        plan();
        assertEquals(Resident.NONE, sister.partner);
        assertEquals(Resident.NONE, brother.partner);
        assertTrue(village.related(a, sister));
        assertFalse(village.related(a, b));
    }

    @Test
    void cousinsAreRelatedButSecondCousinsAreNot() {
        Resident founderA = adult();
        Resident founderB = adult();
        village.marry(founderA, founderB);
        List<Resident> line1 = new ArrayList<>(List.of(village.addChild(UUID.randomUUID(), "a", founderA, founderB, 0)));
        List<Resident> line2 = new ArrayList<>(List.of(village.addChild(UUID.randomUUID(), "b", founderA, founderB, 0)));
        for (int generation = 0; generation < 2; generation++) {
            for (List<Resident> line : List.of(line1, line2)) {
                line.add(village.addChild(UUID.randomUUID(), "c", line.get(line.size() - 1), adult(), 0));
            }
        }
        assertTrue(village.related(line1.get(0), line2.get(0)), "siblings");
        assertTrue(village.related(line1.get(1), line2.get(1)), "first cousins");
        assertFalse(village.related(line1.get(2), line2.get(2)), "second cousins");
    }

    @Test
    void childrenWithoutAFamilyAreAdopted() {
        House home = house(3);
        Resident a = adult();
        Resident b = adult();
        Resident child = orphan();
        plan();
        assertEquals(home, homeOf(child));
        assertEquals(Set.of(a.id, b.id), Set.copyOf(child.parents));
        assertEquals(a.name.family(), child.name.family());
    }

    @Test
    void fullFamilyMovesToABiggerEmptyHouse() {
        House small = house(2);
        Resident a = adult();
        Resident b = adult();
        plan();
        assertEquals(small, homeOf(a));
        House bigger = house(3);
        plan();
        assertEquals(bigger, homeOf(a));
        assertEquals(bigger, homeOf(b));
        Resident single = adult();
        plan();
        assertEquals(small, homeOf(single));
    }

    @Test
    void villagersWithoutAHouseLodgeWithOthersUntilTheirBedIsNeeded() {
        House home = house(3);
        Resident a = adult();
        adult();
        Resident lodger = adult();
        plan();
        assertNull(homeOf(lodger));
        assertTrue(home.beds().contains(lodger.bed));

        BlockPos bed = HousingPlanner.bedForChild(village, a);
        assertEquals(lodger.bed, bed);
        lodger.bed = null;
        Resident child = village.addChild(UUID.randomUUID(), "Pip", a, village.residents.get(a.partner), 0);
        child.bed = bed;
        plan();
        assertEquals(bed, child.bed);
        assertNull(lodger.bed);
        assertNull(HousingPlanner.bedForChild(village, a));
    }

    @Test
    void familyStaysTogetherWhenTheirHouseIsDestroyed() {
        House old = house(3);
        Resident a = adult();
        Resident b = adult();
        plan();
        Resident child = village.addChild(UUID.randomUUID(), "Pip", a, b, 0);
        plan();
        village.houses.remove(old.id);
        plan();
        assertNull(a.bed);
        assertEquals(3, village.households.get(a.household).members.size());
        House rebuilt = house(4);
        plan();
        assertEquals(rebuilt, homeOf(child));
        assertEquals(rebuilt, homeOf(b));
    }

    @Test
    void widowedVillagersWaitBeforePairingAgain() {
        house(2);
        Resident a = adult();
        Resident b = adult();
        plan();
        village.lose(b, Resident.Status.DEAD, 0);
        Resident newcomer = adult();
        plan();
        assertEquals(Resident.NONE, a.partner);
        assertNotNull(newcomer.bed);

        HousingPlanner.plan(village, Matchmaker.MOURNING_TICKS, false);
        checkConsistent(Matchmaker.MOURNING_TICKS);
        assertEquals(newcomer.id, a.partner);
    }

    @Test
    void stuckVillagersKeepTheirBedAndAreLeftOut() {
        House house = house(2);
        Resident stuck = adult();
        stuck.stuckAt = BlockPos.ZERO;
        stuck.bed = house.beds().get(0);
        Resident other = adult();
        plan();
        assertEquals(house.beds().get(0), stuck.bed);
        assertEquals(house.beds().get(house.beds().size() - 1), other.bed);
        assertEquals(Resident.NONE, other.partner);
    }

    @Test
    void unreachableHousesAreLeftAloneForAWhile() {
        House sealed = house(2);
        House open = house(1);
        sealed.avoidUntil = 2 * DAY;
        Resident a = adult();
        adult();
        plan();
        assertEquals(open, homeOf(a));
        HousingPlanner.plan(village, 2 * DAY, false);
        checkConsistent(2 * DAY);
        assertEquals(sealed, homeOf(a));
    }

    @Test
    void couplesSettleWhereASecondBedFits() {
        House cramped = house(1);
        House roomy = house(1);
        roomy.spareRoom = 1;
        Resident a = adult();
        Resident b = adult();
        Resident c = adult();
        plan();
        List<Resident> couple = List.of(a, b, c).stream().filter(r -> r.partner != Resident.NONE).toList();
        assertEquals(2, couple.size());
        assertTrue(couple.stream().allMatch(r -> homeOf(r) == roomy));
        assertEquals(village.households.get(couple.get(0).household), HousingPlanner.shortOfBeds(village, roomy));
        assertNull(HousingPlanner.shortOfBeds(village, cramped));

        // Staying put is right even with a ready-made house for two empty: they can add a bed here.
        house(2);
        plan();
        assertTrue(couple.stream().allMatch(r -> homeOf(r) == roomy));
    }

    @Test
    void openAirBedsAreTheLastResort() {
        House outside = house(1, false);
        House inside = house(1);
        Resident a = adult();
        plan();
        assertEquals(inside, homeOf(a));
        Resident b = adult();
        plan();
        assertEquals(outside, homeOf(b));
    }

    @Test
    void infectedVillagersComeBackToTheirFamily() {
        House home = house(3);
        Resident a = adult();
        Resident b = adult();
        plan();
        b.status = Resident.Status.INFECTED;
        b.bed = null;
        plan();
        assertEquals(b.id, a.partner);
        b.status = Resident.Status.ALIVE;
        plan();
        assertEquals(home, homeOf(b));
        assertNotNull(b.bed);
    }

    @Test
    void savingAndLoadingKeepsEverything() {
        house(3);
        house(1, false);
        Resident a = adult();
        Resident b = adult();
        adult().stuckAt = new BlockPos(1, 2, 3);
        plan();
        village.addChild(UUID.randomUUID(), "Pip", a, b, 77);
        village.lose(b, Resident.Status.DEAD, 99);
        plan();
        var saved = Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village));
        Village loaded = Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, saved));
        assertEquals(saved, Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, loaded)));
        assertNotEquals(0, loaded.newId());
        assertEquals(village.residents.size(), loaded.residents.size());
    }

    @Test
    void oldRecordsAreForgottenUnlessTheyAreSomeonesAncestor() {
        house(3);
        Resident a = adult();
        Resident b = adult();
        Resident stranger = adult();
        plan();
        Resident child = village.addChild(UUID.randomUUID(), "Pip", a, b, 0);
        village.lose(b, Resident.Status.DEAD, 0);
        village.lose(stranger, Resident.Status.DEAD, 0);
        village.forgetOldRecords(DAY);
        assertNotNull(village.residents.get(stranger.id));
        village.forgetOldRecords(30 * DAY);
        assertNull(village.residents.get(stranger.id));
        assertNotNull(village.residents.get(b.id));
        assertEquals(List.of(a.id, b.id), child.parents);
    }

    /** Throws random events at a village for a long time and checks that the bookkeeping never goes wrong. */
    @Test
    void survivesYearsOfRandomEvents() {
        for (int seed = 0; seed < 40; seed++) {
            Village town = new Village(seed, "Chaos", BlockPos.ZERO, 0);
            HousingPlannerTest test = new HousingPlannerTest();
            test.village = town;
            RandomSource random = RandomSource.create(seed);
            for (int step = 0; step < 400; step++) {
                long now = step * 6000L;
                List<Resident> living = town.living();
                Resident someone = living.isEmpty() ? null : living.get(random.nextInt(living.size()));
                List<House> houses = List.copyOf(town.houses.values());
                switch (random.nextInt(9)) {
                    case 0, 1 -> test.house(1 + random.nextInt(4), random.nextInt(8) != 0).spareRoom = random.nextInt(3);
                    case 2 -> test.adult().adult = random.nextInt(5) != 0;
                    case 3 -> {
                        if (someone != null) {
                            town.lose(someone, Resident.Status.DEAD, now);
                        }
                    }
                    case 4 -> {
                        if (houses.size() > 6) {
                            town.houses.remove(houses.get(random.nextInt(houses.size())).id);
                        }
                    }
                    case 5 -> {
                        if (someone != null) {
                            someone.status = Resident.Status.INFECTED;
                            someone.bed = null;
                        }
                    }
                    case 6 -> town.residents.values().stream().filter(r -> r.status == Resident.Status.INFECTED).findFirst()
                            .ifPresent(r -> r.status = Resident.Status.ALIVE);
                    case 7 -> {
                        if (someone != null) {
                            someone.stuckAt = someone.stuckAt == null ? BlockPos.ZERO : null;
                            someone.bed = null;
                        }
                    }
                    default -> {
                        for (Resident parent : living) {
                            BlockPos bed = parent.partner == Resident.NONE ? null : HousingPlanner.bedForChild(town, parent);
                            if (bed != null) {
                                town.residents.values().stream().filter(r -> bed.equals(r.bed)).forEach(r -> r.bed = null);
                                town.addChild(UUID.randomUUID(), "Pip", parent, town.residents.get(parent.partner), now).bed = bed;
                                break;
                            }
                        }
                    }
                }
                town.residents.values().stream().filter(r -> !r.adult && now - r.bornAt > DAY).forEach(r -> r.adult = true);
                town.forgetOldRecords(now);
                boolean courting = seed % 4 != 0;
                HousingPlanner.plan(town, now, courting);
                if (courting) {
                    Matchmaker.update(town, now, now / DAY, random);
                    for (Courtship courtship : List.copyOf(town.courtships)) {
                        assertEquals(1, town.courtships.stream().filter(c -> c.involves(town.residents.get(courtship.a))).count(), "seeing two people at once");
                        assertEquals(1, town.courtships.stream().filter(c -> c.involves(town.residents.get(courtship.b))).count(), "seeing two people at once");
                        if (random.nextInt(4) == 0) {
                            town.haveMet(courtship, now / DAY);
                        }
                    }
                }
                town.departures.clear();
                test.checkConsistent(now);
            }
        }
    }

    // Courtship and moving out

    private void court(long now) {
        Matchmaker.update(village, now, now / DAY, RandomSource.create(1));
    }

    private List<Household> planCourting(long now) {
        List<Household> weddings = HousingPlanner.plan(village, now, true);
        checkConsistent(now);
        return weddings;
    }

    private Courtship engage(Resident a, Resident b) {
        Courtship courtship = new Courtship(a.id, b.id);
        courtship.meetings = Courtship.MEETINGS_UNTIL_ENGAGED;
        village.courtships.add(courtship);
        return courtship;
    }

    /** A couple in a house with their grown child. */
    private Resident grownChildOfFamily(int beds, long bornAt) {
        House house = house(beds);
        Resident mother = adult();
        Resident father = adult();
        village.marry(mother, father);
        village.households.get(mother.household).house = house.id;
        Resident child = village.addChild(UUID.randomUUID(), "Pip", mother, father, bornAt);
        child.adult = true;
        village.departures.clear();
        return child;
    }

    @Test
    void singlesGetToKnowEachOtherBeforeTheyMarry() {
        house(3);
        Resident a = adult();
        Resident b = adult();
        assertEquals(List.of(), planCourting(0));
        court(0);
        Courtship courtship = village.courtshipOf(a);
        assertNotNull(courtship);
        assertEquals(b.id, courtship.other(a));
        for (int day = 0; day < Courtship.MEETINGS_UNTIL_ENGAGED; day++) {
            assertEquals(List.of(), planCourting(day * DAY));
            assertEquals(Resident.NONE, a.partner);
            village.haveMet(courtship, day);
        }
        assertEquals(1, planCourting(3 * DAY).size());
        assertEquals(b.id, a.partner);
        assertEquals(List.of(), village.courtships);
    }

    @Test
    void engagedCouplesWaitForAHouse() {
        house(1);
        Resident a = adult();
        Resident b = adult();
        engage(a, b);
        assertEquals(List.of(), planCourting(0));
        assertEquals(Resident.NONE, a.partner);
        House bigger = house(2);
        assertEquals(1, planCourting(0).size());
        assertEquals(bigger, homeOf(a));
        assertEquals(bigger, homeOf(b));
    }

    @Test
    void grownChildrenOfTwoFamiliesStartTheirOwnHousehold() {
        Resident a = grownChildOfFamily(3, 0);
        Resident b = grownChildOfFamily(3, DAY);
        Household parentsOfA = village.households.get(a.household);
        Household parentsOfB = village.households.get(b.household);
        House free = house(2);
        engage(a, b);
        assertEquals(1, planCourting(2 * DAY).size());
        assertEquals(free, homeOf(a));
        assertEquals(a.household, b.household);
        assertEquals(2, village.households.get(a.household).members.size());
        assertEquals(2, parentsOfA.members.size());
        assertEquals(2, parentsOfB.members.size());
        assertEquals(a.name.family(), b.name.family());
        assertTrue(village.departures.contains(new Village.Departure(parentsOfA.id, a.household, 3)));
        assertTrue(village.departures.contains(new Village.Departure(parentsOfB.id, a.household, 3)));
    }

    @Test
    void grownChildrenDoNotBringTheirPartnerToTheirParents() {
        Resident a = grownChildOfFamily(6, 0);
        Resident b = grownChildOfFamily(3, 0);
        engage(a, b);
        assertEquals(List.of(), planCourting(2 * DAY));
        assertEquals(Resident.NONE, a.partner);
    }

    @Test
    void grownChildMovesInWithSomeoneWhoHasAHouse() {
        Resident child = grownChildOfFamily(3, -1);
        Resident single = adult();
        House theirs = house(2);
        village.households.get(single.household).house = theirs.id;
        engage(child, single);
        assertEquals(1, planCourting(0).size());
        assertEquals(theirs, homeOf(child));
        assertEquals(theirs, homeOf(single));
        assertEquals(single.name.family(), child.name.family());
    }

    @Test
    void widowsBringTheirChildrenAlong() {
        Resident mother = adult();
        Resident father = adult();
        village.marry(mother, father);
        Resident child = village.addChild(UUID.randomUUID(), "Pip", mother, father, 0);
        village.lose(father, Resident.Status.DEAD, 0);
        Resident other = adult();
        House small = house(2);
        village.households.get(mother.household).house = small.id;
        engage(mother, other);
        assertEquals(List.of(), planCourting(5 * DAY), "three people do not fit in two beds");
        House large = house(3);
        assertEquals(1, planCourting(5 * DAY).size());
        assertEquals(large, homeOf(mother));
        assertEquals(large, homeOf(other));
        assertEquals(large, homeOf(child));
    }

    @Test
    void grownChildrenMakeRoomForYoungerOnes() {
        Resident child = grownChildOfFamily(3, 0);
        Household parents = village.households.get(child.household);
        planCourting(DAY);
        assertEquals(parents.id, child.household, "nowhere to go yet");
        House free = house(1);
        planCourting(DAY);
        assertEquals(free, homeOf(child));
        assertEquals(2, parents.members.size());
    }

    @Test
    void peopleOnlyCourtTheirOwnGeneration() {
        Resident young = adult();
        young.bornAt = 0;
        young.age = 18;
        Resident old = adult();
        old.age = 40;
        court(DAY);
        assertEquals(List.of(), village.courtships);
        Resident peer = adult();
        peer.age = 21;
        court(4 * DAY);
        assertEquals(peer.id, village.courtshipOf(young).other(young));
        assertNull(village.courtshipOf(old));
        Resident muchOlder = adult();
        muchOlder.age = 27;
        assertFalse(Matchmaker.suit(village, young, muchOlder));
        // The first people of a village have no choice but to be less picky.
        assertTrue(Matchmaker.suit(village, old, muchOlder));
    }

    @Test
    void siblingsAndHousematesDoNotCourt() {
        Resident a = grownChildOfFamily(4, 0);
        Resident mother = village.residents.get(a.parents.get(0));
        Resident b = village.addChild(UUID.randomUUID(), "Pop", mother, village.residents.get(mother.partner), 0);
        b.adult = true;
        Resident adopted = adult();
        adopted.bornAt = 0;
        village.join(adopted, village.households.get(a.household));
        court(DAY);
        assertEquals(List.of(), village.courtships);
    }

    @Test
    void sweetheartsWhoNeverMeetGiveUp() {
        Resident a = adult();
        adult();
        court(0);
        assertNotNull(village.courtshipOf(a));
        Courtship first = village.courtshipOf(a);
        for (int day = 1; day < Matchmaker.GIVE_UP_AFTER_MISSED_DAYS; day++) {
            court(day * DAY);
            assertEquals(first, village.courtshipOf(a));
        }
        court(Matchmaker.GIVE_UP_AFTER_MISSED_DAYS * DAY);
        assertNotEquals(first, village.courtshipOf(a));
    }

    @Test
    void daysThatNobodySawDoNotCount() {
        Resident a = adult();
        adult();
        court(0);
        Courtship courtship = village.courtshipOf(a);
        for (int visit = 1; visit < 20; visit++) {
            court(visit * 10 * DAY);
        }
        assertEquals(courtship, village.courtshipOf(a));
    }

    @Test
    void courtshipsSurviveSavingAndLoading() {
        Resident a = adult();
        Resident b = adult();
        village.haveMet(engage(a, b), 7);
        var saved = Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village));
        Village loaded = Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, saved));
        Courtship courtship = loaded.courtshipOf(loaded.residents.get(a.id));
        assertEquals(b.id, courtship.other(a));
        assertEquals(Courtship.MEETINGS_UNTIL_ENGAGED + 1, courtship.meetings());
        assertTrue(courtship.haveMetOn(7));
        saved.getAsJsonObject().remove("courtships");
        assertEquals(List.of(), Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, saved)).courtships, "villages from before version 0.4");
    }

    // Building

    private Building building(House house, boolean finished, Resident... meantFor) {
        Building building = new Building(village.newId(), Game.vanilla("village/plains/houses/plains_small_house_1"), Rotation.CLOCKWISE_90,
                house.position().offset(-3, -1, -3), new Vec3i(7, 7, 7), house.position().offset(-4, 0, 0), List.of(house.position().offset(-4, -1, 0)),
                java.util.stream.Stream.of(meantFor).map(r -> r.id).toList(), 300, 100, 180, 0, finished, java.util.Optional.empty());
        village.buildings.add(building);
        return building;
    }

    private List<List<Integer>> needs(long now) {
        return HousingNeeds.of(village, now).stream().map(HousingNeeds.Need::people).toList();
    }

    @Test
    void housesAreBuiltForFamiliesFirstThenCouplesThenSingles() {
        Resident single = adult();
        Resident a = adult();
        Resident b = adult();
        Resident father = adult();
        Resident mother = adult();
        village.marry(father, mother);
        Resident child = village.addChild(UUID.randomUUID(), "Robin", father, mother, 0);
        Courtship courtship = new Courtship(a.id, b.id);
        village.courtships.add(courtship);
        HousingPlanner.plan(village, DAY, true);

        assertEquals(List.of(village.households.get(father.household).members, List.of(single.id)), needs(DAY), "sweethearts will need another house soon");
        HousingNeeds.Need family = HousingNeeds.of(village, DAY).get(0);
        assertEquals(3, family.size());
        assertEquals(4, family.wanted(), "no room for another child");

        while (!courtship.isEngaged()) {
            village.haveMet(courtship, 1);
        }
        assertEquals(List.of(village.households.get(father.household).members, List.of(a.id, b.id), List.of(single.id)), needs(DAY));
        assertEquals(3, HousingNeeds.of(village, DAY).get(1).wanted());

        building(new House(-1, List.of(BlockPos.ZERO), true), false, father, mother, child);
        assertEquals(List.of(List.of(a.id, b.id), List.of(single.id)), needs(DAY), "one house for them is enough");
        single.stuckAt = BlockPos.ZERO;
        b.widowedAt = DAY;
        assertEquals(List.of(), needs(DAY), "they cannot build, or should not yet");
    }

    /** Someone who cannot get home may look for a bed themselves, but not in a home that others have just built. */
    @Test
    void nobodyTakesAHomeFromThoseWhoBuiltIt() {
        Resident a = adult();
        Resident b = adult();
        Resident stuck = adult();
        Household family = village.marry(a, b);
        House house = house(1);
        house.spareRoom = 1;
        Building building = building(house, true, a, b);
        stuck.stuckAt = BlockPos.ZERO;
        stuck.bed = house.beds().get(0);
        assertTrue(village.isPromisedToOthers(stuck.bed, stuck));
        assertTrue(village.isPromisedToOthers(stuck.bed, null));
        assertFalse(village.isPromisedToOthers(stuck.bed, a));
        plan();
        assertEquals(house.id, family.house);
        assertNull(stuck.bed);

        building.meantFor.clear();
        assertFalse(village.isPromisedToOthers(house.beds().get(0), stuck));
    }

    @Test
    void peopleWithAHouseDoNotNeedAnother() {
        house(2);
        house(1);
        for (int i = 0; i < 3; i++) {
            adult();
        }
        plan();
        assertEquals(List.of(), needs(0));
        village.houses.clear();
        plan();
        assertEquals(2, needs(0).size());
    }

    @Test
    void thoseWhoBuiltAHouseGetToLiveInIt() {
        Resident other = adult();
        Resident otherPartner = adult();
        Courtship first = new Courtship(other.id, otherPartner.id);
        Resident a = adult();
        Resident b = adult();
        Courtship second = new Courtship(a.id, b.id);
        village.courtships.addAll(List.of(first, second));
        while (!second.isEngaged()) {
            village.haveMet(first, 1);
            village.haveMet(second, 1);
        }
        House built = house(1);
        built.spareRoom = 2;
        Building building = building(built, true, a, b);
        assertTrue(village.isBuiltByVillagers(built.position()));
        HousingPlanner.plan(village, DAY, true);
        assertEquals(built, homeOf(a));
        assertEquals(b.id, a.partner);
        assertEquals(Resident.NONE, other.partner, "took someone else's house");
        assertEquals(Resident.NONE, village.households.get(other.household).house);

        // A house nobody is waiting for any more is for everyone.
        village.lose(a, Resident.Status.DEAD, DAY);
        village.lose(b, Resident.Status.DEAD, DAY);
        building.meantFor.clear();
        HousingPlanner.plan(village, DAY, true);
        assertEquals(built, homeOf(other));
        assertEquals(otherPartner.id, other.partner);
    }

    @Test
    void buildingsAndPlayerGroundSurviveSavingAndLoading() {
        Resident a = adult();
        Building building = building(house(1), false, a);
        List<BlockPos> dug = List.of(new BlockPos(0, 64, 0), new BlockPos(-1, 64, -1), new BlockPos(-17, 3, 40), new BlockPos(15, 64, 15), new BlockPos(63, 64, -64));
        dug.forEach(pos -> assertTrue(village.playerGround.mark(pos)));
        assertFalse(village.playerGround.mark(new BlockPos(0, 100, 0)), "only what is seen from above counts");

        Village loaded = Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village))));
        Building same = loaded.buildings.get(0);
        assertEquals(building.design, same.design);
        assertEquals(building.rotation, same.rotation);
        assertEquals(building.box(), same.box());
        assertEquals(building.front, same.front);
        assertEquals(building.path, same.path);
        assertEquals(building.meantFor, same.meantFor);
        assertEquals(40, same.progress());
        same.stepsDone = 90;
        assertEquals(0, same.progress(), "there is nothing to see of a plot that has only been cleared");
        assertFalse(same.finished);
        Set<BlockPos> marked = new HashSet<>();
        loaded.playerGround.forEach((x, z) -> marked.add(new BlockPos(x, 0, z)));
        assertEquals(dug.stream().map(pos -> pos.atY(0)).collect(java.util.stream.Collectors.toSet()), marked);
        assertTrue(loaded.playerGround.isMarked(-17, 40));
        assertFalse(loaded.playerGround.isMarked(-16, 40));
    }
}
