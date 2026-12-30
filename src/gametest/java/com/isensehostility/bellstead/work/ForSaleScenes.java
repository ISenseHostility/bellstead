package com.isensehostility.bellstead.work;

import java.util.List;
import java.util.Random;

import com.isensehostility.bellstead.scene.Stage;
import com.isensehostility.bellstead.village.Goods;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/** Every sale between villagers is all or nothing. */
public final class ForSaleScenes {
    private ForSaleScenes() {
    }

    private static int total(SimpleContainer store, Item item) {
        return Goods.count(store, stack -> stack.is(item));
    }

    public static void salesAreFair(Stage helper) {
        Random random = new Random(7);
        Item[] kinds = { Items.EMERALD, Items.BREAD, Items.COD, Items.WHEAT_SEEDS };
        int sold = 0;
        for (int round = 0; round < 2000; round++) {
            SimpleContainer seller = new SimpleContainer(1 + random.nextInt(4));
            SimpleContainer buyer = new SimpleContainer(1 + random.nextInt(4));
            for (SimpleContainer bag : List.of(seller, buyer)) {
                for (int slot = 0; slot < bag.getContainerSize(); slot++) {
                    if (random.nextInt(3) > 0) {
                        bag.setItem(slot, new ItemStack(kinds[random.nextInt(kinds.length)], 1 + random.nextInt(64)));
                    }
                }
            }
            boolean made = random.nextBoolean();
            boolean gift = !made && random.nextInt(4) == 0;
            int price = 1 + random.nextInt(8);
            MerchantOffer offer = made ? Stage.offer(Items.EMERALD, price, new ItemStack(Items.LANTERN), 12, 1) : null;
            ItemStack goods = made ? offer.getResult() : new ItemStack(Items.BREAD, 6);
            int money = total(seller, Items.EMERALD) + total(buyer, Items.EMERALD);
            int bread = total(seller, Items.BREAD) + total(buyer, Items.BREAD);
            int moneyOfBuyer = total(buyer, Items.EMERALD);
            int goodsOfBuyer = total(buyer, goods.getItem());

            boolean done = new ForSale(goods, price, offer).sell(seller, buyer, gift);
            sold += done ? 1 : 0;
            boolean fair = money == total(seller, Items.EMERALD) + total(buyer, Items.EMERALD)
                    && bread == total(seller, Items.BREAD) + total(buyer, Items.BREAD)
                    && total(buyer, Items.EMERALD) == moneyOfBuyer - (done && !gift ? price : 0)
                    && total(buyer, goods.getItem()) == goodsOfBuyer + (done ? goods.getCount() : 0)
                    && (offer == null || offer.getUses() == (done ? 1 : 0));
            helper.assertTrue(fair, "unfair sale in round " + round);
        }
        helper.assertTrue(sold > 200 && sold < 1800, "only one outcome was tested: " + sold);
        helper.succeed();
    }
}
