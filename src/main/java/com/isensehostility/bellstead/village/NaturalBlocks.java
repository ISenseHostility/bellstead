package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Bellstead;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Tells what grew or was there all along from what someone made. Only the former may make way for a new house. */
final class NaturalBlocks {
    private static final TagKey<Block> GROUND = tag("natural_ground");
    private static final TagKey<Block> GROWTH = tag("natural_growth");

    private NaturalBlocks() {
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, Bellstead.id(name));
    }

    static boolean isGround(BlockState state) {
        return state.is(GROUND);
    }

    /** Plants, leaves and snow, or nothing at all. Leaves that someone placed stay where they are. */
    static boolean isGrowth(BlockState state) {
        return state.isAir() || state.is(GROWTH) && state.getFluidState().isEmpty()
                && !(state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT));
    }

    static boolean isNatural(BlockState state) {
        return isGround(state) || isGrowth(state);
    }
}
