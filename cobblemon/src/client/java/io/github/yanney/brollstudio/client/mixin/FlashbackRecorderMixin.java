package io.github.yanney.brollstudio.client.mixin;

import io.github.yanney.brollstudio.client.ReplayRepair;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Voir {@link ReplayRepair#direction}. Une autre version de Flashback garde simplement sa direction à lui. */
@Pseudo
@Mixin(targets = "com.moulberry.flashback.record.Recorder")
abstract class FlashbackRecorderMixin {
    @Redirect(method = "writeEntityPositions", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpTargetYRot()F", remap = true))
    private float brollstudio$body(Entity entity) {
        return ReplayRepair.direction(entity);
    }
}
