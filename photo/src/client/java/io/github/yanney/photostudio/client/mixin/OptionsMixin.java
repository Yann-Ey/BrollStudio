package io.github.yanney.photostudio.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.yanney.photostudio.client.Hooks;
import io.github.yanney.photostudio.model.PhotoScene;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Options.class)
abstract class OptionsMixin {
    @ModifyReturnValue(method = "getCloudsType", at = @At("RETURN"))
    private CloudStatus photostudio$clouds(CloudStatus status) {
        PhotoScene s = Hooks.scene();
        if (s == null || !s.ownClouds()) return status;
        // Les nuages du jeu peuvent être éteints : on ne règle pas la hauteur de nuages qu'on ne voit pas.
        if (s.clouds < 0) return status == CloudStatus.OFF ? CloudStatus.FANCY : status;
        return s.clouds == 0 ? CloudStatus.OFF : s.clouds == 1 ? CloudStatus.FAST : CloudStatus.FANCY;
    }
}
