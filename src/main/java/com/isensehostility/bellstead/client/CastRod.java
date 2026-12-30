package com.isensehostility.bellstead.client;

//? if <26.1 {
/*import com.isensehostility.bellstead.Game;
import com.isensehostility.bellstead.mixin.client.ItemPropertiesAccessor;

import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;

// Shows the fishing rods of villagers without a line while it is in the water. The game itself only does that for players.
public final class CastRod {
    private CastRod() {
    }

    public static void register() {
        Identifier cast = Game.vanilla("cast");
        //? if >=1.21 {
        ItemPropertyFunction before = ItemProperties.getProperty(Items.FISHING_ROD.getDefaultInstance(), cast);
        //?} else {
        /^ItemPropertyFunction before = ItemProperties.getProperty(Items.FISHING_ROD, cast);
        ^///?}
        ClampedItemPropertyFunction now = (rod, level, holder, seed) ->
                holder instanceof Villager ? Game.isShownAsCast(rod) ? 1 : 0 : before == null ? 0 : before.call(rod, level, holder, seed);
        ItemPropertiesAccessor.bellstead$register(Items.FISHING_ROD, cast, now);
    }
}
*///?}
