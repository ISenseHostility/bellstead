package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.trade.PlayerTrades;
import com.isensehostility.bellstead.village.Bedside;
import com.isensehostility.bellstead.village.Deeds;
import com.isensehostility.bellstead.work.Tasks;
import com.isensehostility.bellstead.work.Watch;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ties trades with players to what the villager's family has and to what the village thinks of them, keeps villagers from getting
 * out of bed on the wrong side of a wall, and lets guards fight.
 */
@Mixin(Villager.class)
abstract class VillagerMixin {
    @Unique
    private @Nullable BlockPos bellstead$bed;

    // Runs whenever a player is about to see the trades, both on opening the screen and when they change while it is open.
    @Inject(method = "updateSpecialPrices", at = @At("HEAD"))
    private void bellstead$checkStock(Player player, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (self.level() instanceof ServerLevel level) {
            PlayerTrades.updateOffers(level, self);
        }
    }

    @Inject(method = "updateSpecialPrices", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/npc/villager/Villager;getPlayerReputation(Lnet/minecraft/world/entity/player/Player;)I"))
    private void bellstead$adjustPrices(Player player, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (self.level() instanceof ServerLevel level) {
            PlayerTrades.adjustPrices(level, self, player);
        }
    }

    @Inject(method = "onReputationEventFrom", at = @At("HEAD"))
    private void bellstead$rememberCure(ReputationEventType type, Entity source, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (type == ReputationEventType.ZOMBIE_VILLAGER_CURED && source instanceof ServerPlayer player && self.level() instanceof ServerLevel level) {
            Deeds.onCured(level, self, player);
        }
    }

    @Inject(method = "registerBrainGoals", at = @At("TAIL"))
    private void bellstead$teachGuards(Brain<Villager> brain, CallbackInfo ci) {
        Watch.addTo((Villager) (Object) this, brain);
    }

    @Inject(method = "restock", at = @At("HEAD"))
    private void bellstead$useUpMaterials(CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        if (self.level() instanceof ServerLevel level) {
            PlayerTrades.onRestock(level, self);
        }
    }

    @Inject(method = "stopSleeping", at = @At("HEAD"))
    private void bellstead$rememberBed(CallbackInfo ci) {
        bellstead$bed = ((Villager) (Object) this).getSleepingPos().orElse(null);
    }

    @Inject(method = "stopSleeping", at = @At("RETURN"))
    private void bellstead$getUpInside(CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        BlockPos bed = bellstead$bed;
        bellstead$bed = null;
        if (bed != null && self.level() instanceof ServerLevel level && level.hasChunkAt(bed)) {
            Vec3 better = Bedside.onThisSideOfTheWall(level, self, bed);
            if (better != null) {
                self.setPos(better);
            }
        }
    }

    /** Someone who was busy when the world was closed still holds the tool the mod gave them. */
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void bellstead$tidyUp(CallbackInfo ci) {
        Tasks.onLoaded((Villager) (Object) this);
    }

    /** Villagers cannot attack in the base game, not even without a weapon. */
    @Inject(method = "createAttributes", at = @At("RETURN"))
    private static void bellstead$canAttack(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
        cir.getReturnValue().add(Attributes.ATTACK_DAMAGE, 1);
    }
}
