package com.isensehostility.bellstead.village;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * Where families keep their belongings. The items are always in exactly one place: in the family's chest, or with the
 * family itself while it has none.
 */
public final class Stores {
    private static final int MOST_EMERALDS_TO_GIVE = 16;
    private static final int MOST_FOOD_TO_GIVE = 48;

    private Stores() {
    }

    /** The family's store, or null if it is a chest that is not loaded right now. */
    public static @Nullable Container of(ServerLevel level, Village village, Household household) {
        House house = village.houses.get(household.house);
        if (house == null || house.chest == null || house.chestOwner != household.id) {
            return household.carried;
        }
        return level.isLoaded(house.chest) ? chestAt(level, house.chest) : null;
    }

    /** Every place this family has things right now: at home, belongings without a place, and what each of them has on them. */
    public static List<Container> everywhere(ServerLevel level, Village village, Household household) {
        List<Container> places = new ArrayList<>();
        Container store = of(level, village, household);
        if (store != null) {
            places.add(store);
        }
        if (store != household.carried) {
            places.add(household.carried);
        }
        for (Resident resident : village.members(household)) {
            if (level.getEntity(resident.entityId) instanceof Villager villager && villager.isAlive()) {
                places.add(villager.getInventory());
            }
        }
        return places;
    }

    /** How much food everyone in the village has together. */
    public static int food(ServerLevel level, Village village) {
        return village.households.values().stream().flatMap(h -> everywhere(level, village, h).stream()).mapToInt(Goods::nourishment).sum();
    }

    /** Where to go to put something away: the chest, or else anywhere in the house. Null if they have no house. */
    public static @Nullable BlockPos position(Village village, Household household) {
        House house = village.houses.get(household.house);
        return house == null ? null : house.chest != null ? house.chest : house.position();
    }

    /** Matches chests to the families living with them: moves belongings along with a family, and into its new chest. */
    static void update(ServerLevel level, Village village, long now) {
        for (House house : village.houses.values()) {
            if (house.chest == null || !level.isLoaded(house.chest)) {
                continue;
            }
            ChestBlockEntity chest = chestAt(level, house.chest);
            if (chest == null) {
                // Whoever broke it got what was inside.
                house.chest = null;
                house.chestOwner = Resident.NONE;
                house.chestLostAt = now;
                continue;
            }
            Household here = village.households.values().stream().filter(h -> h.house == house.id).findFirst().orElse(null);
            if (house.chestOwner != Resident.NONE && (here == null || here.id != house.chestOwner)) {
                Household owner = village.households.get(house.chestOwner);
                if (owner != null) {
                    Goods.move(chest, owner.carried, stack -> true);
                }
                // With nobody left to claim it, what is inside goes to whoever moves in next.
                house.chestOwner = Resident.NONE;
            }
            if (here != null) {
                house.chestOwner = here.id;
                if (!here.carried.isEmpty()) {
                    Goods.move(here.carried, chest, stack -> true);
                }
            }
        }
    }

    /** Gives everyone who has left their family their part of the money and the food. */
    static void giveShares(ServerLevel level, Village village) {
        for (Village.Departure departure : List.copyOf(village.departures)) {
            Household from = village.households.get(departure.from());
            Household to = village.households.get(departure.to());
            Container store = from == null || to == null ? null : of(level, village, from);
            if (from != null && to != null && store == null) {
                // Their chest is not loaded, so they get it some other time.
                continue;
            }
            village.departures.remove(departure);
            if (store != null) {
                giveShare(store, to, departure.share());
            }
        }
    }

    private static void giveShare(Container store, Household to, int share) {
        Goods.move(store, to.carried, stack -> stack.is(Items.EMERALD), Math.min(MOST_EMERALDS_TO_GIVE, Goods.count(store, stack -> stack.is(Items.EMERALD)) / share));
        int nourishment = Math.min(MOST_FOOD_TO_GIVE, Goods.nourishment(store) / share);
        for (int slot = 0; slot < store.getContainerSize(); slot++) {
            ItemStack food = store.getItem(slot);
            int each = Goods.nourishment(food);
            if (each > 0 && nourishment >= each) {
                ItemStack given = store.removeItem(slot, nourishment / each);
                nourishment -= given.getCount() * each;
                Goods.put(to.carried, given);
                Goods.put(store, given);
            }
        }
    }

    /** A building is no longer a house, so its family takes everything with them. */
    static void clearOut(ServerLevel level, Village village, House house) {
        Household owner = village.households.get(house.chestOwner);
        ChestBlockEntity chest = house.chest == null || !level.isLoaded(house.chest) ? null : chestAt(level, house.chest);
        if (owner != null && chest != null) {
            Goods.move(chest, owner.carried, stack -> true);
        }
    }

    private static @Nullable ChestBlockEntity chestAt(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChestBlockEntity chest ? chest : null;
    }
}
