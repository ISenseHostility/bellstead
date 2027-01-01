package com.isensehostility.bellstead.village;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.UnaryOperator;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Game;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;

import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Lets villages carry on that were saved by an older version of the game. The game brings everything of its own up to date, but it does
 * not know about the items and villagers in what this mod saves, nor where that is.
 */
final class OldSaves {
    private static final String VERSION = "DataVersion";
    private static final String DATA = "data";
    /** What the file was called before 26.1. */
    private static final String OLD_FILE = Bellstead.MODID + "_villages.dat";
    private static final String OLD_CONTENTS = "villages";

    private OldSaves() {
    }

    /** The villages of this dimension, or null if the game can read them by itself or there are none. */
    static @Nullable Dynamic<Tag> read(ServerLevel level) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        Path folder = DimensionType.getStorageFolder(level.dimension(), root).resolve(DATA);
        try {
            //? if >=26.1 {
            Path file = folder.resolve(Bellstead.MODID).resolve("villages.dat");
            if (!Files.exists(file)) {
                // The game has moved its own files to another folder, and left this one behind.
                Path before = level.dimension() == Level.OVERWORLD ? root : level.dimension() == Level.NETHER ? root.resolve("DIM-1")
                        : level.dimension() == Level.END ? root.resolve("DIM1") : DimensionType.getStorageFolder(level.dimension(), root);
                Path old = before.resolve(DATA).resolve(OLD_FILE);
                return Files.exists(old) ? update(level, old, true) : null;
            }
            return update(level, file, false);
            //?} else {
            /*Path file = folder.resolve(OLD_FILE);
            return Files.exists(file) ? update(level, file, true) : null;
            *///?}
        } catch (IOException | RuntimeException e) {
            Bellstead.LOGGER.error("Could not bring the villages of {} up to date", Game.idOf(level.dimension()), e);
            return null;
        }
    }

    private static @Nullable Dynamic<Tag> update(ServerLevel level, Path file, boolean isOldFile) throws IOException {
        Dynamic<Tag> saved = new Dynamic<>(NbtOps.INSTANCE, Game.read(file));
        int version = saved.get(VERSION).asInt(0);
        if (version >= Game.dataVersion()) {
            return null;
        }
        Dynamic<Tag> contents = saved.get(DATA).orElseEmptyMap();
        Dynamic<Tag> villages = isOldFile ? contents.get(OLD_CONTENTS).orElseEmptyMap() : contents;
        Bellstead.LOGGER.info("Carrying over the villages of {} from an older version of the game", Game.idOf(level.dimension()));
        return update(level.getServer().getFixerUpper(), villages, version, Game.dataVersion());
    }

    /** Brings everything in it up to date that belongs to the game. */
    static Dynamic<Tag> update(DataFixer fixer, Dynamic<Tag> villages, int from, int to) {
        UnaryOperator<Dynamic<?>> family = household -> household
                .update("carried", stacks -> each(stacks, stack -> fixer.update(References.ITEM_STACK, stack, from, to)))
                .update("wares", wares -> each(wares, ware -> ware.update("item", item -> fixer.update(References.ITEM_NAME, item, from, to))));
        return villages
                .update("villages", all -> each(all, village -> village.update("households", households -> each(households, family))))
                .update("journeys", all -> each(all, journey -> journey.update("household", family::apply)
                        .update("people", people -> each(people, person -> person.update("entity", entity -> villager(fixer, entity, from, to))))));
    }

    private static Dynamic<?> each(Dynamic<?> list, UnaryOperator<Dynamic<?>> change) {
        return list.createList(list.asStream().map(change));
    }

    /** They are saved without saying that they are villagers, but that is the first thing the game wants to know. */
    private static Dynamic<?> villager(DataFixer fixer, Dynamic<?> entity, int from, int to) {
        return fixer.update(References.ENTITY, entity.set("id", entity.createString("minecraft:villager")), from, to).remove("id");
    }
}
