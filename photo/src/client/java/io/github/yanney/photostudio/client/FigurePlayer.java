package io.github.yanney.photostudio.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.yanney.photostudio.actor.Costume;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.player.PlayerModelPart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Un joueur de la scène, avec le skin du pseudo demandé ou d'un fichier. */
final class FigurePlayer extends RemotePlayer {
    private volatile PlayerSkin skin;
    private boolean ownCape = true;
    private ResourceLocation cape;

    FigurePlayer(ClientLevel level, Costume costume) {
        super(level, new GameProfile(UUID.randomUUID(), costume.pseudo().isEmpty() ? Minecraft.getInstance().player.getScoreboardName() : costume.pseudo()));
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
        if (online != null) return;
        Mojang.player(name)
                .thenComposeAsync(p -> p.isEmpty() ? CompletableFuture.completedFuture(skin) : mc.getSkinManager().getOrLoad(p.get()), Util.backgroundExecutor())
                .thenAccept(s -> skin = s)
                .exceptionally(wrong -> {
                    System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Skin introuvable : " + name, wrong);
                    return null;
                });
    }

    /** Les bras fins se reconnaissent à leur bord transparent. */
    private static PlayerSkin read(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(in);
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                image.close();
                throw new IOException("Un skin doit faire 64x64");
            }
            boolean slim = FastColor.ABGR32.alpha(image.getPixelRGBA(54, 20)) == 0;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("photostudio", "skins/" + Integer.toHexString(file.hashCode()));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            return new PlayerSkin(id, null, null, null, slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false);
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Skin illisible : " + file, e);
            PhotoStudioClient.stage.studio.notice = PhotoStudioClient.stage.text("photostudio.error.skin", file.getFileName().toString());
            return null;
        }
    }

    /** @param own vrai pour garder la cape du compte @param texture {@code null} pour n'en porter aucune */
    void cape(boolean own, ResourceLocation texture) {
        ownCape = own;
        cape = texture;
    }

    /** Le jeu penche la cape selon le retard qu'elle a sur le joueur : on choisit ce retard. */
    void wind(float lift, float sway) {
        double turn = Math.toRadians(yBodyRot), side = Math.sin(turn), back = -Math.cos(turn), away = lift * 1.5, across = sway * .2;
        xCloak = xCloakO = getX() + away * side + across * back;
        yCloak = yCloakO = getY();
        zCloak = zCloakO = getZ() + away * back - across * side;
        bob = oBob = 0;
    }

    @Override
    public PlayerSkin getSkin() {
        PlayerSkin s = skin == null ? super.getSkin() : skin;
        return ownCape ? s : new PlayerSkin(s.texture(), s.textureUrl(), cape, cape, s.model(), s.secure());
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return true;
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
