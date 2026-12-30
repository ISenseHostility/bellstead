package com.isensehostility.bellstead.trade;

import java.util.List;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.village.Deeds;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Household;
import com.isensehostility.bellstead.village.Stores;
import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

/**
 * Trades between players and villagers use what the villager's family really has. Payments end up in their store, and
 * emeralds and food come out of it. Things villagers cannot produce yet are made at their workstation as in the base game,
 * and what they need for that gets used up there.
 */
public final class PlayerTrades {
    /** A trade that can be unavailable for another reason than having been used too often. */
    public interface Limited {
        void bellstead$setUnavailable(boolean unavailable);

        boolean bellstead$isUnavailable();
    }

    private record Family(VillagesData data, Household household, @Nullable Container store, List<Container> everywhere) {
        /** Where payments go. If there is no room left at home they are kept until there is. */
        void receive(ServerLevel level, Villager villager, ItemStack payment) {
            if (store != null) {
                Goods.put(store, payment);
            }
            Goods.put(household.carried(), payment);
            if (!payment.isEmpty()) {
                Game.drop(level, villager, payment);
            }
        }
    }

    private PlayerTrades() {
    }

    /** Null if this villager trades as in the base game. */
    private static @Nullable Family familyOf(ServerLevel level, Villager villager) {
        VillagesData.Entry entry = Config.tradesUseRealStock() ? VillagesData.participant(level, villager) : null;
        Household household = entry == null ? null : entry.village().household(entry.resident().household());
        return household == null ? null : new Family(VillagesData.get(level), household,
                Stores.of(level, entry.village(), household), Stores.everywhere(level, entry.village(), household));
    }

    /** Works out which trades the family can afford right now. Returns whether that changed for any of them. */
    public static boolean updateOffers(ServerLevel level, Villager villager) {
        return updateOffers(villager, familyOf(level, villager));
    }

    private static boolean updateOffers(Villager villager, @Nullable Family family) {
        boolean changed = false;
        for (MerchantOffer offer : villager.getOffers()) {
            Limited limited = (Limited) offer;
            boolean unavailable = family != null && !canTrade(family, offer);
            changed |= unavailable != limited.bellstead$isUnavailable();
            limited.bellstead$setUnavailable(unavailable);
        }
        return changed;
    }

    /** People the village likes pay a little less, and people it does not like pay more. Runs after the prices were reset, so they can be added to. */
    public static void adjustPrices(ServerLevel level, Villager villager, Player player) {
        int surcharge = Deeds.opinionOf(level, villager, player).surcharge();
        if (surcharge != 0) {
            for (MerchantOffer offer : villager.getOffers()) {
                offer.addToSpecialPriceDiff(Math.round(offer.getBaseCostA().getCount() * surcharge / 100F));
            }
        }
    }

    private static boolean canTrade(Family family, MerchantOffer offer) {
        ItemStack result = offer.getResult();
        if (Goods.isFromStock(result)
                && family.everywhere.stream().mapToInt(place -> Goods.count(place, stack -> stack.is(result.getItem()))).sum() < result.getCount()) {
            return false;
        }
        return hasRoomFor(family, offer.getCostA()) && hasRoomFor(family, offer.getCostB());
    }

    /** They always find a place for emeralds, but stop buying things when the chest is full. */
    private static boolean hasRoomFor(Family family, ItemStack payment) {
        return payment.isEmpty() || payment.is(Items.EMERALD) || Goods.hasRoom(family.store == null ? family.household.carried() : family.store, payment);
    }

    public static void onTrade(ServerLevel level, Villager villager, Player player, MerchantOffer offer) {
        Family family = familyOf(level, villager);
        if (family == null) {
            return;
        }
        ItemStack result = offer.getResult();
        if (Goods.isFromStock(result)) {
            int left = result.getCount();
            for (Container place : family.everywhere) {
                left -= Goods.take(place, stack -> stack.is(result.getItem()), left);
            }
        }
        family.receive(level, villager, offer.getCostA());
        family.receive(level, villager, offer.getCostB().copy());
        family.data.setDirty();
        if (updateOffers(villager, family) && player.containerMenu instanceof MerchantMenu) {
            player.sendMerchantOffers(player.containerMenu.containerId, villager.getOffers(), Jobs.level(villager),
                    villager.getVillagerXp(), villager.showProgressBar(), villager.canRestock());
        }
    }

    /** New goods for sale have been made from the materials of the trade. Food and wheat are not materials but meals. */
    public static void onRestock(ServerLevel level, Villager villager) {
        Family family = familyOf(level, villager);
        if (family == null || family.store == null) {
            return;
        }
        for (MerchantOffer offer : villager.getOffers()) {
            for (ItemStack material : List.of(offer.getBaseCostA(), offer.getCostB())) {
                if (!material.isEmpty() && !material.is(Items.EMERALD) && !material.is(Items.WHEAT) && !Goods.isFood(material)) {
                    for (Container place : List.of(family.store, family.household.carried())) {
                        Goods.take(place, stack -> stack.is(material.getItem()), Integer.MAX_VALUE);
                    }
                }
            }
        }
        family.data.setDirty();
    }
}
