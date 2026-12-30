package com.isensehostility.bellstead.mixin.client;

import com.isensehostility.bellstead.client.VillagerLooks;

import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if >=26.1 {
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
//?}

/** Lets villagers go grey, and guards hold their weapon. */
@Mixin(VillagerRenderer.class)
//? if >=26.1 {
abstract class VillagerRendererMixin extends MobRenderer<Villager, VillagerRenderState, VillagerModel> {
    private VillagerRendererMixin(EntityRendererProvider.Context context, VillagerModel model, float shadow) {
//?} else {
/*abstract class VillagerRendererMixin extends MobRenderer<Villager, VillagerModel<Villager>> {
    private VillagerRendererMixin(EntityRendererProvider.Context context, VillagerModel<Villager> model, float shadow) {
*///?}
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bellstead$addLooks(CallbackInfo ci) {
        addLayer(new VillagerLooks(this));
    }

    //? if >=26.1 {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/npc/villager/Villager;Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;F)V", at = @At("TAIL"))
    private void bellstead$extractLooks(Villager villager, VillagerRenderState state, float partialTicks, CallbackInfo ci) {
        VillagerLooks.extract(villager, state, partialTicks);
    }
    //?}
}
