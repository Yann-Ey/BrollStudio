package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.ReplayRepair;
import net.minecraft.client.Minecraft;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ReentrantBlockableEventLoop.class)
abstract class ReentrantBlockableEventLoopMixin {
    @Inject(method = "scheduleExecutables", at = @At("HEAD"), cancellable = true)
    private void brollstudio$now(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Minecraft mc && mc.isSameThread() && ReplayRepair.now()) cir.setReturnValue(false);
    }
}
