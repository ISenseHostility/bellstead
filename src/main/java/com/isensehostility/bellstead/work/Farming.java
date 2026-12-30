package com.isensehostility.bellstead.work;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.platform.Platform;
import com.isensehostility.bellstead.village.Goods;
import com.isensehostility.bellstead.village.HouseScanner;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

/** Goes round the village's fields, harvesting what is ripe, replanting it, and sowing empty plots. */
final class Farming implements Task {
    static final Item TOOL = Items.IRON_HOE;
    private static final int LONGEST_SHIFT = 1200;
    private static final int BREAK = 400;
    private static final int TIME_PER_PLOT = 10;
    private static final int TIME_TO_WALK = 300;
    private static final int GIVE_UP_AFTER = 3;
    private static final int AVOID_PLOT_FOR = 6000;
    /** If there is no way to one plot, there will not be one to the rest of that field either. */
    private static final int SIZE_OF_FIELD = 6;
    private static final int FIELDS_TO_TRY = 4;
    private static final int MAX_DISTANCE = 48;
    /** Fields a player laid out are only worked right next to the farmer's own composter, as in the base game. */
    private static final int REACH_FROM_COMPOSTER = 4;
    /** More seeds than this are left on the field. */
    private static final int SEEDS_TO_KEEP = 64;

    private long restUntil;
    private long shiftEnds;
    private @Nullable BlockPos plot;
    private long deadline;
    private long doneAt;
    private int failures;
    private final Map<BlockPos, Long> outOfReach = new HashMap<>();

    @Override
    public Resident.Task kind() {
        return Resident.Task.FARMING;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        if (now < restUntil || !Config.villagersWork() || Goods.emptySlots(worker.bag()) == 0 || !worker.worksFields() && !worker.gathersForChild()
                || !Platform.mayChangeBlocks(worker.level(), worker.villager())) {
            return false;
        }
        outOfReach.values().removeIf(until -> until < now);
        failures = 0;
        if (!goToNextPlot(worker, now)) {
            restUntil = now + BREAK;
            return false;
        }
        shiftEnds = now + LONGEST_SHIFT;
        worker.hold(new ItemStack(TOOL));
        return true;
    }

    @Override
    public boolean tick(Worker worker, long now) {
        if (plot == null) {
            return false;
        }
        if (!worker.isWithin(plot, 1.6)) {
            doneAt = 0;
            if (now > deadline) {
                avoid(worker, plot, 1, now);
                return ++failures < GIVE_UP_AFTER && goToNextPlot(worker, now);
            }
            worker.walkTo(plot, 1);
            return true;
        }
        if (doneAt == 0) {
            doneAt = now + TIME_PER_PLOT;
            worker.lookAt(plot);
        }
        if (now < doneAt) {
            return true;
        }
        failures = 0;
        tend(worker, plot);
        return now < shiftEnds && Goods.emptySlots(worker.bag()) > 0 && goToNextPlot(worker, now);
    }

    @Override
    public void end(Worker worker, long now) {
        if (plot != null) {
            worker.village().unclaim(plot);
        }
        plot = null;
        restUntil = now + BREAK;
        worker.hold(ItemStack.EMPTY);
    }

    private boolean goToNextPlot(Worker worker, long now) {
        if (plot != null) {
            worker.village().unclaim(plot);
        }
        plot = nearestPlot(worker, now);
        for (int tries = 1; plot != null && !worker.canGetTo(plot, 1); tries++) {
            avoid(worker, plot, SIZE_OF_FIELD, now);
            plot = tries < FIELDS_TO_TRY ? nearestPlot(worker, now) : null;
        }
        if (plot == null) {
            return false;
        }
        deadline = now + TIME_TO_WALK;
        doneAt = 0;
        worker.stopWalking();
        worker.village().claim(plot, deadline + TIME_PER_PLOT);
        return true;
    }

    private void avoid(Worker worker, BlockPos plot, int size, long now) {
        outOfReach.put(plot, now + AVOID_PLOT_FOR);
        for (BlockPos farmland : worker.village().fields()) {
            if (farmland.above().closerThan(plot, size)) {
                outOfReach.put(farmland.above(), now + AVOID_PLOT_FOR);
            }
        }
    }

    private @Nullable BlockPos nearestPlot(Worker worker, long now) {
        BlockPos here = worker.villager().blockPosition();
        boolean hasSeeds = seeds(worker) != null;
        BlockPos nearest = null;
        int best = MAX_DISTANCE;
        for (BlockPos farmland : worker.village().fields()) {
            int distance = distance(here, farmland.above());
            if (distance < best && needsWork(worker, farmland, hasSeeds, now)) {
                nearest = farmland.above();
                best = distance;
            }
        }
        BlockPos composter = worker.workplace();
        if (composter != null) {
            for (BlockPos farmland : BlockPos.betweenClosed(composter.offset(-REACH_FROM_COMPOSTER, -2, -REACH_FROM_COMPOSTER),
                    composter.offset(REACH_FROM_COMPOSTER, 1, REACH_FROM_COMPOSTER))) {
                int distance = distance(here, farmland.above());
                if (distance < best && needsWork(worker, farmland, hasSeeds, now)) {
                    nearest = farmland.above();
                    best = distance;
                }
            }
        }
        return nearest;
    }

    private static int distance(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) + 2 * Math.abs(a.getY() - b.getY()) + Math.abs(a.getZ() - b.getZ());
    }

    private boolean needsWork(Worker worker, BlockPos farmland, boolean hasSeeds, long now) {
        ServerLevel level = worker.level();
        if (!level.isLoaded(farmland)) {
            return false;
        }
        BlockPos above = farmland.above();
        BlockState growing = level.getBlockState(above);
        return (isRipe(growing) || hasSeeds && growing.isAir()) && HouseScanner.isFarmland(level.getBlockState(farmland))
                && !worker.village().isClaimed(above, now) && !outOfReach.containsKey(above);
    }

    private static boolean isRipe(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
    }

    private static boolean isSeed(ItemStack stack) {
        return stack.is(ItemTags.VILLAGER_PLANTABLE_SEEDS) && stack.getItem() instanceof BlockItem seed && seed.getBlock() instanceof CropBlock;
    }

    private static @Nullable ItemStack seeds(Worker worker) {
        return Game.stacks(worker.bag()).stream().filter(Farming::isSeed).findFirst().orElse(null);
    }

    private static void tend(Worker worker, BlockPos pos) {
        ServerLevel level = worker.level();
        BlockState before = level.getBlockState(pos);
        BlockState planted = null;
        if (isRipe(before)) {
            List<ItemStack> harvest = Block.getDrops(before, level, pos, null, worker.villager(), ItemStack.EMPTY);
            level.destroyBlock(pos, false, worker.villager());
            // One seed goes straight back into the ground, so a field keeps growing what it was planted with.
            ItemStack seed = harvest.stream().filter(s -> s.getItem() instanceof BlockItem item && item.getBlock() == before.getBlock()).findFirst().orElse(null);
            if (seed != null) {
                seed.shrink(1);
                planted = before.getBlock().defaultBlockState();
            }
            for (ItemStack stack : harvest) {
                boolean enough = isSeed(stack) && !Goods.isFood(stack) && worker.bag().countItem(stack.getItem()) >= SEEDS_TO_KEEP;
                if (!enough) {
                    Block.popResource(level, pos, worker.bag().addItem(stack));
                }
            }
        }
        if (planted == null && level.getBlockState(pos).isAir()) {
            ItemStack seed = seeds(worker);
            if (seed != null) {
                planted = ((BlockItem) seed.getItem()).getBlock().defaultBlockState();
                worker.bag().removeItemType(seed.getItem(), 1);
            }
        }
        if (planted != null && planted.canSurvive(level, pos)) {
            level.setBlock(pos, planted, Block.UPDATE_ALL);
            level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(worker.villager(), planted));
            level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1, 1);
        }
    }
}
