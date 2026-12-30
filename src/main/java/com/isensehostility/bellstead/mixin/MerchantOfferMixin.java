package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.trade.PlayerTrades;

import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Crosses out trades the villager's family cannot keep, without touching how often they have been used. */
@Mixin(MerchantOffer.class)
abstract class MerchantOfferMixin implements PlayerTrades.Limited {
    @Unique
    private boolean bellstead$unavailable;

    @Override
    public void bellstead$setUnavailable(boolean unavailable) {
        bellstead$unavailable = unavailable;
    }

    @Override
    public boolean bellstead$isUnavailable() {
        return bellstead$unavailable;
    }

    //? if >=1.20.5 {
    // What players get to see is a copy.
    @Inject(method = "copy", at = @At("RETURN"))
    private void bellstead$copyUnavailable(CallbackInfoReturnable<MerchantOffer> cir) {
        ((PlayerTrades.Limited) cir.getReturnValue()).bellstead$setUnavailable(bellstead$unavailable);
    }
    //?}

    @Inject(method = "isOutOfStock", at = @At("HEAD"), cancellable = true)
    private void bellstead$orUnavailable(CallbackInfoReturnable<Boolean> cir) {
        if (bellstead$unavailable) {
            cir.setReturnValue(true);
        }
    }
}
