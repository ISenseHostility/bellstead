package com.isensehostility.bellstead.mixin.client;

//? if >=26.1 {
import com.isensehostility.bellstead.client.VillagerLooks;

import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// What the renderer needs to know about a villager besides what the base game does.
@Mixin(VillagerRenderState.class)
abstract class VillagerRenderStateMixin implements VillagerLooks.Holder {
    @Unique
    private VillagerLooks.@Nullable Look bellstead$look;

    @Override
    public VillagerLooks.@Nullable Look bellstead$getLook() {
        return bellstead$look;
    }

    @Override
    public void bellstead$setLook(VillagerLooks.@Nullable Look look) {
        bellstead$look = look;
    }
}
//?}
