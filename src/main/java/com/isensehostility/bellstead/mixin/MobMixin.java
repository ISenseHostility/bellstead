package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keeps track of villagers who are infected or cured, which makes them a different entity. */
@Mixin(Mob.class)
abstract class MobMixin {
    // While both are still there.
    //? if >=1.21.3 {
    @ModifyArg(method = "convertTo(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/entity/ConversionParams;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/ConversionParams$AfterConversion;)Lnet/minecraft/world/entity/Mob;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ConversionParams$AfterConversion;finalizeConversion(Lnet/minecraft/world/entity/Mob;)V"))
    private Mob bellstead$convert(Mob after) {
    //?} else {
    /*@ModifyArg(method = "convertTo(Lnet/minecraft/world/entity/EntityType;Z)Lnet/minecraft/world/entity/Mob;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private Entity bellstead$convert(Entity after) {
    *///?}
        Hooks.onConversion((Mob) (Object) this, (Mob) after);
        return after;
    }
}
