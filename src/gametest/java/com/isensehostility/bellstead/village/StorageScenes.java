package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.VillageScenes.bed;
import static com.isensehostility.bellstead.village.VillageScenes.building;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.house;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.scene.Stage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.AABB;

/** What families own, where it is kept, and what becomes of it. */
final class StorageScenes {
    private StorageScenes() {
    }

    static int total(Container store, Item item) {
        return Goods.count(store, stack -> stack.is(item));
    }

    /** Gives a house its chest, which villagers do themselves only in houses that generated with a village. */
    static Container addChest(Stage helper, House house) {
        ServerLevel level = helper.getLevel();
        // Villagers would try again later if someone was standing there. Here everybody jumps out of the way.
        List<Villager> inside = level.getEntitiesOfClass(Villager.class, new AABB(house.position()).inflate(8));
        inside.forEach(villager -> villager.setPos(villager.position().add(0, 30, 0)));
        house.chest = Furnisher.addChest(level, HouseScanner.room(Surroundings.of(level), house.position()), house.beds(), 2);
        inside.forEach(villager -> {
            boolean isOnChest = villager.blockPosition().below(30).equals(house.chest);
            villager.setPos(villager.position().subtract(0, isOnChest ? 29 : 30, 0));
        });
        check(helper, house.chest != null, "no place for a chest");
        return (Container) level.getBlockEntity(house.chest);
    }

    static void goodsAreOnlyEverMoved(Stage helper) {
        Random random = new Random(5);
        Item[] kinds = { Items.WHEAT, Items.BREAD, Items.COD, Items.EGG, Items.FISHING_ROD };
        for (int round = 0; round < 500; round++) {
            SimpleContainer from = new SimpleContainer(1 + random.nextInt(8));
            SimpleContainer to = new SimpleContainer(1 + random.nextInt(8));
            for (SimpleContainer store : List.of(from, to)) {
                for (int slot = 0; slot < store.getContainerSize(); slot++) {
                    if (random.nextBoolean()) {
                        Item kind = kinds[random.nextInt(kinds.length)];
                        store.setItem(slot, new ItemStack(kind, 1 + random.nextInt(kind.getDefaultInstance().getMaxStackSize())));
                    }
                }
            }
            int[] before = new int[kinds.length];
            for (int i = 0; i < kinds.length; i++) {
                before[i] = total(from, kinds[i]) + total(to, kinds[i]);
            }
            int breadBefore = total(to, Items.BREAD);
            int amount = random.nextInt(100);
            if (random.nextBoolean()) {
                Goods.move(from, to, stack -> true);
            } else {
                Goods.move(from, to, stack -> stack.is(Items.BREAD), amount);
                check(helper, total(to, Items.BREAD) - breadBefore <= amount, "moved more than asked");
            }
            for (int i = 0; i < kinds.length; i++) {
                check(helper, before[i] == total(from, kinds[i]) + total(to, kinds[i]), "made or lost " + kinds[i] + " in round " + round);
            }
            for (SimpleContainer store : List.of(from, to)) {
                check(helper, Game.stacks(store).stream().allMatch(s -> s.getCount() <= s.getMaxStackSize()), "stack too large");
            }
        }
        helper.succeed();
    }

    static void fishCountsAsFood(Stage helper) {
        check(helper, Goods.nourishment(new ItemStack(Items.BREAD)) == 4, "bread");
        check(helper, Goods.nourishment(new ItemStack(Items.CARROT)) == 1, "carrot");
        check(helper, Goods.isFood(new ItemStack(Items.COD)) && Goods.isFood(new ItemStack(Items.COOKED_SALMON)), "fish is not food");
        for (Item item : List.of(Items.WHEAT_SEEDS, Items.WHEAT, Items.PUFFERFISH, Items.ROTTEN_FLESH)) {
            check(helper, !Goods.isFood(new ItemStack(item)), item + " is food");
        }
        helper.succeed();
    }

    private static Resident person(Village village, String name) {
        return village.addResident(UUID.randomUUID(), new Resident.Name(name, name + "son"), BlockPos.ZERO);
    }

    static void belongingsAreInherited(Stage helper) {
        Village village = new Village(0, "Test", BlockPos.ZERO, 0);
        Resident a = person(village, "A");
        Resident b = person(village, "B");
        Household homeB = village.household(b.household());
        homeB.carried.addItem(new ItemStack(Items.EMERALD, 5));
        House houseB = new House(village.newId(), List.of(BlockPos.ZERO), true);
        houseB.chest = BlockPos.ZERO.above();
        houseB.chestOwner = homeB.id;
        village.houses.put(houseB.id, houseB);

        village.marry(a, b);
        Household couple = village.household(a.household());
        check(helper, total(couple.carried, Items.EMERALD) == 5, "the second partner's things did not come along");
        check(helper, houseB.chestOwner == couple.id, "nor did what is in their old chest");

        // Everything about a family's belongings survives saving and loading.
        var ops = helper.json();
        Village loaded = Game.orThrow(Village.CODEC.parse(ops, Game.orThrow(Village.CODEC.encodeStart(ops, village))));
        check(helper, total(loaded.household(couple.id).carried, Items.EMERALD) == 5, "belongings were not saved");
        check(helper, loaded.house(houseB.id).chest.equals(houseB.chest) && loaded.house(houseB.id).chestOwner == couple.id, "chest was not saved");

        village.lose(b, Resident.Status.DEAD, 10);
        check(helper, total(couple.carried, Items.EMERALD) == 5, "the widow lost their things");
        Resident child = person(village, "C");
        child.parents.add(a.id);
        village.lose(a, Resident.Status.DEAD, 20);
        Household heir = village.household(child.household());
        check(helper, total(heir.carried, Items.EMERALD) == 5, "the child did not inherit");
        check(helper, houseB.chestOwner == heir.id, "the child did not inherit the chest");
        helper.succeed();
    }

    /** Someone took a mod out of the game, and a family owned something from it. */
    static void unknownThingsAreLeftOut(Stage helper) {
        Village village = new Village(0, "Test", BlockPos.ZERO, 0);
        Household family = village.household(person(village, "A").household());
        family.carried.addItem(new ItemStack(Items.DIAMOND, 2));
        family.carried.addItem(new ItemStack(Items.EMERALD, 5));
        family.addWare(new ItemStack(Items.IRON_AXE), 9);
        family.addWare(new ItemStack(Items.STONE_AXE), 9);
        var ops = helper.json();
        String saved = Game.orThrow(Village.CODEC.encodeStart(ops, village)).toString();
        check(helper, saved.contains("minecraft:diamond") && saved.contains("minecraft:iron_axe"), "nothing was saved");
        JsonElement without = JsonParser.parseString(saved.replace("minecraft:diamond", "gone:gem").replace("minecraft:iron_axe", "gone:axe"));
        Household loaded = Game.orPartly(Village.CODEC.parse(ops, without)).household(family.id);
        check(helper, total(loaded.carried, Items.EMERALD) == 5, "the emeralds are gone as well");
        check(helper, loaded.wares() == 1 && loaded.usesWare(Items.STONE_AXE), "the other axe is gone as well");
        helper.succeed();
    }

    static void chestsArePlacedSensibly(Stage helper) {
        prepare(helper);
        // Room for beds and a chest, with a workstation that must stay reachable.
        building(helper, 4, 4, 7, 7, 3, true);
        BlockPos roomy = bed(helper, 5, 1, 5);
        helper.setBlock(9, 1, 9, Blocks.SMOKER);
        // Room for one more bed or for a chest, but not both.
        building(helper, 20, 4, 4, 6, 3, true);
        BlockPos small = bed(helper, 21, 1, 5);
        Villager walker = helper.spawn(EntityTypes.VILLAGER, new BlockPos(7, 1, 20));
        helper.runAfterDelay(20, () -> {
            ServerLevel level = helper.getLevel();
            int before = Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), roomy), List.of(roomy));
            BlockPos chest = Furnisher.addChest(level, HouseScanner.room(Surroundings.of(level), roomy), List.of(roomy), 2);
            check(helper, chest != null && level.getBlockState(chest).is(Blocks.CHEST), "no chest in a roomy house");
            check(helper, !ChestBlock.isChestBlockedAt(level, chest), "the chest cannot be opened");
            check(helper, Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), roomy), List.of(roomy)) >= Math.min(before, 1), "the chest left no room for a second bed");
            check(helper, helper.getBlockState(new BlockPos(7, 1, 9)).isAir(), "the way in is blocked");
            for (BlockPos target : List.of(roomy, chest, helper.absolutePos(new BlockPos(9, 1, 9)))) {
                var path = walker.getNavigation().createPath(target, 1);
                check(helper, path != null && path.canReach(), "cannot walk to " + helper.relativePos(target));
            }
            int spaceSmall = Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), small), List.of(small));
            BlockPos crammed = Furnisher.addChest(level, HouseScanner.room(Surroundings.of(level), small), List.of(small), 1 + spaceSmall);
            check(helper, crammed == null || Furnisher.spaceForBeds(level, HouseScanner.room(Surroundings.of(level), small), List.of(small)) == spaceSmall,
                    "a chest took the place of a bed someone needs");
            helper.succeed();
        });
    }

    static void belongingsMoveHouse(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        house(helper, 26, 4, 1);
        helper.spawn(EntityTypes.VILLAGER, new BlockPos(20, 1, 16));
        Container[] chests = new Container[2];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).houses().size() == 2 && village(helper).living().size() == 1
                        && village(helper).living().get(0).bed() != null, "not settled"))
                .thenExecute(() -> {
                    Household family = village(helper).households().iterator().next();
                    // Before there is a chest, belongings stay with the family.
                    check(helper, Stores.of(helper.getLevel(), village(helper), family) == family.carried, "store without a chest");
                    // Not emeralds, because those are also what newcomers bring as their savings.
                    family.carried.addItem(new ItemStack(Items.DIAMOND, 7));
                    House home = village(helper).house(family.house());
                    chests[0] = addChest(helper, home);
                    House other = village(helper).houses().stream().filter(h -> h != home).findFirst().orElseThrow();
                    chests[1] = addChest(helper, other);
                })
                .thenWaitUntil(() -> check(helper, total(chests[0], Items.DIAMOND) == 7, "not put into the first chest"))
                .thenExecute(() -> {
                    chests[0].setItem(20, new ItemStack(Items.BREAD, 30));
                    Village village = village(helper);
                    Household family = village.households().iterator().next();
                    family.house = village.houses().stream().filter(h -> h.id != family.house).findFirst().orElseThrow().id;
                    village.needsPlan = true;
                })
                .thenWaitUntil(() -> {
                    check(helper, total(chests[1], Items.DIAMOND) == 7 && total(chests[1], Items.BREAD) == 30, "did not arrive in the second chest");
                    check(helper, chests[0].isEmpty(), "something was left behind");
                    check(helper, village(helper).households().iterator().next().carried.isEmpty(), "still carrying things");
                })
                // Breaking the chest is theft, not a crash.
                .thenExecute(() -> village(helper).houses().forEach(h -> helper.getLevel().destroyBlock(h.chest, true)))
                .thenExecuteAfter(100, () -> check(helper, village(helper).houses().stream().allMatch(h -> h.chest == null && h.chestOwner == Resident.NONE), "chest not forgotten"))
                .thenSucceed();
    }

    static void couplesEatFromTheirStore(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 12, Blocks.BELL);
        house(helper, 4, 4, 3);
        helper.spawn(EntityTypes.VILLAGER, new BlockPos(18, 1, 14), 2);
        Container[] chest = new Container[1];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, village(helper).living().stream().filter(r -> r.partner() != Resident.NONE).count() == 2, "no couple yet"))
                // The only food in the village is in their chest: fish, which vanilla villagers do not even eat.
                .thenExecute(() -> {
                    chest[0] = addChest(helper, village(helper).houses().iterator().next());
                    chest[0].setItem(0, new ItemStack(Items.COD, 30));
                })
                .thenWaitUntil(() -> {
                    if (helper.getTick() % 200 == 0) {
                        helper.setTime(100);
                        VillageScenes.wakeUpTogether(helper);
                    }
                    check(helper, village(helper).living().size() == 3, "no child yet" + VillageScenes.aboutCouple(helper));
                })
                .thenExecute(() -> check(helper, total(chest[0], Items.COD) == 18, "expected 12 fish to be eaten, " + total(chest[0], Items.COD) + " left"))
                .thenSucceed();
    }
}
