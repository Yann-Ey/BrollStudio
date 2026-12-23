package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.client.mixin.SynchedDataAccessor;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * L'apparence d'un être d'un autre mod, un dresseur par exemple : le studio ne connaît pas ses réglages, il recopie ce que le
 * serveur dit de lui au jeu.
 */
final class Guise {
    /** Les premières données sont les mêmes pour tous (vie, feu, effets…) et ne disent rien de l'apparence. */
    private static final int SHARED = 15;
    /** Au-delà, ce n'est plus une apparence. */
    private static final int MOST = 1 << 16;

    private Guise() {}

    /** @return une écriture à garder avec le personnage, vide s'il n'a rien de particulier */
    static String of(Entity e) {
        List<SynchedEntityData.DataValue<?>> values = e.getEntityData().getNonDefaultValues();
        if (values == null) return "";
        RegistryFriendlyByteBuf all = buffer(e, Unpooled.buffer());
        for (SynchedEntityData.DataValue<?> v : values) {
            if (v.id() < SHARED || v.id() == SHARED && e instanceof Mob) continue;
            byte[] one = write(e, v);
            if (one == null || one.length > MOST) continue;
            all.writeVarInt(v.id());
            all.writeByteArray(one);
        }
        return all.isReadable() ? EntityType.getKey(e.getType()) + " " + Base64.getEncoder().encodeToString(ByteBufUtil.getBytes(all)) : "";
    }

    private static <T> byte[] write(Entity e, SynchedEntityData.DataValue<T> v) {
        RegistryFriendlyByteBuf one = buffer(e, Unpooled.buffer());
        try {
            v.serializer().codec().encode(one, v.value());
            return ByteBufUtil.getBytes(one);
        } catch (RuntimeException x) {
            return null;
        }
    }

    /** Donne cette apparence à un être du même genre. Ce qu'une autre version de son mod ne comprend plus est laissé de côté. */
    static void wear(Entity e, String guise) {
        String kind = EntityType.getKey(e.getType()) + " ";
        if (!guise.startsWith(kind)) return;
        SynchedEntityData.DataItem<?>[] items = ((SynchedDataAccessor) e.getEntityData()).photostudio$items();
        List<SynchedEntityData.DataValue<?>> values = new ArrayList<>();
        try {
            RegistryFriendlyByteBuf all = buffer(e, Unpooled.wrappedBuffer(Base64.getDecoder().decode(guise.substring(kind.length()))));
            while (all.isReadable()) {
                int id = all.readVarInt();
                byte[] one = all.readByteArray(MOST);
                SynchedEntityData.DataValue<?> v = id < 0 || id >= items.length || items[id] == null ? null : read(e, id, items[id].getAccessor().serializer(), one);
                if (v != null) values.add(v);
            }
            e.getEntityData().assignValues(values);
        } catch (RuntimeException x) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Apparence illisible : " + kind, x);
        }
    }

    private static <T> SynchedEntityData.DataValue<T> read(Entity e, int id, EntityDataSerializer<T> serializer, byte[] from) {
        RegistryFriendlyByteBuf one = buffer(e, Unpooled.wrappedBuffer(from));
        try {
            T value = serializer.codec().decode(one);
            return one.isReadable() ? null : new SynchedEntityData.DataValue<>(id, serializer, value);
        } catch (RuntimeException x) {
            return null;
        }
    }

    private static RegistryFriendlyByteBuf buffer(Entity e, ByteBuf bytes) {
        return new RegistryFriendlyByteBuf(bytes, e.registryAccess());
    }
}
