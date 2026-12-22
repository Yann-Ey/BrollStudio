package io.github.yanney.brollstudio.actor;

import java.util.ArrayList;
import java.util.List;

/** Une prise : ce que le joueur a fait, une position par tick (20 par seconde). Écrite telle quelle en JSON. */
public final class Take {
    public record Equip(int tick, int slot, String item) {}

    public String name = "";
    public String role = Role.PLAYER;
    public String dimension = "";
    public boolean enabled = true;
    public final List<ActorFrame> frames = new ArrayList<>();
    public final List<Equip> equips = new ArrayList<>();

    public int ticks() {
        return frames.size();
    }

    public ActorFrame at(int tick) {
        return frames.get(Math.max(0, Math.min(frames.size() - 1, tick)));
    }
}
