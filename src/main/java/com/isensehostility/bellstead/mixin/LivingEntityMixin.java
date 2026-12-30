package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Hooks;
import com.isensehostility.bellstead.village.Deeds;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Who hurts and kills whom, and who saves a village. */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @Shadow
    protected boolean dead;

    @Inject(method = "actuallyHurt", at = @At("RETURN"))
    //? if >=1.21.3 {
    private void bellstead$hurt(ServerLevel level, DamageSource source, float damage, CallbackInfo ci) {
    //?} else {
    /*private void bellstead$hurt(DamageSource source, float damage, CallbackInfo ci) {
    *///?}
        LivingEntity self = (LivingEntity) (Object) this;
        if (damage > 0) {
            Hooks.onHurt(self, source.getEntity());
        }
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void bellstead$die(DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!dead && !self.isRemoved()) {
            Hooks.onDeath(self, source.getEntity());
        }
    }

    /** The game makes everyone who helped to win a raid a hero of the village. */
    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"))
    private void bellstead$becomeHero(MobEffectInstance effect, @Nullable Entity source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player && effect.getEffect() == MobEffects.HERO_OF_THE_VILLAGE) {
            Deeds.onRaidWon(Game.level(player), player);
        }
    }
}
