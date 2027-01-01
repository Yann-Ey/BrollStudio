package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.Platform;

import java.util.List;
import java.util.Locale;

/** Ce qui mérite un repère. La couleur est celle du repère dans Flashback. */
public enum Kind {
    SHINY(0xAF8BB1, "follow", "orbit"), LEGENDARY(0xAF8BB1, "follow", "orbit"), CAPTURE(0x718637, "follow", "orbit"), EVOLUTION(0x718637, "follow", "orbit"), BATTLE(0xD22C36, "battle"), KO(0xD22C36),
    /** Les échecs : ils racontent la partie autant que les réussites. */
    DEATH(0xE96F24, "follow", "high"), FALL(0xE96F24, "fall", "bird"), MISS(0xE96F24), LOST(0xE96F24, "follow"), TRY(0x428DFC, "reveal"),
    PLATFORM(0x428DFC, "island", "timelapse"), DIMENSION(0x428DFC, "follow", "reveal"), ADVANCEMENT(0x19F4D6), CRAFT(0x19F4D6),
    /** Les moments que les autres mods annoncent : les grands, avec des plans, et les petits, avec un simple repère. */
    EVENT(0xD0A12B, "follow", "orbit"), NEWS(0xD0A12B),
    /** Un jeu de meurtre : la manche, mes victimes, ma mort, celles des autres, les corps trouvés et le reste. */
    ROUND(0x428DFC), MURDER(0xD22C36, "follow"), VICTIM(0xE96F24, "follow"), KILL(0xD22C36), BODY(0xE96F24), ACTION(0xD0A12B),
    /** Un cri ou un rire, entendu après coup dans la piste du micro. */
    REACTION(0xF2F2F2),
    /** Les trois touches du joueur. */
    MOMENT(0xD0A12B, "long"), KEEP(0xD0A12B, "long"), CUT(0xD22C36);

    public final int color;
    /** Les plans extérieurs d'origine, deux au plus. */
    public final List<String> plans;

    Kind(int color, String... plans) {
        this.color = color;
        this.plans = List.of(plans);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Repéré tout seul, donc réglable dans le menu. */
    public boolean automatic() {
        return ordinal() < MOMENT.ordinal();
    }

    /** Le Pokémon est la vedette : la caméra tourne autour de lui, pas autour du joueur. */
    boolean starring() {
        return this == SHINY || this == LEGENDARY || this == CAPTURE || this == EVOLUTION;
    }

    /** Un moment dont on parlera dans la vidéo : le résumé le met en avant, sauf si le joueur dit le contraire. */
    public boolean great() {
        return this == SHINY || this == LEGENDARY || this == LOST || this == EVENT || this == MURDER || this == VICTIM || this == KILL || this == MOMENT || this == KEEP;
    }

    /** Ce moment peut-il arriver avec les mods installés ? */
    public boolean in(Platform game) {
        return (!cobblemon() || game.cobblemon()) && (!mystery() || game.mystery());
    }

    private boolean mystery() {
        return compareTo(ROUND) >= 0 && compareTo(ACTION) <= 0;
    }

    private boolean cobblemon() {
        return this == SHINY || this == LEGENDARY || this == CAPTURE || this == EVOLUTION || this == BATTLE || this == KO || this == MISS || this == LOST || this == EVENT || this == NEWS;
    }
}
