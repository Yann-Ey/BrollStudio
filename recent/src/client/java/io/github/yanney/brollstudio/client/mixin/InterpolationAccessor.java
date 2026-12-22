package io.github.yanney.brollstudio.client.mixin;

import net.minecraft.world.entity.AbstractInterpolationHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractInterpolationHandler.class)
public interface InterpolationAccessor {
    @Accessor("interpolationSteps")
    void brollstudio$setSteps(int steps);
}
