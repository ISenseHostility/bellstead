package com.isensehostility.bellstead.work;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.isensehostility.bellstead.village.Goods;

import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

/**
 * Something a villager sells to other villagers, at the same prices players get.
 *
 * @param offer the trade this comes from if it is made at the workstation, or null for goods the seller has on them
 */
record ForSale(ItemStack goods, int price, @Nullable MerchantOffer offer) {
    /** How much of the village's own produce goes for an emerald. */
    private static final Map<Item, Integer> PER_EMERALD = Map.of(Items.BREAD, 6, Items.CARROT, 22, Items.POTATO, 26, Items.BEETROOT, 15,
            Items.COD, 15, Items.SALMON, 13, Items.COOKED_COD, 6, Items.COOKED_SALMON, 6);

    /** How many of these are sold together, or 0 if villagers do not sell them. */
    static int perEmerald(ItemStack stack) {
        return PER_EMERALD.getOrDefault(stack.getItem(), 0);
    }

    static List<ForSale> by(Villager seller) {
        List<ForSale> all = new ArrayList<>();
        PER_EMERALD.forEach((item, amount) -> {
            if (Goods.count(seller.getInventory(), stack -> stack.is(item)) >= amount) {
                all.add(new ForSale(new ItemStack(item, amount), 1, null));
            }
        });
        for (MerchantOffer offer : seller.getOffers()) {
            if (offer.getBaseCostA().is(Items.EMERALD) && offer.getCostB().isEmpty() && offer.getUses() < offer.getMaxUses()
                    && !Goods.isFromStock(offer.getResult())) {
                all.add(new ForSale(offer.getResult(), offer.getBaseCostA().getCount(), offer));
            }
        }
        return all;
    }

    boolean isFood() {
        return Goods.isFood(goods);
    }

    int nourishment() {
        return Goods.nourishment(goods) * goods.getCount();
    }

    /** Hands over the goods and, unless it is a gift, the money. Returns false if either side turns out not to have it. */
    boolean sell(Container seller, Container buyer, boolean asGift) {
        ItemStack money = new ItemStack(Items.EMERALD, price);
        if (!Goods.hasRoom(buyer, goods) || !asGift && (!Goods.hasRoom(seller, money) || Goods.count(buyer, stack -> stack.is(Items.EMERALD)) < price)
                || offer == null && Goods.count(seller, this::isSame) < goods.getCount()) {
            return false;
        }
        if (offer == null) {
            Goods.move(seller, buyer, this::isSame, goods.getCount());
        } else {
            offer.increaseUses();
            Goods.put(buyer, goods.copy());
        }
        if (!asGift) {
            Goods.move(buyer, seller, stack -> stack.is(Items.EMERALD), price);
        }
        return true;
    }

    private boolean isSame(ItemStack stack) {
        return stack.is(goods.getItem());
    }
}
