package com.isensehostility.bellstead.work;

import java.util.List;
import java.util.Map;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Puts up a stall near the bell and waits behind it for customers. */
final class KeepStall implements Task {
    private static final int PLACES_TO_TRY = 4;
    private static final int LONGEST_WALK = 1000;
    /** Sellers who do their own shopping stay at least this long before they go and buy something. */
    private static final int PATIENCE = 200;
    private static final int LENGTH_OF_BREAK = 60;
    private static final int RETRY_AFTER_FAILING = 400;
    /** A customer can count on the seller being there for this long. */
    private static final int ATTENTION = 5;
    private static final double SPEED = 0.35;
    private static final DyeColor[] COLORS = { DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.YELLOW, DyeColor.ORANGE, DyeColor.CYAN,
            DyeColor.PURPLE, DyeColor.PINK };
    /** Which fence goes with which clothes. */
    private static final Map<String, Block> WOOD = Map.of("savanna", Blocks.ACACIA_FENCE, "snow", Blocks.SPRUCE_FENCE, "taiga", Blocks.SPRUCE_FENCE,
            "jungle", Blocks.JUNGLE_FENCE, "swamp", Blocks.MANGROVE_FENCE, "desert", Blocks.BIRCH_FENCE);

    private Market.@Nullable Place place;
    private Market.@Nullable Stall stall;
    private @Nullable Stall counter;
    private long notBefore;
    private long deadline;
    private long openedAt;

    @Override
    public Resident.Task kind() {
        return Resident.Task.SELLING;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (now < notBefore || !Config.villagersTrade() || !isOpen(worker) || !GetReadyForMarket.isReady(worker)
                || !GoToMarket.isThere(worker)) {
            return false;
        }
        Market market = market(worker);
        if (!market.mayOpenStall(worker.resident(), worker.village().living().size())) {
            return false;
        }
        if (ForSale.by(worker.villager()).isEmpty()) {
            close(worker);
            return false;
        }
        stall = market.stallOf(worker.resident());
        place = stall != null ? stall.place : StallPlaces.find(worker.level(), worker.village(), market, PLACES_TO_TRY).stream()
                .filter(p -> worker.canGetTo(p.behind(), 0)).findFirst().orElse(null);
        if (place == null) {
            // There may simply be no room around this bell.
            market.stopsSelling(worker.resident());
            return false;
        }
        if (stall == null) {
            stall = market.openStall(worker.resident(), place);
        }
        deadline = now + LONGEST_WALK;
        return true;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        if (!isOpen(worker) || market(worker).stallOf(worker.resident()) != stall) {
            return false;
        }
        Villager villager = worker.villager();
        BlockPos behind = place.behind();
        if (!worker.isWithin(behind, 0.8)) {
            worker.walkTo(behind, 0);
            return now <= deadline;
        }
        worker.stopWalking();
        deadline = now + LONGEST_WALK;
        if (!worker.isWithin(behind, 0.2)) {
            Vec3 middle = Vec3.atBottomCenterOf(behind);
            villager.getMoveControl().setWantedPosition(middle.x, villager.getY(), middle.z, SPEED);
        }
        if (counter == null || counter.isRemoved()) {
            counter = Stall.setUp(worker.level(), villager, place, COLORS[stall.number % COLORS.length], wood(villager));
        }
        if (openedAt == 0) {
            openedAt = now;
        }
        counter.keep(now);
        stall.attendedUntil = now + ATTENTION;
        boolean isServing = now <= stall.servedUntil;
        if (!isServing) {
            worker.lookAt(place.before().above());
        }
        if (now % 20 != 0) {
            return true;
        }
        List<ForSale> wares = ForSale.by(villager);
        if (wares.isEmpty()) {
            close(worker);
            return false;
        }
        counter.show(wares.stream().map(ware -> display(ware, worker)).limit(Stall.GOODS_SHOWN).toList());
        return isServing || now - openedAt < PATIENCE || Shop.usefulStalls(worker, now).isEmpty();
    }

    /** One item for made goods, or however many there are for the seller's own produce. */
    private static ItemStack display(ForSale ware, Worker worker) {
        ItemStack goods = ware.goods();
        return ware.offer() != null ? goods : goods.copyWithCount(Math.min(goods.getMaxStackSize(), Goods.count(worker.bag(), s -> s.is(goods.getItem()))));
    }

    @Override
    public void end(Worker worker, long now) {
        boolean arrived = counter != null && !counter.isRemoved();
        if (stall != null) {
            stall.attendedUntil = 0;
        }
        if (!isOpen(worker)) {
            close(worker);
        } else if (!arrived) {
            market(worker).stopsSelling(worker.resident());
        }
        notBefore = now + (arrived ? LENGTH_OF_BREAK : RETRY_AFTER_FAILING);
        stall = null;
        openedAt = 0;
    }

    private void close(Worker worker) {
        market(worker).stopsSelling(worker.resident());
        if (counter != null && !counter.isRemoved()) {
            counter.takeDown();
        }
        counter = null;
    }

    static boolean isOpen(Worker worker) {
        return Market.timeOfDay(worker.level()) < Market.CLOSES;
    }

    private static Market market(Worker worker) {
        return Market.today(worker.level(), worker.village());
    }

    private static BlockState wood(Villager villager) {
        return WOOD.entrySet().stream().filter(entry -> Jobs.clothes(villager).is(Game.vanilla(entry.getKey()))).map(Map.Entry::getValue).findFirst()
                .orElse(Blocks.OAK_FENCE).defaultBlockState();
    }
}
