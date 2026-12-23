package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.pokeball.AncientPokeBallModel;
import com.cobblemon.mod.common.client.render.pokeball.PokeBallPosableState;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import io.github.yanney.photostudio.model.BallState;
import io.github.yanney.photostudio.model.Figure;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import java.util.List;

/** Les Poké Balls de la scène : celles de Cobblemon, dans l'état et à l'instant choisis. */
final class Balls {
    private static final String MODERN = "poke_ball", ANCIENT = "ancient_poke_ball";

    private Balls() {}

    /** Toutes celles du jeu : {@code great_ball}… */
    static List<String> names() {
        return PokeBalls.all().stream().map(b -> Lineage.name(b.getName())).toList();
    }

    /** @return {@code null} si cette Ball n'existe pas */
    static Entity make(String name, ClientLevel level) {
        PokeBall ball = PokeBalls.all().stream().filter(b -> Lineage.name(b.getName()).equals(name.trim())).findFirst().orElse(null);
        return ball == null ? null : new EmptyPokeBallEntity(ball, level, CobblemonEntities.EMPTY_POKEBALL);
    }

    /** L'instant montré, en secondes. « En boucle », elle avance toute seule, sauf sur une photo. */
    static float now(Stage stage, Figure f) {
        float length = f.alive && stage.shooting() == null ? BallState.of(f.stance).length : 0;
        return length <= 0 ? f.moment : System.currentTimeMillis() % (long) (length * 1000) / 1000f;
    }

    /** La met dans son état. Son animation repart du début à chaque image, puis avance d'un coup jusqu'à l'instant voulu. */
    static void pose(Entity e, Figure f, float now) {
        // Son modèle n'est connu qu'après son premier dessin.
        if (!(e instanceof EmptyPokeBallEntity ball) || !(ball.getDelegate() instanceof PokeBallPosableState state) || state.getCurrentModel() == null) return;
        BallState is = BallState.of(f.stance);
        state.setPrimaryAnimation(null);
        state.getActiveAnimations().clear();
        state.updateAge(0);
        state.updatePartialTicks(0);
        state.setPose(is.pose(now));
        if (!is.animation.isEmpty() && !is.over(now)) play(state, state.getCurrentModel(), is.animation);
        state.updateAge((int) (now * 20));
    }

    private static void play(PokeBallPosableState state, PosableModel model, String animation) {
        String group = model instanceof AncientPokeBallModel ? ANCIENT : MODERN;
        try {
            state.setActiveAnimations(model.bedrockStateful(group, animation, "animation." + group));
        } catch (IllegalArgumentException e) {
            // Une Ball d'un autre mod peut ne pas avoir cette animation : elle garde sa pose.
        }
    }
}
