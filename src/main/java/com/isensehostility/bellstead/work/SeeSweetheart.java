package com.isensehostility.bellstead.work;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.village.Courtship;
import com.isensehostility.bellstead.village.Market;
import com.isensehostility.bellstead.village.Resident;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Brings a flower to the one they are seeing, and goes to a nice spot with them. Both villagers do this at the same time. */
final class SeeSweetheart implements Task {
    /** Only for show, like everything villagers hold. Nothing is picked or used up. */
    private static final Item[] FLOWERS = { Items.POPPY, Items.DANDELION, Items.CORNFLOWER, Items.OXEYE_DAISY, Items.ALLIUM, Items.AZURE_BLUET };
    private static final double FARTHEST = 64;
    private static final double TOGETHER = 3;
    private static final double AT_THE_SPOT = 4;
    private static final float SPEED = 0.5F;
    private static final int TIME_TO_ACCEPT = 60;
    private static final int TIME_FOR_FLOWER = 50;
    private static final int LONGEST_WALK_TO_SPOT = 300;
    private static final int TIME_TOGETHER = 240;
    private static final int TIME_BETWEEN_HEARTS = 40;
    private static final int LONGEST = 1200;
    private static final int RETRY = 200;
    private static final int RETRY_WHEN_UNREACHABLE = 1200;

    private long notBefore;
    private @Nullable Courtship courtship;
    private Courtship.@Nullable Meeting meeting;
    private @Nullable Villager other;

    @Override
    public Resident.Task kind() {
        return Resident.Task.SEEING_SWEETHEART;
    }

    @Override
    public boolean begin(Worker worker, long now) {
        Courtship seeing = Config.villagersCourt() ? worker.village().courtshipOf(worker.resident()) : null;
        if (seeing == null || seeing.haveMetOn(Market.day(worker.level()))) {
            return false;
        }
        Resident sweetheart = worker.village().resident(seeing.other(worker.resident()));
        if (sweetheart == null || !(worker.level().getEntity(sweetheart.entityId()) instanceof Villager villager) || !villager.isAlive()) {
            return false;
        }
        if (seeing.meeting != null && now > seeing.meeting.since + LONGEST) {
            // They were unloaded halfway, for example because the last player went away.
            seeing.meeting = null;
        }
        if (seeing.meeting != null) {
            // Asked out. If it is their own idea from before, that one came to nothing.
            if (seeing.meeting.host == worker.resident().id || seeing.meeting.accepted) {
                return false;
            }
            seeing.meeting.accepted = true;
        } else if (now < notBefore || !isFree(worker, sweetheart, villager)) {
            return false;
        } else if (!worker.canGetTo(villager.blockPosition(), 2)) {
            notBefore = now + RETRY_WHEN_UNREACHABLE;
            return false;
        } else {
            Item flower = FLOWERS[Math.floorMod(worker.resident().id * 31 + (int) Market.day(worker.level()), FLOWERS.length)];
            seeing.meeting = new Courtship.Meeting(worker.resident(), new ItemStack(flower), now);
            worker.hold(seeing.meeting.flower.copy());
        }
        courtship = seeing;
        meeting = seeing.meeting;
        other = villager;
        return true;
    }

    private static boolean isFree(Worker worker, Resident sweetheart, Villager villager) {
        Worker them = Worker.of(worker.level(), villager);
        return them != null && sweetheart.task() == null && !them.isHelpingOut() && villager.getBrain().isActive(Activity.IDLE)
                && !villager.isTrading() && !villager.isSleeping() && villager.closerThan(worker.villager(), FARTHEST);
    }

    @Override
    public boolean tick(Worker worker, long now) {
        // The other one stopping, for whatever reason, takes the meeting away.
        if (courtship == null || meeting == null || other == null || courtship.meeting != meeting || !other.isAlive() || now > meeting.since + LONGEST) {
            return false;
        }
        if (!meeting.accepted) {
            return now <= meeting.since + TIME_TO_ACCEPT;
        }
        boolean isHost = meeting.host == worker.resident().id;
        if (meeting.metAt == 0) {
            meet(worker, isHost, now);
        } else if (now < meeting.metAt + TIME_FOR_FLOWER) {
            worker.stopWalking();
            BehaviorUtils.lookAtEntity(worker.villager(), other);
        } else if (meeting.thereSince == 0) {
            goToSpot(worker, isHost, now);
        } else {
            BehaviorUtils.lookAtEntity(worker.villager(), other);
            if (worker.villager().distanceTo(other) > TOGETHER) {
                BehaviorUtils.setWalkAndLookTargetMemories(worker.villager(), other, SPEED, 2);
            }
            if ((now - meeting.thereSince) % TIME_BETWEEN_HEARTS == (isHost ? 0 : TIME_BETWEEN_HEARTS / 2)) {
                hearts(worker, worker.villager());
            }
            return now < meeting.thereSince + TIME_TOGETHER;
        }
        return true;
    }

    /** Both walk up to each other, and the one who had the idea hands over the flower. */
    private void meet(Worker worker, boolean isHost, long now) {
        if (worker.villager().distanceTo(other) > TOGETHER) {
            BehaviorUtils.lookAtEntity(worker.villager(), other);
            worker.walkTo(other.blockPosition(), 1);
        } else if (isHost) {
            worker.stopWalking();
            meeting.metAt = now;
            meeting.spot = niceSpot(worker);
            worker.hold(ItemStack.EMPTY);
            Worker them = Worker.of(worker.level(), other);
            if (them != null) {
                them.hold(meeting.flower.copy());
            }
            hearts(worker, other);
        }
    }

    private void goToSpot(Worker worker, boolean isHost, long now) {
        BlockPos spot = meeting.spot;
        boolean isTakingTooLong = now > meeting.metAt + TIME_FOR_FLOWER + LONGEST_WALK_TO_SPOT;
        if (spot != null && !isTakingTooLong) {
            worker.walkTo(spot, isHost ? 0 : 1);
        }
        if (isHost && (spot == null || isTakingTooLong || worker.isWithin(spot, AT_THE_SPOT) && other.distanceTo(worker.villager()) <= AT_THE_SPOT)) {
            meeting.thereSince = now;
        }
    }

    /** Under the open sky, on grass, among flowers if there are any. */
    private static @Nullable BlockPos niceSpot(Worker worker) {
        Vec3 found = LandRandomPos.getPos(worker.villager(), 12, 4, pos -> niceness(worker, pos));
        BlockPos spot = found == null ? null : BlockPos.containing(found);
        return spot == null || niceness(worker, spot) <= 0 || !worker.canGetTo(spot, 0) ? null : spot;
    }

    private static double niceness(Worker worker, BlockPos pos) {
        var ground = worker.level().getBlockState(pos.below());
        if (!worker.level().canSeeSky(pos) || ground.is(Blocks.FARMLAND) || !worker.level().getFluidState(pos).isEmpty()) {
            return -1;
        }
        long flowers = BlockPos.betweenClosedStream(pos.offset(-2, -1, -2), pos.offset(2, 1, 2))
                .filter(near -> worker.level().getBlockState(near).is(BlockTags.FLOWERS)).count();
        return 1 + (ground.is(Blocks.GRASS_BLOCK) ? 2 : 0) + Math.min(flowers, 5);
    }

    private static void hearts(Worker worker, Villager villager) {
        worker.level().broadcastEntityEvent(villager, EntityEvent.LOVE_HEARTS);
    }

    @Override
    public void end(Worker worker, long now) {
        worker.hold(ItemStack.EMPTY);
        // Whoever stops first ends it for both. Being called away halfway still counts as having seen each other.
        if (courtship != null && meeting != null && courtship.meeting == meeting) {
            courtship.meeting = null;
            if (meeting.thereSince != 0) {
                worker.village().haveMet(courtship, Market.day(worker.level()));
                worker.data().setDirty();
            }
        }
        courtship = null;
        meeting = null;
        other = null;
        notBefore = now + RETRY;
    }
}
