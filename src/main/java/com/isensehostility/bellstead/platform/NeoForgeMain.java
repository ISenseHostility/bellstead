package com.isensehostility.bellstead.platform;

//? if neoforge {
import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.VillageCommands;
import com.isensehostility.bellstead.client.BobberRenderer;
import com.isensehostility.bellstead.client.StallRenderer;
import com.isensehostility.bellstead.village.VillageManager;

import net.minecraft.core.registries.Registries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
//? if >=26.4 {
/*import com.isensehostility.bellstead.work.Bobber;
import com.isensehostility.bellstead.work.Stall;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
*///?} else {
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
//?}
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(Bellstead.MODID)
public final class NeoForgeMain {
    public NeoForgeMain(IEventBus modBus) {
        Bellstead.start();
        //? if >=26.3 {
        OldWorlds.start();
        //?}
        modBus.addListener((RegisterEvent event) -> {
            if (event.getRegistryKey() == Registries.ENTITY_TYPE) {
                ModEntities.register((id, type) -> event.register(Registries.ENTITY_TYPE, id, () -> type));
            } else if (event.getRegistryKey() == Registries.VILLAGER_PROFESSION) {
                Jobs.register((id, profession) -> event.register(Registries.VILLAGER_PROFESSION, id, () -> profession));
                //? if >=26.3 {
                OldWorlds.keepGuards();
                //?}
            }
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> VillageCommands.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> VillageManager.reset());
    }

    @Mod(value = Bellstead.MODID, dist = Dist.CLIENT)
    public static final class Client {
        public Client(IEventBus modBus) {
            //? if >=26.4 {
            /*modBus.addListener((RegisterEvent event) -> {
                if (event.getRegistryKey() == ClientRegistries.ENTITY_RENDERER) {
                    event.register(ClientRegistries.ENTITY_RENDERER, ModEntities.BOBBER_ID, () -> (EntityRendererProvider<Bobber>) BobberRenderer::new);
                    event.register(ClientRegistries.ENTITY_RENDERER, ModEntities.STALL_ID, () -> (EntityRendererProvider<Stall>) StallRenderer::new);
                }
            });
            *///?} elif >=26.1 {
            modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
                event.registerEntityRenderer(ModEntities.BOBBER, BobberRenderer::new);
                event.registerEntityRenderer(ModEntities.STALL, StallRenderer::new);
            });
            //?} else {
            /*modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
                event.registerEntityRenderer(ModEntities.BOBBER, BobberRenderer::new);
                event.registerEntityRenderer(ModEntities.STALL, StallRenderer::new);
                com.isensehostility.bellstead.client.CastRod.register();
            });
            *///?}
        }
    }
}
//?}
