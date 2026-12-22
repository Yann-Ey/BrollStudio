package io.github.yanney.photostudio.client;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

/** Le compte derrière un pseudo, avec son skin. */
final class Mojang {
    private static final String ID = "https://api.minecraftservices.com/minecraft/profile/lookup/name/";
    private static final String PROFILE = "https://sessionserver.mojang.com/session/minecraft/profile/";
    private static final Map<String, CompletableFuture<Optional<GameProfile>>> KNOWN = new ConcurrentHashMap<>();

    private Mojang() {}

    /** @return rien si personne ne porte ce pseudo ; échoue si Mojang ne répond pas */
    static CompletableFuture<Optional<GameProfile>> player(String pseudo) {
        var known = KNOWN.computeIfAbsent(pseudo, name -> SkullBlockEntity.fetchGameProfile(name).handle((p, wrong) -> wrong == null ? p : Optional.<GameProfile>empty())
                .thenApplyAsync(p -> p.filter(Mojang::real).or(() -> ask(name))));
        // Une panne ne dure pas : on redemandera la prochaine fois.
        known.whenComplete((p, wrong) -> {
            if (wrong != null) KNOWN.remove(pseudo, known);
        });
        return known;
    }

    /** En solo, le jeu invente un compte quand Mojang ne répond pas, et le garde un mois : ce faux compte n'a pas de skin. */
    private static boolean real(GameProfile p) {
        return p.getId().version() == 4 && p.getProperties().containsKey("textures");
    }

    private static Optional<GameProfile> ask(String name) {
        try {
            String id = JsonParser.parseString(read(ID + name)).getAsJsonObject().get("id").getAsString();
            var found = JsonParser.parseString(read(PROFILE + id + "?unsigned=false")).getAsJsonObject();
            GameProfile p = new GameProfile(UUID.fromString(id.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5")), found.get("name").getAsString());
            for (var e : found.getAsJsonArray("properties")) {
                var o = e.getAsJsonObject();
                String key = o.get("name").getAsString();
                p.getProperties().put(key, new Property(key, o.get("value").getAsString(), o.has("signature") ? o.get("signature").getAsString() : null));
            }
            return Optional.of(p);
        } catch (FileNotFoundException e) {
            return Optional.empty();
        } catch (IOException | JsonParseException | IllegalStateException | IllegalArgumentException | NullPointerException e) {
            throw new CompletionException(e);
        }
    }

    private static String read(String address) throws IOException {
        return new String(Wardrobe.read(address), StandardCharsets.UTF_8);
    }
}
