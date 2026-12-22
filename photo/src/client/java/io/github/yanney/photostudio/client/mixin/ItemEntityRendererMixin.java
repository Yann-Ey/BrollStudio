package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.yanney.photostudio.client.Hooks;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Des objets lâchés qui ne flottent plus et ne tournent plus. */
@Mixin(ItemEntityRenderer.class)
abstract class ItemEntityRendererMixin {
    private static final String RENDER = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @ModifyExpressionValue(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;sin(F)F"))
    private float photostudio$still(float wave) {
        // Tout en bas de la vague : l'objet est posé.
        return Hooks.itemsStill() ? -1 : wave;
    }

    @ModifyExpressionValue(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;getSpin(F)F"))
    private float photostudio$fixed(float spin) {
        return Hooks.itemsFixed() ? 0 : spin;
    }
}
