package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.yanney.photostudio.client.Hooks;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DimensionSpecialEffects.class)
abstract class CloudHeightMixin {
    @ModifyReturnValue(method = "getCloudHeight", at = @At("RETURN"))
    private float photostudio$height(float height) {
        PhotoScene s = Hooks.scene();
        return s == null ? height : height + s.cloudHeight;
    }
}
