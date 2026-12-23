package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.yanney.photostudio.client.Hooks;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void photostudio$freeze(Entity entity, CallbackInfo ci) {
        if (Hooks.frozen(entity)) ci.cancel();
    }

    /** Loin du joueur, ou avec peu de particules dans les options, le jeu en refuserait. */
    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V", at = @At("HEAD"), cancellable = true)
    private void photostudio$always(ParticleOptions what, double x, double y, double z, double toX, double toY, double toZ, CallbackInfo ci) {
        if (!Hooks.replaying()) return;
        Minecraft.getInstance().particleEngine.createParticle(what, x, y, z, toX, toY, toZ);
        ci.cancel();
    }

    @ModifyReturnValue(method = "getStarBrightness", at = @At("RETURN"))
    private float photostudio$stars(float brightness) {
        PhotoScene s = Hooks.scene();
        return s != null && s.noStars ? 0 : brightness;
    }
}
