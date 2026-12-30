package com.isensehostility.bellstead.village;

import com.isensehostility.bellstead.Bellstead;
import com.isensehostility.bellstead.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Word that goes round the village, and reaches any player who is there. */
final class News {
    private News() {
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable(Bellstead.MODID + ".news." + key, args);
    }

    static void tell(ServerLevel level, Village village, Component news) {
        if (Config.villageNews()) {
            Component line = text("line", village.name(), news).withStyle(ChatFormatting.GRAY);
            for (ServerPlayer player : level.players()) {
                if (isIn(village, player.blockPosition())) {
                    player.sendSystemMessage(line);
                }
            }
        }
    }

    static boolean isIn(Village village, BlockPos pos) {
        double dx = pos.getX() - village.center.getX();
        double dz = pos.getZ() - village.center.getZ();
        return dx * dx + dz * dz <= (double) Config.villageRadius() * Config.villageRadius();
    }
}
