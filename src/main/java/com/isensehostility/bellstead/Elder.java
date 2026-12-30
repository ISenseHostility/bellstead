package com.isensehostility.bellstead;

import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Tells players' games who has grown old, and grey. The village knows, but the one who draws them does not. This is a modifier that
 * changes nothing: the game sends those along by itself, and unlike data of our own it never gets in the way of other mods.
 */
public final class Elder {
    //? if >=1.20.5 {
    private static final AttributeModifier MARK = new AttributeModifier(Bellstead.id("elder"), 0, AttributeModifier.Operation.ADD_VALUE);
    //?} else {
    /*private static final AttributeModifier MARK = new AttributeModifier(java.util.UUID.fromString("8f1a5e0c-7f43-4a53-9d2b-1f5cf2c0a6b3"),
            Bellstead.MODID + ":elder", 0, AttributeModifier.Operation.ADDITION);
    *///?}

    private Elder() {
    }

    public static boolean is(Villager villager) {
        AttributeInstance health = villager.getAttribute(Attributes.MAX_HEALTH);
        //? if >=1.20.5 {
        return health != null && health.getModifier(MARK.id()) != null;
        //?} else {
        /*return health != null && health.getModifier(MARK.getId()) != null;
        *///?}
    }

    public static void set(Villager villager, boolean isElder) {
        AttributeInstance health = villager.getAttribute(Attributes.MAX_HEALTH);
        if (health == null || is(villager) == isElder) {
            return;
        }
        if (isElder) {
            health.addTransientModifier(MARK);
        } else {
            health.removeModifier(MARK);
        }
    }
}
