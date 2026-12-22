package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.film.Gate;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "tickServer", at = @At("HEAD"))
    private void brollstudio$wait(BooleanSupplier hasTime, CallbackInfo ci) {
        Gate.beforeServerTick();
    }

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void brollstudio$done(BooleanSupplier hasTime, CallbackInfo ci) {
        Gate.afterServerTick();
    }
}
