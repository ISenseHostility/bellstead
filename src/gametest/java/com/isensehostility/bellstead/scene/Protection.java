package com.isensehostility.bellstead.scene;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;

//? if neoforge {
import java.util.function.Consumer;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
//?} elif forge {
/*import net.minecraftforge.event.level.BlockEvent;
*///?}

/** Stands in for a mod that does not let villagers build here. Fabric has no common way for mods to do that. */
public final class Protection {
    public static final boolean EXISTS = /*? if fabric {*//*false*//*?} else {*/true/*?}*/;

    /** How many blocks they tried to place. */
    public int refused;
    private final Stage stage;

    public Protection(Stage stage) {
        this.stage = stage;
    }

    private boolean refuses(Entity who, BlockPos pos) {
        if (who instanceof Villager && who.level() == stage.getLevel() && stage.getBounds().inflate(40).contains(pos.getX(), pos.getY(), pos.getZ())) {
            refused++;
            return true;
        }
        return false;
    }

    //? if neoforge {
    private final Consumer<BlockEvent.EntityPlaceEvent> listener = event -> {
        if (refuses(event.getEntity(), event.getPos())) {
            event.setCanceled(true);
        }
    };

    public void start() {
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, listener);
    }

    public void stop() {
        NeoForge.EVENT_BUS.unregister(listener);
    }
    //?} elif forge {
    /*//? if >=1.21.6 {
    private net.minecraftforge.eventbus.api.listener.EventListener listener;

    public void start() {
        listener = BlockEvent.EntityPlaceEvent.BUS.addListener((java.util.function.Predicate<BlockEvent.EntityPlaceEvent>) event -> refuses(event.getEntity(), event.getPos()));
    }

    public void stop() {
        BlockEvent.EntityPlaceEvent.BUS.removeListener(listener);
    }
    //?} else {
    /^private final java.util.function.Consumer<BlockEvent.EntityPlaceEvent> listener = event -> {
        if (refuses(event.getEntity(), event.getPos())) {
            event.setCanceled(true);
        }
    };

    public void start() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, BlockEvent.EntityPlaceEvent.class, listener);
    }

    public void stop() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener);
    }
    ^///?}
    *///?} else {
    /*public void start() {
    }

    public void stop() {
    }
    *///?}
}
