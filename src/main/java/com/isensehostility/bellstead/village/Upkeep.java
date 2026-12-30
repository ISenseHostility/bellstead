package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.List;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Jobs;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What goes in and out of a family's store besides work and trade: their first savings, and what they use up every day. */
final class Upkeep {
    private static final int EVENING = 12000;
    private static final int LEAST_SAVINGS = 5;
    private static final int MORE_SAVINGS = 6;
    /** Below this, everyone in the family with a job earns an emerald a day, so that a village never stays broke. */
    private static final int BROKE = 6;

    private Upkeep() {
    }

    static void update(ServerLevel level, Village village) {
        if (!Config.villagersTrade() && !Config.tradesUseRealStock()) {
            return;
        }
        long today = Market.day(level);
        boolean evening = Market.timeOfDay(level) >= EVENING;
        for (Household household : village.households.values()) {
            Container store = Stores.of(level, village, household);
            if (store == null) {
                continue;
            }
            for (Resident resident : village.members(household)) {
                if (!resident.broughtSavings && resident.status == Resident.Status.ALIVE && resident.adult) {
                    resident.broughtSavings = true;
                    if (resident.bornAt < 0) {
                        earn(household, store, LEAST_SAVINGS + level.getRandom().nextInt(MORE_SAVINGS));
                    }
                }
            }
            if (evening && household.lastDay != today) {
                household.lastDay = today;
                endOfDay(level, village, household, store, today);
            }
        }
        if (evening && village.lastPayday != today) {
            village.lastPayday = today;
            payGuards(level, village);
        }
    }

    /** Every guard gets an emerald a day from the family that can best afford it. */
    private static void payGuards(ServerLevel level, Village village) {
        for (Guard guard : village.guards) {
            Resident resident = village.residents.get(guard.resident);
            Household own = resident == null ? null : village.households.get(resident.household);
            Container purse = own == null ? null : Stores.of(level, village, own);
            Container richest = null;
            int most = 2 * BROKE;
            for (Household household : village.households.values()) {
                Container store = household == own ? null : Stores.of(level, village, household);
                int emeralds = store == null ? 0 : Goods.count(store, stack -> stack.is(Items.EMERALD));
                if (emeralds > most) {
                    most = emeralds;
                    richest = store;
                }
            }
            if (purse != null && richest != null) {
                Goods.move(richest, purse, stack -> stack.is(Items.EMERALD), 1);
            }
        }
    }

    private static void endOfDay(ServerLevel level, Village village, Household household, Container store, long today) {
        List<Resident> home = village.members(household).stream().filter(r -> r.status == Resident.Status.ALIVE && !r.isStuck()).toList();
        if (Config.villagersTrade()) {
            Goods.eat(store, home.size() * Goods.DAILY_FOOD);
            List<Household.Ware> wornOut = household.wares.stream().filter(ware -> ware.lastDay() <= today).toList();
            for (Household.Ware ware : wornOut) {
                Goods.take(store, stack -> stack.is(ware.item()), ware.count());
            }
            household.wares.removeAll(wornOut);
        }
        int savings = 0;
        for (Container container : Stores.everywhere(level, village, household)) {
            savings += Goods.count(container, stack -> stack.is(Items.EMERALD));
        }
        for (Resident resident : home) {
            if (savings < BROKE && resident.adult && level.getEntity(resident.entityId) instanceof Villager villager && Jobs.hasTrade(villager)) {
                earn(household, store, 1);
                savings++;
            }
        }
    }

    private static void earn(Household household, Container store, int emeralds) {
        List<Container> places = new ArrayList<>(List.of(store, household.carried));
        ItemStack money = new ItemStack(Items.EMERALD, emeralds);
        places.forEach(place -> Goods.put(place, money));
    }
}
