package com.isensehostility.bellstead.platform;

//? if neoforge && >=26.3 {
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.isensehostility.bellstead.Bellstead;
import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

/** Lets villages carry on that were saved by version 0.7.0 or older, when the mod was still called Dynamic Villages. */
final class OldWorlds {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OLD_ID = "dynamicvillages";
    private static final String FILE = "villages.dat";

    private OldWorlds() {
    }

    static void start() {
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                carryOver(level);
            }
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof Villager villager && !event.getLevel().isClientSide()) {
                // Guards get the same again under the new name.
                for (var attribute : List.of(Attributes.MAX_HEALTH, Attributes.ARMOR)) {
                    villager.getAttribute(attribute).removeModifier(old("guard"));
                }
            }
        });
    }

    static void keepGuards() {
        BuiltInRegistries.VILLAGER_PROFESSION.addAlias(old("guard"), Bellstead.id("guard"));
    }

    private static Identifier old(String path) {
        return Identifier.fromNamespaceAndPath(OLD_ID, path);
    }

    private static void carryOver(ServerLevel level) {
        Path data = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("data");
        Path before = data.resolve(OLD_ID).resolve(FILE);
        Path now = data.resolve(Bellstead.MODID).resolve(FILE);
        if (Files.exists(before) && !Files.exists(now)) {
            try {
                Files.createDirectories(now.getParent());
                Files.copy(before, now);
                LOGGER.info("Carried over the villages of {} from Dynamic Villages", level.dimension().identifier());
            } catch (IOException e) {
                LOGGER.error("Could not carry over the villages of {} from Dynamic Villages", level.dimension().identifier(), e);
            }
        }
    }
}
//?}
