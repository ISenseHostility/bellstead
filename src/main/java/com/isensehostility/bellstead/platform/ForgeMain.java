package com.isensehostility.bellstead.platform;

//? if forge {
/*import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.VillageCommands;
import com.isensehostility.bellstead.client.BobberRenderer;
import com.isensehostility.bellstead.client.StallRenderer;
import com.isensehostility.bellstead.village.VillageManager;

import net.minecraft.core.registries.Registries;
//? if <1.21.6 {
/^import net.minecraftforge.common.MinecraftForge;
^///?}
import net.minecraftforge.api.distmarker.Dist;
//? if >=26.4 {
import com.isensehostility.bellstead.work.Bobber;
import com.isensehostility.bellstead.work.Stall;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
//?} else {
/^import net.minecraftforge.client.event.EntityRenderersEvent;
^///?}
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;

@Mod(Bellstead.MODID)
public final class ForgeMain {
    //? if >=1.21.6 {
    public ForgeMain(FMLJavaModLoadingContext context) {
        Bellstead.start();
        RegisterEvent.getBus(context.getModBusGroup()).addListener(ForgeMain::register);
        RegisterCommandsEvent.BUS.addListener(event -> VillageCommands.register(event.getDispatcher()));
        ServerStoppedEvent.BUS.addListener(event -> VillageManager.reset());
        if (FMLEnvironment.dist == Dist.CLIENT) {
            //? if >=26.4 {
            RegisterEvent.getBus(context.getModBusGroup()).addListener(Client::register);
            //?} else {
            /^EntityRenderersEvent.RegisterRenderers.BUS.addListener(Client::register);
            ^///?}
        }
    }
    //?} else {
    /^public ForgeMain() {
        Bellstead.start();
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        bus.addListener(ForgeMain::register);
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> VillageCommands.register(event.getDispatcher()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> VillageManager.reset());
        if (FMLEnvironment.dist == Dist.CLIENT) {
            bus.addListener(Client::register);
        }
    }
    ^///?}

    private static void register(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.ENTITY_TYPE)) {
            ModEntities.register((id, type) -> event.register(Registries.ENTITY_TYPE, id, () -> type));
        } else if (event.getRegistryKey().equals(Registries.VILLAGER_PROFESSION)) {
            Jobs.register((id, profession) -> event.register(Registries.VILLAGER_PROFESSION, id, () -> profession));
        }
    }

    // Apart, so that a server never gets to see what only exists in the client.
    private static final class Client {
        //? if >=26.4 {
        static void register(RegisterEvent event) {
            if (event.getRegistryKey().equals(ClientRegistries.ENTITY_RENDERER)) {
                event.register(ClientRegistries.ENTITY_RENDERER, ModEntities.BOBBER_ID, () -> (EntityRendererProvider<Bobber>) BobberRenderer::new);
                event.register(ClientRegistries.ENTITY_RENDERER, ModEntities.STALL_ID, () -> (EntityRendererProvider<Stall>) StallRenderer::new);
            }
        }
        //?} elif >=26.1 {
        /^static void register(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.BOBBER, BobberRenderer::new);
            event.registerEntityRenderer(ModEntities.STALL, StallRenderer::new);
        }
        ^///?} else {
        /^static void register(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.BOBBER, BobberRenderer::new);
            event.registerEntityRenderer(ModEntities.STALL, StallRenderer::new);
            com.isensehostility.bellstead.client.CastRod.register();
        }
        ^///?}
    }
}
*///?}
