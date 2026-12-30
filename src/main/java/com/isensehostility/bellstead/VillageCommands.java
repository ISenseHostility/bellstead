package com.isensehostility.bellstead;

import java.util.List;

import com.isensehostility.bellstead.village.Village;
import com.isensehostility.bellstead.village.VillageManager;
import com.isensehostility.bellstead.village.VillagesData;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.villager.Villager;

/** {@code /villages}: everything sneak-clicking shows, for any village and without walking there. */
public final class VillageCommands {
    private static final SimpleCommandExceptionType NOT_A_VILLAGER = new SimpleCommandExceptionType(VillageInfo.text("command.not_a_villager"));
    private static final SimpleCommandExceptionType NO_VILLAGE = new SimpleCommandExceptionType(VillageInfo.text("village.none"));

    private VillageCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("villages")
                .executes(c -> send(c.getSource(), VillageInfo.describeVillage(c.getSource().getLevel(), here(c.getSource()), c.getSource().getPlayer())))
                .then(Commands.literal("list").executes(c -> list(c.getSource())))
                .then(Commands.literal("family").then(Commands.argument("villager", EntityArgument.entity()).executes(c -> {
                    if (!(EntityArgument.getEntity(c, "villager") instanceof Villager villager)) {
                        throw NOT_A_VILLAGER.create();
                    }
                    return send(c.getSource(), VillageInfo.describeVillager(c.getSource().getLevel(), villager, position(c.getSource())));
                })))
                .then(Commands.literal("refresh").requires(Game.operatorsOnly()).executes(c -> {
                    Village village = here(c.getSource());
                    VillageManager.refresh(c.getSource().getLevel(), village);
                    return send(c.getSource(), VillageInfo.describeVillage(c.getSource().getLevel(), village, c.getSource().getPlayer()));
                })));
    }

    private static BlockPos position(CommandSourceStack source) {
        return BlockPos.containing(source.getPosition());
    }

    private static Village here(CommandSourceStack source) throws CommandSyntaxException {
        VillagesData data = VillagesData.get(source.getLevel());
        Village village = data == null ? null : data.villageAt(position(source), Config.villageRadius());
        if (village == null) {
            throw NO_VILLAGE.create();
        }
        return village;
    }

    private static int list(CommandSourceStack source) throws CommandSyntaxException {
        VillagesData data = VillagesData.get(source.getLevel());
        if (data == null || data.villages().isEmpty()) {
            throw NO_VILLAGE.create();
        }
        return send(source, data.villages().stream().<Component>map(v -> VillageInfo.text("command.list_entry", v.name(),
                v.living().size(), v.center().getX(), v.center().getY(), v.center().getZ())).toList());
    }

    private static int send(CommandSourceStack source, List<Component> lines) {
        lines.forEach(line -> source.sendSuccess(() -> line, false));
        return lines.size();
    }
}
