package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.MarketScenes.chestOf;
import static com.isensehostility.bellstead.village.MarketScenes.householdOf;
import static com.isensehostility.bellstead.village.MarketScenes.own;
import static com.isensehostility.bellstead.village.MarketScenes.owned;
import static com.isensehostility.bellstead.village.MarketScenes.person;
import static com.isensehostility.bellstead.village.MarketScenes.settled;
import static com.isensehostility.bellstead.village.StorageScenes.total;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.house;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.resident;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.ArrayList;
import java.util.List;

import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.scene.Stage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Getting to know each other, moving out, and saving up for children. */
final class FamilyScenes {
    private static final int AFTER_MARKET = 11010;
    private static final int LONG_AGO = 100000;

    private FamilyScenes() {
    }

    /** A village where people have lived for a while, so that they no longer pair up right away. */
    private static void oldVillage(Stage helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        BlockPos bell = new BlockPos(x, 1, z);
        VillagesData.getOrCreate(level).found(helper.absolutePos(bell), level.getGameTime() - LONG_AGO, level.getRandom());
        helper.setBlock(bell, Blocks.BELL);
    }

    private static void evening(Stage helper, int day) {
        helper.setTime(day * 24000 + AFTER_MARKET);
    }

    private static long today(Stage helper) {
        return Market.day(helper.getLevel());
    }

    /** Two people who live alone see each other on three evenings, and then share a house. */
    static void sweetheartsMeetAndMarry(Stage helper) {
        prepare(helper);
        oldVillage(helper, 20, 20);
        house(helper, 4, 4, 1);
        house(helper, 26, 4, 1);
        Villager a = person(helper, 14, 14, Jobs.MASON);
        Villager b = person(helper, 26, 14, Jobs.MASON);
        BlockPos[] bigHouse = new BlockPos[1];
        boolean[] seen = new boolean[3];
        helper.onEachTick(() -> {
            seen[0] |= !a.getMainHandItem().isEmpty();
            seen[1] |= !b.getMainHandItem().isEmpty();
            seen[2] |= VillagesData.get(helper.getLevel()) != null && !village(helper).courtships.isEmpty()
                    && village(helper).courtships.get(0).meeting != null && village(helper).courtships.get(0).meeting.thereSince != 0;
        });
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> List.of(a, b).forEach(v -> check(helper, resident(helper, v).age >= Ages.GROWN_UP, "no age yet")))
                .thenExecute(() -> resident(helper, b).age = resident(helper, a).age + 5)
                .thenWaitUntil(() -> {
                    settled(helper, a, b);
                    check(helper, village(helper).courtshipOf(resident(helper, a)) != null, "not interested in each other");
                    check(helper, resident(helper, a).partner() == Resident.NONE, "married without getting to know each other");
                })
                .thenExecute(() -> {
                    // Left over from a date during which they were unloaded.
                    Courtship courtship = village(helper).courtshipOf(resident(helper, a));
                    courtship.meeting = new Courtship.Meeting(resident(helper, a), new ItemStack(Items.POPPY), helper.getLevel().getGameTime() - 5000);
                    courtship.meeting.accepted = true;
                });
        for (int date = 1; date <= Courtship.MEETINGS_UNTIL_ENGAGED; date++) {
            int day = date;
            sequence.thenExecute(() -> evening(helper, day))
                    .thenWaitUntil(() -> {
                        if (Market.timeOfDay(helper.getLevel()) > 12100) {
                            helper.fail("no date on day " + today(helper) + ": " + resident(helper, a).task() + " " + resident(helper, b).task());
                        }
                        check(helper, village(helper).courtshipOf(resident(helper, a)).meetings() == day, "date " + day + " is not over");
                        if (a.distanceTo(b) >= 6) {
                            helper.fail("not together: " + a.distanceTo(b));
                        }
                    })
                    .thenExecuteAfter(30, () -> {
                        check(helper, a.getMainHandItem().isEmpty() && b.getMainHandItem().isEmpty(), "still holding the flower");
                    });
        }
        sequence.thenExecuteAfter(100, () -> {
                    check(helper, seen[0] && seen[1], "nobody was given a flower");
                    check(helper, seen[2], "they never spent time together");
                    check(helper, village(helper).courtshipOf(resident(helper, a)).isEngaged(), "not engaged");
                    check(helper, resident(helper, a).partner() == Resident.NONE, "married without a house for two");
                    bigHouse[0] = house(helper, 15, 28, 2).get(0);
                })
                .thenWaitUntil(() -> {
                    check(helper, resident(helper, a).partner() == resident(helper, b).id, "not married");
                    check(helper, village(helper).houseWithBed(bigHouse[0]).id == householdOf(helper, a).house(), "not in the house for two");
                    check(helper, resident(helper, a).name().family().equals(resident(helper, b).name().family()), "no shared name");
                    check(helper, village(helper).courtships.isEmpty(), "still courting");
                })
                .thenSucceed();
    }

    /** Grown children of two families marry, move into an empty house, and take their share of the food and the money. */
    static void grownChildrenMoveOut(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        oldVillage(helper, 20, 20);
        house(helper, 2, 4, 3);
        house(helper, 12, 4, 3);
        List<Villager> all = List.of(person(helper, 5, 14, Jobs.MASON), person(helper, 6, 14, Jobs.MASON),
                person(helper, 7, 14, Jobs.MASON), person(helper, 14, 14, Jobs.MASON),
                person(helper, 15, 14, Jobs.MASON), person(helper, 16, 14, Jobs.MASON));
        Villager son = all.get(2);
        Villager daughter = all.get(5);
        Household[] families = new Household[2];
        BlockPos[] newHouse = new BlockPos[1];
        helper.startSequence()
                .thenWaitUntil(() -> all.forEach(v -> resident(helper, v)))
                .thenExecute(() -> {
                    Village village = village(helper);
                    for (int i = 0; i < 2; i++) {
                        Resident mother = resident(helper, all.get(3 * i));
                        Resident father = resident(helper, all.get(3 * i + 1));
                        Resident child = resident(helper, all.get(3 * i + 2));
                        village.courtships.clear();
                        families[i] = village.marry(mother, father);
                        child.parents.addAll(List.of(mother.id, father.id));
                        child.bornAt = 0;
                        village.join(child, families[i]);
                        child.name = child.name.withFamily(families[i].name());
                    }
                    village.departures.clear();
                })
                .thenWaitUntil(() -> {
                    settled(helper, all.toArray(Villager[]::new));
                    check(helper, households(helper, all) == 2, "not two families");
                })
                .thenExecute(() -> {
                    own(helper, son, new ItemStack(Items.EMERALD, 30), new ItemStack(Items.BREAD, 30), new ItemStack(Items.DIAMOND, 9));
                    own(helper, daughter, new ItemStack(Items.EMERALD, 7), new ItemStack(Items.WHEAT, 12));
                    Village village = village(helper);
                    village.courtships.clear();
                    Courtship courtship = new Courtship(resident(helper, son).id, resident(helper, daughter).id);
                    courtship.meetings = Courtship.MEETINGS_UNTIL_ENGAGED;
                    courtship.lastDay = today(helper);
                    village.courtships.add(courtship);
                })
                .thenExecuteAfter(200, () -> {
                    check(helper, resident(helper, son).partner() == Resident.NONE, "married without a house of their own");
                    newHouse[0] = house(helper, 24, 4, 2).get(0);
                })
                .thenWaitUntil(() -> {
                    Resident a = resident(helper, son);
                    Resident b = resident(helper, daughter);
                    check(helper, a.partner() == b.id && a.household() == b.household(), "not married");
                    check(helper, a.household() != families[0].id && b.household() != families[1].id, "still with their parents");
                    check(helper, village(helper).houseWithBed(newHouse[0]).id == householdOf(helper, son).house(), "not in the new house");
                    check(helper, families[0].members().size() == 2 && families[1].members().size() == 2, "parents did not stay behind");
                    check(helper, village(helper).houseWithBed(a.bed()).id == householdOf(helper, son).house(), "no bed at home");
                    // A third of 30 and of 7 emeralds, and of 30 loaves.
                    check(helper, owned(helper, son, Items.EMERALD) == 12, "emeralds taken along: " + owned(helper, son, Items.EMERALD));
                    check(helper, owned(helper, son, Items.BREAD) == 10, "bread taken along: " + owned(helper, son, Items.BREAD));
                    check(helper, owned(helper, son, Items.DIAMOND) == 0, "took more than food and money");
                    for (Item item : List.of(Items.EMERALD, Items.BREAD, Items.DIAMOND)) {
                        int left = owned(helper, all.get(0), item) + owned(helper, all.get(3), item) + owned(helper, son, item);
                        check(helper, left == (item == Items.EMERALD ? 37 : item == Items.BREAD ? 30 : 9), left + " of " + item + " left in the village");
                    }
                })
                .thenSucceed();
    }

    private static long households(Stage helper, List<Villager> villagers) {
        return villagers.stream().map(v -> resident(helper, v).household()).distinct().count();
    }

    /** A couple with too little food waits, sells none of it, and has a child once there is enough. */
    static void couplesSaveUpForAChild(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 3);
        Villager a = person(helper, 14, 14, Jobs.FARMER);
        Villager b = person(helper, 15, 14, Jobs.MASON);
        int[] before = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    settled(helper, a, b);
                    check(helper, resident(helper, a).partner() != Resident.NONE, "not a couple");
                    check(helper, village(helper).houses().size() == 1 && plan(helper, a).state() != ChildPlan.State.NO_ROOM, "no room for a child");
                })
                // Enough for the base game, but not to feed a family.
                .thenExecute(() -> {
                    own(helper, a, new ItemStack(Items.BREAD, 10));
                    before[0] = plan(helper, a).food();
                    check(helper, plan(helper, a).state() == ChildPlan.State.SAVING, "not saving: " + plan(helper, a));
                    helper.setTime(100);
                })
                .thenExecuteAfter(1500, () -> {
                    check(helper, village(helper).living().size() == 2, "a child was born into a family that cannot feed it");
                    check(helper, plan(helper, a).food() == before[0], "food went missing: " + plan(helper, a) + " of " + before[0]);
                    helper.setTime(7900);
                })
                .thenExecuteAfter(1300, () -> {
                    check(helper, Stores.everywhere(helper.getLevel(), village(helper), householdOf(helper, a)).stream().mapToInt(p -> total(p, Items.BREAD)).sum() * 4
                            + levels(a, b) == before[0], "food went missing at market time");
                    Container chest = chestOf(helper, a);
                    check(helper, total(a.getInventory(), Items.BREAD) + total(b.getInventory(), Items.BREAD) == 0 && total(chest, Items.BREAD) > 0,
                            "wants to sell what they are saving");
                    Goods.put(chest, new ItemStack(Items.BREAD, 20));
                    check(helper, plan(helper, a).state() == ChildPlan.State.READY, "not ready: " + plan(helper, a));
                    helper.setTime(24100);
                })
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 200 == 0) {
                        helper.setTime(24100);
                        VillageScenes.wakeUpTogether(helper);
                    }
                    check(helper, village(helper).living().size() == 3, "no child yet" + VillageScenes.aboutCouple(helper));
                })
                .thenExecuteAfter(50, () -> {
                    check(helper, plan(helper, a).state() == ChildPlan.State.RAISING, "not busy with their child: " + plan(helper, a));
                    check(helper, owned(helper, a, Items.BREAD) * 4 + levels(a, b) <= before[0] + 80 - 24, "a child took no food");
                })
                .thenSucceed();
    }

    private static int levels(Villager a, Villager b) {
        return ((com.isensehostility.bellstead.mixin.VillagerAccessor) a).bellstead$getFoodLevel()
                + ((com.isensehostility.bellstead.mixin.VillagerAccessor) b).bellstead$getFoodLevel();
    }

    private static ChildPlan plan(Stage helper, Villager villager) {
        return ChildPlan.of(helper.getLevel(), village(helper), householdOf(helper, villager));
    }

    /** In a house of the village's own, a couple with enough food adds the bed they need. */
    static void couplesAddABedForAChild(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 2);
        Villager a = person(helper, 14, 14, Jobs.CLERIC);
        Villager b = person(helper, 15, 14, Jobs.MASON);
        // Usually only houses that were generated with a village count.
        helper.onEachTick(() -> {
            if (VillagesData.get(helper.getLevel()) != null) {
                VillagesData.get(helper.getLevel()).villages().stream().flatMap(v -> v.houses().stream()).forEach(house -> {
                    house.ownedByVillage = true;
                    house.spareRoom = 3 - house.beds().size();
                });
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    settled(helper, a, b);
                    check(helper, resident(helper, a).partner() != Resident.NONE, "not a couple");
                })
                .thenExecute(() -> {
                    own(helper, a, new ItemStack(Items.BREAD, 5));
                    check(helper, plan(helper, a).state() == ChildPlan.State.SAVING, "not saving: " + plan(helper, a));
                })
                .thenExecuteAfter(300, () -> {
                    check(helper, village(helper).houses().iterator().next().beds().size() == 2, "added a bed too soon");
                    Goods.put(chestOf(helper, a), new ItemStack(Items.BREAD, 20));
                })
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 200 == 0) {
                        helper.setTime(100);
                        VillageScenes.wakeUpTogether(helper);
                    }
                    check(helper, village(helper).houses().iterator().next().beds().size() == 3, "no bed yet");
                    check(helper, village(helper).living().size() == 3, "no child yet" + VillageScenes.aboutCouple(helper));
                })
                .thenSucceed();
    }

    /** Neither of them is a farmer, but they work the village fields for as long as they are short of food, and no longer. */
    static void couplesGatherFood(Stage helper) {
        prepare(helper);
        helper.setTime(1000);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 3);
        List<BlockPos> field = new ArrayList<>();
        for (int x = 24; x < 33; x++) {
            for (int z = 4; z < 8; z++) {
                WorkScenes.plant(helper, x, z, Blocks.CARROTS);
                field.add(helper.absolutePos(new BlockPos(x, 0, z)));
            }
        }
        Villager a = person(helper, 14, 14, Jobs.CLERIC);
        Villager b = person(helper, 15, 14, Jobs.MASON);
        for (Villager villager : List.of(a, b)) {
            villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(14, 1, 14))));
        }
        int[] before = new int[1];
        // Usually only fields that were generated with a village count.
        helper.onEachTick(() -> {
            if (VillagesData.get(helper.getLevel()) != null && !VillagesData.get(helper.getLevel()).villages().isEmpty()) {
                village(helper).fields = field;
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> {
                    settled(helper, a, b);
                    check(helper, resident(helper, a).partner() != Resident.NONE, "not a couple");
                })
                .thenExecute(() -> {
                    own(helper, a, new ItemStack(Items.CARROT, 60));
                    check(helper, plan(helper, a).state() == ChildPlan.State.READY, "not ready: " + plan(helper, a));
                    // They could have a child any moment now, but not in this scene.
                    List.of(a, b).forEach(villager -> villager.setAge(6000));
                    helper.setTime(5000);
                })
                .thenExecuteAfter(600, () -> {
                    for (int x = 24; x < 33; x++) {
                        for (int z = 4; z < 8; z++) {
                            check(helper, WorkScenes.isRipe(helper, x, z), "worked the fields without needing to");
                        }
                    }
                    own(helper, a, new ItemStack(Items.CARROT, 10));
                    before[0] = plan(helper, a).food();
                    check(helper, plan(helper, a).state() == ChildPlan.State.SAVING, "not saving: " + plan(helper, a));
                    List.of(a, b).forEach(villager -> villager.setAge(0));
                    helper.setTime(5000);
                })
                .thenWaitUntil(() -> {
                    if (Market.timeOfDay(helper.getLevel()) > 8500) {
                        helper.fail("gathered too little: " + plan(helper, a) + " from " + before[0]);
                    }
                    check(helper, plan(helper, a).state() == ChildPlan.State.READY, "still saving");
                })
                .thenSucceed();
    }
}
