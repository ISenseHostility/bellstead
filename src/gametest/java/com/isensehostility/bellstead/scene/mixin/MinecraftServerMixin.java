package com.isensehostility.bellstead.scene.mixin;

import com.isensehostility.bellstead.scene.Picture;
import com.isensehostility.bellstead.scene.Scenes;

import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Plays the scenes, without waiting between ticks. */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin extends BlockableEventLoop<Runnable> {
    private MinecraftServerMixin() {
        //? if >=26.1 {
        super(null, false);
        //?} else {
        /*super(null);
        *///?}
    }

    @Inject(method = "tickServer", at = @At("TAIL"))
    private void bellstead$play(CallbackInfo ci) {
        if (Scenes.isOn()) {
            Scenes.tick((MinecraftServer) (Object) this);
        } else if (Picture.isOn()) {
            Picture.tick((MinecraftServer) (Object) this);
        }
    }

    @Inject(method = "waitUntilNextTick", at = @At("HEAD"), cancellable = true)
    private void bellstead$hurry(CallbackInfo ci) {
        if (Scenes.areUnderWay()) {
            runAllTasks();
            Scenes.rest();
            ci.cancel();
        }
    }
}
