package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.brollstudio.moment.Kind;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Les shiny et légendaires sauvages : vus une première fois, puis suivis jusqu'à ce qu'ils soient capturés, perdus ou loin derrière. */
final class Rares {
    /** Le serveur retire aussi ceux dont on s'éloigne : près de cette limite, on ne sait pas s'il a disparu ou si c'est nous. */
    private static final double MARGIN = 10;
    /** Le temps qu'une capture se confirme, ou que le jeu recharge un Pokémon qu'il vient de retirer. */
    private static final int DOUBT = 30;
    /** Une ball à cette distance l'a sans doute attrapé, quel que soit son lanceur. */
    private static final double BALL = 24;

    /** Pokémon qui viennent d'apparaître : leurs données arrivent un peu après eux. */
    private final List<PokemonEntity> arrivals = new ArrayList<>();
    /** Chargés autour du joueur, pas encore vus. */
    private final List<PokemonEntity> hidden = new ArrayList<>();
    /** Vus, avec le nom de leur repère. */
    private final Map<PokemonEntity, String> followed = new HashMap<>();
    /** Partis, et les ticks qui restent avant d'en être sûr. */
    private final Map<UUID, Gone> gone = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();
    private final Map<UUID, Integer> balled = new HashMap<>();
    private int clock;

    private record Gone(String name, int until) {}

    void loaded(PokemonEntity p) {
        arrivals.add(p);
    }

    void tick(Minecraft mc, GamePlatform game) {
        clock++;
        for (Iterator<PokemonEntity> it = arrivals.iterator(); it.hasNext(); ) {
            PokemonEntity p = it.next();
            if (p.isRemoved()) it.remove();
            else if (p.tickCount > 5) {
                it.remove();
                if (p.getOwnerUUID() != null) continue;
                Gone back = gone.remove(p.getUUID());
                if (back != null) followed.put(p, back.name);
                else if (rare(p.getPokemon())) {
                    hidden.add(p);
                    // Suivi dès maintenant : le plan commence un peu avant que le joueur l'aperçoive.
                    if (game.star() == null) game.star = p;
                }
            }
        }
        // Un shiny dans une grotte ne vaut rien tant que le joueur ne l'a pas vu.
        if (clock % 5 == 0) for (Iterator<PokemonEntity> it = hidden.iterator(); it.hasNext(); ) {
            PokemonEntity p = it.next();
            if (p.isRemoved()) it.remove();
            else if (game.sees(p)) {
                it.remove();
                game.star = p;
                Kind kind = p.getPokemon().getShiny() ? Kind.SHINY : Kind.LEGENDARY;
                String name = BrollStudioClient.name(p.getPokemon());
                followed.put(p, game.text("brollstudio.moment." + kind.id(), name));
                // Un Pokémon qui s'éloigne puis revient est rechargé par le jeu.
                if (seen.add(p.getUUID())) BrollStudioClient.studio.moments.starring(kind, p.getUUID(), name);
            }
        }
        if (!followed.isEmpty()) follow(mc);
        for (Iterator<Map.Entry<UUID, Gone>> it = gone.entrySet().iterator(); it.hasNext(); ) {
            Gone g = it.next().getValue();
            if (clock < g.until) continue;
            it.remove();
            BrollStudioClient.studio.moments.happened(Kind.LOST, g.name);
        }
    }

    private void follow(Minecraft mc) {
        for (EmptyPokeBallEntity ball : mc.level.getEntitiesOfClass(EmptyPokeBallEntity.class, mc.player.getBoundingBox().inflate(64))) {
            if (ball.getCaptureState() == CaptureState.NOT || ball.getCaptureState() == CaptureState.BROKEN_FREE) continue;
            for (PokemonEntity p : followed.keySet()) if (p.distanceTo(ball) < BALL) balled.put(p.getUUID(), clock);
        }
        for (Iterator<Map.Entry<PokemonEntity, String>> it = followed.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            PokemonEntity p = e.getKey();
            boolean beaten = p.isDeadOrDying();
            if (!p.isRemoved() && !beaten && p.getOwnerUUID() == null) continue;
            it.remove();
            boolean caught = p.getOwnerUUID() != null || clock - balled.getOrDefault(p.getUUID(), -DOUBT) < DOUBT;
            if (!caught && (beaten || near(mc, p))) gone.put(p.getUUID(), new Gone(e.getValue(), clock + DOUBT));
        }
    }

    /** Assez près pour que le jeu l'affiche encore s'il était toujours là. */
    private static boolean near(Minecraft mc, PokemonEntity p) {
        if (p.level() != mc.level) return false;
        double range = Math.min(p.getType().clientTrackingRange() * 16 * mc.options.entityDistanceScaling().get(), mc.options.getEffectiveRenderDistance() * 16);
        return Math.hypot(p.getX() - mc.player.getX(), p.getZ() - mc.player.getZ()) < range - MARGIN;
    }

    private static boolean rare(Pokemon p) {
        return p.getShiny() || p.isLegendary() || p.isMythical() || p.isUltraBeast();
    }

    void clear() {
        arrivals.clear();
        hidden.clear();
        followed.clear();
        gone.clear();
        seen.clear();
        balled.clear();
    }
}
