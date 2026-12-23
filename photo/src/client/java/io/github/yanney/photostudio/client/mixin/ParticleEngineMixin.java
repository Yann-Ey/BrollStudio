package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
    @Unique
    private boolean photostudio$last;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void photostudio$catch(Particle particle, CallbackInfo ci) {
        if (Hooks.caught(particle)) ci.cancel();
    }

    /** Avec un shader, le jeu passe ici deux fois : les particules pleines, puis celles à moitié transparentes. Les attaques vont avec les secondes. */
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/ParticleEngine;RENDER_ORDER:Ljava/util/List;"))
    private List<ParticleRenderType> photostudio$pass(List<ParticleRenderType> order) {
        photostudio$last = order.contains(ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT);
        return order;
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;depthMask(Z)V", remap = false))
    private void photostudio$sparks(LightTexture light, Camera camera, float partial, CallbackInfo ci) {
        if (photostudio$last) Hooks.sparks();
    }
}
