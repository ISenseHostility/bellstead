package com.isensehostility.bellstead.mixin;

import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How much a villager has eaten. A child costs each parent 12. */
@Mixin(Villager.class)
public interface VillagerAccessor {
    @Accessor("foodLevel")
    int bellstead$getFoodLevel();

    @Accessor("foodLevel")
    void bellstead$setFoodLevel(int foodLevel);
}
