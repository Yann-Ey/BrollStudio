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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Un joueur de la scène, avec le skin du pseudo demandé ou d'un fichier. */
final class FigurePlayer extends RemotePlayer {
    private volatile PlayerSkin skin;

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
        SkullBlockEntity.fetchGameProfile(name)
                .thenComposeAsync(p -> p.isEmpty() ? CompletableFuture.completedFuture(skin) : mc.getSkinManager().getOrLoad(p.get()), Util.backgroundExecutor())
                .thenAccept(s -> skin = s);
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

    /** Arc bandé, bouclier levé : le jeu lit cet état pour placer les bras. */
    void using(boolean on) {
        if (on == isUsingItem()) return;
        InteractionHand hand = getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        setLivingEntityFlag(LIVING_ENTITY_FLAG_IS_USING, on);
        setLivingEntityFlag(LIVING_ENTITY_FLAG_OFF_HAND, on && hand == InteractionHand.OFF_HAND);
        if (on) startUsingItem(hand);
        else stopUsingItem();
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
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean isCreative() {
        return false;
    }
}
