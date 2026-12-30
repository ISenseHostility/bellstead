package com.isensehostility.bellstead.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a mob is going, or whatever it was last asked to find a path to. */
@Mixin(PathNavigation.class)
public interface PathNavigationAccessor {
    @Accessor("targetPos")
    @Nullable BlockPos bellstead$getTarget();

    @Accessor("targetPos")
    void bellstead$setTarget(@Nullable BlockPos target);

    @Accessor("reachRange")
    int bellstead$getReachRange();

    @Accessor("reachRange")
    void bellstead$setReachRange(int reachRange);
}
