package com.isensehostility.bellstead.work;

import java.util.List;

import com.isensehostility.bellstead.village.Market;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Things villagers use, for when there is nobody to use them. */
public final class Props {
    private Props() {
    }

    public static Stall stall(ServerLevel level, Villager seller, BlockPos counter, Direction front, DyeColor color, List<ItemStack> goods) {
        Stall stall = Stall.setUp(level, seller, new Market.Place(counter, front), color, Blocks.OAK_FENCE.defaultBlockState());
        stall.show(goods);
        return stall;
    }

    public static void keep(Stall stall) {
        stall.keep(stall.level().getGameTime());
    }

    public static Bobber cast(ServerLevel level, Villager owner, Vec3 target) {
        return Bobber.cast(level, owner, target);
    }
}
