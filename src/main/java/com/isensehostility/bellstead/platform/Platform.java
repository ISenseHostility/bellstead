package com.isensehostility.bellstead.platform;

import java.nio.file.Path;

import com.isensehostility.bellstead.Game;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

//? if fabric {
/*import net.fabricmc.loader.api.FabricLoader;
*///?} elif forge {
/*import net.minecraft.core.Direction;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.loading.FMLPaths;
*///?} else {
import net.minecraft.core.Direction;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
//?}

/** The few questions whose answer depends on the loader. Forge and NeoForge let other mods, such as those that protect land, have a say. */
public final class Platform {
    private Platform() {
    }

    public static Path configFolder() {
        //? if fabric {
        /*return FabricLoader.getInstance().getConfigDir();
        *///?} else {
        return FMLPaths.CONFIGDIR.get();
        //?}
    }

    /** Whether mobs may change blocks. */
    public static boolean mayChangeBlocks(ServerLevel level, @Nullable Entity who) {
        //? if fabric {
        /*return Game.mayMobsChangeBlocks(level);
        *///?} elif forge {
        /*return ForgeEventFactory.getMobGriefingEvent(level, who);
        *///?} else {
        return EventHooks.canEntityGrief(level, who);
        //?}
    }

    /** Whether this entity may remove the block that is here. */
    public static boolean mayBreak(ServerLevel level, BlockPos pos, LivingEntity who) {
        //? if fabric {
        /*return true;
        *///?} elif forge {
        /*return ForgeEventFactory.onEntityDestroyBlock(who, pos, level.getBlockState(pos));
        *///?} else {
        return EventHooks.onEntityDestroyBlock(who, pos, level.getBlockState(pos));
        //?}
    }

    /** Places a block, unless this entity may not do that here. */
    public static boolean place(ServerLevel level, BlockPos pos, BlockState state, int flags, Entity who) {
        //? if fabric {
        /*level.setBlock(pos, state, flags);
        return true;
        *///?} else {
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, pos);
        level.setBlock(pos, state, flags);
        //? if forge {
        /*if (ForgeEventFactory.onBlockPlace(who, before, Direction.UP)) {
            before.restore(true, false);
            return false;
        }
        *///?} else {
        if (EventHooks.onBlockPlace(who, before, Direction.UP)) {
            before.restore();
            return false;
        }
        //?}
        return true;
        //?}
    }
}
