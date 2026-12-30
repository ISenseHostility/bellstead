package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notices what players dig up, build, and till, because villagers never build there. Also lets them ask about a village at its bell. */
@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin {
    @Shadow
    @Final
    protected ServerPlayer player;

    @Shadow
    protected ServerLevel level;

    @Unique
    private @Nullable BlockState bellstead$clicked;

    @Unique
    private @Nullable BlockState bellstead$nextToIt;

    // Once it is clear that the player may do this, and while the block and what is in it are still there.
    //? if forge {
    /*@Inject(method = "removeBlock(Lnet/minecraft/core/BlockPos;Z)Z", at = @At("HEAD"), remap = false)
    private void bellstead$dig(BlockPos pos, boolean canHarvest, CallbackInfoReturnable<Boolean> cir) {
    *///?} elif >=1.20.5 {
    @Inject(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerWillDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private void bellstead$dig(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerWillDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)V"))
    private void bellstead$dig(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
    *///?}
        Hooks.onBlockBroken(level, pos, player);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void bellstead$beforeUse(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        BlockPos pos = hit.getBlockPos();
        InteractionResult result = Hooks.onUse(player, level, pos, hand);
        if (result != null) {
            cir.setReturnValue(result);
            return;
        }
        bellstead$clicked = level.getBlockState(pos);
        bellstead$nextToIt = level.getBlockState(pos.relative(hit.getDirection()));
    }

    // Covers everything players do to the ground with something in their hand, from placing a block to making a path.
    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void bellstead$afterUse(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (bellstead$clicked == null || !(level instanceof ServerLevel server)) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockPos nextToIt = pos.relative(hit.getDirection());
        BlockState now = level.getBlockState(pos);
        BlockState nowNextToIt = level.getBlockState(nextToIt);
        if (!now.is(bellstead$clicked.getBlock())) {
            Hooks.onBlockChangedByPlayer(server, pos, now);
        }
        if (!nowNextToIt.is(bellstead$nextToIt.getBlock())) {
            Hooks.onBlockChangedByPlayer(server, nextToIt, nowNextToIt);
        }
        bellstead$clicked = null;
        bellstead$nextToIt = null;
    }
}
