package io.github.yanney.photostudio.model;

import java.util.Arrays;
import java.util.List;

/** Ce que fait une Poké Ball, avec les animations que Cobblemon lui donne pendant une capture. */
public enum BallState {
    SHUT("", "shut", ""),
    OPEN("open", "open", ""),
    /** Elle tourne sur elle-même, deux tours par seconde. */
    FLYING("flying", "flying", "", "", 2, .8f),
    OPENING("opening", "shut", "open", "open", .5f, .2f),
    CLOSING("closing", "shut", "shut", "shut", .5f, .2f),
    ROCKING("rocking", "shut", "bob3", "shut", 1, .15f),
    HOPPING("hopping", "shut", "bob5", "shut", 1, .25f),
    BOUNCING("bouncing", "shut", "bounce", "shut", 1, .25f),
    TREMBLING("trembling", "shut", "critical", "shut", 1, .25f),
    /** Le Pokémon s'échappe : le couvercle part en arrière d'un coup. La fin, où la Ball disparaît, n'est pas proposée. */
    BREAKING("breaking", "shut", "break", "", .75f, .125f);

    public final String id;
    /** La pose du modèle, et l'animation jouée par-dessus ; vide pour la pose seule. */
    public final String pose, animation;
    /** La pose une fois l'animation finie, ou vide si elle continue plus loin. */
    private final String then;
    /** En secondes : la durée, 0 si rien ne bouge, et l'instant le plus parlant. */
    public final float length, best;

    BallState(String id, String pose, String animation) {
        this(id, pose, animation, "", 0, 0);
    }

    BallState(String id, String pose, String animation, String then, float length, float best) {
        this.id = id;
        this.pose = pose;
        this.animation = animation;
        this.then = then;
        this.length = length;
        this.best = best;
    }

    public static final List<String> IDS = Arrays.stream(values()).map(s -> s.id).toList();

    /** @return fermée si ce nom n'est pas le sien */
    public static BallState of(String id) {
        return Arrays.stream(values()).filter(s -> s.id.equals(id)).findFirst().orElse(SHUT);
    }

    public boolean over(float now) {
        return !then.isEmpty() && length > 0 && now >= length;
    }

    public String pose(float now) {
        return over(now) ? then : pose;
    }
}
