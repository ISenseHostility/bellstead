package com.isensehostility.bellstead.work;

import java.util.function.Predicate;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.mixin.VillagerAccessor;
import com.isensehostility.bellstead.village.ChildPlan;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Goes home to put away what they have on them, and to eat if they are hungry. */
final class PutThingsAway extends HomeErrand {
    /** What a villager needs to have eaten before having a child. */
    private static final int FULL = 12;
    private static final int WORTH_A_TRIP = 24;
    private static final int BREAD_AT_HOME = 128;
    /** Farmers keep this much for their own family before taking bread along to give away. */
    private static final int BREAD_FOR_FAMILY = 12;
    private static final int BREAD_TO_SHARE = 32;

    /** The fewest items to go home for. */
    private final int minimum;
    private final int timeBetween;
    /** Without a market, farmers hang on to some bread during the working day and hand it out at the bell in the afternoon. */
    private final boolean keepsBreadToShare;

    private PutThingsAway(int minimum, int timeBetween, boolean keepsBreadToShare) {
        this.minimum = minimum;
        this.timeBetween = timeBetween;
        this.keepsBreadToShare = keepsBreadToShare;
    }

    static PutThingsAway whenLoaded() {
        return new PutThingsAway(WORTH_A_TRIP, 200, true);
    }

    static PutThingsAway whenOutOfWork() {
        return new PutThingsAway(1, 2400, true);
    }

    static PutThingsAway inFreeTime() {
        return new PutThingsAway(1, 300, false);
    }

    @Override
    public Resident.Task kind() {
        return Resident.Task.PUTTING_THINGS_AWAY;
    }

    @Override
    boolean mayGo(long now) {
        return super.mayGo(now) && Config.villagersWork();
    }

    @Override
    boolean isWorthGoing(Worker worker, Container store, long now) {
        return Goods.count(worker.bag(), belongsAtHome(worker)) >= minimum && hasRoom(store, worker)
                || isHungry(worker) && Goods.nourishment(store) > 0;
    }

    @Override
    int timeBetween() {
        return timeBetween;
    }

    /** Everything except what they need on the field. */
    static Predicate<ItemStack> goodsOf(Worker worker) {
        if (!worker.worksFields()) {
            return stack -> true;
        }
        return stack -> (Goods.isFood(stack) || !stack.is(ItemTags.VILLAGER_PLANTABLE_SEEDS)) && !stack.is(Items.BONE_MEAL);
    }

    private Predicate<ItemStack> belongsAtHome(Worker worker) {
        return goodsOf(worker).and(stack -> !(sharesBread() && stack.is(Items.BREAD)));
    }

    private boolean sharesBread() {
        return keepsBreadToShare && !Config.villagersTrade();
    }

    private boolean hasRoom(Container store, Worker worker) {
        if (Goods.emptySlots(store) > 0) {
            return true;
        }
        Predicate<ItemStack> which = belongsAtHome(worker);
        for (ItemStack carried : Game.stacks(worker.bag())) {
            for (ItemStack there : Game.stacks(store)) {
                if (!carried.isEmpty() && which.test(carried) && Game.isSame(carried, there) && there.getCount() < there.getMaxStackSize()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Couples who are ready for a child need to eat more than their daily meal. */
    static boolean isHungry(Worker worker) {
        Villager villager = worker.villager();
        return worker.resident().partner() != Resident.NONE && villager.getAge() == 0
                && ((VillagerAccessor) villager).bellstead$getFoodLevel() < FULL && !villager.canBreed()
                && ChildPlan.of(worker.level(), worker.village(), worker.household()).state() == ChildPlan.State.READY;
    }

    @Override
    void atHome(Worker worker, Container store, long now) {
        putAway(worker, store, belongsAtHome(worker));
        if (worker.is(Jobs.FARMER) && sharesBread()) {
            int spare = Goods.count(store, stack -> stack.is(Items.BREAD)) - BREAD_FOR_FAMILY;
            int wanted = BREAD_TO_SHARE - worker.bag().countItem(Items.BREAD);
            if (spare > 0 && wanted > 0) {
                Goods.move(store, worker.bag(), stack -> stack.is(Items.BREAD), Math.min(spare, wanted));
            }
        }
    }

    /** Empties the bag, makes bread from the harvest, and has a bite if needed. */
    static void putAway(Worker worker, Container store, Predicate<ItemStack> which) {
        Goods.move(worker.bag(), store, which);
        bakeBread(worker, store);
        if (isHungry(worker)) {
            VillagerAccessor stomach = (VillagerAccessor) worker.villager();
            int level = stomach.bellstead$getFoodLevel();
            stomach.bellstead$setFoodLevel(level + Goods.eat(store, FULL - level));
        }
    }

    /** Three wheat to a loaf, until there is plenty of bread. The rest stays wheat. */
    private static void bakeBread(Worker worker, Container store) {
        int loaves = Math.min(Goods.count(store, stack -> stack.is(Items.WHEAT)) / 3, BREAD_AT_HOME - Goods.count(store, stack -> stack.is(Items.BREAD)));
        if (loaves <= 0) {
            return;
        }
        Goods.move(store, new SimpleContainer(store.getContainerSize()), stack -> stack.is(Items.WHEAT), 3 * loaves);
        while (loaves > 0) {
            ItemStack bread = new ItemStack(Items.BREAD, Math.min(loaves, new ItemStack(Items.BREAD).getMaxStackSize()));
            loaves -= bread.getCount();
            Goods.put(store, bread);
            ItemStack left = worker.bag().addItem(bread);
            if (!left.isEmpty()) {
                Game.drop(worker.level(), worker.villager(), left);
            }
        }
    }
}
