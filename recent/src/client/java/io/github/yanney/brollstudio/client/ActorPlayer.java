package io.github.yanney.brollstudio.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.yanney.brollstudio.actor.Costume;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Un joueur qui joue la comédie : le skin du pseudo demandé. */
final class ActorPlayer extends RemotePlayer {
    private volatile PlayerSkin skin;
    /** Faux tant que le vrai skin se télécharge : il ne doit pas changer au milieu d'un plan. */
    volatile boolean dressed = true;

    ActorPlayer(ClientLevel level, Costume costume) {
        super(level, new GameProfile(java.util.UUID.randomUUID(), costume.pseudo().isEmpty() ? Minecraft.getInstance().player.getScoreboardName() : costume.pseudo()));
        Minecraft mc = Minecraft.getInstance();
        String name = costume.pseudo();
        skin = costume.file() == null ? null : read(costume.file());
        if (skin != null) return;
        if (name.isEmpty()) {
            skin = mc.player.getSkin();
            return;
        }
        var online = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(name);
        skin = online != null ? online.getSkin() : DefaultPlayerSkin.get(UUIDUtil.createOfflinePlayerUUID(name));
        if (online == null) {
            dressed = false;
            CompletableFuture.supplyAsync(() -> mc.services().profileResolver().fetchByName(name), Util.ioPool())
                    .thenCompose(p -> p.isEmpty() ? CompletableFuture.completedFuture(Optional.<PlayerSkin>empty()) : mc.getSkinManager().get(p.get()))
                    .whenComplete((s, error) -> {
                        if (s != null && s.isPresent()) skin = s.get();
                        dressed = true;
                    });
        }
    }

    /** Un skin posé dans le dossier du mod. Les bras fins se reconnaissent à leur bord transparent. */
    private static PlayerSkin read(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(in);
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                image.close();
                throw new IOException("Un skin doit faire 64x64");
            }
            boolean slim = ARGB.alpha(image.getPixel(54, 20)) == 0;
            Identifier id = Identifier.fromNamespaceAndPath("brollstudio", "skins/" + Integer.toHexString(file.hashCode()));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "Skin", image));
            return PlayerSkin.insecure(new ClientAsset.ResourceTexture(id, id), null, null, slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
        } catch (IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Skin illisible : " + file, e);
            BrollStudioClient.game.toast("brollstudio.error.skin", file.getFileName().toString());
            return null;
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
        return BrollStudioClient.studio.settings.showNames;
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
