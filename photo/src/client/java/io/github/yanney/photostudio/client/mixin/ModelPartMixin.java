package io.github.yanney.photostudio.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.yanney.photostudio.client.Fold;
import io.github.yanney.photostudio.client.Folding;
import io.github.yanney.photostudio.client.PartParent;
import io.github.yanney.photostudio.model.Elbow;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un membre ne sait pas de qui il dépend : chaque modèle va chercher ses membres par leur nom, c'est là qu'on le retient. Il ne sait pas non plus se plier. */
@Mixin(ModelPart.class)
abstract class ModelPartMixin implements PartParent, Folding {
    @Unique private ModelPart photostudio$parent;
    @Unique private Elbow photostudio$elbow;
    @Unique private ModelPart photostudio$clothes;

    @Inject(method = "getChild", at = @At("RETURN"))
    private void photostudio$remember(String name, CallbackInfoReturnable<ModelPart> cir) {
        ((ModelPartMixin) (Object) cir.getReturnValue()).photostudio$parent = (ModelPart) (Object) this;
    }

    /** Une armure recopie la pose du corps, puis se dessine toute seule : le coude doit la suivre. */
    @Inject(method = "copyFrom", at = @At("RETURN"))
    private void photostudio$follow(ModelPart from, CallbackInfo ci) {
        photostudio$elbow = ((Folding) (Object) from).photostudio$elbow();
    }

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void photostudio$draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color, CallbackInfo ci) {
        if (photostudio$elbow == null) return;
        Fold.draw((ModelPart) (Object) this, photostudio$elbow, pose, out, light, overlay, color);
        if (photostudio$clothes != null) Fold.draw(photostudio$clothes, photostudio$elbow, pose, out, light, overlay, color);
        ci.cancel();
    }

    @Override
    public ModelPart photostudio$parent() {
        return photostudio$parent;
    }

    @Override
    public Elbow photostudio$elbow() {
        return photostudio$elbow;
    }

    @Override
    public void photostudio$fold(Elbow elbow, ModelPart clothes) {
        photostudio$elbow = elbow;
        photostudio$clothes = clothes;
    }
}
