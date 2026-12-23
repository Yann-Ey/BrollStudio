package io.github.yanney.photostudio.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** L'étiquette au-dessus d'une tête, dessinée par le jeu. */
@Mixin(EntityRenderer.class)
public interface NameTagInvoker {
    @Invoker("renderNameTag")
    void photostudio$nameTag(Entity e, Component name, PoseStack pose, MultiBufferSource buffers, int light, float tick);
}
