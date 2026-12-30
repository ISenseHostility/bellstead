package com.isensehostility.bellstead.work;

import java.util.List;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/** Walks to the water, casts a line, and waits for a bite, over and over. */
final class Fishing implements Task {
    static final Item TOOL = Items.FISHING_ROD;
    /** Looks like the vanilla rod with its line out, which that only does for players. */
    private static final int LONGEST_SHIFT = 2000;
    /** A moment to stroll about. */
    private static final int BREAK = 500;
    private static final int RETRY_WITHOUT_WATER = 6000;
    private static final int LONGEST_WALK = 900;
    private static final int TIME_TO_REACT = 15;
    private static final int TIME_TO_ADMIRE = 30;

    private enum Step {
        WALKING, READY, WAITING, BITE, CAUGHT
    }

    private long restUntil;
    private long shiftEnds;
    private @Nullable FishingSpot spot;
    private @Nullable Bobber bobber;
    private Step step = Step.WALKING;
    private long nextStepAt;

    @Override
    public Resident.Task kind() {
        return Resident.Task.FISHING;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        BlockPos barrel = worker.workplace();
        if (now < restUntil || barrel == null || !Config.villagersWork() || !worker.is(Jobs.FISHERMAN)
                || Goods.emptySlots(worker.bag()) == 0) {
            return false;
        }
        // Mostly go back to the same spot, but look for a new one every now and then.
        if (spot == null || !spot.isStillGood(worker.level()) || worker.village().isClaimed(spot.stand(), now)
                || worker.level().getRandom().nextInt(4) == 0) {
            spot = FishingSpot.find(worker, barrel, now);
        }
        if (spot == null) {
            restUntil = now + RETRY_WITHOUT_WATER;
            return false;
        }
        shiftEnds = now + LONGEST_WALK + LONGEST_SHIFT;
        worker.village().claim(spot.stand(), shiftEnds);
        go(Step.WALKING, now + LONGEST_WALK);
        worker.hold(new ItemStack(TOOL));
        return true;
    }

    private void go(Step next, long until) {
        step = next;
        nextStepAt = until;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        ServerLevel level = worker.level();
        RandomSource random = level.getRandom();
        if (spot == null) {
            return false;
        }
        if (step == Step.WALKING) {
            if (worker.isWithin(spot.stand(), 0.7)) {
                worker.stopWalking();
                shiftEnds = now + LONGEST_SHIFT;
                go(Step.READY, now + 20);
                return true;
            }
            worker.walkTo(spot.stand(), 0);
            if (now > nextStepAt) {
                spot = null;
                return false;
            }
            return true;
        }
        if (!worker.isWithin(spot.stand(), 1.5)) {
            // Pushed away, or went to pick something up.
            reelIn();
            worker.hold(new ItemStack(TOOL));
            go(Step.WALKING, now + LONGEST_WALK);
            return true;
        }
        worker.lookAt(spot.water());
        if (now < nextStepAt) {
            return step != Step.WAITING || bobber != null && bobber.isAlive() && spot.isStillGood(level);
        }
        switch (step) {
            case READY -> {
                if (now >= shiftEnds || !spot.isStillGood(level)) {
                    return false;
                }
                bobber = Bobber.cast(level, worker.villager(), spot.floatAt(level));
                ItemStack rod = new ItemStack(TOOL);
                Game.showAsCast(rod);
                worker.hold(rod);
                play(worker, SoundEvents.FISHING_BOBBER_THROW, 0.5F);
                int wait = Mth.nextInt(random, 120, 680);
                go(Step.WAITING, now + (level.isRainingAt(spot.water().above()) ? wait * 4 / 5 : wait));
            }
            case WAITING -> {
                if (bobber == null || !bobber.isAlive()) {
                    return false;
                }
                bobber.bite();
                go(Step.BITE, now + TIME_TO_REACT + random.nextInt(10));
            }
            case BITE -> {
                List<ItemStack> fish = rollCatch(worker);
                reelIn();
                play(worker, SoundEvents.FISHING_BOBBER_RETRIEVE, 1);
                worker.hold(fish.isEmpty() ? new ItemStack(TOOL) : fish.get(0).copyWithCount(1));
                for (ItemStack stack : fish) {
                    Block.popResource(level, worker.villager().blockPosition(), worker.bag().addItem(stack));
                }
                go(Step.CAUGHT, now + TIME_TO_ADMIRE);
            }
            case CAUGHT -> {
                if (Goods.emptySlots(worker.bag()) == 0) {
                    return false;
                }
                worker.hold(new ItemStack(TOOL));
                go(Step.READY, now + 10 + random.nextInt(30));
            }
            case WALKING -> throw new IllegalStateException();
        }
        return true;
    }

    @Override
    public void end(Worker worker, long now) {
        reelIn();
        worker.hold(ItemStack.EMPTY);
        if (spot != null) {
            worker.village().unclaim(spot.stand());
        }
        restUntil = now + BREAK;
    }

    private void reelIn() {
        if (bobber != null) {
            bobber.discard();
            bobber = null;
        }
    }

    /** Only fish: treasure stays something for players to find. */
    private List<ItemStack> rollCatch(Worker worker) {
        ServerLevel level = worker.level();
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, bobber == null ? worker.villager().position() : bobber.position())
                .withParameter(LootContextParams.TOOL, new ItemStack(TOOL))
                .withOptionalParameter(LootContextParams.THIS_ENTITY, bobber)
                .create(LootContextParamSets.FISHING);
        return Game.loot(level, BuiltInLootTables.FISHING_FISH).getRandomItems(params);
    }

    private static void play(Worker worker, SoundEvent sound, float volume) {
        worker.level().playSound(null, worker.villager().blockPosition(), sound, SoundSource.NEUTRAL, volume,
                0.4F / (worker.level().getRandom().nextFloat() * 0.4F + 0.8F));
    }
}
