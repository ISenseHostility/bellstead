package com.isensehostility.bellstead.village;

import static com.isensehostility.bellstead.village.StorageScenes.addChest;
import static com.isensehostility.bellstead.village.StorageScenes.total;
import static com.isensehostility.bellstead.village.VillageScenes.check;
import static com.isensehostility.bellstead.village.VillageScenes.house;
import static com.isensehostility.bellstead.village.VillageScenes.prepare;
import static com.isensehostility.bellstead.village.VillageScenes.resident;
import static com.isensehostility.bellstead.village.VillageScenes.village;

import java.util.ArrayList;
import java.util.List;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.scene.Stage;
import com.isensehostility.bellstead.work.Stall;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;

/** Money at home, trading with players, and the market. */
final class MarketScenes {
    private static final int MORNING = 1000;
    private static final int BEFORE_MARKET = 7900;
    private static final int EVENING = 11990;

    private MarketScenes() {
    }

    /** A villager with a trade of their own, so that they do not look for work. */
    static Villager person(Stage helper, int x, int z, ResourceKey<VillagerProfession> job) {
        Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(x, 1, z));
        Jobs.set(villager, job, 1);
        villager.setVillagerXp(1);
        return villager;
    }

    static Household householdOf(Stage helper, Villager villager) {
        return village(helper).household(resident(helper, villager).household());
    }

    /** What this villager's family has of something, wherever it is. */
    static int owned(Stage helper, Villager villager, Item item) {
        return Stores.everywhere(helper.getLevel(), village(helper), householdOf(helper, villager)).stream().mapToInt(place -> total(place, item)).sum();
    }

    static Container chestOf(Stage helper, Villager villager) {
        House house = village(helper).house(householdOf(helper, villager).house());
        if (house.chest == null) {
            addChest(helper, house);
            house.chestOwner = householdOf(helper, villager).id;
        }
        return (Container) helper.getLevel().getBlockEntity(house.chest);
    }

    static void settled(Stage helper, Villager... villagers) {
        for (Villager villager : villagers) {
            check(helper, resident(helper, villager).bed() != null && householdOf(helper, villager).house() != Resident.NONE, "no home yet");
            check(helper, resident(helper, villager).broughtSavings, "no savings yet");
        }
    }

    /** Leaves a family with exactly this in its chest. */
    static Container own(Stage helper, Villager villager, ItemStack... goods) {
        Container chest = chestOf(helper, villager);
        Stores.everywhere(helper.getLevel(), village(helper), householdOf(helper, villager)).forEach(Container::clearContent);
        householdOf(helper, villager).wares.clear();
        for (ItemStack stack : goods) {
            Goods.put(chest, stack.copy());
        }
        return chest;
    }

    private static MerchantOffer offer(Item cost, int amount, ItemStack result) {
        return Stage.offer(cost, amount, result, 16, 2);
    }

    private static void setOffers(Villager villager, MerchantOffer... offers) {
        villager.getOffers().clear();
        villager.getOffers().addAll(List.of(offers));
    }

    private static List<Stall> stalls(Stage helper) {
        return new ArrayList<>(helper.getLevel().getEntities(ModEntities.STALL, stall -> true));
    }

    static void savingsAreBroughtOnce(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager villager = person(helper, 10, 14, Jobs.MASON);
        int[] first = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, villager))
                .thenExecute(() -> {
                    first[0] = owned(helper, villager, Items.EMERALD);
                    check(helper, first[0] >= 5 && first[0] <= 10, "savings of " + first[0]);
                    chestOf(helper, villager);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    check(helper, total(chestOf(helper, villager), Items.EMERALD) == first[0], "savings are not in the chest");
                    // Leaving and coming back is no way to get more.
                    Village village = village(helper);
                    VillagesData.get(helper.getLevel()).lose(new VillagesData.Entry(village, resident(helper, villager)), Resident.Status.GONE, 0);
                })
                .thenWaitUntil(() -> settled(helper, villager))
                .thenIdle(60)
                .thenExecute(() -> {
                    check(helper, owned(helper, villager, Items.EMERALD) <= first[0], "got savings twice");
                    var ops = helper.json();
                    householdOf(helper, villager).addWare(new ItemStack(Items.LANTERN), 9);
                    Village loaded = Game.orThrow(Village.CODEC.parse(ops, Game.orThrow(Village.CODEC.encodeStart(ops, village(helper)))));
                    Resident same = loaded.resident(resident(helper, villager).id);
                    check(helper, same.broughtSavings, "forgot about the savings");
                    check(helper, loaded.household(same.household()).usesWare(Items.LANTERN), "forgot what was bought");
                })
                .thenSucceed();
    }

    /** Puts the payment in, takes as many results as possible at once, and returns how much payment was left. */
    private static int trade(Villager villager, Player player, int offer, ItemStack payment) {
        villager.mobInteract(player, InteractionHand.MAIN_HAND);
        MerchantMenu menu = new MerchantMenu(1, player.getInventory(), villager);
        menu.setSelectionHint(offer);
        menu.getSlot(0).set(payment);
        for (int i = 0; i < 64 && menu.getSlot(2).hasItem(); i++) {
            menu.quickMoveStack(player, 2);
        }
        int left = menu.getSlot(0).getItem().getCount();
        menu.getSlot(0).set(ItemStack.EMPTY);
        menu.removed(player);
        return left;
    }

    static void playerTradesUseRealStock(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager farmer = person(helper, 10, 14, Jobs.FARMER);
        Player player = helper.makeMockPlayer();
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, farmer))
                .thenExecute(() -> {
                    Container chest = own(helper, farmer, new ItemStack(Items.EMERALD, 3), new ItemStack(Items.BREAD, 13));
                    setOffers(farmer, offer(Items.BEETROOT, 10, new ItemStack(Items.EMERALD)), offer(Items.EMERALD, 1, new ItemStack(Items.BREAD, 6)),
                            offer(Items.EMERALD, 4, new ItemStack(Items.CAKE)));

                    check(helper, trade(farmer, player, 0, new ItemStack(Items.BEETROOT, 64)) == 34, "paid out more or less than they had");
                    check(helper, player.getInventory().countItem(Items.EMERALD) == 3, "player was not paid");
                    check(helper, total(chest, Items.EMERALD) == 0 && total(chest, Items.BEETROOT) == 30, "goods did not end up at home");
                    check(helper, farmer.getOffers().get(0).isOutOfStock() && farmer.getOffers().get(0).getUses() == 3, "trade not crossed out");
                    check(helper, new ClientboundMerchantOffersPacket(0, farmer.getOffers(), 1, 0, true, true).getOffers().get(0).isOutOfStock(),
                            "players are not told that the trade is crossed out");

                    check(helper, trade(farmer, player, 1, new ItemStack(Items.EMERALD, 5)) == 3, "sold bread they did not have");
                    check(helper, player.getInventory().countItem(Items.BREAD) == 12 && total(chest, Items.BREAD) == 1, "bread is off");
                    check(helper, total(chest, Items.EMERALD) == 2, "payment did not end up at home");

                    // With emeralds in the house again they can buy again, and cake is made to order.
                    check(helper, trade(farmer, player, 0, new ItemStack(Items.BEETROOT, 10)) == 0, "would not buy again");
                    check(helper, trade(farmer, player, 2, new ItemStack(Items.EMERALD, 4)) == 0, "no cake");
                    check(helper, total(chest, Items.EMERALD) == 5, "cake money is missing");

                    // A full chest means no more beetroot, but there is always room for emeralds.
                    for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                        if (chest.getItem(slot).isEmpty()) {
                            chest.setItem(slot, new ItemStack(Items.DIRT, 64));
                        } else if (chest.getItem(slot).is(Items.BEETROOT)) {
                            chest.getItem(slot).setCount(60);
                        } else if (chest.getItem(slot).is(Items.EMERALD)) {
                            chest.getItem(slot).setCount(64);
                        }
                    }
                    check(helper, trade(farmer, player, 0, new ItemStack(Items.BEETROOT, 10)) == 10, "bought more than fits");
                    check(helper, trade(farmer, player, 2, new ItemStack(Items.EMERALD, 4)) == 0, "no cake with a full chest");
                    check(helper, owned(helper, farmer, Items.EMERALD) == 68, "emeralds were lost");

                    // Villagers kept by a player trade as in the base game.
                    own(helper, farmer);
                    farmer.getOffers().get(0).resetUses();
                    check(helper, trade(farmer, player, 0, new ItemStack(Items.BEETROOT, 10)) == 10, "bought without money");
                    resident(helper, farmer).stuckAt = farmer.blockPosition();
                    check(helper, trade(farmer, player, 0, new ItemStack(Items.BEETROOT, 10)) == 0, "a penned villager ran out of money");
                    check(helper, owned(helper, farmer, Items.BEETROOT) == 0, "a penned villager stored goods");
                })
                .thenSucceed();
    }

    static void materialsAreUsedUp(Stage helper) {
        prepare(helper);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager fletcher = person(helper, 10, 14, Jobs.FLETCHER);
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, fletcher))
                .thenExecute(() -> {
                    Container chest = own(helper, fletcher, new ItemStack(Items.STICK, 64), new ItemStack(Items.WHEAT, 5), new ItemStack(Items.CARROT, 5),
                            new ItemStack(Items.EMERALD, 5), new ItemStack(Items.DIAMOND, 1));
                    setOffers(fletcher, offer(Items.STICK, 32, new ItemStack(Items.EMERALD)), offer(Items.WHEAT, 5, new ItemStack(Items.EMERALD)),
                            offer(Items.CARROT, 5, new ItemStack(Items.EMERALD)), offer(Items.EMERALD, 1, new ItemStack(Items.ARROW, 16)));
                    fletcher.restock();
                    check(helper, total(chest, Items.STICK) == 0, "sticks were not used");
                    check(helper, total(chest, Items.WHEAT) == 5 && total(chest, Items.CARROT) == 5 && total(chest, Items.EMERALD) == 5
                            && total(chest, Items.DIAMOND) == 1, "used up something else");
                })
                .thenSucceed();
    }

    static void familiesEatEveryDay(Stage helper) {
        prepare(helper);
        helper.setTime(MORNING);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager mason = person(helper, 10, 14, Jobs.MASON);
        Container[] chest = new Container[1];
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, mason))
                .thenExecute(() -> {
                    chest[0] = own(helper, mason, new ItemStack(Items.BREAD, 5), new ItemStack(Items.LANTERN, 2), new ItemStack(Items.EMERALD, 20));
                    householdOf(helper, mason).addWare(new ItemStack(Items.LANTERN), Market.day(helper.getLevel()));
                    householdOf(helper, mason).addWare(new ItemStack(Items.PAINTING), Market.day(helper.getLevel()) + 1);
                    helper.setTime(EVENING);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    check(helper, total(chest[0], Items.BREAD) == 4, "bread left: " + total(chest[0], Items.BREAD));
                    check(helper, total(chest[0], Items.LANTERN) == 1, "only the lantern they bought should wear out");
                    check(helper, householdOf(helper, mason).wares() == 1, "wares left: " + householdOf(helper, mason).wares());
                    check(helper, total(chest[0], Items.EMERALD) == 20, "earned without needing it");
                    // Another evening, now without any money.
                    own(helper, mason);
                    helper.setTime(24000 + EVENING);
                })
                .thenIdle(100)
                .thenExecute(() -> check(helper, total(chest[0], Items.EMERALD) == 1, "earned " + total(chest[0], Items.EMERALD) + " after losing everything"))
                .thenSucceed();
    }

    /** A farmer with bread to spare, a mason with money, and a leatherworker with neither. */
    static void peopleTradeAtTheMarket(Stage helper) {
        prepare(helper);
        helper.setTime(MORNING);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 2, 4, 1);
        house(helper, 14, 4, 1);
        house(helper, 26, 4, 1);
        Villager farmer = person(helper, 18, 14, Jobs.FARMER);
        Villager mason = person(helper, 20, 14, Jobs.MASON);
        Villager leatherworker = person(helper, 22, 14, Jobs.LEATHERWORKER);
        List<Villager> all = List.of(farmer, mason, leatherworker);
        boolean[] seen = new boolean[3];
        helper.onEachTick(() -> {
            for (Stall stall : stalls(helper)) {
                seen[0] |= stall.seller() == farmer && stall.goods().stream().anyMatch(s -> s.is(Items.BREAD));
                seen[1] |= stall.seller() == mason && stall.goods().stream().anyMatch(s -> s.is(Items.FLOWER_POT));
            }
            seen[2] |= mason.getMainHandItem().is(Items.BREAD);
        });
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, farmer, mason, leatherworker))
                .thenExecute(() -> {
                    own(helper, farmer, new ItemStack(Items.BREAD, 40), new ItemStack(Items.EMERALD, 14));
                    own(helper, mason, new ItemStack(Items.EMERALD, 6));
                    own(helper, leatherworker);
                    setOffers(farmer, offer(Items.EMERALD, 1, new ItemStack(Items.BREAD, 6)));
                    setOffers(mason, offer(Items.EMERALD, 2, new ItemStack(Items.FLOWER_POT)));
                    setOffers(leatherworker, offer(Items.LEATHER, 6, new ItemStack(Items.EMERALD)));
                    helper.setTime(BEFORE_MARKET);
                })
                .thenWaitUntil(() -> {
                    if (Market.timeOfDay(helper.getLevel()) > 11900) {
                        helper.fail("too late: " + all.stream().map(v -> resident(helper, v).task() + " bread " + owned(helper, v, Items.BREAD) + " emeralds "
                                + owned(helper, v, Items.EMERALD) + " pots " + owned(helper, v, Items.FLOWER_POT)).toList() + java.util.Arrays.toString(seen));
                    }
                    int bread = all.stream().mapToInt(v -> owned(helper, v, Items.BREAD)).sum();
                    int emeralds = all.stream().mapToInt(v -> owned(helper, v, Items.EMERALD)).sum();
                    if (bread != 40 || emeralds != 20) {
                        helper.fail("trading made or lost something: " + bread + " bread, " + emeralds + " emeralds");
                    }
                    check(helper, owned(helper, mason, Items.BREAD) == 6, "the mason has bread: " + owned(helper, mason, Items.BREAD));
                    check(helper, owned(helper, leatherworker, Items.BREAD) == 3, "the leatherworker was not given bread: " + owned(helper, leatherworker, Items.BREAD));
                    check(helper, owned(helper, farmer, Items.FLOWER_POT) == 1, "the farmer has not bought a flower pot");
                    check(helper, owned(helper, farmer, Items.EMERALD) == 13 && owned(helper, mason, Items.EMERALD) == 7, "wrong prices");
                    check(helper, seen[0] && seen[1], "no stalls with goods on them");
                    check(helper, seen[2], "nobody showed what they bought");
                    check(helper, village(helper).market(Market.day(helper.getLevel())).sales() == 3, "sales were not counted");
                })
                .thenWaitUntil(() -> {
                    check(helper, Market.timeOfDay(helper.getLevel()) > Market.CLOSES + 5, "waiting for the evening");
                    check(helper, stalls(helper).isEmpty(), "stalls were left standing");
                    check(helper, total(chestOf(helper, farmer), Items.EMERALD) == 13, "earnings were not brought home");
                    check(helper, total(chestOf(helper, mason), Items.BREAD) == 6, "bread was not brought home");
                    check(helper, all.stream().allMatch(v -> v.getMainHandItem().isEmpty()), "still holding something");
                })
                .thenSucceed();
    }

    /** Closed in on all sides, so there is nowhere for a stall. Everyone just goes about their day. */
    static void noStallsWithoutRoom(Stage helper) {
        prepare(helper);
        helper.setTime(MORNING);
        ServerLevel level = helper.getLevel();
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 4, 4, 1);
        Villager farmer = person(helper, 10, 14, Jobs.FARMER);
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, farmer))
                .thenExecute(() -> {
                    for (int x = 5; x < 36; x++) {
                        for (int z = 12; z < 36; z++) {
                            if (x % 2 == 0 && z % 2 == 1) {
                                helper.setBlock(x, 1, z, Blocks.OAK_FENCE);
                            }
                        }
                    }
                    // The area north of the bell too, apart from the house.
                    for (int x = 13; x < 36; x += 2) {
                        for (int z = 5; z < 12; z += 2) {
                            helper.setBlock(x, 1, z, Blocks.OAK_FENCE);
                        }
                    }
                    own(helper, farmer, new ItemStack(Items.BREAD, 40));
                    helper.setTime(BEFORE_MARKET);
                })
                .thenWaitUntil(() -> {
                    check(helper, stalls(helper).isEmpty(), "put up a stall anyway");
                    check(helper, Market.timeOfDay(level) > Market.CLOSES + 300, "waiting for the evening");
                    check(helper, total(chestOf(helper, farmer), Items.BREAD) == 40, "bread was not brought back");
                })
                .thenSucceed();
    }

    /** A stall belongs to its seller, so nothing is left when they are gone. */
    static void stallsGoWithTheirSeller(Stage helper) {
        prepare(helper);
        helper.setTime(MORNING);
        helper.setBlock(20, 1, 20, Blocks.BELL);
        house(helper, 14, 4, 1);
        Villager farmer = person(helper, 18, 14, Jobs.FARMER);
        Household[] family = new Household[1];
        helper.startSequence()
                .thenWaitUntil(() -> settled(helper, farmer))
                .thenExecute(() -> {
                    family[0] = householdOf(helper, farmer);
                    own(helper, farmer, new ItemStack(Items.BREAD, 40));
                    helper.setTime(BEFORE_MARKET);
                })
                .thenWaitUntil(() -> check(helper, stalls(helper).size() == 1, "no stall yet"))
                .thenExecute(() -> {
                    Stall stall = stalls(helper).get(0);
                    check(helper, !stall.getType().canSerialize() && stall.seller() == farmer, "stall would be saved");
                    check(helper, total(farmer.getInventory(), Items.BREAD) > 0, "nothing to sell");
                    helper.kill(farmer);
                    check(helper, total(farmer.getInventory(), Items.BREAD) == 0 || !farmer.isAlive(), "not dead");
                })
                .thenIdle(40)
                .thenExecute(() -> check(helper, stalls(helper).isEmpty(), "the stall is still there"))
                .thenSucceed();
    }
}
