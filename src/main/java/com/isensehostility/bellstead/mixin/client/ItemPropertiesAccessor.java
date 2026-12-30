package com.isensehostility.bellstead.mixin.client;

//? if <26.1 {
/*import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemProperties.class)
public interface ItemPropertiesAccessor {
    @Invoker("register")
    static void bellstead$register(Item item, Identifier property, ClampedItemPropertyFunction value) {
        throw new AssertionError();
    }
}
*///?}
