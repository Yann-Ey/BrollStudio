package io.github.yanney.photostudio.client.mixin;

import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AgeableListModel.class)
public interface AgeableListModelInvoker {
    @Invoker("headParts")
    Iterable<ModelPart> photostudio$head();

    @Invoker("bodyParts")
    Iterable<ModelPart> photostudio$body();
}
