package com.isensehostility.bellstead.platform;

//? if fabric {
/*import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.ModEntities;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.VillageCommands;
import com.isensehostility.bellstead.village.VillageManager;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

public final class FabricMain implements ModInitializer {
    @Override
    public void onInitialize() {
        Bellstead.start();
        ModEntities.register((id, type) -> Registry.register(BuiltInRegistries.ENTITY_TYPE, id, type));
        Jobs.register((id, profession) -> Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, id, profession));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> VillageCommands.register(dispatcher));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> VillageManager.reset());
    }
}
*///?}
