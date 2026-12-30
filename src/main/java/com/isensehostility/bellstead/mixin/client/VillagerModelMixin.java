package com.isensehostility.bellstead.mixin.client;

import com.isensehostility.bellstead.client.VillagerLooks;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.npc.VillagerModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if >=26.1 {
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
//?} else {
/*import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
*///?}

/** Hides the crossed arms of villagers who are shown with their arms free. */
@Mixin(VillagerModel.class)
abstract class VillagerModelMixin {
    //? if >=26.1 {
    @Shadow
    @Final
    private ModelPart arms;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V", at = @At("TAIL"))
    private void bellstead$uncrossArms(VillagerRenderState state, CallbackInfo ci) {
        arms.visible = !VillagerLooks.isArmed(state);
    }
    //?} else {
    /*@Shadow
    @Final
    private ModelPart root;

    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void bellstead$uncrossArms(Entity entity, float walked, float speed, float age, float headYaw, float headPitch, CallbackInfo ci) {
        root.getChild("arms").visible = !(entity instanceof Villager villager && VillagerLooks.isArmed(villager));
    }
    *///?}
}
