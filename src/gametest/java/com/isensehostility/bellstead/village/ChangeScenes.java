package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.MarketScenes.chestOf;
import static com.isensehostility.bellstead.village.MarketScenes.householdOf;
import static com.isensehostility.bellstead.village.MarketScenes.own;
import static com.isensehostility.bellstead.village.MarketScenes.person;
import static com.isensehostility.bellstead.village.MarketScenes.settled;
import static com.isensehostility.bellstead.village.StorageScenes.total;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.house;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.resident;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Elder;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.scene.Stage;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Growing old, moving in and out, guards, and what a village thinks of a player. */
final class ChangeScenes {
    private static final long DAY = 24000;

    private ChangeScenes() {
    }

    private static ServerPlayer player(Stage helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-mock-player");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        //? if >=1.20.5 {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        //?} else {
        /*ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        *///?}
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(new Vec3(x + 0.5, 1, z + 0.5));
        player.teleportTo(at.x, at.y, at.z);
        //? if >=1.21.4 {
        // Nobody can be hurt before their game is ready.
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        //?}
        return player;
    }

    private static void leave(ServerPlayer player) {
        Game.level(player).getServer().getPlayerList().remove(player);
    }

    private static int points(Stage helper, ServerPlayer player) {
        return village(helper).reputation.points(player.getUUID());
    }

    /** A master mason goes in their sleep. Their child, who had no work, carries on at the same workplace with the same trades. */
    static void oldPeoplePassOnTheirTrade(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        helper.setBlock(20, 1, 26, Blocks.STONECUTTER);
        house(helper, 4, 4, 2);
        house(helper, 26, 4, 1);
        Villager mason = person(helper, 14, 14, Jobs.MASON);
        Jobs.set(mason, Jobs.of(mason), 3);
        mason.setVillagerXp(80);
        mason.refreshBrain(helper.getLevel());
        Villager[] jobless = new Villager[2];
        List<ItemStack> trades = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    settled(helper, mason);
                    check(helper, mason.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), "no workplace yet");
                    check(helper, resident(helper, mason).age >= Ages.GROWN_UP, "no age");
                    check(helper, !Elder.is(mason), "old already");
                })
                .thenExecute(() -> {
                    // Too late to take the workplace.
                    jobless[0] = helper.spawn(EntityTypes.VILLAGER, new BlockPos(15, 1, 14));
                    jobless[1] = helper.spawn(EntityTypes.VILLAGER, new BlockPos(26, 1, 14));
                })
                .thenWaitUntil(() -> List.of(jobless).forEach(v -> resident(helper, v)))
                .thenExecute(() -> {
                    Village village = village(helper);
                    village.courtships.clear();
                    resident(helper, jobless[0]).parents.add(resident(helper, mason).id);
                    resident(helper, mason).age = 62;
                    resident(helper, mason).vigour = 0;
                    // The stranger is younger, but not family.
                    resident(helper, jobless[1]).age = 18;
                    resident(helper, jobless[0]).age = 30;
                    mason.getOffers().forEach(offer -> trades.add(offer.getResult().copy()));
                    check(helper, !trades.isEmpty(), "nothing to sell");
                })
                .thenWaitUntil(() -> check(helper, resident(helper, mason).isElder() && Elder.is(mason), "does not look old"))
                .thenExecute(() -> {
                    resident(helper, mason).age = 100;
                    resident(helper, mason).vigour = 12;
                })
                .thenExecuteAfter(100, () -> check(helper, !mason.isAlive() || resident(helper, mason).age > 0, "gone"))
                .thenExecute(() -> helper.setTime(13000))
                .thenWaitUntil(() -> check(helper, !mason.isAlive(), "still alive, " + (mason.isSleeping() ? "asleep" : "awake")))
                .thenExecuteAfter(5, () -> {
                    check(helper, Jobs.is(jobless[0], Jobs.MASON), "did not take over");
                    check(helper, Jobs.level(jobless[0]) == 3 && jobless[0].getVillagerXp() == 80, "skills are lost");
                    List<ItemStack> now = jobless[0].getOffers().stream().map(MerchantOffer::getResult).toList();
                    check(helper, now.size() == trades.size(), "other trades");
                    for (int i = 0; i < now.size(); i++) {
                        check(helper, Game.isSame(now.get(i), trades.get(i)), "trade " + i + " is different");
                    }
                    check(helper, Jobs.is(jobless[1], Jobs.NONE), "the stranger took over");
                    check(helper, jobless[0].getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(p -> p.pos().equals(helper.absolutePos(new BlockPos(20, 1, 26)))).isPresent(),
                            "workplace not taken over");
                    check(helper, village(helper).lastKilling == Village.LONG_AGO, "counts as a killing");
                })
                .thenSucceed();
    }

    /** An empty house and plenty of food attract people, who come walking in from outside and settle down. */
    static void newcomersMoveIn(Stage helper) {
        prepare(helper);
        Config.set("daysBetweenNewcomers", 1);
        helper.setTime(1000);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 16, 4, 1);
        Villager local = person(helper, 20, 14, Jobs.MASON);
        List<Villager> arrived = new ArrayList<>();
        BlockPos[] empty = new BlockPos[1];
        // How far from the house the grown-ups were when they were done moving in. After that they are free to go for a walk.
        Map<Villager, Double> distances = new HashMap<>();
        helper.onEachTick(() -> arrived.stream().filter(v -> !v.isBaby() && !distances.containsKey(v) && !resident(helper, v).isMovingIn())
                .forEach(v -> distances.put(v, Math.sqrt(v.blockPosition().distSqr(empty[0])))));
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, local))
                .thenExecute(() -> own(helper, local, new ItemStack(Items.BREAD, 64)))
                .thenExecuteAfter(100, () -> helper.setTime(DAY + 1000))
                .thenExecuteAfter(1300, () -> {
                    check(helper, village(helper).residents.size() == 1, "came without a house for them");
                    empty[0] = house(helper, 26, 26, 3).get(0);
                })
                .thenWaitUntil(() -> check(helper, village(helper).houseWithBed(empty[0]) != null, "house not found"))
                .thenExecute(() -> {
                    Village village = village(helper);
                    long now = helper.getLevel().getGameTime();
                    VillagesData data = VillagesData.get(helper.getLevel());
                    check(helper, Migration.isAttractive(helper.getLevel(), data, village, now), "should be a nice place to live");
                    village.lastKilling = now - 100;
                    check(helper, !Migration.isAttractive(helper.getLevel(), data, village, now), "somebody was just killed");
                    village.lastKilling = Village.LONG_AGO;
                    // Whoever fell off a cliff has no use for the empty house, but others would only end up in the same place.
                    Resident fallen = village.addResident(UUID.randomUUID(), new Resident.Name("Ash", "Cliff"), village.center);
                    fallen.stuckAt = village.center.above(30);
                    check(helper, !Migration.isAttractive(helper.getLevel(), data, village, now), "somebody cannot get to their house");
                    village.households.remove(fallen.household);
                    village.residents.remove(fallen.id);
                    check(helper, Migration.isAttractive(helper.getLevel(), data, village, now), "should be nice again");
                    Container chest = chestOf(helper, local);
                    chest.clearContent();
                    check(helper, !Migration.isAttractive(helper.getLevel(), data, village, now), "there is nothing to eat");
                    chest.setItem(0, new ItemStack(Items.BREAD, 64));
                    helper.setTime(2 * DAY + 1000);
                })
                .thenWaitUntil(() -> {
                    check(helper, village(helper).residents.size() > 1, "nobody came");
                    helper.getLevel().getEntities(EntityTypes.VILLAGER, v -> v != local).forEach(arrived::add);
                    check(helper, !arrived.isEmpty(), "not to be seen");
                })
                .thenExecute(() -> {
                    for (Villager villager : arrived) {
                        Resident resident = resident(helper, villager);
                        check(helper, !villager.isBaby() == resident.adult, "wrong size");
                        check(helper, !resident.adult || resident.age >= 20 && resident.age <= 35, "age " + resident.age);
                        check(helper, Math.sqrt(villager.blockPosition().distSqr(village(helper).center)) > 11, "appeared in the middle of the village");
                    }
                })
                .thenWaitUntil(() -> {
                    for (Villager villager : arrived) {
                        Resident resident = resident(helper, villager);
                        check(helper, resident.bed() != null && village(helper).houseWithBed(empty[0]).beds().contains(resident.bed()), "no bed in the empty house");
                        check(helper, !resident.isMovingIn(), "not there yet: " + resident.task() + " " + villager.blockPosition());
                    }
                })
                .thenExecute(() -> {
                    check(helper, !distances.isEmpty() && distances.values().stream().allMatch(distance -> distance <= 8), "gave up before reaching the house, at " + distances.values());
                    check(helper, arrived.stream().noneMatch(Villager::isBaby) || arrived.size() == 3, "a child on its own");
                    List<Resident> adults = arrived.stream().map(v -> resident(helper, v)).filter(r -> r.adult).toList();
                    check(helper, adults.size() == 1 || adults.get(0).partner() == adults.get(1).id, "came together, but not a couple");
                })
                .thenSucceed();
    }

    private static boolean villagerAt(Stage helper, Villager villager, BlockPos place, double distance) {
        return Math.sqrt(villager.blockPosition().distSqr(place)) <= distance;
    }

    /** With no house and no room for one, a couple packs up, walks off, and turns up in the other village with all their belongings. */
    static void homelessFamiliesMoveAway(Stage helper) {
        prepare(helper);
        // Long after the first couples formed, so that those who stay do not take the new house together.
        VillagesData.getOrCreate(helper.getLevel()).found(helper.absolutePos(new BlockPos(20, 1, 20)), helper.getLevel().getGameTime() - 100000, helper.getLevel().getRandom());
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 16, 4, 1);
        Villager local = person(helper, 20, 14, Jobs.MASON);
        Villager[] homeless = new Villager[3];
        VillagesData[] data = new VillagesData[1];
        Village[] here = new Village[1];
        Village[] elsewhere = new Village[1];
        String[] names = new String[2];
        UUID[] ids = new UUID[2];
        BlockPos[] newBed = new BlockPos[1];
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, local))
                .thenExecute(() -> {
                    // Too late for the only house.
                    homeless[0] = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 24));
                    homeless[1] = helper.spawn(EntityTypes.VILLAGER, new BlockPos(22, 1, 24));
                    homeless[2] = person(helper, 24, 24, Jobs.MASON);
                    ids[0] = homeless[0].getUUID();
                    ids[1] = homeless[1].getUUID();
                })
                .thenWaitUntil(() -> {
                    List.of(homeless).forEach(v -> check(helper, resident(helper, v).broughtSavings, "no savings yet"));
                })
                .thenExecute(() -> {
                    data[0] = VillagesData.get(helper.getLevel());
                    here[0] = village(helper);
                    here[0].courtships.clear();
                    Household family = here[0].marry(resident(helper, homeless[0]), resident(helper, homeless[1]));
                    Game.stacks(family.carried).forEach(stack -> stack.setCount(0));
                    Goods.put(family.carried, new ItemStack(Items.EMERALD, 7));
                    Goods.put(family.carried, new ItemStack(Items.BREAD, 5));
                    homeless[0].getInventory().addItem(new ItemStack(Items.APPLE, 3));
                    names[0] = resident(helper, homeless[0]).name().full();
                    names[1] = resident(helper, homeless[1]).name().full();
                    householdOf(helper, homeless[0]).daysWithoutHouse = 10;
                    householdOf(helper, homeless[2]).daysWithoutHouse = 20;
                    // Far away, and not loaded.
                    elsewhere[0] = data[0].found(here[0].center.offset(1500, 0, 0), helper.getLevel().getGameTime(), helper.getLevel().getRandom());
                    elsewhere[0].addResident(UUID.randomUUID(), new Resident.Name("Far", "Away"), elsewhere[0].center);
                    House house = new House(elsewhere[0].newId(), List.of(elsewhere[0].center.north(9), elsewhere[0].center.north(12)), true);
                    elsewhere[0].houses.put(house.id, house);
                    here[0].isFull = true;
                    helper.setTime(DAY + 1000);
                })
                .thenWaitUntil(() -> check(helper, residentOf(here[0], homeless[0]).task() == Resident.Task.MOVING_AWAY, "not leaving: " + residentOf(here[0], homeless[0]).task()))
                .thenExecute(() -> check(helper, here[0].household(residentOf(here[0], homeless[2]).household()).leavingFor == Resident.NONE, "the master has a trade and stays"))
                .thenWaitUntil(() -> check(helper, homeless[0].isRemoved() && homeless[1].isRemoved(), "still here at " + homeless[0].blockPosition()))
                .thenExecute(() -> {
                    check(helper, Math.sqrt(homeless[0].blockPosition().distSqr(here[0].center)) > 9, "vanished in the middle of the village");
                    check(helper, data[0].journeys.size() == 1, "not on the way");
                    Journey journey = data[0].journeys.get(0);
                    check(helper, journey.to == elsewhere[0].id && journey.people().size() == 2, "wrong journey");
                    check(helper, journey.arrivesAt > helper.getLevel().getGameTime() + DAY, "too fast");
                    check(helper, total(journey.household.carried, Items.EMERALD) == 7 && total(journey.household.carried, Items.BREAD) == 5, "left their things");
                    check(helper, data[0].find(ids[0]) == null && here[0].living().size() == 2, "still counted");
                    check(helper, helper.getLevel().getEntities(EntityTypes.ITEM, i -> true).isEmpty(), "dropped something");
                    // The other village is gone by the time they get there, so this one takes them in. That also proves that everything was saved.
                    VillagesData copy = Game.orThrow(VillagesData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,
                            Game.orThrow(VillagesData.CODEC.encodeStart(helper.ops(net.minecraft.nbt.NbtOps.INSTANCE), data[0]))));
                    Journey saved = copy.journeys.get(0);
                    data[0].disband(elsewhere[0]);
                    data[0].journeys.clear();
                    data[0].journeys.add(new Journey(saved.from, saved.to, helper.getLevel().getGameTime(), saved.household, saved.people));
                    newBed[0] = house(helper, 28, 26, 2).get(0);
                    here[0].isFull = false;
                })
                .thenWaitUntil(() -> {
                    check(helper, data[0].journeys.isEmpty(), "not arrived");
                    check(helper, helper.getLevel().getEntity(ids[0]) instanceof Villager && helper.getLevel().getEntity(ids[1]) instanceof Villager, "not to be seen");
                })
                .thenWaitUntil(() -> {
                    Villager again = (Villager) helper.getLevel().getEntity(ids[0]);
                    check(helper, resident(helper, again).bed() != null && !resident(helper, again).isMovingIn(), "not at home yet");
                })
                .thenExecute(() -> {
                    Villager again = (Villager) helper.getLevel().getEntity(ids[0]);
                    Resident resident = resident(helper, again);
                    check(helper, resident.name().full().equals(names[0]), "forgot their name");
                    check(helper, village(helper).houseWithBed(newBed[0]).beds().contains(resident.bed()), "other house" + VillageScenes.whoLivesWhere(helper));
                    check(helper, resident.partner() == resident(helper, (Villager) helper.getLevel().getEntity(ids[1])).id, "lost their partner");
                    check(helper, total(again.getInventory(), Items.APPLE) == 3, "lost what they had on them");
                    check(helper, MarketScenes.owned(helper, again, Items.EMERALD) == 7, "money: " + MarketScenes.owned(helper, again, Items.EMERALD));
                })
                .thenSucceed();
    }

    /** Sweethearts who have been waiting for a house of their own for days marry without one, and look for it elsewhere. */
    static void waitingCouplesElope(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        // Long after the first couples formed.
        VillagesData data = VillagesData.getOrCreate(helper.getLevel());
        Village here = data.found(helper.absolutePos(new BlockPos(20, 1, 20)), helper.getLevel().getGameTime() - 100000, helper.getLevel().getRandom());
        helper.setBlock(20, 1, 20, Blocks.BELL);
        Village elsewhere = data.found(here.center.offset(800, 0, 0), helper.getLevel().getGameTime(), helper.getLevel().getRandom());
        elsewhere.addResident(UUID.randomUUID(), new Resident.Name("Far", "Away"), elsewhere.center);
        House house = new House(elsewhere.newId(), List.of(elsewhere.center.north(9), elsewhere.center.north(12)), true);
        elsewhere.houses.put(house.id, house);
        Villager a = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 24));
        Villager b = helper.spawn(EntityTypes.VILLAGER, new BlockPos(22, 1, 24));
        helper.startSequence()
                .thenWaitUntil(() -> List.of(a, b).forEach(v -> resident(helper, v)))
                .thenExecute(() -> {
                    here.courtships.clear();
                    Courtship courtship = new Courtship(resident(helper, a).id, resident(helper, b).id);
                    courtship.meetings = Courtship.MEETINGS_UNTIL_ENGAGED + 1;
                    here.courtships.add(courtship);
                    here.isFull = true;
                    helper.setTime(DAY + 600);
                })
                .thenExecuteAfter(100, () -> {
                    check(helper, resident(helper, a).partner() == Resident.NONE, "in a hurry");
                    here.courtships.get(0).meetings = Courtship.MEETINGS_UNTIL_ENGAGED + Migration.PATIENCE;
                    here.isFull = true;
                    helper.setTime(2 * DAY + 600);
                })
                .thenWaitUntil(() -> {
                    check(helper, residentOf(here, a).partner() == residentOf(here, b).id, "not married");
                    check(helper, here.household(residentOf(here, a).household()).leavingFor == elsewhere.id, "not leaving");
                })
                .thenWaitUntil(() -> check(helper, a.isRemoved() && b.isRemoved() && data.journeysTo(elsewhere).size() == 1, "still here"))
                .thenSucceed();
    }

    /** Somebody who cannot find a way into the village for a whole day gets there all the same. */
    static void travellersAlwaysArrive(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        VillageScenes.bed(helper, 19, 1, 18);
        for (int i = -4; i <= 4; i++) {
            for (int y = 1; y <= 3; y++) {
                for (BlockPos pos : List.of(new BlockPos(20 + i, y, 16), new BlockPos(20 + i, y, 24), new BlockPos(16, y, 20 + i), new BlockPos(24, y, 20 + i))) {
                    helper.setBlock(pos, Blocks.STONE_BRICKS);
                }
            }
        }
        Villager local = person(helper, 22, 21, Jobs.MASON);
        UUID[] id = new UUID[1];
        long[] since = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> resident(helper, local))
                .thenExecute(() -> {
                    Villager traveller = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 21));
                    id[0] = traveller.getUUID();
                })
                .thenWaitUntil(() -> resident(helper, (Villager) helper.getLevel().getEntity(id[0])))
                .thenExecute(() -> {
                    ServerLevel level = helper.getLevel();
                    Village here = village(helper);
                    Household family = householdOf(helper, (Villager) level.getEntity(id[0]));
                    Migration.depart(level, VillagesData.get(level), here, family, here, level.getGameTime());
                    Journey journey = VillagesData.get(level).journeys.remove(0);
                    since[0] = level.getGameTime() + 400;
                    VillagesData.get(level).journeys.add(new Journey(journey.from, journey.to, since[0] - 24000, journey.household, journey.people));
                    check(helper, level.getEntity(id[0]) == null, "did not leave");
                })
                .thenWaitUntil(() -> check(helper, helper.getLevel().getEntity(id[0]) != null, "not arrived"))
                .thenExecute(() -> {
                    check(helper, helper.getLevel().getGameTime() > since[0], "too early");
                    check(helper, villagerAt(helper, (Villager) helper.getLevel().getEntity(id[0]), village(helper).center, 5), "not inside");
                })
                .thenSucceed();
    }

    private static Resident residentOf(Village village, Villager villager) {
        return village.residents.values().stream().filter(r -> r.entityId.equals(villager.getUUID())).findFirst().orElseThrow();
    }

    private static Village smallTown(Stage helper, Villager[] people) {
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 2, 4, 3);
        house(helper, 28, 4, 3);
        for (int i = 0; i < 5; i++) {
            people[i] = person(helper, 14 + 2 * i, 14, Jobs.MASON);
        }
        people[5] = person(helper, 24, 14, Jobs.NITWIT);
        people[5].setVillagerXp(0);
        return null;
    }

    /** The nitwit becomes a guard, fights what comes near at night, sleeps in the morning, and gets up if there is trouble. */
    static void guardsKeepWatch(Stage helper) {
        prepare(helper);
        Config.set("maxGuards", 4);
        Villager[] people = new Villager[6];
        smallTown(helper, people);
        Villager guard = people[5];
        Zombie[] monster = new Zombie[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    List.of(people).forEach(v -> resident(helper, v));
                    check(helper, Jobs.isGuard(guard), "no guard");
                })
                .thenExecute(() -> {
                    check(helper, village(helper).guards.size() == 1, "too many guards");
                    check(helper, guard.getMaxHealth() == 30 && guard.getHealth() == 30, "health " + guard.getHealth());
                    check(helper, guard.getArmorValue() == 7, "armour " + guard.getArmorValue());
                    check(helper, guard.getMainHandItem().isEmpty(), "carries a sword in the morning");
                    helper.setTime(13500);
                })
                .thenWaitUntil(() -> check(helper, guard.getMainHandItem().is(Items.STONE_SWORD) && resident(helper, guard).task() == Resident.Task.ON_GUARD, "not on duty"))
                .thenExecuteAfter(400, () -> {
                    check(helper, resident(helper, guard).task() == Resident.Task.ON_GUARD && !guard.isSleeping(), "left their post");
                    monster[0] = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(20, 1, 34));
                    monster[0].setPersistenceRequired();
                })
                .thenWaitUntil(() -> check(helper, !monster[0].isAlive(), "zombie at " + monster[0].blockPosition() + " with " + monster[0].getHealth()
                        + ", guard " + resident(helper, guard).task() + " at " + guard.blockPosition()))
                .thenExecute(() -> {
                    check(helper, village(helper).guard(resident(helper, guard)).beaten() == 1, "does not count");
                    check(helper, guard.isAlive(), "lost");
                    village(helper).guard(resident(helper, guard)).beaten = 5;
                    village(helper).needsPlan = true;
                })
                .thenWaitUntil(() -> check(helper, Jobs.level(guard) == 3 && guard.getMaxHealth() == 34, "not promoted"))
                .thenWaitUntil(() -> check(helper, resident(helper, guard).task() == Resident.Task.ON_GUARD && !guard.isAggressive(), "still angry"))
                .thenExecute(() -> helper.setTime(DAY + 2500))
                .thenWaitUntil(() -> check(helper, guard.isSleeping() && guard.getMainHandItem().isEmpty(), "does not go to bed: " + resident(helper, guard).task()))
                .thenExecute(() -> {
                    monster[0] = helper.spawn(EntityTypes.HUSK, new BlockPos(20, 1, 30));
                    monster[0].setPersistenceRequired();
                    // Someone rings the bell.
                    guard.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, helper.getLevel().getGameTime());
                })
                .thenWaitUntil(() -> check(helper, !monster[0].isAlive(), "husk at " + monster[0].blockPosition() + ", guard " + resident(helper, guard).task()))
                .thenExecute(() -> {
                    helper.setTime(DAY + 9500);
                    resident(helper, guard).age = 70;
                    village(helper).needsPlan = true;
                })
                .thenWaitUntil(() -> {
                    check(helper, Jobs.is(guard, Jobs.NITWIT), "too old to be a guard");
                    check(helper, guard.getMaxHealth() == 20 && guard.getArmorValue() == 0, "kept the armour");
                    check(helper, village(helper).guards.isEmpty(), "still on the list");
                })
                .thenSucceed();
    }

    /** Creepers, and monsters that a player has tied up or locked in a boat, are left alone. */
    static void guardsKnowWhatToLeaveAlone(Stage helper) {
        prepare(helper);
        Config.set("maxGuards", 4);
        Villager[] people = new Villager[6];
        smallTown(helper, people);
        Villager guard = people[5];
        List<LivingEntity> others = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Jobs.isGuard(guard), "no guard"))
                .thenExecute(() -> helper.setTime(13500))
                .thenWaitUntil(() -> check(helper, resident(helper, guard).task() == Resident.Task.ON_GUARD, "not on duty"))
                .thenExecute(() -> {
                    var creeper = helper.spawnWithNoFreeWill(EntityTypes.CREEPER, new BlockPos(20, 1, 28));
                    var still = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(24, 1, 28));
                    still.setNoAi(true);
                    var enderman = helper.spawn(EntityTypes.ENDERMAN, new BlockPos(16, 1, 30));
                    Zombie passenger = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(26, 1, 28));
                    //? if >=1.21.3 {
                    var boat = helper.spawn(EntityTypes.OAK_BOAT, new BlockPos(26, 1, 28));
                    //?} else {
                    /*var boat = helper.spawn(EntityType.BOAT, new BlockPos(26, 1, 28));
                    *///?}
                    check(helper, Stage.sit(passenger, boat), "not in the boat");
                    others.addAll(List.of(creeper, still, enderman, passenger));
                })
                .thenExecuteAfter(600, () -> others.forEach(o -> {
                    check(helper, o.isAlive() && o.getHealth() == o.getMaxHealth(), o + " was attacked");
                    o.discard();
                }))
                .thenSucceed();
    }

    /** Good and bad deeds of a player, one after the other. */
    static void villagesRememberPlayers(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 16, 4, 1);
        Villager mason = person(helper, 20, 14, Jobs.MASON);
        ServerPlayer player = player(helper, 20, 8);
        MerchantOffer offer = Stage.offer(Items.EMERALD, 20, new ItemStack(Items.BRICK, 4), 16, 2);
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, mason))
                .thenExecute(() -> {
                    ServerLevel level = helper.getLevel();
                    own(helper, mason, new ItemStack(Items.BREAD, 20), new ItemStack(Items.EMERALD, 40), new ItemStack(Items.BRICK, 64));
                    check(helper, points(helper, player) == 0, "known already");
                    // A gift.
                    Container chest = chestOf(helper, mason);
                    BlockPos chestPos = village(helper).house(householdOf(helper, mason).house()).chest;
                    player.getInventory().add(new ItemStack(Items.EMERALD, 30));
                    player.openMenu((net.minecraft.world.level.block.entity.ChestBlockEntity) chest);
                    move(chest, player, Items.EMERALD, -3);
                    player.closeContainer();
                    check(helper, points(helper, player) == 3, "gift: " + points(helper, player));
                    // Looking is free, and so is what the family does in the meantime.
                    player.openMenu((net.minecraft.world.level.block.entity.ChestBlockEntity) chest);
                    Goods.take(chest, stack -> stack.is(Items.BREAD), 10);
                    player.closeContainer();
                    check(helper, points(helper, player) == 3, "looking: " + points(helper, player));
                    // A trade.
                    mason.getOffers().clear();
                    mason.getOffers().add(offer);
                    Deeds.onTrade(level, mason, player);
                    check(helper, points(helper, player) == 4, "trade: " + points(helper, player));
                    // A theft that nobody sees.
                    mason.teleportTo(mason.getX(), mason.getY(), mason.getZ() + 14);
                    player.openMenu((net.minecraft.world.level.block.entity.ChestBlockEntity) chest);
                    move(chest, player, Items.EMERALD, 10);
                    player.closeContainer();
                    check(helper, points(helper, player) == 4, "unseen: " + points(helper, player));
                    // And one that somebody sees.
                    mason.teleportTo(player.getX() + 1, player.getY(), player.getZ());
                    player.openMenu((net.minecraft.world.level.block.entity.ChestBlockEntity) chest);
                    move(chest, player, Items.EMERALD, 5);
                    player.closeContainer();
                    check(helper, points(helper, player) == 4 - 8, "seen: " + points(helper, player));
                    // Smashing the chest is no way around that.
                    player.gameMode.destroyBlock(chestPos);
                    check(helper, level.getBlockState(chestPos).isAir() && points(helper, player) == -4 - 25, "chest: " + points(helper, player));
                    check(helper, village(helper).reputation.level(player.getUUID()) == Reputation.Level.DISLIKED, "forgiven too easily");
                })
                .thenExecuteAfter(5, () -> {
                    // Prices depend on it. Hands off the vanilla reputation, which the theft does not change.
                    check(helper, priceFor(helper, mason, player) == 25, "price for a thief: " + priceFor(helper, mason, player));
                    village(helper).reputation.change(player.getUUID(), 30 + 30);
                    check(helper, priceFor(helper, mason, player) == 18, "price for a friend: " + priceFor(helper, mason, player));
                    village(helper).reputation.change(player.getUUID(), 40);
                    check(helper, priceFor(helper, mason, player) == 16, "price for a hero: " + priceFor(helper, mason, player));
                })
                .thenWaitUntil(() -> check(helper, chestOf(helper, mason) != null, "no new chest"))
                .thenExecute(() -> {
                    own(helper, mason, new ItemStack(Items.EMERALD, 40));
                })
                .thenWaitUntil(() -> {
                    // They may have wandered off in the meantime.
                    if (mason.distanceTo(player) > 4) {
                        mason.teleportTo(player.getX() + 1, player.getY(), player.getZ());
                    }
                    check(helper, village(helper).reputation.hasHadPresent(player.getUUID(), Market.day(helper.getLevel())), "no present");
                })
                .thenExecute(() -> {
                    check(helper, MarketScenes.owned(helper, mason, Items.EMERALD) == 39, "a present out of thin air");
                    // Now for the worst.
                    int before = points(helper, player);
                    helper.hurt(mason, helper.getLevel().damageSources().playerAttack(player), 1);
                    check(helper, points(helper, player) == before - 5, "hit: " + points(helper, player));
                    village(helper).reputation.change(player.getUUID(), -500);
                    helper.talk(player, mason);
                    check(helper, !mason.isTrading(), "trades with an enemy");
                    village(helper).reputation.change(player.getUUID(), 100);
                    Deeds.onCured(helper.getLevel(), mason, player);
                    check(helper, points(helper, player) == 20, "cure: " + points(helper, player));
                    Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(24, 1, 16));
                    helper.hurt(zombie, helper.getLevel().damageSources().playerAttack(player), 100);
                    check(helper, points(helper, player) == 21, "monster: " + points(helper, player));
                    helper.hurt(mason, helper.getLevel().damageSources().playerAttack(player), 100);
                    check(helper, points(helper, player) <= 21 - 35, "murder: " + points(helper, player));
                    leave(player);
                })
                .thenSucceed();
    }

    private static int priceFor(Stage helper, Villager villager, ServerPlayer player) {
        villager.setTradingPlayer(null);
        helper.talk(player, villager);
        int price = villager.getOffers().get(0).getCostA().getCount();
        player.closeContainer();
        return price;
    }

    /** A positive amount goes from the chest to the player. */
    private static void move(Container chest, ServerPlayer player, net.minecraft.world.item.Item item, int amount) {
        if (amount > 0) {
            Goods.take(chest, stack -> stack.is(item), amount);
            player.getInventory().add(new ItemStack(item, amount));
        } else {
            Goods.take(player.getInventory(), stack -> stack.is(item), -amount);
            Goods.put(chest, new ItemStack(item, -amount));
        }
    }

    /** Guards go after a player whom the village hates, until they consider it settled. */
    static void guardsAttackEnemies(Stage helper) {
        prepare(helper);
        Config.set("maxGuards", 4);
        Villager[] people = new Villager[6];
        smallTown(helper, people);
        Villager guard = people[5];
        ServerPlayer player = player(helper, 20, 24);
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Jobs.isGuard(guard), "no guard"))
                .thenExecuteAfter(100, () -> {
                    check(helper, player.getHealth() == player.getMaxHealth() && resident(helper, guard).task() != Resident.Task.FIGHTING, "attacked for no reason");
                    village(helper).reputation.change(player.getUUID(), -100);
                })
                .thenWaitUntil(() -> check(helper, resident(helper, guard).task() == Resident.Task.FIGHTING, "does not mind"))
                .thenWaitUntil(() -> {
                    player.doTick();
                    check(helper, player.getHealth() < player.getMaxHealth() || !player.isAlive(), "not hit");
                })
                .thenExecute(() -> helper.hurt(player, helper.getLevel().damageSources().mobAttack(guard), 1000))
                .thenWaitUntil(() -> check(helper, village(helper).reputation.level(player.getUUID()) == Reputation.Level.DISLIKED, "still an enemy"))
                .thenWaitUntil(() -> check(helper, resident(helper, guard).task() != Resident.Task.FIGHTING, "still fighting"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }
}
