package com.isensehostility.bellstead.mixin.client;

//? if <26.1 {
/*import com.isensehostility.bellstead.client.VillagerLooks;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Guards hold their weapon in their hand, so it should not also lie on their crossed arms.
@Mixin(CrossedArmsItemLayer.class)
abstract class CrossedArmsItemLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void bellstead$leaveOutWeapon(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity holder, float walked, float speed,
            float partialTicks, float age, float headYaw, float headPitch, CallbackInfo ci) {
        if (holder instanceof Villager villager && VillagerLooks.isArmed(villager)) {
            ci.cancel();
        }
    }
}
*///?}
