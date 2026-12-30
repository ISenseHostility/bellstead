package com.isensehostility.bellstead.platform;

//? if fabric {
/*import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.client.BobberRenderer;
import com.isensehostility.bellstead.client.StallRenderer;

import net.fabricmc.api.ClientModInitializer;
//? if >=26.4 {
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
//?} else {
/^import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
^///?}

public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        //? if >=26.4 {
        register(ModEntities.BOBBER_ID, BobberRenderer::new);
        register(ModEntities.STALL_ID, StallRenderer::new);
        //?} else {
        /^EntityRendererRegistry.register(ModEntities.BOBBER, BobberRenderer::new);
        EntityRendererRegistry.register(ModEntities.STALL, StallRenderer::new);
        ^///?}
        //? if <26.1 {
        /^com.isensehostility.bellstead.client.CastRod.register();
        ^///?}
    }

    //? if >=26.4 {
    private static <T extends net.minecraft.world.entity.Entity> void register(Identifier id, EntityRendererProvider<T> renderer) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, id, renderer);
    }
    //?}
}
*///?}
