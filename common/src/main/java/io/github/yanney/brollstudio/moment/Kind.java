package io.github.yanney.brollstudio.moment;

import java.util.Locale;

/** Ce qui mérite un repère. La couleur est celle du repère dans Flashback. */
public enum Kind {
    SHINY(0xAF8BB1, true), LEGENDARY(0xAF8BB1, true), CAPTURE(0x718637, true), DEATH(0xE96F24, true),
    PLATFORM(0x428DFC, true), DIMENSION(0x428DFC, true), ADVANCEMENT(0x19F4D6, false), CRAFT(0x19F4D6, false),
    /** Les trois touches du joueur. */
    MOMENT(0xD0A12B, true), KEEP(0xD0A12B, true), CUT(0xD22C36, false);

    public final int color;
    /** Mérite un plan extérieur. */
    public final boolean outside;

    Kind(int color, boolean outside) {
        this.color = color;
        this.outside = outside;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Repéré tout seul, donc réglable dans le menu. */
    public boolean automatic() {
        return ordinal() < MOMENT.ordinal();
    }

    public boolean cobblemon() {
        return this == SHINY || this == LEGENDARY || this == CAPTURE;
    }
}
