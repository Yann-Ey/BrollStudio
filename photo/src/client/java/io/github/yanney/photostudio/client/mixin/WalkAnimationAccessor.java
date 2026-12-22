package io.github.yanney.photostudio.client.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationAccessor {
    @Accessor("speedOld")
    void photostudio$speedOld(float speed);

    @Accessor("speed")
    void photostudio$speed(float speed);

    @Accessor("position")
    void photostudio$position(float position);
}
