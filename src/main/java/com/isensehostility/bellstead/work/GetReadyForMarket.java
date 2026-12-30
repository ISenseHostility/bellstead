package com.isensehostility.bellstead.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.village.ChildPlan;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Household;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Resident;
import com.isensehostility.bellstead.village.Stores;

import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Goes home at the end of the working day to fetch what the family can spare and money for shopping. */
final class GetReadyForMarket extends HomeErrand {
    /** People leave at different moments, so that the last ones still get there well before the market closes. */
    private static final int DEPARTURES = 600;
    private static final int TOO_LATE = 10300;
    /** How many days' worth of food families keep when they have more to sell, and how much they like to have in the house. */
    private static final int DAYS_TO_KEEP = 2;
    private static final int DAYS_WANTED = 4;
    private static final int SLOTS_TO_KEEP_FREE = 3;
    private static final int PURSE = 16;
    /** Families only buy things they could do without from what they have beyond this. */
    private static final int SAVINGS = 8;
    private static final int MOST_WARES = 4;
    private static final int DEAREST_WARE = 10;

    static boolean isReady(Worker worker) {
        return Config.villagersTrade() && Market.today(worker.level(), worker.village()).isReady(worker.resident());
    }

    @Override
    public Resident.Task kind() {
        return Resident.Task.GETTING_READY_FOR_MARKET;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (!isDue(worker, now)) {
            return false;
        }
        if (Stores.position(worker.village(), worker.household()) == null) {
            // Without a home they have everything with them.
            atHome(worker, worker.household().carried(), now);
            return false;
        }
        return super.begin(worker, now);
    }

    /** Whether it is time to leave everything else and go. */
    boolean isDue(Worker worker, long now) {
        int time = Market.timeOfDay(worker.level());
        return mayGo(now) && Config.villagersTrade() && time <= TOO_LATE
                && time >= Market.GET_READY + Math.floorMod(worker.villager().getUUID().hashCode(), DEPARTURES) && !isReady(worker);
    }

    @Override
    boolean isWorthGoing(Worker worker, Container store, long now) {
        return true;
    }

    @Override
    int timeBetween() {
        return 0;
    }

    @Override
    void atHome(Worker worker, Container store, long now) {
        Market market = Market.today(worker.level(), worker.village());
        Household household = worker.household();
        PutThingsAway.putAway(worker, store, PutThingsAway.goodsOf(worker));

        int eatenPerDay = household.members().size() * Goods.DAILY_FOOD;
        ChildPlan plan = ChildPlan.of(worker.level(), worker.village(), household);
        int foodForChild = plan.isWanted() ? plan.needed() : 0;
        List<Resident> going = goingToMarket(worker);
        boolean keepsStall = going.get(0) == worker.resident();
        if (keepsStall) {
            takeSurplus(worker, store, Math.max(DAYS_TO_KEEP * eatenPerDay, foodForChild));
        }
        int savings = Goods.count(store, stack -> stack.is(Items.EMERALD));
        List<ForSale> wares = ForSale.by(worker.villager());
        if (keepsStall && !wares.isEmpty()) {
            // Food first, since that is what everyone comes for. Then whoever needs the money most.
            market.wantsToSell(worker.resident(), sellsFood(worker, worker.resident()) ? -1 : savings);
        }

        if (going.get(going.size() - 1) == worker.resident()) {
            Market.Shopper shopper = market.sendShopping(household, worker.resident());
            int wanted = Math.max(DAYS_WANTED * eatenPerDay, foodForChild);
            shopper.foodWanted = sellsFood(worker, going.get(0)) ? 0 : wanted - Goods.nourishment(store);
            shopper.toSpend = household.wares() < MOST_WARES ? Game.clamp(savings - SAVINGS, 0, DEAREST_WARE) : 0;
            Goods.move(store, worker.bag(), stack -> stack.is(Items.EMERALD), PURSE);
        }
        market.ready(worker.resident());
    }

    /**
     * The grown-ups of the family, in the same order for each of them. The first sells what the family has to offer and the
     * last does the shopping. The one with the most wares of their own is best at selling.
     */
    private static List<Resident> goingToMarket(Worker worker) {
        List<Resident> going = new ArrayList<>(worker.village().members(worker.household()).stream()
                .filter(r -> r.isAdult() && !r.isStuck() && worker.level().getEntity(r.entityId()) instanceof Villager).toList());
        going.sort(Comparator.comparingInt((Resident r) -> -waresOf(worker, r)).thenComparingInt(r -> r.id));
        return going;
    }

    /** Whether they have packed food to sell. Then the family has no need to buy any. */
    private static boolean sellsFood(Worker worker, Resident resident) {
        return worker.level().getEntity(resident.entityId()) instanceof Villager villager
                && ForSale.by(villager).stream().anyMatch(ware -> ware.offer() == null);
    }

    private static int waresOf(Worker worker, Resident resident) {
        return worker.level().getEntity(resident.entityId()) instanceof Villager villager
                ? (int) ForSale.by(villager).stream().filter(ware -> ware.offer() != null).count() : 0;
    }

    /** Takes along whole portions of whatever there is most of. */
    private static void takeSurplus(Worker worker, Container store, int foodToKeep) {
        while (Goods.emptySlots(worker.bag()) > SLOTS_TO_KEEP_FREE) {
            ItemStack most = ItemStack.EMPTY;
            int count = 0;
            for (ItemStack stack : Game.stacks(store)) {
                int there = ForSale.perEmerald(stack) == 0 ? 0 : Goods.count(store, other -> other.is(stack.getItem()));
                if (there > count) {
                    most = stack.copy();
                    count = there;
                }
            }
            int portion = ForSale.perEmerald(most);
            if (portion == 0) {
                return;
            }
            int spare = (Goods.nourishment(store) - foodToKeep) / Goods.nourishment(most);
            int amount = Math.min(Math.min(count, spare), most.getMaxStackSize()) / portion * portion;
            if (amount <= 0) {
                return;
            }
            Item item = most.getItem();
            Goods.move(store, worker.bag(), stack -> stack.is(item), amount);
        }
    }
}
