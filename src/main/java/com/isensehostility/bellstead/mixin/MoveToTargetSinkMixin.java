package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Config;
import com.isensehostility.bellstead.village.Building;
import com.isensehostility.bellstead.village.Village;
import com.isensehostility.bellstead.village.VillagesData;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Villagers only think so far ahead, and always look nearest to where they want to be first. Someone who lives upstairs could end up
 * right below their own bed. So if they do not see how to get there, they go to the stairs, and take it from there.
 */
@Mixin(MoveToTargetSink.class)
abstract class MoveToTargetSinkMixin {
    @Shadow
    private @Nullable Path path;

    // Right after the game has looked for a way there itself.
    @Inject(method = "tryComputePath", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/entity/ai/behavior/MoveToTargetSink;path:Lnet/minecraft/world/level/pathfinder/Path;"))
    private void bellstead$goByTheStairs(Mob body, WalkTarget walkTarget, long timestamp, CallbackInfoReturnable<Boolean> cir) {
        if (path != null && path.canReach() || !(body instanceof Villager) || !(body.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos target = walkTarget.getTarget().currentBlockPosition();
        VillagesData data = VillagesData.get(level);
        Village village = data == null ? null : data.villageAt(target, Config.villageRadius());
        BlockPos stairs = village == null ? null : Building.stairsTo(village, target);
        if (stairs == null || body.blockPosition().closerThan(stairs, 1.5)) {
            return;
        }
        Path pathToStairs = body.getNavigation().createPath(stairs, 0);
        if (pathToStairs != null && pathToStairs.canReach()) {
            path = pathToStairs;
        }
    }
}
