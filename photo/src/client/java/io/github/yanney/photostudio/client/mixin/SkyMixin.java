package io.github.yanney.photostudio.client.mixin;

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
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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
        else draw.call(mesh);
    }

    @WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = DRAW, ordinal = 2))
    private void photostudio$moon(MeshData mesh, Operation<Void> draw) {
        PhotoScene s = Hooks.scene();
        if (s != null && s.noMoon) mesh.close();
        else draw.call(mesh);
    }

    /** Sans shader, le jeu éclaire les personnages depuis deux directions fixes. */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Lighting;setupLevel()V", shift = At.Shift.AFTER))
    private void photostudio$light(CallbackInfo ci) {
        float turn = (float) Math.toRadians(Hooks.sunTurn());
        if (turn != 0) RenderSystem.setShaderLights(new Vector3f(.2f, 1, -.7f).normalize().rotateY(turn), new Vector3f(-.2f, 1, .7f).normalize().rotateY(turn));
    }
}
