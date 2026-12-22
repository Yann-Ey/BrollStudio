package io.github.yanney.photostudio.client;

import com.mojang.authlib.GameProfile;
import io.github.yanney.photostudio.actor.Costume;
import io.github.yanney.photostudio.model.SkinLink;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Va chercher un skin sur Internet et le range avec les autres, sans arrêter le jeu. */
final class Wardrobe {
    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private final Stage stage;
    private boolean busy;

    Wardrobe(Stage stage) {
        this.stage = stage;
    }

    boolean busy() {
        return busy;
    }

    void fetch(String typed, Consumer<String> done) {
        if (busy) return;
        String address = SkinLink.address(typed);
        boolean pseudo = SkinLink.isPseudo(typed);
        if (!pseudo && address == null) {
            stage.studio.notice = stage.text("photostudio.error.skin.link");
            return;
        }
        busy = true;
        Path folder = Costume.folder(stage.studio.folder);
        CompletableFuture<Optional<GameProfile>> who = pseudo ? SkullBlockEntity.fetchGameProfile(typed.trim()) : CompletableFuture.completedFuture(Optional.empty());
        who.orTimeout(PATIENCE.toSeconds(), TimeUnit.SECONDS).thenApplyAsync(profile -> {
            try {
                return save(folder, SkinLink.name(typed), SkinLink.ready(image(pseudo ? worn(profile) : address, true)));
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }).whenCompleteAsync((file, wrong) -> {
            busy = false;
            if (wrong != null) {
                System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Skin non téléchargé", wrong);
                stage.studio.notice = stage.text("photostudio.error.skin.fetch");
                return;
            }
            stage.studio.notice = stage.text("photostudio.skin.done", file);
            done.accept(file);
        }, Minecraft.getInstance());
    }

    /** L'adresse du skin que porte ce joueur. */
    private static String worn(Optional<GameProfile> who) throws IOException {
        var skin = who.map(p -> Minecraft.getInstance().getMinecraftSessionService().getTextures(p).skin()).orElse(null);
        if (skin == null) throw new IOException("Ce joueur n'existe pas ou n'a pas de skin");
        return SkinLink.address(skin.getUrl());
    }

    /** @param follow vrai si l'adresse peut être celle d'une page qui cite le skin */
    private static byte[] image(String address, boolean follow) throws IOException {
        byte[] data = read(address);
        if (SkinLink.isPng(data)) return data;
        String inside = follow ? SkinLink.inside(new String(data, StandardCharsets.UTF_8)) : null;
        if (inside == null) throw new IOException("Pas de skin à cette adresse");
        return image(inside, false);
    }

    private static byte[] read(String address) throws IOException {
        try (HttpClient web = HttpClient.newBuilder().connectTimeout(PATIENCE).followRedirects(HttpClient.Redirect.NORMAL).build()) {
            HttpRequest ask = HttpRequest.newBuilder(URI.create(address)).timeout(PATIENCE).header("User-Agent", "photostudio").GET().build();
            HttpResponse<InputStream> answer = web.send(ask, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = answer.body()) {
                if (answer.statusCode() != 200) throw new IOException("Réponse " + answer.statusCode());
                byte[] data = in.readNBytes(SkinLink.HEAVIEST + 1);
                if (data.length > SkinLink.HEAVIEST) throw new IOException("Fichier trop lourd pour un skin");
                return data;
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Adresse impossible", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    /** Garde les skins du même nom : celui d'un joueur change avec le temps, et des photos s'en servent encore. */
    private static String save(Path folder, String name, byte[] png) throws IOException {
        Files.createDirectories(folder);
        for (int i = 1; ; i++) {
            Path file = folder.resolve(i == 1 ? name + ".png" : name + "-" + i + ".png");
            if (!Files.exists(file)) Files.write(file, png);
            else if (!Arrays.equals(Files.readAllBytes(file), png)) continue;
            return file.getFileName().toString();
        }
    }
}
