package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.StorageScenes.addChest;
import static com.isensehostility.bellstead.village.StorageScenes.total;
import static com.isensehostility.bellstead.village.VillageScenes.building;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.house;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.resident;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.scene.Stage;
import com.isensehostility.bellstead.work.Bobber;
import com.isensehostility.bellstead.work.PathChecks;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/** Villagers doing their jobs. */
final class WorkScenes {
    private static final int WORK_TIME = 2100;

    private WorkScenes() {
    }

    static void plant(Stage helper, int x, int z, Block crop) {
        helper.setBlock(x, 0, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7));
        helper.setBlock(x, 1, z, crop instanceof CropBlock c ? c.getStateForAge(c.getMaxAge()) : crop.defaultBlockState());
    }

    static boolean isRipe(Stage helper, int x, int z) {
        var state = helper.getBlockState(new BlockPos(x, 1, z));
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
    }

    /** Keeps it from getting late while something takes its time. */
    private static void stayAtWork(Stage helper) {
        if (helper.getTick() % 1000 == 0) {
            helper.setTime(WORK_TIME);
        }
    }

    private static void settledAs(Stage helper, Villager villager, ResourceKey<VillagerProfession> job) {
        check(helper, resident(helper, villager).bed() != null, "no home yet");
        check(helper, Jobs.is(villager, job), "no job yet");
    }

    /** Nobody can find their way while they are in the air, which says nothing about whether there is any water. */
    static void fishermenLookAgain(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        for (int x = 24; x < 32; x++) {
            for (int z = 6; z < 12; z++) {
                helper.setBlock(x, 0, z, Blocks.WATER);
            }
        }
        helper.setBlock(20, 1, 8, Blocks.BARREL);
        Villager fisherman = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 500 == 0) {
                        helper.setTime(1000);
                    }
                    settledAs(helper, fisherman, Jobs.FISHERMAN);
                })
                .thenExecute(() -> helper.setTime(WORK_TIME))
                .thenWaitUntil(() -> check(helper, resident(helper, fisherman).task() == Resident.Task.AT_THE_WORKSTATION
                        && helper.absolutePos(new BlockPos(20, 1, 8)).closerToCenterThan(fisherman.position(), 1.75), "not at the barrel"))
                // Fishing comes next. Often they are hopping onto the barrel just then.
                .thenExecute(() -> {
                    fisherman.setNoGravity(true);
                    fisherman.setPos(fisherman.position().add(0, 0.7, 0));
                    helper.setTime(WORK_TIME);
                })
                .thenWaitUntil(() -> check(helper, resident(helper, fisherman).task() != Resident.Task.AT_THE_WORKSTATION, "still at the barrel"))
                .thenExecuteAfter(100, () -> {
                    check(helper, !fisherman.onGround(), "came down");
                    fisherman.setNoGravity(false);
                    helper.setTime(WORK_TIME);
                })
                .thenExecuteAfter(1000, () -> check(helper, resident(helper, fisherman).task() == Resident.Task.FISHING, "not fishing"))
                .thenSucceed();
    }

    /** Whoever falls into a pond and has somewhere to go gets there. */
    static void swimmersGetOut(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        for (int x = 22; x < 34; x++) {
            for (int z = 4; z < 16; z++) {
                helper.setBlock(x, 0, z, Blocks.WATER);
            }
        }
        List<Villager> swimmers = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 5);
        Set<Villager> onLand = new HashSet<>();
        BlockPos shore = helper.absolutePos(new BlockPos(18, 1, 18));
        helper.startSequence()
                .thenWaitUntil(() -> swimmers.forEach(swimmer -> resident(helper, swimmer)))
                .thenExecuteAfter(200, () -> {
                    for (int i = 0; i < swimmers.size(); i++) {
                        Vec3 somewhere = helper.absoluteVec(new Vec3(26.5 + i, 0.5, 13.5 - 2 * i));
                        swimmers.get(i).teleportTo(somewhere.x, somewhere.y, somewhere.z);
                    }
                })
                .thenExecuteFor(400, () -> {
                    swimmers.stream().filter(swimmer -> !swimmer.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET))
                            .forEach(swimmer -> swimmer.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(shore, 0.5F, 1)));
                    // What they do afterwards is up to them.
                    swimmers.stream().filter(swimmer -> swimmer.onGround() && !swimmer.isInWater()).forEach(onLand::add);
                    if (onLand.size() == swimmers.size()) {
                        helper.succeed();
                    }
                })
                .thenExecute(() -> helper.fail("still in the water: " + swimmers.stream().filter(Villager::isInWater)
                        .map(swimmer -> helper.relativePos(swimmer.blockPosition()).toShortString()).toList()));
    }

    /** Villagers who are out for a walk still have to know whether they can get somewhere else, however often they ask. */
    static void walkersKnowTheWay(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager walker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        BlockPos open = helper.absolutePos(new BlockPos(18, 1, 34));
        BlockPos shut = helper.absolutePos(new BlockPos(30, 1, 14));
        BlockPos.betweenClosed(28, 1, 12, 32, 3, 16).forEach(pos -> {
            if (pos.getX() == 28 || pos.getX() == 32 || pos.getZ() == 12 || pos.getZ() == 16) {
                helper.setBlock(pos, Blocks.STONE);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, resident(helper, walker).bed() != null && walker.onGround(), "no home yet"))
                .thenExecute(() -> {
                    check(helper, walker.getNavigation().moveTo(open.getX() + 0.5, open.getY(), open.getZ() + 0.5, 0.5), "cannot walk");
                    for (int i = 0; i < 3; i++) {
                        check(helper, !PathChecks.canGetTo(helper.getLevel(), walker, shut), "walks through walls at attempt " + i);
                    }
                    for (int i = 0; i < 3; i++) {
                        check(helper, PathChecks.canGetTo(helper.getLevel(), walker, open), "lost the way at attempt " + i);
                    }
                    check(helper, open.equals(walker.getNavigation().getTargetPos()), "going to " + walker.getNavigation().getTargetPos());
                })
                .thenSucceed();
    }

    static void farmersFarm(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        helper.setBlock(20, 1, 8, Blocks.COMPOSTER);
        Set<BlockPos> bare = new HashSet<>();
        // Somebody else's field, out of the composter's reach and not part of the village.
        for (int x = 30; x < 35; x++) {
            plant(helper, x, 20, Blocks.WHEAT);
        }
        Villager farmer = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        Container[] chest = new Container[1];
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, farmer, Jobs.FARMER))
                .thenExecute(() -> {
                    chest[0] = addChest(helper, village(helper).houses().iterator().next());
                    // Left over from other days, too little each time to bake with.
                    chest[0].setItem(5, new ItemStack(Items.WHEAT, 2));
                    chest[0].setItem(6, new ItemStack(Items.WHEAT, 2));
                    // Around the composter: ripe wheat, ripe carrots, and three empty plots. Only now, because villagers who
                    // have not joined a village yet still trample fields like any other.
                    for (int x = 17; x <= 23; x++) {
                        for (int z = 5; z <= 11; z++) {
                            if (x == 20 && z == 8) {
                                continue;
                            }
                            boolean empty = z == 11 && x < 20;
                            plant(helper, x, z, empty ? Blocks.AIR : x < 20 ? Blocks.WHEAT : Blocks.CARROTS);
                            if (empty) {
                                bare.add(new BlockPos(x, 1, z));
                            }
                        }
                    }
                })
                .thenWaitUntil(() -> {
                    stayAtWork(helper);
                    for (int x = 17; x <= 23; x++) {
                        for (int z = 5; z <= 11; z++) {
                            BlockPos pos = new BlockPos(x, 1, z);
                            var state = helper.getBlockState(pos);
                            if (x == 20 && z == 8) {
                                continue;
                            }
                            check(helper, !isRipe(helper, x, z), "still ripe at " + pos);
                            check(helper, !state.isAir(), "not sown at " + pos);
                            if (!helper.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
                                helper.fail("the field was trampled at " + pos);
                            }
                            check(helper, bare.contains(pos) || state.is(x < 20 ? Blocks.WHEAT : Blocks.CARROTS), "wrong crop replanted at " + pos + ": " + state);
                        }
                    }
                    check(helper, total(chest[0], Items.BREAD) + farmer.getInventory().countItem(Items.BREAD) >= 5, "no bread yet");
                    check(helper, total(chest[0], Items.WHEAT) < 3, "wheat not baked: " + total(chest[0], Items.WHEAT));
                    check(helper, total(chest[0], Items.CARROT) >= 20, "carrots not brought home: " + total(chest[0], Items.CARROT));
                    check(helper, farmer.getMainHandItem().isEmpty(), "still holding the hoe");
                })
                .thenExecute(() -> {
                    for (int x = 30; x < 35; x++) {
                        check(helper, isRipe(helper, x, 20), "harvested someone else's field");
                    }
                    check(helper, total(chest[0], Items.WHEAT_SEEDS) == 0, "stored seeds at home");
                })
                .thenSucceed();
    }

    /** Fields that belong to the village are worked even when they are nowhere near the composter. */
    static void farmersReachDistantFields(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        helper.setBlock(8, 1, 14, Blocks.COMPOSTER);
        List<BlockPos> field = new ArrayList<>();
        for (int x = 30; x < 36; x++) {
            plant(helper, x, 34, Blocks.BEETROOTS);
            field.add(helper.absolutePos(new BlockPos(x, 0, 34)));
        }
        Villager farmer = helper.spawn(EntityTypes.VILLAGER, new BlockPos(9, 1, 15));
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, farmer, Jobs.FARMER))
                .thenWaitUntil(() -> {
                    stayAtWork(helper);
                    village(helper).fields = field;
                    for (int x = 30; x < 36; x++) {
                        check(helper, !isRipe(helper, x, 34) && helper.getBlockState(new BlockPos(x, 1, 34)).is(Blocks.BEETROOTS), "not harvested and replanted at " + x);
                    }
                })
                .thenSucceed();
    }

    /** People without a job have a living to earn too. A field on a rock nobody can climb must not keep them from the others. */
    static void joblessPeopleHelpOnTheFields(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        List<BlockPos> fields = new ArrayList<>();
        for (int x = 12; x < 18; x++) {
            for (int z = 14; z < 17; z++) {
                for (int y = 1; y < 4; y++) {
                    helper.setBlock(x, y, z, Blocks.STONE);
                }
                helper.setBlock(x, 4, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7));
                helper.setBlock(x, 5, z, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
                fields.add(helper.absolutePos(new BlockPos(x, 4, z)));
            }
        }
        for (int x = 28; x < 38; x++) {
            plant(helper, x, 34, Blocks.WHEAT);
            fields.add(helper.absolutePos(new BlockPos(x, 0, 34)));
        }
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(14, 1, 12));
        Container[] chest = new Container[1];
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, villager, Jobs.NONE))
                .thenExecute(() -> chest[0] = addChest(helper, village(helper).houses().iterator().next()))
                .thenWaitUntil(() -> {
                    stayAtWork(helper);
                    village(helper).fields = fields;
                    for (int x = 28; x < 38; x++) {
                        check(helper, !isRipe(helper, x, 34) && helper.getBlockState(new BlockPos(x, 1, 34)).is(Blocks.WHEAT), "not harvested and replanted at " + x);
                    }
                    check(helper, total(chest[0], Items.BREAD) >= 3, "no bread at home yet");
                })
                .thenExecute(() -> check(helper, Jobs.is(villager, Jobs.NONE), "found a job after all"))
                .thenSucceed();
    }

    /** The worst case: crops that never stop ripening. */
    static void farmersStillRestock(Stage helper) {
        restocksTwiceADay(helper, Blocks.COMPOSTER, Jobs.FARMER, () -> {
            for (int x = 17; x <= 23; x++) {
                for (int z = 5; z <= 11; z++) {
                    if (x != 20 || z != 8) {
                        plant(helper, x, z, Blocks.WHEAT);
                    }
                }
            }
        }, () -> helper.setBlock(17 + helper.getLevel().getRandom().nextInt(3), 1, 5 + helper.getLevel().getRandom().nextInt(7),
                ((CropBlock) Blocks.WHEAT).getStateForAge(7)));
    }

    static void fishermenStillRestock(Stage helper) {
        restocksTwiceADay(helper, Blocks.BARREL, Jobs.FISHERMAN, () -> {
            for (int x = 28; x < 36; x++) {
                for (int z = 6; z < 12; z++) {
                    helper.setBlock(x, 0, z, Blocks.WATER);
                }
            }
        }, () -> {
        });
    }

    /** Work must leave time for what villagers do at their workstation, or players could not trade with them any more. */
    private static void restocksTwiceADay(Stage helper, Block workstation, ResourceKey<VillagerProfession> job,
            Runnable setUpWork, Runnable eachTick) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        helper.setBlock(20, 1, 8, workstation);
        setUpWork.run();
        Villager worker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        int[] soldOut = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, worker, job))
                .thenWaitUntil(() -> {
                    eachTick.run();
                    worker.getInventory().removeItemType(Items.WHEAT, 64);
                    // Buy everything they have, as often as they restock. The game allows them to do that twice a day.
                    if (worker.getOffers().stream().noneMatch(offer -> offer.isOutOfStock())) {
                        worker.getOffers().forEach(offer -> offer.setToOutOfStock());
                        soldOut[0]++;
                    }
                    check(helper, soldOut[0] == 3, "restocked " + Math.max(0, soldOut[0] - 1) + " times");
                })
                .thenSucceed();
    }

    static void fishermenFish(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        for (int x = 24; x < 32; x++) {
            for (int z = 6; z < 12; z++) {
                helper.setBlock(x, 0, z, Blocks.WATER);
            }
        }
        helper.setBlock(20, 1, 8, Blocks.BARREL);
        Villager fisherman = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        Container[] chest = new Container[1];
        int[] cast = new int[1];
        Set<Integer> seen = new HashSet<>();
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, fisherman, Jobs.FISHERMAN))
                .thenExecute(() -> chest[0] = addChest(helper, village(helper).houses().iterator().next()))
                .thenWaitUntil(() -> {
                    stayAtWork(helper);
                    var bobbers = helper.getEntities(ModEntities.BOBBER);
                    check(helper, bobbers.size() <= 1, "more than one bobber");
                    for (Bobber bobber : bobbers) {
                        if (seen.add(bobber.getId())) {
                            cast[0]++;
                        }
                        check(helper, fisherman.getMainHandItem().is(Items.FISHING_ROD), "fishing without a rod");
                        if (bobber.isFloating()) {
                            BlockPos at = bobber.blockPosition();
                            check(helper, helper.getLevel().getFluidState(at).is(Fluids.WATER) || helper.getLevel().getFluidState(at.below()).is(Fluids.WATER),
                                    "bobber is not in the water");
                        }
                    }
                    check(helper, total(chest[0], Items.COD) + total(chest[0], Items.SALMON) >= 2, "no fish at home yet after casting " + cast[0] + " times");
                })
                .thenExecute(() -> {
                    int fish = Goods.count(chest[0], s -> !s.is(Items.EMERALD)) + Goods.count(fisherman.getInventory(), s -> !s.is(Items.EMERALD));
                    check(helper, fish <= cast[0], "caught " + fish + " fish by casting " + cast[0] + " times");
                    helper.setTime(13000);
                })
                .thenExecuteAfter(200, () -> {
                    check(helper, helper.getEntities(ModEntities.BOBBER).isEmpty(), "still fishing at night");
                    check(helper, !fisherman.getMainHandItem().is(Items.FISHING_ROD), "took the rod to bed");
                })
                .thenSucceed();
    }

    static void fishermenNeedWater(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 24, Blocks.BELL);
        house(helper, 4, 4, 1);
        // A single block of water, as next to a field, is no place to fish.
        helper.setBlock(22, 0, 8, Blocks.WATER);
        helper.setBlock(20, 1, 8, Blocks.BARREL);
        Villager fisherman = helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14));
        helper.startSequence()
                .thenWaitUntil(() -> settledAs(helper, fisherman, Jobs.FISHERMAN))
                .thenExecuteFor(600, () -> check(helper, helper.getEntities(ModEntities.BOBBER).isEmpty(), "fishing in a puddle"))
                .thenSucceed();
    }

    /** A farmer walled in with a field, as in a player's crop farm, goes on harvesting although they cannot get home. */
    static void pennedFarmersKeepFarming(Stage helper) {
        prepare(helper);
        helper.setTime(WORK_TIME);
        helper.setBlock(20, 1, 34, Blocks.BELL);
        house(helper, 30, 4, 1);
        building(helper, 4, 4, 9, 9, 3, false);
        helper.setBlock(8, 1, 12, Blocks.OAK_PLANKS);
        helper.setBlock(8, 2, 12, Blocks.OAK_PLANKS);
        helper.setBlock(8, 1, 8, Blocks.COMPOSTER);
        for (int x = 5; x <= 11; x++) {
            plant(helper, x, 6, Blocks.WHEAT);
            plant(helper, x, 10, Blocks.WHEAT);
        }
        Villager farmer = helper.spawn(EntityTypes.VILLAGER, new BlockPos(7, 1, 8));
        farmer.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 10));
        int[] harvested = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Jobs.is(farmer, Jobs.FARMER), "no job yet"))
                .thenWaitUntil(() -> {
                    stayAtWork(helper);
                    // Let everything ripen again a few times over.
                    boolean allDone = true;
                    for (int x = 5; x <= 11; x++) {
                        allDone &= !isRipe(helper, x, 6) && !isRipe(helper, x, 10);
                    }
                    if (allDone) {
                        harvested[0]++;
                        for (int x = 5; x <= 11; x++) {
                            plant(helper, x, 6, Blocks.WHEAT);
                            plant(helper, x, 10, Blocks.WHEAT);
                        }
                    }
                    check(helper, harvested[0] >= 3, "harvested " + harvested[0] + " times");
                })
                .thenSucceed();
    }
}
