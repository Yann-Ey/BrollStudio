package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Les effets de Cobblemon qu'on pose seuls autour de quelqu'un : l'éclat d'un shiny, une sortie de Ball, un soin… Ce sont ses propres
 * particules, dans l'ordre et au rythme où le jeu les joue. Le nom peut porter des réglages : {@code effect_send[ball=great_ball,style=battle]}.
 */
public final class Effects {
    /** Leur rubrique, quand on choisit ce qui entre dans la scène. Une fois dedans, ce sont des attaques sans cible. */
    public static final String KIND = "effect:";
    public static final String BALL = "ball", STYLE = "style";
    /** En combat, ou tranquillement. */
    public static final List<String> STYLES = List.of("battle", "casual");
    private static final String POKE_BALL = "poke_ball", SPACE = "cobblemon:";

    /** Une accroche du studio, qui n'est sur aucun modèle : juste au-dessus de la tête. */
    public static final String OVER = "studio_over";

    /** @param effect avec {@code {ball}} et {@code {style}} à la place des réglages @param lasts comme dans {@link Strike.Burst} */
    private record Step(float at, String effect, List<String> from, float lasts) {}

    /** @param icon l'objet de Cobblemon qui le représente dans la liste @param best l'instant le plus parlant, en secondes, choisi à l'œil */
    private record Effect(String icon, float best, List<Step> steps) {}

    /** Là où l'effet naît. Un Pokémon a ses propres accroches ; pour les autres, elles se déduisent de la taille. */
    private static final List<String> SHINE = List.of("shiny_particles", "middle"), BODY = List.of("middle"), FEET = List.of("root"), TOP = List.of("top"), ABOVE = List.of(OVER);
    private static final Map<String, Effect> ALL = new LinkedHashMap<>();

    static {
        put("shiny", "shiny_stone", .25f, step(0, "wild_shiny_ring", SHINE));
        // Dans le jeu, un shiny sauvage en refait une ou deux de temps en temps : une photo en demande plus.
        put("glitter", "star_sweet", .9f, IntStream.range(0, 10).mapToObj(i -> step(i * .03f, "shiny_sparkle_ambient_wild", SHINE)).toArray(Step[]::new));
        put("send", POKE_BALL, .35f, step(0, "{ball}/{style}/sendflash", BODY, 1), step(.017f, "{ball}/{style}/ballsparks", BODY), step(.017f, "{ball}/{style}/ballsendsparkle", BODY), step(.4f, "{ball}/ballsparkle", BODY));
        put("capture", "premier_ball", .3f, step(.0417f, "capturesparks", BODY), step(.0417f, "capturestar", BODY), step(.125f, "afterspark", BODY));
        put("capture_ancient", "ancient_poke_ball", .35f, step(.0417f, "hisuisendspark", BODY), step(.0833f, "hisuipuff", BODY), step(.125f, "hisuitrail", BODY), step(.4583f, "hisuispark", BODY), step(.4583f, "hisuicapturestar", BODY),
                step(.5f, "hisuiafterspark", BODY), step(.7f, "ancient_pokeball_smoke", BODY));
        // Ceux que Cobblemon appelle « heal » n'ont pas d'image : voici ce qu'on voit quand une attaque rend des PV.
        put("heal", "potion", .9f, step(0, "gigadrain_actorheal", BODY), step(.05f, "gigadrain_actorheal", BODY), step(.05f, "gigadrain_actoraccent", BODY), step(.05f, "gigadrain_actorhealbig", BODY),
                step(.1f, "gigadrain_actoraccent", BODY), step(.1f, "gigadrain_actorhealbig", BODY), step(.15f, "gigadrain_actorhealbig", BODY));
        put("evolution", "rare_candy", 5.4f, step(0, "evo_particles", BODY, 10.5f));
        put("rays", "dawn_stone", 1.5f, step(0, "evo_godrays", BODY));
        put("burst", "sun_stone", .2f, step(0, "evo_sparkleburst", BODY), step(0, "evo_smokeburst", BODY));
        put("stars", "star_piece", .25f, step(0, "evo_sparklefetti", BODY));
        put("confetti", "relic_coin", .4f, step(0, "confetti", TOP));
        put("exclamation", "light_clay", .2f, step(0, "particle_exclamation", ABOVE, 2));
        put("dust", "ground_gem", .5f, step(0, "heavy_collapse_smoke", FEET), step(0, "heavy_collapse_lines", FEET));
        put("splash", "water_stone", .15f, step(0, "big_fish_splash", FEET));
        put("smoke", "smoke_ball", 3, step(0, "smoke_plume", FEET, 3));
        put("ghost", "ghost_gem", 2, step(0, "ghostly_smoke", BODY, 3));
    }

    private Effects() {}

    private static Step step(float at, String effect, List<String> from) {
        return step(at, effect, from, 0);
    }

    private static Step step(float at, String effect, List<String> from, float lasts) {
        return new Step(at, effect, from, lasts);
    }

    private static void put(String name, String icon, float best, Step... steps) {
        ALL.put(Figure.EFFECT + name, new Effect(icon, best, List.of(steps)));
    }

    /** Leurs noms, dans l'ordre de la liste : {@code effect_shiny}… */
    public static List<String> names() {
        return List.copyOf(ALL.keySet());
    }

    /** @return l'objet de Cobblemon qui le représente, ou {@code null} si cet effet n'existe pas */
    public static String icon(String name) {
        ItemText text = new ItemText(name);
        Effect effect = ALL.get(text.id());
        return effect == null ? null : effect.icon.equals(POKE_BALL) ? ball(text) : effect.icon;
    }

    /** L'instant le plus parlant d'un effet du studio, en secondes, ou 0 si ce nom n'est pas l'un d'eux. */
    public static float best(String name) {
        Effect effect = ALL.get(new ItemText(name).id());
        return effect == null ? 0 : effect.best;
    }

    /** Vrai si cet effet change avec la Ball. */
    public static boolean balls(String name) {
        Effect effect = ALL.get(new ItemText(name).id());
        return effect != null && effect.steps.stream().anyMatch(s -> s.effect.contains("{ball}"));
    }

    /** La Ball choisie pour cet effet, sans son mod : {@code great_ball}. */
    public static String ball(ItemText text) {
        return text.get(BALL).isEmpty() ? POKE_BALL : text.get(BALL);
    }

    public static String style(ItemText text) {
        return STYLES.contains(text.get(STYLE)) ? text.get(STYLE) : STYLES.getFirst();
    }

    /** Les particules de cette Ball sont rangées sous son nom, d'un seul tenant : {@code greatball}. */
    public static String folder(String ball) {
        return ball.replace("_", "");
    }

    /** @return {@code null} si cet effet n'existe pas */
    public static Strike strike(String name) {
        ItemText text = new ItemText(name);
        Effect effect = ALL.get(text.id());
        if (effect == null) return null;
        List<Strike.Burst> bursts = new ArrayList<>();
        for (Step s : effect.steps) bursts.add(new Strike.Burst(s.at, false, SPACE + s.effect.replace("{ball}", folder(ball(text))).replace("{style}", style(text)), s.from, List.of(), s.lasts));
        return Strike.of(bursts);
    }
}
