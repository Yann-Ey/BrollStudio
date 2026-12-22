package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Elbow;
import net.minecraft.client.model.geom.ModelPart;

/** Ce que le studio ajoute à un membre de Minecraft : un coude, et le vêtement plié avec lui. */
public interface Folding {
    Elbow photostudio$elbow();

    /** @param clothes la manche ou le pantalon à dessiner par-dessus, ou {@code null} */
    void photostudio$fold(Elbow elbow, ModelPart clothes);
}
