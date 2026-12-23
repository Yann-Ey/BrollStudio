package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.yanney.photostudio.client.Flames;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMixin {
    private static final String RENDER = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    private static final String DRAW = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void photostudio$cast(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        Boolean shown = Hooks.shown(entity);
        if (shown != null) cir.setReturnValue(shown);
    }

    /** Un personnage arrêté l'est aussi entre deux ticks. */
    @ModifyVariable(method = RENDER, at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float photostudio$moment(float partial, Entity entity) {
        return Hooks.partial(entity, partial);
    }

    @ModifyVariable(method = RENDER, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int photostudio$light(int light, Entity entity) {
        return Hooks.bright(entity) ? LightTexture.FULL_BRIGHT : light;
    }

    @Inject(method = RENDER, at = @At(value = "INVOKE", target = DRAW))
    private void photostudio$lean(Entity entity, double x, double y, double z, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        pose.pushPose();
        if (!Hooks.ghost(entity)) Hooks.draw(entity, pose, buffers, light);
    }

    @Inject(method = RENDER, at = @At(value = "INVOKE", target = DRAW, shift = At.Shift.AFTER))
    private void photostudio$straighten(Entity entity, double x, double y, double z, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        pose.popPose();
        if (!Hooks.ghost(entity)) Hooks.tag(entity, pose, buffers);
    }

    @ModifyArg(method = RENDER, at = @At(value = "INVOKE", target = DRAW), index = 4)
    private MultiBufferSource photostudio$veil(Entity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        return Hooks.veil(entity, buffers);
    }

    /** Les flammes sont une image animée du jeu : pour les arrêter, on en choisit une étape. */
    @Inject(method = "renderFlame", at = @At("HEAD"), cancellable = true)
    private void photostudio$fire(PoseStack pose, MultiBufferSource buffers, Entity entity, Quaternionf turn, CallbackInfo ci) {
        int step = Hooks.fire(entity);
        boolean ghost = Hooks.ghost(entity);
        if (step < 0 && !ghost) return;
        if (!ghost) Flames.draw(pose, buffers, entity, turn, step);
        ci.cancel();
    }

    @WrapWithCondition(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V"))
    private boolean photostudio$shadow(PoseStack pose, MultiBufferSource buffers, Entity entity, float strength, float partial, LevelReader level, float size) {
        return !Hooks.shadeless(entity);
    }
}
