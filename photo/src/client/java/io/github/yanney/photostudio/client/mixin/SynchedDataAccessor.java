package io.github.yanney.photostudio.client.mixin;

import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Les données d'un être que le serveur tient à jour, rangées par numéro. */
@Mixin(SynchedEntityData.class)
public interface SynchedDataAccessor {
    @Accessor("itemsById")
    SynchedEntityData.DataItem<?>[] photostudio$items();
}
