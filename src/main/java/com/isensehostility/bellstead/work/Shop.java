package com.isensehostility.bellstead.work;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Goes round the stalls at the market to buy what the family needs, or just to have a look. */
final class Shop implements Task {
    private static final int LONGEST_WALK = 500;
    private static final int TIME_TO_CHOOSE = 30;
    private static final int TIME_TO_LEAVE = 70;
    private static final int TIME_BETWEEN = 20;
    private static final int TIME_BETWEEN_LOOKING = 160;
    /** How long to leave a stall alone that had nothing of use. */
    private static final int NOTHING_NEW = 600;
    /** How long bought goods other than food last, in days. */
    private static final int WEARS_OUT_AFTER = 4;
    private static final int MORE_DAYS = 5;
    private static final int GIFT_SHARE = 2;

    private final Map<Integer, Long> visited = new HashMap<>();
    private Market.@Nullable Stall stall;
    private long notBefore;
    private long deadline;
    private long arrivedAt;
    private boolean done;
    private boolean bought;

    @Override
    public Resident.Task kind() {
        return Resident.Task.SHOPPING;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (now < notBefore || !Config.villagersTrade() || !KeepStall.isOpen(worker) || !GetReadyForMarket.isReady(worker)
                || !GoToMarket.isThere(worker)) {
            return false;
        }
        List<Market.Stall> choice = usefulStalls(worker, now);
        if (choice.isEmpty()) {
            choice = openStalls(worker, now).filter(open -> visited.getOrDefault(open.resident, Long.MIN_VALUE) < now - NOTHING_NEW).toList();
        }
        if (choice.isEmpty()) {
            return false;
        }
        stall = choice.get(worker.villager().getRandom().nextInt(choice.size()));
        stall.customer = worker.resident().id;
        // Reserved while on the way there, so that people do not queue for the same stall.
        stall.servedUntil = now + 20;
        deadline = now + LONGEST_WALK;
        arrivedAt = 0;
        done = false;
        bought = false;
        return true;
    }

    /** Stalls of other families where someone is ready to serve. */
    private static Stream<Market.Stall> openStalls(Worker worker, long now) {
        return Market.today(worker.level(), worker.village()).stalls().stream().filter(stall -> stall.attendedUntil >= now && stall.servedUntil < now
                && !worker.household().members().contains(stall.resident) && seller(worker, stall) != null);
    }

    /** Stalls that sell something this villager is out to buy. */
    static List<Market.Stall> usefulStalls(Worker worker, long now) {
        Market.Shopper shopper = Market.today(worker.level(), worker.village()).shopper(worker.resident());
        return shopper == null || shopper.isDone() ? List.of()
                : openStalls(worker, now).filter(stall -> choose(worker, shopper, seller(worker, stall)) != null).toList();
    }

    @Override
    public boolean tick(Worker worker, long now) {
        Villager seller = seller(worker, stall);
        if (seller == null || stall.attendedUntil < now || stall.customer != worker.resident().id) {
            return false;
        }
        stall.servedUntil = now + 20;
        if (arrivedAt == 0) {
            if (!worker.isWithin(stall.place.before(), 1.2)) {
                worker.walkTo(stall.place.before(), 0);
                return now <= deadline;
            }
            worker.stopWalking();
            arrivedAt = now;
            visited.put(stall.resident, now);
        }
        worker.lookAt(stall.place.behind().above());
        lookAtCustomer(seller, worker.villager());
        Market market = Market.today(worker.level(), worker.village());
        Market.Shopper shopper = market.shopper(worker.resident());
        Choice interest = now == arrivedAt + 5 && shopper != null ? choose(worker, shopper, seller) : null;
        if (interest != null && !interest.asGift) {
            worker.hold(new ItemStack(Items.EMERALD, interest.ware.price()));
        }
        if (!done && now >= arrivedAt + TIME_TO_CHOOSE) {
            done = true;
            Choice choice = shopper == null ? null : choose(worker, shopper, seller);
            if (choice != null) {
                buy(worker, seller, market, shopper, choice);
            } else {
                Game.say(worker.villager(), SoundEvents.VILLAGER_AMBIENT);
            }
        }
        return now < arrivedAt + (bought ? TIME_TO_LEAVE : TIME_TO_CHOOSE + 10);
    }

    private void buy(Worker worker, Villager seller, Market market, Market.Shopper shopper, Choice choice) {
        ForSale ware = choice.ware;
        worker.hold(ItemStack.EMPTY);
        for (int i = 0; i < choice.portions && ware.sell(seller.getInventory(), worker.bag(), choice.asGift); i++) {
            bought = true;
            market.sold(choice.asGift ? 0 : ware.price());
            if (ware.isFood()) {
                shopper.foodWanted -= ware.nourishment();
            } else {
                shopper.toSpend -= ware.price();
                worker.household().addWare(ware.goods(), Market.day(worker.level()) + WEARS_OUT_AFTER + worker.villager().getRandom().nextInt(MORE_DAYS));
            }
            shopper.hadGift |= choice.asGift;
        }
        if (bought) {
            worker.data().setDirty();
            worker.hold(ware.goods().copy());
            Game.say(seller, SoundEvents.VILLAGER_YES);
            worker.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, seller.getX(), seller.getY() + 1.6, seller.getZ(), 4, 0.4, 0.3, 0.4, 0);
        }
    }

    @Override
    public void end(Worker worker, long now) {
        if (stall != null && stall.customer == worker.resident().id) {
            stall.customer = Resident.NONE;
            stall.servedUntil = 0;
        }
        stall = null;
        worker.hold(ItemStack.EMPTY);
        notBefore = now + (bought ? TIME_BETWEEN : TIME_BETWEEN_LOOKING);
    }

    private record Choice(ForSale ware, int portions, boolean asGift) {
    }

    /** What to buy from this seller: food if the family needs it, or else something nice they do not have yet. */
    private static @Nullable Choice choose(Worker worker, Market.Shopper shopper, Villager seller) {
        if (shopper.isDone()) {
            return null;
        }
        int purse = Goods.count(worker.bag(), stack -> stack.is(Items.EMERALD));
        List<ForSale> wares = ForSale.by(seller).stream().filter(ware -> Goods.hasRoom(worker.bag(), ware.goods())).toList();
        if (shopper.foodWanted > 0) {
            ForSale food = wares.stream().filter(ware -> ware.isFood() && ware.price() <= Math.max(purse, 1))
                    .max(Comparator.comparingDouble(ware -> (double) ware.nourishment() / ware.price())).orElse(null);
            if (food != null && purse >= food.price()) {
                int portions = Math.min(Game.dividedUp(shopper.foodWanted, food.nourishment()), purse / food.price());
                return new Choice(food, portions, false);
            }
            if (food != null && food.offer() == null && purse == 0 && !shopper.hadGift) {
                // Nobody in the village goes hungry: those who cannot pay get a little for free.
                ItemStack share = food.goods().copyWithCount(Game.dividedUp(food.goods().getCount(), GIFT_SHARE));
                return new Choice(new ForSale(share, food.price(), null), 1, true);
            }
        }
        List<ForSale> nice = wares.stream().filter(ware -> !ware.isFood() && ware.offer() != null && ware.price() <= Math.min(purse, shopper.toSpend)
                && !worker.household().usesWare(ware.goods().getItem())).toList();
        return nice.isEmpty() ? null : new Choice(nice.get(Math.floorMod(worker.villager().getId() + seller.getId(), nice.size())), 1, false);
    }

    private static @Nullable Villager seller(Worker worker, Market.Stall stall) {
        Resident seller = worker.village().resident(stall.resident);
        return seller != null && worker.level().getEntity(seller.entityId()) instanceof Villager villager && villager.isAlive() ? villager : null;
    }

    private static void lookAtCustomer(Villager seller, Villager customer) {
        seller.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(customer, true));
    }
}
