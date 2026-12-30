package com.isensehostility.bellstead;

import com.isensehostility.bellstead.trade.PlayerTrades;
import com.isensehostility.bellstead.village.Deeds;
import com.isensehostility.bellstead.village.Reputation;
import com.isensehostility.bellstead.village.VillageManager;
import com.isensehostility.bellstead.village.VillagesData;
import com.isensehostility.bellstead.work.Stall;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.jspecify.annotations.Nullable;

/** Things that happen in the game and matter to villages. Called from the mixins, which are the same for every loader. */
public final class Hooks {
    /** How often to see if the settings have been edited. */
    private static final int SETTINGS_INTERVAL = 100;

    private Hooks() {
    }

    public static void onTick(ServerLevel level) {
        if (level.dimension() == Level.OVERWORLD && level.getGameTime() % SETTINGS_INTERVAL == 0) {
            Config.reload();
        }
        VillageManager.tick(level);
    }

    public static void onLeave(Entity entity) {
        if (entity.level() instanceof ServerLevel level && (entity instanceof Villager || entity instanceof ZombieVillager)) {
            VillageManager.onRemoved(level, entity);
        }
    }

    /** Called just before the old entity disappears. */
    public static void onConversion(Entity before, Entity after) {
        if (before.level() instanceof ServerLevel level) {
            if (before instanceof Villager && after instanceof ZombieVillager) {
                VillageManager.onConverted(level, before, after, false);
            } else if (before instanceof ZombieVillager && after instanceof Villager) {
                VillageManager.onConverted(level, before, after, true);
            }
        }
    }

    public static void onSpawnSet(@Nullable ServerLevel level, @Nullable BlockPos pos) {
        if (level != null && pos != null && level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof BedBlock) {
            VillageManager.onBedClaimedByPlayer(level, pos);
        }
    }

    /** Whether by placing something, tilling a field, or making a path. */
    public static void onBlockChangedByPlayer(ServerLevel level, BlockPos pos, BlockState now) {
        VillageManager.onGroundChangedByPlayer(level, pos);
        if (now.getBlock() instanceof BedBlock) {
            boolean isHead = now.getValue(BedBlock.PART) == BedPart.HEAD;
            VillageManager.onBedClaimedByPlayer(level, isHead ? pos : pos.relative(now.getValue(BedBlock.FACING)));
        }
    }

    /** Picking flowers and felling trees does not make it someone's land, but digging does. */
    public static void onBlockBroken(ServerLevel level, BlockPos pos, ServerPlayer player) {
        BlockState state = level.getBlockState(pos);
        Deeds.onBroken(level, pos, player);
        if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES) && !state.getCollisionShape(level, pos).isEmpty()) {
            VillageManager.onGroundChangedByPlayer(level, pos);
        }
    }

    public static void onHurt(LivingEntity victim, @Nullable Entity attacker) {
        if (victim.level() instanceof ServerLevel level && attacker instanceof LivingEntity living) {
            Deeds.onHurt(level, victim, living);
        }
    }

    public static void onDeath(LivingEntity victim, @Nullable Entity killer) {
        if (victim.level() instanceof ServerLevel level) {
            Deeds.onDeath(level, victim, killer instanceof LivingEntity living ? living : null);
        }
    }

    public static void onMenuOpened(ServerPlayer player, AbstractContainerMenu menu) {
        Deeds.onOpened(Game.level(player), player, menu);
    }

    public static void onMenuClosed(ServerPlayer player, AbstractContainerMenu menu) {
        Deeds.onClosed(Game.level(player), player, menu);
    }

    /** People who live off their fields watch where they step. */
    public static boolean isCareful(Level level, @Nullable Entity walker) {
        if (level instanceof ServerLevel server && walker instanceof Villager) {
            VillagesData data = VillagesData.get(server);
            return data != null && data.find(walker.getUUID()) != null;
        }
        return false;
    }

    /** Whether this farmer looks after the fields the way this mod does it, rather than like in the base game. */
    public static boolean worksFieldsOurWay(ServerLevel level, Villager farmer) {
        return Config.villagersWork() && VillagesData.participant(level, farmer) != null;
    }

    public static void onTrade(Villager villager, @Nullable Player player, MerchantOffer offer) {
        if (villager.level() instanceof ServerLevel level && player != null) {
            PlayerTrades.onTrade(level, villager, player, offer);
            Deeds.onTrade(level, villager, player);
        }
    }

    /** Sneaking and using an empty hand, which does nothing on villagers or bells in the base game. */
    private static boolean isAsking(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && player.isSecondaryUseActive() && player.getMainHandItem().isEmpty();
    }

    /** What comes of talking to someone, or null to leave it to the game. */
    public static @Nullable InteractionResult onTalk(Player player, Entity entity, InteractionHand hand) {
        Entity target = entity instanceof Stall stall ? stall.seller() : entity;
        if (!(target instanceof Villager villager) || player.isSpectator()) {
            return null;
        }
        if (isAsking(player, hand)) {
            if (player instanceof ServerPlayer asking) {
                VillageInfo.describeVillager(Game.level(asking), villager, asking.blockPosition()).forEach(asking::sendSystemMessage);
            }
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer customer && !villager.isBaby() && !player.isSecondaryUseActive()
                && Deeds.opinionOf(Game.level(customer), villager, customer) == Reputation.Level.HATED) {
            villager.setUnhappyCounter(40);
            villager.playSound(SoundEvents.VILLAGER_NO);
            Game.tell(customer, VillageInfo.text("reputation.no_trade", villager.getDisplayName()));
            return InteractionResult.CONSUME;
        }
        return null;
    }

    /** What comes of using a block, or null to leave it to the game. */
    public static @Nullable InteractionResult onUse(Player player, Level level, BlockPos pos, InteractionHand hand) {
        if (!isAsking(player, hand) || !(level.getBlockState(pos).getBlock() instanceof BellBlock)) {
            return null;
        }
        if (player instanceof ServerPlayer asking) {
            VillageInfo.describeVillageAt(Game.level(asking), pos, asking).forEach(asking::sendSystemMessage);
        }
        return InteractionResult.SUCCESS;
    }
}
