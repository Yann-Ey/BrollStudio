package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.photostudio.client.Hooks;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Le soleil, la lune et les étoiles tels que la scène les demande. */
@Mixin(LevelRenderer.class)
abstract class SkyMixin {
    private static final String PUSH = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", DRAW = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V";

    /** La lueur de l'horizon, puis le soleil avec la lune et les étoiles. */
    @Inject(method = "renderSky", at = {@At(value = "INVOKE", target = PUSH, ordinal = 0, shift = At.Shift.AFTER), @At(value = "INVOKE", target = PUSH, ordinal = 1, shift = At.Shift.AFTER)})
    private void photostudio$turn(CallbackInfo ci, @Local PoseStack pose) {
        float turn = Hooks.sunTurn();
        if (turn != 0) pose.mulPose(Axis.YP.rotationDegrees(turn));
    }

    @WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = DRAW, ordinal = 1))
    private void photostudio$sun(MeshData mesh, Operation<Void> draw) {
        PhotoScene s = Hooks.scene();
        if (s != null && s.noSun) mesh.close();
        else photostudio$shine(mesh, draw, s == null ? 1 : s.sunShine);
    }

    @WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = DRAW, ordinal = 2))
    private void photostudio$moon(MeshData mesh, Operation<Void> draw) {
        PhotoScene s = Hooks.scene();
        if (s != null && s.noMoon) mesh.close();
        else photostudio$shine(mesh, draw, s == null ? 1 : s.moonShine);
    }

    @Unique
    private static void photostudio$shine(MeshData mesh, Operation<Void> draw, float strength) {
        if (strength == 1) {
            draw.call(mesh);
            return;
        }
        float[] was = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(was[0], was[1], was[2], was[3] * strength);
        draw.call(mesh);
        RenderSystem.setShaderColor(was[0], was[1], was[2], was[3]);
    }

    @ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 30))
    private float photostudio$sunSize(float size) {
        PhotoScene s = Hooks.scene();
        return s == null ? size : size * s.sunSize;
    }

    @ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 20))
    private float photostudio$moonSize(float size) {
        PhotoScene s = Hooks.scene();
        return s == null ? size : size * s.moonSize;
    }

    /** Le jeu fait glisser les nuages avec le temps : trois centièmes de bloc par tick. */
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FDDD)V"), index = 3)
    private float photostudio$drift(float partial) {
        PhotoScene s = Hooks.scene();
        return s == null ? partial : partial + s.cloudShift / .03f;
    }

    /** La pluie tombe droit : on penche tout ce qu'elle dessine, autour de l'œil. */
    @WrapMethod(method = "renderSnowAndRain")
    private void photostudio$rain(LightTexture light, float partial, double x, double y, double z, Operation<Void> draw) {
        PhotoScene s = Hooks.scene();
        if (s == null || s.rainLean == 0) {
            draw.call(light, partial, x, y, z);
            return;
        }
        float lean = (float) Math.tan(Math.toRadians(s.rainLean)), turn = (float) Math.toRadians(s.rainTurn);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.mul(new Matrix4f().m10(-lean * (float) Math.sin(turn)).m12(lean * (float) Math.cos(turn)));
        RenderSystem.applyModelViewMatrix();
        draw.call(light, partial, x, y, z);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Sans shader, le jeu éclaire les personnages depuis deux directions fixes. */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Lighting;setupLevel()V", shift = At.Shift.AFTER))
    private void photostudio$light(CallbackInfo ci) {
        float turn = (float) Math.toRadians(Hooks.sunTurn());
        if (turn != 0) RenderSystem.setShaderLights(new Vector3f(.2f, 1, -.7f).normalize().rotateY(turn), new Vector3f(-.2f, 1, .7f).normalize().rotateY(turn));
    }
}
