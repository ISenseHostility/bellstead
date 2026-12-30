package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Growing old, moving from one village to another, guards, and what a village thinks of players. */
@ExtendWith(StartGame.class)
class ChangingVillageTest {
    private static final int LIFESPAN = 80;
    private static final long DAY = 24000;

    private final RandomSource random = RandomSource.create(7);
    private final Village village = new Village(0, "Testham", BlockPos.ZERO, 0);

    private Resident adult(String name) {
        return village.addResident(UUID.randomUUID(), new Resident.Name(name, "Name" + village.residents.size()), BlockPos.ZERO);
    }

    private House house(Village where, int beds) {
        int x = 100 + 20 * where.houses.size();
        House house = new House(where.newId(), java.util.stream.IntStream.range(0, beds).mapToObj(i -> new BlockPos(x, 64, 2 * i)).toList(), true);
        where.houses.put(house.id, house);
        return house;
    }

    private void live(int fromDay, int toDay) {
        for (int day = fromDay; day <= toDay; day++) {
            // Looked at many times a day, but nobody has more than one birthday.
            Ages.advance(village, day, day * DAY, LIFESPAN, random);
            Ages.advance(village, day, day * DAY + 40, LIFESPAN, random);
        }
    }

    @Test
    void firstPeopleGetASensibleAge() {
        Resident mother = adult("Ada");
        Resident father = adult("Bram");
        village.marry(mother, father);
        Resident daughter = village.addChild(UUID.randomUUID(), "Cleo", mother, father, 0);
        daughter.adult = true;
        daughter.age = 30;
        for (int i = 0; i < 40; i++) {
            adult("P" + i);
        }
        live(5, 5);
        for (Resident resident : village.residents.values()) {
            assertTrue(resident.age >= Ages.GROWN_UP && resident.age <= 55, resident.name.full() + " is " + resident.age);
        }
        assertEquals(30, daughter.age);
        assertTrue(mother.age >= 48 && father.age >= 48, "a mother of " + mother.age + " and a father of " + father.age);
    }

    @Test
    void firstCouplesAreOfASimilarAge() {
        for (int round = 0; round < 50; round++) {
            Village found = new Village(round, "Testham", BlockPos.ZERO, 0);
            for (int i = 0; i < 4; i++) {
                found.addResident(UUID.randomUUID(), new Resident.Name("P" + i, "Name" + i), BlockPos.ZERO);
            }
            house(found, 2);
            house(found, 2);
            Ages.advance(found, 0, 0, LIFESPAN, random);
            HousingPlanner.plan(found, 0, false);
            for (Resident resident : found.residents.values()) {
                Resident partner = found.residents.get(resident.partner);
                assertNotNull(partner, "alone because of their age");
                assertTrue(Math.abs(resident.age - partner.age) <= 8, resident.age + " and " + partner.age);
            }
            // Couples from before people had an age.
            found.residents.values().forEach(r -> r.age = 0);
            Ages.advance(found, 0, 0, LIFESPAN, random);
            for (Resident resident : found.residents.values()) {
                assertTrue(Math.abs(resident.age - found.residents.get(resident.partner).age) <= 8);
            }
        }
    }

    @Test
    void everyDayIsAYear() {
        Resident someone = adult("Ada");
        Resident child = adult("Bram");
        child.adult = false;
        live(0, 0);
        int before = someone.age;
        live(1, 10);
        assertEquals(before + 10, someone.age);
        assertEquals(0, child.age);
        // The village was asleep for a long time.
        live(500, 500);
        assertEquals(before + 11, someone.age);
        child.adult = true;
        child.bornAt = 499 * DAY;
        live(501, 501);
        assertEquals(Ages.GROWN_UP + 1, child.age, "just grown up");
    }

    @Test
    void peopleGrowOldAndThenTheirTimeComes() {
        Resident someone = adult("Ada");
        live(0, 0);
        boolean wasOld = false;
        int day = 0;
        while (!Ages.isTimeToGo(someone, LIFESPAN)) {
            live(++day, day);
            assertTrue(!wasOld || someone.isElder(), "young again");
            wasOld = someone.isElder();
            assertTrue(day < 100, "still going at " + someone.age);
        }
        assertTrue(wasOld);
        assertTrue(someone.age >= 70 && someone.age <= 90, "gone at " + someone.age);
        assertFalse(Ages.isTimeToGo(someone, 0), "nobody dies of old age if that is turned off");
    }

    @Test
    void peopleWhoMatterToAPlayerDoNotAge() {
        Resident named = adult("Ada");
        named.name = new Resident.Name("Bob", "", "Bob", true);
        Resident penned = adult("Bram");
        penned.stuckAt = BlockPos.ZERO;
        live(0, 0);
        int[] before = { named.age, penned.age };
        live(1, 200);
        assertEquals(before[0], named.age);
        assertEquals(before[1], penned.age);
        assertFalse(Ages.isTimeToGo(named, LIFESPAN));
        assertFalse(Ages.isTimeToGo(penned, LIFESPAN));
    }

    @Test
    void everythingNewSurvivesSaving() {
        Resident someone = adult("Ada");
        village.startHousehold(someone);
        village.households.get(someone.household).daysWithoutHouse = 3;
        live(0, 12);
        village.guards.add(new Guard(someone.id, 17, true));
        UUID player = UUID.randomUUID();
        village.reputation.change(player, 42);
        village.reputation.earn(player, 5, 12);
        Village loaded = Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village))));
        Resident again = loaded.residents.get(someone.id);
        assertEquals(someone.age, again.age);
        assertEquals(someone.vigour, again.vigour);
        assertEquals(3, loaded.households.get(someone.household).daysWithoutHouse);
        assertEquals(17, loaded.guard(again).beaten());
        assertTrue(loaded.guard(again).wasNitwit);
        assertEquals(47, loaded.reputation.points(player));
        // What was earned today still counts towards the limit for today.
        loaded.reputation.earn(player, 100, 12);
        assertEquals(42 + Reputation.MOST_PER_DAY, loaded.reputation.points(player));
    }

    @Test
    void villagesFromBeforeAllThisCanBeLoaded() {
        Resident someone = adult("Ada");
        village.startHousehold(someone);
        JsonObject saved = Game.orThrow(Village.CODEC.encodeStart(JsonOps.INSTANCE, village)).getAsJsonObject();
        saved.remove("guards");
        saved.remove("reputation");
        saved.getAsJsonArray("residents").forEach(r -> r.getAsJsonObject().remove("life"));
        saved.getAsJsonArray("households").forEach(h -> h.getAsJsonObject().remove("days_without_house"));
        Village loaded = Game.orThrow(Village.CODEC.parse(JsonOps.INSTANCE, saved));
        assertEquals(0, loaded.residents.get(someone.id).age);
        Ages.advance(loaded, 3, 3 * DAY, LIFESPAN, random);
        assertTrue(loaded.residents.get(someone.id).age >= Ages.GROWN_UP);
        assertEquals(0, loaded.reputation.points(UUID.randomUUID()));
    }

    // Moving

    @Test
    void familiesArriveTogether() {
        Resident mother = adult("Ada");
        Resident father = adult("Bram");
        Household family = village.marry(mother, father);
        Resident grandmother = adult("Dora");
        village.startHousehold(grandmother);
        mother.parents.add(grandmother.id);
        Resident daughter = village.addChild(UUID.randomUUID(), "Cleo", mother, father, 5);
        live(0, 0);
        Journey journey = new Journey("Testham", 1, 100, family, village.members(family).stream()
                .map(r -> new Journey.Traveller(r, new CompoundTag())).toList());
        journey = Game.orThrow(Journey.CODEC.parse(JsonOps.INSTANCE, Game.orThrow(Journey.CODEC.encodeStart(JsonOps.INSTANCE, journey))));

        Village other = new Village(1, "Elsewhere", new BlockPos(900, 64, 0), 0);
        Resident local = other.addResident(UUID.randomUUID(), new Resident.Name("Local", "Person"), other.center);
        other.startHousehold(local);
        Household arrived = other.receive(journey, other.center);
        assertEquals(3, arrived.members.size());
        Resident a = other.residents.values().stream().filter(r -> r.name.given().equals("Ada")).findFirst().orElseThrow();
        Resident b = other.residents.values().stream().filter(r -> r.name.given().equals("Bram")).findFirst().orElseThrow();
        Resident c = other.residents.values().stream().filter(r -> r.name.given().equals("Cleo")).findFirst().orElseThrow();
        assertEquals(b.id, a.partner);
        assertEquals(a.id, b.partner);
        assertEquals(List.of(a.id, b.id), c.parents);
        assertEquals(List.of(), a.parents, "her mother stayed behind");
        assertEquals(mother.age, a.age);
        assertEquals(mother.entityId, a.entityId);
        assertFalse(c.adult);
        assertEquals(1, other.household(local.household).members.size());
        assertSame(arrived, other.household(c.household));
        House home = house(other, 3);
        HousingPlanner.plan(other, 0, false);
        assertEquals(home.id, arrived.house);
    }

    @Test
    void onlyHousesNobodyNeedsAreEmpty() {
        Resident someone = adult("Ada");
        House home = house(village, 1);
        HousingPlanner.plan(village, 0, false);
        assertEquals(home.id, village.households.get(someone.household).house);
        House small = house(village, 1);
        House big = house(village, 3);
        House player = house(village, 1);
        village.playerBeds.add(player.beds().iterator().next());
        House broken = house(village, 2);
        broken.avoidUntil = 1000;
        assertEquals(List.of(big, small), village.emptyHouses(0));
    }

    @Test
    void daysWithoutAHouseAreCounted() {
        Resident someone = adult("Ada");
        village.startHousehold(someone);
        Household own = village.households.get(someone.household);
        Migration.countDaysWithoutHouse(village);
        Migration.countDaysWithoutHouse(village);
        assertEquals(2, own.daysWithoutHouse);
        house(village, 1);
        HousingPlanner.plan(village, 0, false);
        Migration.countDaysWithoutHouse(village);
        assertEquals(0, own.daysWithoutHouse);
    }

    // Guards

    @Test
    void biggerVillagesHaveMoreGuards() {
        assertEquals(0, Guards.wanted(4, 4));
        assertEquals(1, Guards.wanted(5, 4));
        assertEquals(1, Guards.wanted(14, 4));
        assertEquals(2, Guards.wanted(15, 4));
        assertEquals(4, Guards.wanted(90, 4));
        assertEquals(0, Guards.wanted(90, 0));
    }

    @Test
    void guardsRiseThroughTheRanks() {
        assertEquals(2, new Guard(1, 0, false).rank());
        assertEquals(3, new Guard(1, 5, false).rank());
        assertEquals(5, new Guard(1, 1000, false).rank());
    }

    // Reputation

    @Test
    void favoursAddUpSlowly() {
        Reputation reputation = new Reputation();
        UUID player = UUID.randomUUID();
        assertEquals(Reputation.Level.NEUTRAL, reputation.level(player));
        boolean changed = false;
        for (int i = 0; i < 100; i++) {
            changed |= reputation.earn(player, 1, 1);
        }
        assertFalse(changed);
        assertEquals(Reputation.MOST_PER_DAY, reputation.points(player));
        assertTrue(reputation.earn(player, 10, 2));
        assertEquals(Reputation.Level.LIKED, reputation.level(player));
        for (int day = 3; day < 30; day++) {
            reputation.earn(player, 50, day);
            reputation.forgive();
        }
        assertEquals(100, reputation.points(player), "no more than this, and it does not wear off");
        assertEquals(Reputation.Level.NEUTRAL, reputation.level(UUID.randomUUID()));
    }

    @Test
    void grudgesWearOff() {
        Reputation reputation = new Reputation();
        UUID player = UUID.randomUUID();
        reputation.change(player, -35);
        assertEquals(Reputation.Level.DISLIKED, reputation.level(player));
        reputation.change(player, -500);
        assertEquals(-100, reputation.points(player));
        assertEquals(Reputation.Level.HATED, reputation.level(player));
        int days = 0;
        while (reputation.level(player) == Reputation.Level.HATED) {
            reputation.forgive();
            days++;
        }
        assertTrue(days > 10 && days < 30, days + " days");
        for (int i = 0; i < 100; i++) {
            reputation.forgive();
        }
        assertEquals(0, reputation.points(player));
        reputation.change(player, -90);
        reputation.settle(player);
        assertEquals(Reputation.Level.DISLIKED, reputation.level(player));
        assertNotNull(reputation.copy());
        assertNull(village.guard(adult("Ada")));
    }
}
