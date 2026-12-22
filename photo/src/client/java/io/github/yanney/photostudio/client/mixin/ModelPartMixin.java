package io.github.yanney.photostudio.client.mixin;

import io.github.yanney.photostudio.client.PartParent;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un membre ne sait pas de qui il dépend. Chaque modèle va chercher ses membres par leur nom : c'est là qu'on le retient. */
@Mixin(ModelPart.class)
abstract class ModelPartMixin implements PartParent {
    @Unique private ModelPart photostudio$parent;

    @Inject(method = "getChild", at = @At("RETURN"))
    private void photostudio$remember(String name, CallbackInfoReturnable<ModelPart> cir) {
        ((ModelPartMixin) (Object) cir.getReturnValue()).photostudio$parent = (ModelPart) (Object) this;
    }

    @Override
    public ModelPart photostudio$parent() {
        return photostudio$parent;
    }
}
