package io.github.yanney.brollstudio.actor;

/**
 * Qui joue : {@code player} (soi-même), {@code player:Pseudo}, {@code pokemon:pikachu shiny=yes} {@code mob:minecraft:zombie}
 * ou {@code item:cobblemon:poke_ball}.
 */
public record Role(String kind, String name) {
    public static final String PLAYER = "player", POKEMON = "pokemon", MOB = "mob", ITEM = "item";
    public static final Role SELF = new Role(PLAYER, "");

    public static Role parse(String text) {
        String s = text == null ? "" : text.trim();
        int cut = s.indexOf(':');
        if (cut < 0) return s.isEmpty() || s.equals(PLAYER) ? SELF : new Role(PLAYER, s);
        return new Role(s.substring(0, cut), s.substring(cut + 1).trim());
    }

    @Override
    public String toString() {
        return name.isEmpty() ? kind : kind + ":" + name;
    }
}
