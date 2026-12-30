package com.isensehostility.bellstead.mixin;

import java.util.function.Predicate;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.TradeWithVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Villagers with a market sell their food there, rather than throwing half of it at whoever they talk to. */
@Mixin(TradeWithVillager.class)
abstract class TradeWithVillagerMixin {
    @Inject(method = "throwHalfStack", at = @At("HEAD"), cancellable = true)
    //? if >=26.3 {
    private static void bellstead$keepGoods(Villager villager, Predicate<ItemStack> predicate, LivingEntity target, CallbackInfo ci) {
    //?} else {
    /*private static void bellstead$keepGoods(Villager villager, java.util.Set<net.minecraft.world.item.Item> goods, LivingEntity target, CallbackInfo ci) {
    *///?}
        if (Config.villagersTrade() && villager.level() instanceof ServerLevel level && VillagesData.participant(level, villager) != null) {
            ci.cancel();
        }
    }
}
