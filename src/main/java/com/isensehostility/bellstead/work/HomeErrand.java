package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.village.Stores;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Walks home, opens the family's chest and does something with what is in it. */
abstract class HomeErrand implements Task {
    private static final int LONGEST_WALK = 1200;
    private static final int TIME_TO_OPEN = 12;
    private static final int TIME_TO_CLOSE = 24;
    private static final int RETRY_AFTER_FAILING = 2400;
    private static final int RETRY_AFTER_INTERRUPTION = 100;

    private long notBefore;
    private @Nullable BlockPos destination;
    private long deadline;
    private long openedAt;
    private boolean done;

    /** Whether there is a reason to go. The store is as it is now, before setting out. */
    abstract boolean isWorthGoing(Worker worker, Container store, long now);

    abstract void atHome(Worker worker, Container store, long now);

    /** How long to wait before going again. */
    abstract int timeBetween();

    boolean mayGo(long now) {
        return now >= notBefore;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (!mayGo(now)) {
            return false;
        }
        destination = Stores.position(worker.village(), worker.household());
        Container store = destination == null || !worker.level().isLoaded(destination) ? null : store(worker);
        if (store == null || !isWorthGoing(worker, store, now)) {
            return false;
        }
        deadline = now + LONGEST_WALK;
        openedAt = 0;
        done = false;
        return true;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        // The family may have moved, or got its first chest, since this villager set out.
        BlockPos place = Stores.position(worker.village(), worker.household());
        if (place == null || !place.equals(destination)) {
            return false;
        }
        if (openedAt == 0) {
            if (!worker.isWithin(place, 2)) {
                worker.walkTo(place, 1);
                return now <= deadline;
            }
            worker.stopWalking();
            openedAt = now;
            animateChest(worker.level(), place, true);
        }
        worker.lookAt(place);
        if (!done && now >= openedAt + TIME_TO_OPEN) {
            Container store = store(worker);
            if (store != null) {
                atHome(worker, store, now);
                // Belongings of a family without a chest are part of the village's own saved data.
                worker.data().setDirty();
            }
            done = true;
        }
        return now < openedAt + TIME_TO_CLOSE;
    }

    @Override
    public void end(Worker worker, long now) {
        if (openedAt != 0 && destination != null) {
            animateChest(worker.level(), destination, false);
        }
        // If there is no way home it takes a while to find out. But if something came up, they try again as soon as they can.
        notBefore = now + (done ? timeBetween() : now > deadline ? RETRY_AFTER_FAILING : RETRY_AFTER_INTERRUPTION);
    }

    static @Nullable Container store(Worker worker) {
        return Stores.of(worker.level(), worker.village(), worker.household());
    }

    private static void animateChest(ServerLevel level, BlockPos pos, boolean open) {
        BlockState state = level.getBlockState(pos);
        // If a player has it open the lid is up already, and should stay up.
        if (state.getBlock() instanceof ChestBlock chest && ChestBlockEntity.getOpenCount(level, pos) == 0) {
            level.blockEvent(pos, chest, 1, open ? 1 : 0);
            //? if >=26.1 {
            SoundEvent sound = open ? chest.getOpenChestSound() : chest.getCloseChestSound();
            //?} else {
            /*SoundEvent sound = open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE;
            *///?}
            level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
        }
    }
}
