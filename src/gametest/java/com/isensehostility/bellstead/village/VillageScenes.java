package com.isensehostility.bellstead.village;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.scene.Scene;
import com.isensehostility.bellstead.scene.Stage;
import com.isensehostility.bellstead.scene.mixin.ZombieVillagerAccessor;
import com.isensehostility.bellstead.work.ForSaleScenes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Small built scenes with real villagers, see {@link com.isensehostility.bellstead.scene}. */
public final class VillageScenes {
    public static final List<Scene> SCENES = List.of(
            new Scene("finds_houses", 40, VillageScenes::findsHouses),
            new Scene("ignores_beds_deep_underground", 40, VillageScenes::ignoresBedsDeepUnderground),
            new Scene("beds_are_added_sensibly", 100, VillageScenes::bedsAreAddedSensibly),
            new Scene("goods_are_only_ever_moved", 20, StorageScenes::goodsAreOnlyEverMoved),
            new Scene("fish_counts_as_food", 20, StorageScenes::fishCountsAsFood),
            new Scene("belongings_are_inherited", 20, StorageScenes::belongingsAreInherited),
            new Scene("unknown_things_are_left_out", 20, StorageScenes::unknownThingsAreLeftOut),
            new Scene("chests_are_placed_sensibly", 100, StorageScenes::chestsArePlacedSensibly),
            new Scene("belongings_move_house_with_the_family", 2000, StorageScenes::belongingsMoveHouse),
            new Scene("couples_eat_from_their_store", 6000, StorageScenes::couplesEatFromTheirStore),
            new Scene("farmers_farm", 6000, WorkScenes::farmersFarm),
            new Scene("farmers_reach_distant_village_fields", 4000, WorkScenes::farmersReachDistantFields),
            new Scene("jobless_people_help_on_the_fields", 5000, WorkScenes::joblessPeopleHelpOnTheFields),
            new Scene("farmers_still_restock", 7000, WorkScenes::farmersStillRestock),
            new Scene("fishermen_fish", 7000, WorkScenes::fishermenFish),
            new Scene("walkers_know_the_way", 1200, WorkScenes::walkersKnowTheWay),
            new Scene("swimmers_get_out", 1200, WorkScenes::swimmersGetOut),
            new Scene("fishermen_look_again", 3000, WorkScenes::fishermenLookAgain),
            new Scene("fishermen_still_restock", 7000, WorkScenes::fishermenStillRestock),
            new Scene("fishermen_need_water", 1500, WorkScenes::fishermenNeedWater),
            new Scene("penned_farmers_keep_farming", 12000, WorkScenes::pennedFarmersKeepFarming),
            new Scene("sales_are_fair", 20, ForSaleScenes::salesAreFair),
            new Scene("savings_are_brought_once", 1000, MarketScenes::savingsAreBroughtOnce),
            new Scene("player_trades_use_real_stock", 1000, MarketScenes::playerTradesUseRealStock),
            new Scene("materials_are_used_up", 1000, MarketScenes::materialsAreUsedUp),
            new Scene("families_eat_every_day", 1500, MarketScenes::familiesEatEveryDay),
            new Scene("people_trade_at_the_market", 6000, MarketScenes::peopleTradeAtTheMarket),
            new Scene("no_stalls_without_room", 6000, MarketScenes::noStallsWithoutRoom),
            new Scene("stalls_go_with_their_seller", 5000, MarketScenes::stallsGoWithTheirSeller),
            new Scene("sweethearts_meet_and_marry", 6000, FamilyScenes::sweetheartsMeetAndMarry),
            new Scene("grown_children_move_out", 2000, FamilyScenes::grownChildrenMoveOut),
            new Scene("couples_save_up_for_a_child", 8000, FamilyScenes::couplesSaveUpForAChild),
            new Scene("couples_add_a_bed_for_a_child", 5000, FamilyScenes::couplesAddABedForAChild),
            new Scene("couples_gather_food", 6000, FamilyScenes::couplesGatherFood),
            new Scene("taller_designs_north", 400, helper -> BuildingScenes.tallerDesignsAreLivable(helper, Rotation.NONE)),
            new Scene("nobody_gets_up_behind_a_wall", 400, BuildingScenes::nobodyGetsUpBehindAWall),
            new Scene("taller_designs_east", 400, helper -> BuildingScenes.tallerDesignsAreLivable(helper, Rotation.CLOCKWISE_90)),
            new Scene("taller_designs_south", 400, helper -> BuildingScenes.tallerDesignsAreLivable(helper, Rotation.CLOCKWISE_180)),
            new Scene("taller_designs_west", 400, helper -> BuildingScenes.tallerDesignsAreLivable(helper, Rotation.COUNTERCLOCKWISE_90)),
            new Scene("designs_are_all_livable", 200, BuildingScenes::allDesignsAreLivable),
            new Scene("homeless_people_build_a_house", 16000, BuildingScenes::homelessBuildAHouse),
            new Scene("full_villages_build_upwards", 60000, BuildingScenes::fullVillagesBuildUpwards),
            new Scene("changed_houses_stay_as_they_are", 12000, BuildingScenes::changedHousesStayAsTheyAre),
            new Scene("new_homes_are_kept_for_their_builders", 3000, BuildingScenes::newHomesAreKeptForTheirBuilders),
            new Scene("protected_houses_stay_as_they_are", 8000, BuildingScenes::protectedHousesStayAsTheyAre),
            new Scene("nothing_is_built_on_player_land", 3000, BuildingScenes::nothingIsBuiltOnPlayerLand),
            new Scene("unreachable_sites_are_given_up", 48000, BuildingScenes::unreachableSitesAreGivenUp),
            new Scene("fenced_land_is_left_alone", 3000, BuildingScenes::fencedLandIsLeftAlone),
            new Scene("protected_land_is_respected", 6000, BuildingScenes::protectedLandIsRespected),
            new Scene("old_people_pass_on_their_trade", 3000, ChangeScenes::oldPeoplePassOnTheirTrade),
            new Scene("newcomers_move_in", 6000, ChangeScenes::newcomersMoveIn),
            new Scene("homeless_families_move_away", 9000, ChangeScenes::homelessFamiliesMoveAway),
            new Scene("waiting_couples_elope", 5000, ChangeScenes::waitingCouplesElope),
            new Scene("travellers_always_arrive", 2500, ChangeScenes::travellersAlwaysArrive),
            new Scene("guards_keep_watch", 9000, ChangeScenes::guardsKeepWatch),
            new Scene("guards_know_what_to_leave_alone", 3000, ChangeScenes::guardsKnowWhatToLeaveAlone),
            new Scene("guards_attack_enemies", 3000, ChangeScenes::guardsAttackEnemies),
            new Scene("villages_remember_players", 2000, ChangeScenes::villagesRememberPlayers),
            new Scene("families_sleep_at_home", 6000, VillageScenes::familiesSleepAtHome),
            new Scene("children_are_born_into_their_family", 6000, VillageScenes::childrenAreBornIntoTheirFamily),
            new Scene("no_children_without_a_free_bed", 2500, VillageScenes::noChildrenWithoutAFreeBed),
            new Scene("cured_villagers_come_home", 2000, VillageScenes::curedVillagersComeHome),
            new Scene("death_is_recorded", 1000, VillageScenes::deathIsRecorded),
            new Scene("player_names_are_kept", 1000, VillageScenes::playerNamesAreKept),
            new Scene("vanilla_without_a_bell", 1200, VillageScenes::vanillaWithoutABell),
            new Scene("penned_villagers_are_left_alone", 12000, VillageScenes::pennedVillagersAreLeftAlone));

    // Building blocks for scenes

    static void prepare(Stage helper) {
        // Scenes count people, so nobody should turn up unasked.
        Config.set("daysBetweenNewcomers", 0);
        // They also count who is asleep at night and who works, so only scenes about guards have any.
        Config.set("maxGuards", 0);
        VillagesData data = VillagesData.get(helper.getLevel());
        if (data != null) {
            List.copyOf(data.villages()).forEach(data::disband);
            data.journeys.clear();
        }
        helper.getLevel().getEntities(EntityTypes.VILLAGER, v -> true).forEach(v -> v.discard());
        helper.getLevel().getEntities(EntityTypes.ITEM, i -> true).forEach(i -> i.discard());
        helper.getLevel().getEntities(ModEntities.STALL, s -> true).forEach(s -> s.discard());
        // Scenes are built close enough together to fall inside each other's village, so clear out the previous ones.
        helper.getLevel().getPoiManager()
                .findAll(type -> type.is(PoiTypes.HOME) || type.is(PoiTypes.MEETING), pos -> true, helper.absolutePos(BlockPos.ZERO), 250, PoiManager.Occupancy.ANY)
                .toList().forEach(pos -> helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        helper.setTime(1000);
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                helper.setBlock(x, 0, z, Blocks.GRASS_BLOCK);
            }
        }
    }

    /** Four walls and a roof. {@code x} and {@code z} are the northwest corner; the door is in the south wall. */
    static void building(Stage helper, int x, int z, int width, int depth, int height, boolean door) {
        for (int dx = 0; dx < width; dx++) {
            for (int dz = 0; dz < depth; dz++) {
                for (int y = 1; y <= height; y++) {
                    boolean wall = dx == 0 || dz == 0 || dx == width - 1 || dz == depth - 1;
                    helper.setBlock(x + dx, y, z + dz, wall ? Blocks.OAK_PLANKS : Blocks.AIR);
                }
            }
        }
        // The roof hangs over by one block all round, like most village houses.
        for (int dx = -1; dx <= width; dx++) {
            for (int dz = -1; dz <= depth; dz++) {
                helper.setBlock(x + dx, height + 1, z + dz, Blocks.OAK_SLAB);
            }
        }
        int doorX = x + width / 2;
        if (door) {
            door(helper, doorX, z + depth - 1);
        } else {
            helper.setBlock(doorX, 1, z + depth - 1, Blocks.AIR);
            helper.setBlock(doorX, 2, z + depth - 1, Blocks.AIR);
        }
    }

    static void door(Stage helper, int x, int z) {
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        helper.setBlock(x, 1, z, door);
        helper.setBlock(x, 2, z, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** A bed with its head to the north. */
    static BlockPos bed(Stage helper, int x, int y, int z) {
        Block bed = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(Game.vanilla("red_bed")).orElseThrow();
        var foot = bed.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        helper.setBlock(x, y, z + 1, foot);
        helper.setBlock(x, y, z, foot.setValue(BedBlock.PART, BedPart.HEAD));
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    /** A 7x6 house with up to three beds along the north wall. */
    static List<BlockPos> house(Stage helper, int x, int z, int beds) {
        building(helper, x, z, 7, 6, 3, true);
        return java.util.stream.IntStream.range(0, beds).mapToObj(i -> bed(helper, x + 1 + i * 2, 1, z + 1)).toList();
    }

    static Village village(Stage helper) {
        VillagesData data = VillagesData.get(helper.getLevel());
        helper.assertTrue(data != null && data.villages().size() == 1, "no village yet");
        return data.villages().get(0);
    }

    static Resident resident(Stage helper, Villager villager) {
        VillagesData data = VillagesData.get(helper.getLevel());
        VillagesData.Entry entry = data == null ? null : data.find(villager.getUUID());
        helper.assertTrue(entry != null, "villager not enrolled");
        return entry.resident();
    }

    static void check(Stage helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    static BlockPos home(Villager villager) {
        return villager.getBrain().getMemory(MemoryModuleType.HOME).map(GlobalPos::pos).orElse(null);
    }

    // Tests

    private static void findsHouses(Stage helper) {
        prepare(helper);
        // A house with a bedroom behind an inner door.
        building(helper, 2, 2, 9, 8, 3, true);
        for (int x = 3; x < 10; x++) {
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(x, y, 6, Blocks.OAK_PLANKS);
            }
        }
        door(helper, 5, 6);
        Set<BlockPos> twoRooms = Set.of(bed(helper, 3, 1, 3), bed(helper, 8, 1, 3), bed(helper, 3, 1, 7));

        // Next to it, with only a gap between the roofs and an open doorway instead of a door.
        building(helper, 14, 2, 7, 6, 3, false);
        Set<BlockPos> openDoorway = Set.of(bed(helper, 15, 1, 3));

        // Two floors joined by a ladder through a trapdoor.
        building(helper, 24, 2, 7, 6, 7, true);
        for (int x = 25; x < 30; x++) {
            for (int z = 3; z < 7; z++) {
                helper.setBlock(x, 4, z, Blocks.OAK_PLANKS);
            }
        }
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(25, y, 6, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        }
        helper.setBlock(25, 4, 6, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, Direction.EAST));
        Set<BlockPos> twoFloors = Set.of(bed(helper, 27, 1, 3), bed(helper, 27, 5, 3));

        // Beds in the open, one of them under a tree that also touches the first house.
        Set<BlockPos> camp = Set.of(bed(helper, 10, 1, 20), bed(helper, 12, 1, 20));
        Set<BlockPos> underTree = Set.of(bed(helper, 4, 1, 14));
        for (int x = 1; x < 9; x++) {
            for (int z = 9; z < 18; z++) {
                helper.setBlock(x, 5, z, Blocks.OAK_LEAVES);
            }
        }

        // An open-sided hall far too large to be a house, with two beds at opposite ends.
        for (int x = 14; x < 40; x++) {
            for (int z = 14; z < 40; z++) {
                helper.setBlock(x, 7, z, Blocks.STONE);
            }
        }
        Set<BlockPos> hallA = Set.of(bed(helper, 16, 1, 16));
        Set<BlockPos> hallB = Set.of(bed(helper, 37, 1, 36));

        Village village = new Village(0, "Scan", helper.absolutePos(new BlockPos(20, 1, 20)), 0);
        VillagesData data = VillagesData.getOrCreate(helper.getLevel());
        helper.runAfterDelay(5, () -> {
            Set<BlockPos> beds = helper.getLevel().getPoiManager()
                    .findAll(type -> type.is(PoiTypes.HOME), pos -> true, village.center(), 40, PoiManager.Occupancy.ANY).collect(Collectors.toSet());
            HouseScanner.update(helper.getLevel(), village, beds);
            Set<Set<BlockPos>> found = village.houses().stream().map(h -> Set.copyOf(h.beds())).collect(Collectors.toSet());
            check(helper, found.equals(Set.of(twoRooms, openDoorway, twoFloors, camp, underTree, hallA, hallB)), "wrong houses: " + found);
            for (House house : village.houses()) {
                boolean outside = house.beds().equals(List.copyOf(camp)) || camp.containsAll(house.beds()) || underTree.containsAll(house.beds());
                check(helper, house.sheltered() != outside, "wrong shelter for " + house.beds());
            }

            // Houses keep their identity when a bed is added or removed.
            House before = village.houseWithBed(openDoorway.iterator().next());
            helper.destroyBlock(new BlockPos(3, 1, 7));
            BlockPos extra = bed(helper, 17, 1, 3);
            int twoRoomsId = village.houseWithBed(twoRooms.iterator().next()).id;
            Set<BlockPos> bedsNow = helper.getLevel().getPoiManager()
                    .findAll(type -> type.is(PoiTypes.HOME), pos -> true, village.center(), 40, PoiManager.Occupancy.ANY).collect(Collectors.toSet());
            HouseScanner.update(helper.getLevel(), village, bedsNow);
            check(helper, village.houseWithBed(extra).id == before.id, "house changed identity when a bed was added");
            check(helper, village.house(twoRoomsId).beds().size() == 2, "house changed identity when a bed was removed");
            check(helper, data != null, "no data");
            helper.succeed();
        });
    }

    private static void ignoresBedsDeepUnderground(Stage helper) {
        prepare(helper);
        BlockPos basement = bed(helper, 10, 1, 10);
        BlockPos dungeon = bed(helper, 20, 1, 10);
        // Raise the surface above them instead of digging, since the test world is only a few blocks deep.
        helper.setBlock(10, 1 + 20, 10, Blocks.STONE);
        helper.setBlock(20, 1 + 45, 10, Blocks.STONE);
        // A village without a bell or any people does not last.
        helper.setBlock(15, 1, 15, Blocks.BELL);
        Village village = VillagesData.getOrCreate(helper.getLevel()).found(helper.absolutePos(new BlockPos(15, 1, 15)), 0, helper.getLevel().getRandom());
        helper.runAfterDelay(39, () -> {
            Set<BlockPos> beds = HouseScanner.loadedBeds(helper.getLevel(), VillagesData.get(helper.getLevel()), village, 96);
            helper.setBlock(10, 1 + 20, 10, Blocks.AIR);
            helper.setBlock(20, 1 + 45, 10, Blocks.AIR);
            check(helper, beds.contains(basement), "ignored a bed in a basement");
            check(helper, !beds.contains(dungeon), "counted a bed in a dungeon");
            helper.succeed();
        });
    }

    private static void bedsAreAddedSensibly(Stage helper) {
        prepare(helper);
        // Roomy, with a chest and a workstation that must stay reachable.
        building(helper, 4, 4, 7, 7, 3, true);
        BlockPos roomy = bed(helper, 5, 1, 5);
        helper.setBlock(9, 1, 5, Blocks.CHEST);
        helper.setBlock(9, 1, 9, Blocks.SMOKER);
        // A bed and just enough floor to get to it.
        building(helper, 20, 4, 4, 5, 3, true);
        BlockPos tiny = bed(helper, 21, 1, 5);
        Villager walker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(7, 1, 20));

        helper.runAfterDelay(20, () -> {
            var level = helper.getLevel();
            check(helper, Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), tiny), List.of(tiny)) == 0, "crammed a bed into a tiny house");
            int space = Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), roomy), List.of(roomy));
            check(helper, space >= 1, "no space found in a roomy house");
            List<BlockPos> beds = new java.util.ArrayList<>(List.of(roomy));
            for (int i = 0; i < space; i++) {
                check(helper, Furnisher.addBed(level, HouseScanner.room(Surroundings.of(level), roomy), beds), "could not add bed " + i + " of " + space);
                beds.clear();
                for (int x = 0; x < 40; x++) {
                    for (int y = 1; y < 6; y++) {
                        for (int z = 0; z < 12; z++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            var state = helper.getBlockState(pos);
                            if (x < 18 && state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD) {
                                check(helper, x > 4 && x < 10 && z > 4 && z < 10 && y == 1, "bed outside the house at " + pos);
                                beds.add(helper.absolutePos(pos));
                            }
                        }
                    }
                }
                check(helper, beds.size() == i + 2, "expected " + (i + 2) + " beds, found " + beds.size());
            }
            check(helper, Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), roomy), beds) == 0, "house is full but still has space");
            check(helper, helper.getBlockState(new BlockPos(7, 1, 9)).isAir(), "the way in is blocked");
            for (BlockPos bed : beds) {
                var path = walker.getNavigation().createPath(bed, 1);
                check(helper, path != null && path.canReach(), "cannot walk to the bed at " + helper.relativePos(bed));
            }
            helper.succeed();
        });
    }

    private static void familiesSleepAtHome(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        List<BlockPos> big = house(helper, 4, 4, 2);
        List<BlockPos> small = house(helper, 26, 4, 1);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(20, 1, 16), 3);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    Village village = village(helper);
                    check(helper, village.houses().size() == 2 && village.living().size() == 3, "not settled");
                    for (Villager villager : villagers) {
                        Resident resident = resident(helper, villager);
                        check(helper, resident.bed() != null && resident.bed().equals(home(villager)), "bed not handed over");
                        check(helper, villager.getCustomName() != null && villager.getCustomName().getString().equals(resident.name().full()), "no name");
                    }
                })
                .thenExecute(() -> {
                    List<Resident> couple = village(helper).living().stream().filter(r -> r.partner() != Resident.NONE).toList();
                    check(helper, couple.size() == 2, "expected one couple");
                    check(helper, couple.stream().allMatch(r -> big.contains(r.bed())), "couple not in the two-bed house");
                    check(helper, village(helper).living().stream().filter(r -> !couple.contains(r)).allMatch(r -> small.contains(r.bed())), "single not in the small house");
                    helper.setTime(13000);
                })
                .thenWaitUntil(() -> {
                    for (Villager villager : villagers) {
                        check(helper, villager.isSleeping() && villager.getSleepingPos().orElseThrow().equals(resident(helper, villager).bed()), "not asleep in own bed");
                    }
                })
                .thenSucceed();
    }

    private static void childrenAreBornIntoTheirFamily(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        List<BlockPos> home = house(helper, 4, 4, 3);
        house(helper, 26, 4, 1);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 3);
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().stream().filter(r -> r.partner() != Resident.NONE).count() == 2, "no couple yet"))
                // Everyone has plenty of food, including the single neighbour, who must not become a parent.
                .thenExecute(() -> villagers.forEach(v -> v.getInventory().addItem(new ItemStack(Items.BREAD, 32))))
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 200 == 0) {
                        helper.setTime(1000);
                        wakeUpTogether(helper);
                    }
                    check(helper, village(helper).living().size() == 4, "no child yet" + aboutCouple(helper));
                })
                .thenExecuteAfter(100, () -> {
                    Village village = village(helper);
                    Resident child = village.living().stream().filter(r -> !r.isAdult()).findFirst().orElseThrow();
                    Set<Integer> couple = village.living().stream().filter(r -> r.partner() != Resident.NONE).map(r -> r.id).collect(Collectors.toSet());
                    check(helper, Set.copyOf(child.parents()).equals(couple), "wrong parents");
                    check(helper, home.contains(child.bed()), "child's bed is not at home");
                    Villager baby = (Villager) helper.getLevel().getEntity(child.entityId());
                    check(helper, child.bed().equals(home(baby)), "child does not know its bed");
                    check(helper, village.household(child.household()).members().size() == 3, "child is not in the household");
                })
                .thenSucceed();
    }

    /** Scenes that wait for a child skip the nights, so this stands in for waking up in the same house. */
    static void wakeUpTogether(Stage helper) {
        for (Resident resident : village(helper).living()) {
            Resident partner = village(helper).residents.get(resident.partner());
            if (partner != null && helper.getLevel().getEntity(resident.entityId()) instanceof Villager villager
                    && helper.getLevel().getEntity(partner.entityId()) instanceof Villager spouse && !villager.closerThan(spouse, 8)) {
                villager.teleportTo(spouse.getX(), spouse.getY(), spouse.getZ());
            }
        }
    }

    static String whoLivesWhere(Stage helper) {
        Village village = village(helper);
        return village.houses().stream().map(h -> "; house " + h.id + " with beds " + h.beds().stream().map(b -> helper.relativePos(b).toShortString()).toList()).collect(Collectors.joining())
                + village.living().stream().map(r -> "; " + r.name().given() + " in house " + village.household(r.household()).house + " bed " + (r.bed() == null ? null : helper.relativePos(r.bed()).toShortString())
                + " stuck " + r.isStuck() + " partner " + r.partner()).collect(Collectors.joining());
    }

    static String whatKeeps(Stage helper, Villager villager) {
        var brain = villager.getBrain();
        Resident r = resident(helper, villager);
        return "; " + r.name().given() + " " + Jobs.name(villager).getString() + " age " + r.age() + " stuck " + r.isStuck() + " nights " + r.failedNights + " task " + r.task()
                + " doing " + brain.getActiveNonCoreActivity().orElse(null) + " home " + home(villager) + " bed " + r.bed() + " at " + villager.position()
                + " walking to " + brain.getMemory(MemoryModuleType.WALK_TARGET).map(t -> t.getTarget().currentBlockPosition().toShortString()).orElse(null)
                + " sleeping " + villager.isSleeping() + " time " + Market.timeOfDay(helper.getLevel())
                + " since " + brain.getMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE).orElse(null) + " now " + helper.getLevel().getGameTime() + " in " + helper.getLevel().getBlockState(villager.blockPosition())
                + " on " + helper.getLevel().getBlockState(villager.blockPosition().below());
    }

    /** What the couple is up to, for when nothing comes of it. */
    static String aboutCouple(Stage helper) {
        Village village = village(helper);
        return village.living().stream().map(r -> {
            Villager v = (Villager) helper.getLevel().getEntity(r.entityId());
            var brain = v.getBrain();
            return "; " + r.name().given() + " age " + r.age() + (r.partner() != Resident.NONE ? " couple" : " single") + " plan " + ChildPlan.of(helper.getLevel(), village, village.household(r.household()))
                    + " can breed " + v.canBreed() + " cooldown " + v.getAge() + " at " + helper.relativePos(v.blockPosition()).toShortString() + " bed " + (r.bed() == null ? null : helper.relativePos(r.bed()).toShortString()) + " stuck " + r.isStuck()
                    + " doing " + brain.getActiveNonCoreActivity().orElse(null) + " wants " + brain.getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.BREED_TARGET).map(e -> e.getName().getString()).orElse(null);
        }).collect(Collectors.joining());
    }

    private static void noChildrenWithoutAFreeBed(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        house(helper, 4, 4, 2);
        // A neighbour's spare bed, which vanilla would happily use, and nobody to fill it.
        house(helper, 26, 4, 1);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 2);
        villagers.forEach(v -> v.getInventory().addItem(new ItemStack(Items.BREAD, 32)));
        helper.runAfterDelay(2400, () -> {
            check(helper, village(helper).living().size() == 2, "a child was born without a bed at home");
            // They may have brought it home and eaten until they were full, which takes three loaves each.
            int left = villagers.stream().mapToInt(v -> v.getInventory().countItem(Items.BREAD)).sum()
                    + village(helper).households().stream().mapToInt(h -> h.carried.countItem(Items.BREAD)).sum();
            check(helper, left >= 58, "food was wasted, " + left + " of 64 loaves left");
            helper.succeed();
        });
    }

    private static void curedVillagersComeHome(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        List<BlockPos> home = house(helper, 4, 4, 2);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 2);
        int[] victimId = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().stream().filter(r -> r.bed() != null && r.partner() != Resident.NONE).count() == 2, "no couple yet"))
                .thenExecute(() -> {
                    victimId[0] = resident(helper, villagers.get(0)).id;
                    Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(30, 1, 30));
                    helper.infect(zombie, villagers.get(0));
                    zombie.discard();
                })
                .thenExecuteAfter(100, () -> {
                    Resident victim = village(helper).resident(victimId[0]);
                    check(helper, victim.status() == Resident.Status.INFECTED, "status is " + victim.status());
                    check(helper, victim.partner() != Resident.NONE, "partner forgot them");
                    ZombieVillager zombie = helper.findOneEntity(EntityTypes.ZOMBIE_VILLAGER);
                    check(helper, zombie.getUUID().equals(victim.entityId()), "lost track of the zombie villager");
                    cure(zombie);
                })
                .thenWaitUntil(() -> {
                    Resident victim = village(helper).resident(victimId[0]);
                    check(helper, victim.status() == Resident.Status.ALIVE && home.contains(victim.bed()), "not home yet");
                    Villager cured = (Villager) helper.getLevel().getEntity(victim.entityId());
                    check(helper, victim.bed().equals(home(cured)), "cured villager does not know its bed");
                    check(helper, village(helper).living().size() == 2, "someone was counted twice");
                })
                .thenSucceed();
    }

    /** Starts a cure that finishes on the next tick, without needing a player and a golden apple. */
    private static void cure(ZombieVillager zombie) {
        ((ZombieVillagerAccessor) zombie).bellstead$startConverting(null, 1);
    }

    private static void deathIsRecorded(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        house(helper, 4, 4, 2);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 2);
        int[] ids = new int[2];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().stream().filter(r -> r.partner() != Resident.NONE).count() == 2, "no couple yet"))
                .thenExecute(() -> {
                    ids[0] = resident(helper, villagers.get(0)).id;
                    ids[1] = resident(helper, villagers.get(1)).id;
                    helper.kill(villagers.get(0));
                })
                .thenWaitUntil(() -> {
                    Village village = village(helper);
                    check(helper, village.resident(ids[0]).status() == Resident.Status.DEAD, "not recorded as dead");
                    check(helper, village.resident(ids[1]).partner() == Resident.NONE, "still has a partner");
                    check(helper, village.household(village.resident(ids[1]).household()).members().equals(List.of(ids[1])), "household not updated");
                })
                .thenSucceed();
    }

    private static void playerNamesAreKept(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        house(helper, 4, 4, 2);
        List<Villager> villagers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 2);
        villagers.get(0).setCustomName(Component.literal("Steve"));
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().stream().filter(r -> r.partner() != Resident.NONE).count() == 2, "no couple yet"))
                .thenExecuteAfter(100, () -> {
                    check(helper, villagers.get(0).getCustomName().getString().equals("Steve"), "name tag was overwritten");
                    check(helper, resident(helper, villagers.get(0)).name().given().equals("Steve"), "name tag was not learned");
                    villagers.get(villagers.size() - 1).setCustomName(Component.literal("Alex"));
                })
                .thenExecuteAfter(100, () -> {
                    check(helper, villagers.get(villagers.size() - 1).getCustomName().getString().equals("Alex"), "later name tag was overwritten");
                    check(helper, resident(helper, villagers.get(villagers.size() - 1)).name().byPlayer(), "later name tag was not learned");
                })
                .thenSucceed();
    }

    private static void vanillaWithoutABell(Stage helper) {
        prepare(helper);
        house(helper, 4, 4, 1);
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(6, 1, 7));
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, home(villager) != null, "did not claim a bed"))
                .thenExecuteAfter(400, () -> {
                    VillagesData data = VillagesData.get(helper.getLevel());
                    check(helper, data == null || data.villages().isEmpty(), "a village appeared without a bell");
                    check(helper, villager.getCustomName() == null, "villager was named");
                    check(helper, home(villager) != null, "lost its bed");
                })
                .thenSucceed();
    }

    /** A villager walled in with their own bed, as in a player's trading hall or iron farm, next to an empty house. */
    private static void pennedVillagersAreLeftAlone(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 30, Blocks.BELL);
        house(helper, 26, 4, 1);
        building(helper, 4, 4, 4, 5, 2, true);
        helper.setBlock(6, 1, 8, Blocks.STONE);
        helper.setBlock(6, 2, 8, Blocks.STONE);
        BlockPos ownBed = bed(helper, 5, 1, 5);
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(6, 1, 6));
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().size() == 1 && village(helper).houses().size() == 2, "not settled"))
                // Send them to the house they cannot reach, as the planner might.
                .thenExecuteAfter(100, () -> {
                    House other = village(helper).houses().stream().filter(h -> !h.beds().contains(ownBed)).findFirst().orElseThrow();
                    Resident resident = resident(helper, villager);
                    village(helper).household(resident.household()).house = other.id;
                    village(helper).needsPlan = true;
                })
                .thenWaitUntil(() -> check(helper, home(villager) != null && !home(villager).equals(ownBed), "not sent to the other house"))
                .thenExecute(() -> helper.setTime(13000))
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 1000 == 0) {
                        helper.setTime(13000);
                    }
                    check(helper, villager.isSleeping() && villager.getSleepingPos().orElseThrow().equals(ownBed), "not asleep in own bed");
                    check(helper, resident(helper, villager).stuckAt != null, "not recognised as stuck");
                })
                .thenSucceed();
    }
}
