package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import io.github.yanney.brollstudio.moment.Kind;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Suit les balls lancées par le joueur : celle dont le Pokémon s'échappe, et celle qui ne touche rien. */
final class Balls {
    /** Une ball sans lanceur connu est la sienne si elle part d'aussi près. */
    private static final double REACH = 4;

    private final Map<EmptyPokeBallEntity, CaptureState> flying = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    void thrown(EmptyPokeBallEntity ball) {
        var me = Minecraft.getInstance().player;
        if (me == null || BrollStudioClient.studio.moments.replaying()) return;
        if (ball.getOwner() == me || ball.getOwner() == null && ball.distanceTo(me) < REACH) flying.put(ball, CaptureState.NOT);
    }

    /** @return vrai si c'est une ball du joueur */
    boolean named(UUID ball, String pokemon) {
        names.put(ball, pokemon);
        return flying.keySet().stream().anyMatch(b -> b.getUUID().equals(ball));
    }

    void tick() {
        for (Iterator<Map.Entry<EmptyPokeBallEntity, CaptureState>> it = flying.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            EmptyPokeBallEntity ball = e.getKey();
            CaptureState now = ball.getCaptureState();
            boolean lost = now == CaptureState.BROKEN_FREE || ball.isRemoved() && now == CaptureState.NOT;
            if (!lost && !ball.isRemoved()) continue;
            it.remove();
            String name = names.remove(ball.getUUID());
            if (lost) BrollStudioClient.studio.moments.happened(Kind.MISS, name == null ? "" : " : " + name);
        }
    }

    void clear() {
        flying.clear();
        names.clear();
    }
}
