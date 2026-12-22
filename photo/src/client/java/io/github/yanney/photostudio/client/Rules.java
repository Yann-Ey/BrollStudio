package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.model.WorldRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Les règles du monde qu'on a ouvert soi-même. */
final class Rules {
    private static Map<String, GameRules.Key<GameRules.BooleanValue>> keys;

    private Rules() {}

    /** @return {@code null} sur le serveur de quelqu'un d'autre, ou dans un replay : Flashback y fait tourner un faux serveur */
    private static IntegratedServer server() {
        IntegratedServer s = Minecraft.getInstance().getSingleplayerServer();
        return s == null || s.getClass() != IntegratedServer.class ? null : s;
    }

    private static Map<String, GameRules.Key<GameRules.BooleanValue>> keys() {
        if (keys == null) {
            Map<String, GameRules.Key<GameRules.BooleanValue>> found = new HashMap<>();
            // Par leur nom : celle de Cobblemon n'existe pas dans le jeu.
            GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
                @Override
                public void visitBoolean(GameRules.Key<GameRules.BooleanValue> key, GameRules.Type<GameRules.BooleanValue> type) {
                    found.put(key.getId(), key);
                }
            });
            keys = found;
        }
        return keys;
    }

    static boolean mine() {
        return server() != null;
    }

    static List<Game.Rule> list() {
        IntegratedServer s = server();
        List<Game.Rule> all = new ArrayList<>();
        if (s != null) for (String id : WorldRules.best().keySet()) {
            var key = keys().get(id);
            if (key != null) all.add(new Game.Rule(id, s.getGameRules().getBoolean(key)));
        }
        return all;
    }

    static void set(String id, boolean on) {
        IntegratedServer s = server();
        var key = keys().get(id);
        if (s != null && key != null) s.execute(() -> s.getGameRules().getRule(key).set(on, s));
    }

    static String world() {
        IntegratedServer s = server();
        return s == null ? "" : s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
    }
}
