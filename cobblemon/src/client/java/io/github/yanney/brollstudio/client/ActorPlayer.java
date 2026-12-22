package io.github.yanney.brollstudio.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/** Un joueur qui joue la comédie : le skin du pseudo demandé, sans pseudo au-dessus de la tête. */
final class ActorPlayer extends RemotePlayer {
    private volatile PlayerSkin skin;

    ActorPlayer(ClientLevel level, String name) {
        super(level, new GameProfile(java.util.UUID.randomUUID(), name.isEmpty() ? "Acteur" : name));
        Minecraft mc = Minecraft.getInstance();
        if (name.isEmpty()) {
            skin = mc.player.getSkin();
            return;
        }
        var online = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(name);
        skin = online != null ? online.getSkin() : DefaultPlayerSkin.get(UUIDUtil.createOfflinePlayerUUID(name));
        if (online == null) {
            SkullBlockEntity.fetchGameProfile(name).thenAcceptAsync(profile -> profile.ifPresent(p ->
                    mc.getSkinManager().getOrLoad(p).thenAccept(s -> skin = s)), Util.backgroundExecutor());
        }
    }

    @Override
    public PlayerSkin getSkin() {
        return skin == null ? super.getSkin() : skin;
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return true;
    }

    @Override
    public boolean shouldShowName() {
        return false;
    }

    @Override
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean isCreative() {
        return false;
    }
}
