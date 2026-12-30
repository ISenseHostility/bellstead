package com.isensehostility.bellstead.scene;

import java.util.List;

import com.isensehostility.bellstead.Elder;
import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.Jobs;
import com.isensehostility.bellstead.work.Bobber;
import com.isensehostility.bellstead.work.Props;
import com.isensehostility.bellstead.work.Stall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Everything the mod draws, side by side, to look at in a real game. Whoever joins is put in front of it. */
public final class Picture {
    private static final boolean IS_ON = Boolean.getBoolean("bellstead.picture");
    /** On top of the ground of a flat world. */
    private static final BlockPos CORNER = new BlockPos(0, -60, 0);
    private static final Vec3 CAMERA = new Vec3(6.5, -57.8, 10);
    private static final long AFTERNOON = 9000;

    private static Stage stage;
    private static Stall stall;
    private static Stall sideways;
    private static Villager fisherman;
    private static Bobber bobber;

    private Picture() {
    }

    public static boolean isOn() {
        return IS_ON;
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level.players().isEmpty()) {
            return;
        }
        if (stage == null) {
            setUp(level);
        }
        stage.setTime(AFTERNOON);
        Props.keep(stall);
        Props.keep(sideways);
        if (bobber == null || !bobber.isAlive()) {
            bobber = Props.cast(level, fisherman, stage.absoluteVec(new Vec3(13.8, -0.12, 5)));
        }
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator()) {
                player.setGameMode(GameType.SPECTATOR);
            }
            if (player.position().distanceToSqr(CAMERA) > 0.01) {
                player.connection.teleport(CAMERA.x, CAMERA.y, CAMERA.z, 180, 12);
            }
        }
    }

    private static void setUp(ServerLevel level) {
        stage = new Stage(level, CORNER);
        BlockPos.betweenClosed(12, -1, 4, 15, -1, 6).forEach(pos -> stage.setBlock(pos.immutable(), Blocks.WATER));
        stall = Props.stall(level, someone(2, 1, Jobs.FARMER), stage.absolutePos(new BlockPos(2, 0, 2)), Direction.SOUTH, DyeColor.RED,
                List.of(new ItemStack(Items.BREAD), new ItemStack(Items.CARROT), new ItemStack(Items.IRON_AXE)));
        sideways = Props.stall(level, someone(-1, 3, Jobs.ARMORER), stage.absolutePos(new BlockPos(0, 0, 3)), Direction.EAST, DyeColor.BLUE,
                List.of(new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.COD)));
        Villager guard = someone(5, 2, Jobs.GUARD);
        guard.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        Villager fighter = someone(7, 2, Jobs.GUARD);
        fighter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_SWORD));
        fighter.setAggressive(true);
        Elder.set(someone(9, 2, Jobs.FARMER), true);
        someone(10, 2, Jobs.FARMER);
        fisherman = someone(13, 2, Jobs.FISHERMAN);
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        Game.showAsCast(rod);
        fisherman.setItemInHand(InteractionHand.MAIN_HAND, rod);
    }

    private static Villager someone(int x, int z, ResourceKey<VillagerProfession> job) {
        Villager villager = stage.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(x, 0, z));
        Jobs.set(villager, job, 2);
        return villager;
    }
}
