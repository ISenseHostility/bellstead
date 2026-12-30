package com.isensehostility.bellstead.mixin;

//? if <26.1 {
/*import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// How likely it is that someone leaves behind what they hold. Newer versions tell.
@Mixin(Mob.class)
public interface MobAccessor {
    @Invoker("getEquipmentDropChance")
    float bellstead$getDropChance(EquipmentSlot slot);
}
*///?}
