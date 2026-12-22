package io.github.yanney.brollstudio.client.mixin;

import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientClockManager.ClientClockInstance.class)
public interface ClockAccessor {
    @Accessor("totalTicks")
    void brollstudio$setTicks(long ticks);
}
