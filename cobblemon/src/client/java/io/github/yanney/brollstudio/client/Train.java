package io.github.yanney.brollstudio.client;

import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.Moments;
import io.github.yanney.brollstudio.moment.Round;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regarde les manches de Wathe (The Last Voyage of the Harpy Express et ses variantes), sans rien lui reprendre ni rien changer au
 * jeu : on lit seulement ce qu'il envoie déjà à chaque joueur. Chez l'hôte, son serveur dit en plus qui a frappé, et avec quoi.
 */
final class Train {
    static final boolean HERE = FabricLoader.getInstance().isModLoaded("wathe");

    private static final String ROOT = "dev.doctor4t.wathe.";
    /** La prime d'un meurtre. */
    private static final int BOUNTY = 100;
    private static final double SIGHT = 12;
    /** Les extensions où un rôle peut gagner seul : leur composant, et le début de leurs rôles. */
    private static final Map<String, String> LONERS = Map.of("pro.fazeclan.river.stupid_express.cca.CustomWinnerComponent", "stupid_express:",
            "org.BsXinQin.kinswathe.component.CustomWinnerComponent", "kinswathe:");

    private final GamePlatform game;
    private final Moments moments;
    private Round round;
    private final Map<UUID, Integer> balances = new HashMap<>();
    private boolean off;

    /** Ce que le mod range sur le monde ou sur un joueur. */
    private record Shelf(Object key, Method get) {
        static Shelf of(String type) throws ReflectiveOperationException {
            return new Shelf(Class.forName(type).getField("KEY").get(null), Class.forName("org.ladysnake.cca.api.v3.component.ComponentKey").getMethod("getNullable", Object.class));
        }

        Object on(Object holder) throws ReflectiveOperationException {
            return get.invoke(key, holder);
        }
    }

    private Shelf world, end, shop, psycho;
    private final Map<Shelf, String> loners = new HashMap<>();

    Train(GamePlatform game, Moments moments) {
        this.game = game;
        this.moments = moments;
        try {
            world = Shelf.of(ROOT + "cca.GameWorldComponent");
            end = Shelf.of(ROOT + "cca.GameRoundEndComponent");
            shop = Shelf.of(ROOT + "cca.PlayerShopComponent");
            psycho = Shelf.of(ROOT + "cca.PlayerPsychoComponent");
            for (Map.Entry<String, String> e : LONERS.entrySet()) {
                if (FabricLoader.getInstance().isModLoaded(e.getValue().replace(":", ""))) loners.put(Shelf.of(e.getKey()), e.getValue());
            }
            host();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            off(e);
        }
    }

    /** Une autre version du jeu : plus de repères de manche, mais la partie continue. */
    private void off(Throwable e) {
        off = true;
        System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Manches illisibles avec cette version de Wathe", e);
    }

    /** Le serveur tourne ici quand le joueur héberge : il annonce chaque coup mortel. On écoute, sans jamais l'empêcher. */
    @SuppressWarnings("unchecked")
    private void host() throws ReflectiveOperationException {
        Class<?> type = Class.forName(ROOT + "api.event.AllowPlayerDeath");
        Object ear = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> "brollstudio";
                };
            }
            UUID victim = args[0] instanceof Player p ? p.getUUID() : null, killer = args[1] instanceof Player p ? p.getUUID() : null;
            String cause = args[2] instanceof ResourceLocation id ? id.toString() : Round.GAME + "generic";
            if (victim != null) Minecraft.getInstance().execute(() -> {
                if (round != null) round.blow(victim, killer, cause);
            });
            return true;
        });
        ((Event<Object>) type.getField("EVENT").get(null)).register(ear);
    }

    /** La manche est en cours : le menu dirait qui est qui. */
    boolean secret() {
        return round != null && round.secret();
    }

    void tick(Minecraft mc) {
        if (off || moments.replaying()) return;
        if (round == null) round = new Round(mc.player.getUUID(), (key, args) -> game.text(key, args));
        try {
            Object now = world.on(mc.level);
            if (now == null) return;
            String status = String.valueOf(now.getClass().getMethod("getGameStatus").invoke(now));
            List<Round.Guest> guests = status.equals("ACTIVE") || round.secret() ? guests(mc, now) : List.of();
            if (round.secret()) bodies(mc);
            boolean active = status.equals("ACTIVE");
            List<Round.News> news = round.tick(active, guests, active ? null : winners(mc));
            if (round.secret()) moments.secret(true);
            tell(news);
            if (!round.secret()) moments.secret(false);
        } catch (ReflectiveOperationException | RuntimeException e) {
            leave();
            off(e);
        }
    }

    private void tell(List<Round.News> news) {
        for (Round.News n : news) moments.recounted(n.kind(), n.name(), n.ago());
    }

    void leave() {
        if (round != null) tell(round.leave());
        round = null;
        balances.clear();
        moments.secret(false);
    }

    private List<Round.Guest> guests(Minecraft mc, Object now) throws ReflectiveOperationException {
        List<Round.Guest> all = new ArrayList<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) now.getClass().getMethod("getRoles").invoke(now)).entrySet()) {
            UUID id = (UUID) e.getKey();
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            Object role = e.getValue();
            if (info == null || role == null) continue;
            Class<?> type = role.getClass();
            Round.Side side = (boolean) type.getMethod("canUseKiller").invoke(role) ? Round.Side.KILLER : (boolean) type.getMethod("isInnocent").invoke(role) ? Round.Side.INNOCENT : Round.Side.ALONE;
            Player body = mc.level.getPlayerByUUID(id);
            boolean paid = false, wild = false;
            if (body != null) {
                Object purse = shop.on(body), rage = psycho.on(body);
                if (purse != null) {
                    int money = purse.getClass().getField("balance").getInt(purse);
                    Integer before = balances.put(id, money);
                    paid = before != null && money - before == BOUNTY;
                }
                wild = rage != null && (int) rage.getClass().getMethod("getPsychoTicks").invoke(rage) > 0;
            }
            all.add(new Round.Guest(id, info.getProfile().getName(), type.getMethod("identifier").invoke(role).toString(), side, info.getGameMode() != GameType.SPECTATOR,
                    body == null ? null : vec(body.position()), paid, wild));
        }
        return all;
    }

    /** Les corps que le joueur a vraiment devant les yeux. */
    private void bodies(Minecraft mc) throws ReflectiveOperationException {
        if (mc.player.tickCount % 5 != 0) return;
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
        for (Entity e : mc.level.entitiesForRendering()) {
            ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            if (!type.getNamespace().equals("wathe") || !type.getPath().equals("player_body")) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            if (to.length() > SIGHT || to.normalize().dot(look) < .6 || !mc.player.hasLineOfSight(e)) continue;
            if (e.getClass().getMethod("getPlayerUuid").invoke(e) instanceof UUID owner) round.body(owner);
        }
    }

    private String winners(Minecraft mc) throws ReflectiveOperationException {
        Round.Words words = (key, args) -> game.text(key, args);
        for (Map.Entry<Shelf, String> e : loners.entrySet()) {
            Object w = e.getKey().on(mc.level);
            if (w != null && (boolean) w.getClass().getMethod("hasCustomWinner").invoke(w)) {
                return Round.winners(words, null, e.getValue() + w.getClass().getMethod("getWinningTextId").invoke(w));
            }
        }
        Object over = end.on(mc.level);
        return over == null ? null : Round.winners(words, String.valueOf(over.getClass().getMethod("getWinStatus").invoke(over)), null);
    }

    void heard(SoundInstance sound) {
        if (round == null || !sound.getLocation().getNamespace().equals("wathe")) return;
        Vec at = new Vec(sound.getX(), sound.getY(), sound.getZ());
        switch (sound.getLocation().getPath()) {
            case "item.knife.stab" -> round.noise(Round.KNIFE, at);
            case "item.bat.hit" -> round.noise(Round.BAT, at);
            case "item.revolver.shoot" -> round.noise(Round.GUN, at);
            case "item.grenade.explode" -> round.noise(Round.GRENADE, at);
            case "ambient.blackout" -> round.blackout();
            default -> {}
        }
    }

    private static Vec vec(Vec3 v) {
        return new Vec(v.x, v.y, v.z);
    }
}
