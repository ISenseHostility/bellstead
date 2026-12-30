package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes on what players pay to the villager's family. */
@Mixin(AbstractVillager.class)
abstract class AbstractVillagerMixin {
    @Inject(method = "notifyTrade", at = @At("TAIL"))
    private void bellstead$trade(MerchantOffer offer, CallbackInfo ci) {
        if ((Object) this instanceof Villager villager) {
            Hooks.onTrade(villager, villager.getTradingPlayer(), offer);
        }
    }
}
