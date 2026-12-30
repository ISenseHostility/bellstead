package com.isensehostility.bellstead.mixin;

import com.isensehostility.bellstead.Hooks;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import org.jspecify.annotations.Nullable;
//? if <26.1 {
/*import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What players do: claiming beds, looking into chests, and losing fights. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Inject(method = "setRespawnPosition", at = @At("HEAD"))
    //? if >=26.1 {
    private void bellstead$claimBed(ServerPlayer.@Nullable RespawnConfig config, boolean showMessage, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (config != null) {
            Hooks.onSpawnSet(self.level().getServer().getLevel(config.respawnData().dimension()), config.respawnData().pos());
        }
    }
    //?} else {
    /*private void bellstead$claimBed(ResourceKey<Level> dimension, @Nullable BlockPos pos, float yaw, boolean isForced, boolean showMessage, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (pos != null) {
            Hooks.onSpawnSet(self.serverLevel().getServer().getLevel(dimension), pos);
        }
    }
    *///?}

    @Inject(method = "openMenu", at = @At("RETURN"))
    private void bellstead$open(MenuProvider provider, CallbackInfoReturnable<?> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (self.containerMenu != self.inventoryMenu) {
            Hooks.onMenuOpened(self, self.containerMenu);
        }
    }

    @Inject(method = "doCloseContainer", at = @At("HEAD"))
    private void bellstead$close(CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        Hooks.onMenuClosed(self, self.containerMenu);
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void bellstead$die(DamageSource source, CallbackInfo ci) {
        Hooks.onDeath((ServerPlayer) (Object) this, source.getEntity());
    }
}
